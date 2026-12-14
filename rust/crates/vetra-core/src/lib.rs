mod attachments;
pub mod cxf_exchange;
mod health;
mod import_migration;
mod migration;
pub mod password_strength;
pub mod models;
mod monica_compat;
mod pinyin_table;
mod search;
mod steam_compat;

use std::collections::HashSet;
use std::path::{Path, PathBuf};
use std::sync::RwLock;
use std::sync::atomic::{AtomicU64, Ordering};

use base64::Engine;
use base64::engine::general_purpose::{STANDARD as BASE64_STD, URL_SAFE_NO_PAD};
use keepass::config::DatabaseConfig;
use keepass::db::{CustomIconId, Entry, EntryId, EntryRef, GroupId, GroupRef, History, Icon, Times, Value};
use keepass::{Database, DatabaseKey};
use uuid::Uuid;
use vetra_crypto::passkey::{
    KPEX_PASSKEY_CREDENTIAL_ID, KPEX_PASSKEY_FLAG_BE, KPEX_PASSKEY_FLAG_BS, KPEX_PASSKEY_HMAC,
    KPEX_PASSKEY_MARKER, KPEX_PASSKEY_ORIGIN, KPEX_PASSKEY_PRF_ENABLED, KPEX_PASSKEY_PRF_SECRET,
    KPEX_PASSKEY_PRIVATE_KEY_PEM, KPEX_PASSKEY_RELYING_PARTY, KPEX_PASSKEY_USER_DISPLAY_NAME,
    KPEX_PASSKEY_USER_HANDLE, KPEX_PASSKEY_USERNAME, PasskeyPrfOutputs,
    decode_passkey_hmac_secret, evaluate_passkey_prf, generate_p256_passkey,
    generate_passkey_hmac_secret, normalize_credential_id_b64url, normalize_passkey_pem_rfc7468,
    parse_passkey_bool_flag, sign_passkey_assertion_with_flags,
};
use vetra_crypto::steam::{
    SteamMaSession, compute_steam_confirmation_hash, decode_steam_secret_bytes, export_steam_mafile,
    parse_steam_mafile, sign_steam_login_approval,
};
use vetra_crypto::totp::{OtpKind, advance_hotp_counter as crypto_advance_hotp_counter, encode_base32, generate_totp};
use vetra_crypto::{KdfPreset, sha256_bytes_hex};
use vetra_kdbx::{
    build_database_key, build_database_key_from_raw_composite,
    build_database_key_with_empty_password, config_for_preset, create_empty_kdbx,
    export_raw_composite_key, inspect_kdbx_header as kdbx_inspect_header, merge_databases,
    open_kdbx, save_kdbx, save_kdbx_upgraded_v41, verify_kdbx_password,
};
use zeroize::{Zeroize, ZeroizeOnDrop, Zeroizing};

pub use cxf_exchange::CxfImportSummary;
pub use import_migration::{
    BitwardenImportBundle, parse_bitwarden_json_export, parse_stratum_json_export,
};
pub use migration::parse_otpauth_migration_uri;
pub use password_strength::{
    PasswordStrengthReport, evaluate_password_strength, is_weak_password_nist,
};
pub use models::*;
use search::VaultSearchIndex;

const FIELD_VETRA_KIND: &str = "VETRA_KIND";
const FIELD_VETRA_FAVORITE: &str = "VETRA_FAVORITE";
pub(crate) const FIELD_CARD_NUMBER: &str = "CardNumber";
pub(crate) const FIELD_CARD_CVV: &str = "CardCvv";

pub(crate) const FIELD_STEAM_SHARED_SECRET: &str = "VETRA_STEAM_SHARED_SECRET";
pub(crate) const FIELD_STEAM_IDENTITY_SECRET: &str = "VETRA_STEAM_IDENTITY_SECRET";
pub(crate) const FIELD_STEAM_ACCOUNT_NAME: &str = "VETRA_STEAM_ACCOUNT_NAME";
pub(crate) const FIELD_STEAM_ID: &str = "VETRA_STEAM_ID";
pub(crate) const FIELD_STEAM_DEVICE_ID: &str = "VETRA_STEAM_DEVICE_ID";
pub(crate) const FIELD_STEAM_REVOCATION_CODE: &str = "VETRA_STEAM_REVOCATION_CODE";
pub(crate) const FIELD_STEAM_SERIAL_NUMBER: &str = "VETRA_STEAM_SERIAL_NUMBER";
pub(crate) const FIELD_STEAM_TOKEN_GID: &str = "VETRA_STEAM_TOKEN_GID";
pub(crate) const FIELD_STEAM_ACCESS_TOKEN: &str = "VETRA_STEAM_ACCESS_TOKEN";
pub(crate) const FIELD_STEAM_REFRESH_TOKEN: &str = "VETRA_STEAM_REFRESH_TOKEN";
pub(crate) const FIELD_STEAM_RAW_MAFILE: &str = "VETRA_STEAM_RAW_MAFILE";

#[derive(Zeroize, ZeroizeOnDrop)]
struct SessionCredentials {
    password_utf8: Vec<u8>,
    keyfile_bytes: Option<Vec<u8>>,
    raw_composite_key: Option<Vec<u8>>,
    use_empty_password_with_keyfile: bool,
}

impl SessionCredentials {
    fn to_database_key(&self) -> Result<DatabaseKey, VetraError> {
        if let Some(raw) = &self.raw_composite_key {
            return build_database_key_from_raw_composite(raw).map_err(VetraError::from);
        }
        if self.use_empty_password_with_keyfile
            && self.password_utf8.is_empty()
            && let Some(kf) = self.keyfile_bytes.as_deref()
        {
            return build_database_key_with_empty_password(kf).map_err(VetraError::from);
        }
        build_database_key(&self.password_utf8, self.keyfile_bytes.as_deref())
            .map_err(VetraError::from)
    }
}

struct PendingRekey {
    credentials: SessionCredentials,
    config: DatabaseConfig,
}

struct VaultSession {
    db: Database,
    credentials: SessionCredentials,
    source_path: Option<PathBuf>,
    is_read_only_legacy_kdbx3: bool,
    is_legacy_kdbx3: bool,
    pending_upgrade_config: Option<DatabaseConfig>,
    pending_rekey: Option<PendingRekey>,
    search_index: VaultSearchIndex,
}

impl VaultSession {
    fn new(
        db: Database,
        credentials: SessionCredentials,
        is_read_only_legacy_kdbx3: bool,
        source_path: Option<PathBuf>,
    ) -> Self {
        let is_legacy_kdbx3 = matches!(db.config.version, keepass::config::DatabaseVersion::KDB3(_));
        let mut entries = Vec::new();
        collect_entries(db.root(), None, None, None, None, true, &mut entries);
        let search_index = VaultSearchIndex::build(&entries);
        Self {
            db,
            credentials,
            source_path,
            is_read_only_legacy_kdbx3,
            is_legacy_kdbx3,
            pending_upgrade_config: None,
            pending_rekey: None,
            search_index,
        }
    }

    fn rebuild_search_index(&mut self) {
        let mut entries = Vec::new();
        collect_entries(self.db.root(), None, None, None, None, true, &mut entries);
        self.search_index = VaultSearchIndex::build(&entries);
    }

    fn require_writable(&self) -> Result<(), VetraError> {
        if self.is_read_only_legacy_kdbx3 {
            Err(VetraError::ReadOnlyLegacyFormat)
        } else {
            Ok(())
        }
    }
}

pub struct VaultHandle {
    state: RwLock<Option<VaultSession>>,
    dirty_rev: AtomicU64,
}


pub fn benchmark_argon2id_one_second(
    memory_bytes: u64,
    parallelism: u32,
    target_ms: u64,
) -> Result<Argon2BenchmarkReport, VetraError> {
    let res = vetra_kdbx::benchmark_argon2id_one_second(memory_bytes, parallelism, target_ms)?;
    Ok(Argon2BenchmarkReport {
        memory_bytes: res.memory_bytes,
        parallelism: res.parallelism,
        measured_ms_per_iteration: res.measured_ms_per_iteration,
        recommended_iterations: res.recommended_iterations,
        estimated_unlock_ms: res.estimated_unlock_ms,
    })
}

pub fn generate_xml_v2_keyx() -> Result<Vec<u8>, VetraError> {
    let xml = vetra_kdbx::generate_xml_v2_keyx()?;
    Ok(xml.to_vec())
}

pub fn inspect_kdbx_header(ciphertext_kdbx_path: &str) -> Result<KdbxHeaderInfo, VetraError> {
    kdbx_inspect_header(Path::new(ciphertext_kdbx_path)).map_err(VetraError::from)
}

pub fn create_empty_kdbx_to_path(
    output_ciphertext_path: &str,
    vault_name: &str,
    mut password_utf8: Zeroizing<Vec<u8>>,
    mut keyfile_bytes: Option<Zeroizing<Vec<u8>>>,
    kdf_preset: KdfPreset,
    cancel_token: &CancelToken,
) -> Result<VaultHandle, VetraError> {
    cancel_token.check()?;
    let key = build_database_key(
        password_utf8.as_slice(),
        keyfile_bytes.as_deref().map(Vec::as_slice),
    )?;
    cancel_token.check()?;
    let db = create_empty_kdbx(Path::new(output_ciphertext_path), vault_name, key, kdf_preset)?;
    cancel_token.check()?;

    let session = VaultSession::new(
        db,
        SessionCredentials {
            password_utf8: std::mem::take(&mut *password_utf8),
            keyfile_bytes: keyfile_bytes
                .as_mut()
                .map(|kf| std::mem::take(&mut **kf)),
            raw_composite_key: None,
            use_empty_password_with_keyfile: false,
        },
        false,
        Some(PathBuf::from(output_ciphertext_path)),
    );

    Ok(VaultHandle {
        state: RwLock::new(Some(session)),
        dirty_rev: AtomicU64::new(0),
    })
}

pub fn open_kdbx_from_path(
    ciphertext_kdbx_path: &str,
    mut password_utf8: Zeroizing<Vec<u8>>,
    mut keyfile_bytes: Option<Zeroizing<Vec<u8>>>,
    cancel_token: &CancelToken,
) -> Result<VaultHandle, VetraError> {
    cancel_token.check()?;
    let key = build_database_key(
        password_utf8.as_slice(),
        keyfile_bytes.as_deref().map(Vec::as_slice),
    )?;
    cancel_token.check()?;
    let mut use_empty_password_with_keyfile = false;
    let (db, _is_legacy_kdbx3) = match open_kdbx(Path::new(ciphertext_kdbx_path), key) {
        Ok(res) => res,
        Err(vetra_kdbx::KdbxAdapterError::InvalidCredentials)
            if password_utf8.is_empty() && keyfile_bytes.is_some() =>
        {
            cancel_token.check()?;
            let kf = keyfile_bytes.as_deref().map(Vec::as_slice).unwrap_or(&[]);
            let fallback_key = build_database_key_with_empty_password(kf)?;
            let res = open_kdbx(Path::new(ciphertext_kdbx_path), fallback_key)?;
            use_empty_password_with_keyfile = true;
            res
        }
        Err(e) => return Err(VetraError::from(e)),
    };
    cancel_token.check()?;

    let session = VaultSession::new(
        db,
        SessionCredentials {
            password_utf8: std::mem::take(&mut *password_utf8),
            keyfile_bytes: keyfile_bytes
                .as_mut()
                .map(|kf| std::mem::take(&mut **kf)),
            raw_composite_key: None,
            use_empty_password_with_keyfile,
        },
        false,
        Some(PathBuf::from(ciphertext_kdbx_path)),
    );

    Ok(VaultHandle {
        state: RwLock::new(Some(session)),
        dirty_rev: AtomicU64::new(0),
    })
}

pub fn open_kdbx_with_composite_key_from_path(
    ciphertext_kdbx_path: &str,
    mut raw_composite_key: Zeroizing<Vec<u8>>,
    cancel_token: &CancelToken,
) -> Result<VaultHandle, VetraError> {
    cancel_token.check()?;
    let key = build_database_key_from_raw_composite(raw_composite_key.as_slice())?;
    cancel_token.check()?;
    let (db, _is_legacy_kdbx3) = open_kdbx(Path::new(ciphertext_kdbx_path), key)?;
    cancel_token.check()?;

    let session = VaultSession::new(
        db,
        SessionCredentials {
            password_utf8: Vec::new(),
            keyfile_bytes: None,
            raw_composite_key: Some(std::mem::take(&mut *raw_composite_key)),
            use_empty_password_with_keyfile: false,
        },
        false,
        Some(PathBuf::from(ciphertext_kdbx_path)),
    );

    Ok(VaultHandle {
        state: RwLock::new(Some(session)),
        dirty_rev: AtomicU64::new(0),
    })
}

pub fn verify_kdbx_password_from_path(
    ciphertext_kdbx_path: &str,
    password_utf8: Zeroizing<Vec<u8>>,
    keyfile_bytes: Option<Zeroizing<Vec<u8>>>,
    cancel_token: &CancelToken,
) -> Result<bool, VetraError> {
    cancel_token.check()?;
    let key = build_database_key(
        password_utf8.as_slice(),
        keyfile_bytes.as_deref().map(Vec::as_slice),
    )?;
    cancel_token.check()?;
    let mut valid = verify_kdbx_password(Path::new(ciphertext_kdbx_path), key)?;
    if !valid && password_utf8.is_empty() && keyfile_bytes.is_some() {
        cancel_token.check()?;
        let kf = keyfile_bytes.as_deref().map(Vec::as_slice).unwrap_or(&[]);
        let fallback_key = build_database_key_with_empty_password(kf)?;
        valid = verify_kdbx_password(Path::new(ciphertext_kdbx_path), fallback_key)?;
    }
    cancel_token.check()?;
    Ok(valid)
}

impl VaultHandle {
    // --- Session, Read-Only & Master Key Management ---

    pub fn is_locked(&self) -> bool {
        match self.state.read() {
            Ok(guard) => guard.is_none(),
            Err(poisoned) => poisoned.into_inner().is_none(),
        }
    }

    pub fn is_read_only_legacy_kdbx3(&self) -> bool {
        match self.state.read() {
            Ok(guard) => guard
                .as_ref()
                .map(|s| s.is_read_only_legacy_kdbx3)
                .unwrap_or(false),
            Err(_) => false,
        }
    }

    pub fn is_legacy_kdbx3(&self) -> bool {
        match self.state.read() {
            Ok(guard) => guard
                .as_ref()
                .map(|s| s.is_legacy_kdbx3)
                .unwrap_or(false),
            Err(_) => false,
        }
    }

    pub fn lock(&self) {
        let mut guard = self.state.write().unwrap_or_else(|e| e.into_inner());
        let _ = guard.take();
    }

    pub fn dirty_revision(&self) -> u64 {
        self.dirty_rev.load(Ordering::Acquire)
    }

    pub fn export_raw_composite_key_for_keystore(&self) -> Result<Zeroizing<Vec<u8>>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let key = session.credentials.to_database_key()?;
        export_raw_composite_key(&key).map_err(VetraError::from)
    }

    pub fn upgrade_legacy_kdbx3_to_kdbx4_path(
        &self,
        output_ciphertext_path: &str,
        kdf_preset: KdfPreset,
        cancel_token: &CancelToken,
    ) -> Result<(), VetraError> {
        cancel_token.check()?;
        let (cloned_db, key) = {
            let guard = self.read_guard()?;
            let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
            (session.db.clone(), session.credentials.to_database_key()?)
        };
        cancel_token.check()?;
        let upgraded_config =
            save_kdbx_upgraded_v41(&cloned_db, key, kdf_preset, Path::new(output_ciphertext_path))?;
        cancel_token.check()?;
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.pending_upgrade_config = Some(upgraded_config);
        Ok(())
    }

    pub fn commit_kdbx4_upgrade_in_memory(&self) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        let config = session.pending_upgrade_config.take().ok_or_else(|| {
            VetraError::InternalFailure("no pending KDBX 4 upgrade to commit".to_owned())
        })?;
        session.db.config = config;
        session.is_read_only_legacy_kdbx3 = false;
        session.is_legacy_kdbx3 = false;
        self.bump_dirty();
        Ok(())
    }

    pub fn encode_rekeyed_kdbx_to_path(
        &self,
        output_ciphertext_path: &str,
        mut new_password_utf8: Zeroizing<Vec<u8>>,
        mut new_keyfile_bytes: Option<Zeroizing<Vec<u8>>>,
        kdf_preset: KdfPreset,
        cancel_token: &CancelToken,
    ) -> Result<(), VetraError> {
        cancel_token.check()?;
        let new_key = build_database_key(
            new_password_utf8.as_slice(),
            new_keyfile_bytes.as_deref().map(Vec::as_slice),
        )?;
        let new_config = config_for_preset(kdf_preset);

        let mut cloned_db = {
            let guard = self.read_guard()?;
            let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
            session.require_writable()?;
            session.db.clone()
        };
        cancel_token.check()?;

        cloned_db.config = new_config.clone();
        save_kdbx(&cloned_db, new_key, Path::new(output_ciphertext_path))?;
        cancel_token.check()?;

        // Self-verify the newly written ciphertext with the new key before staging commit
        let verify_key = build_database_key(
            new_password_utf8.as_slice(),
            new_keyfile_bytes.as_deref().map(Vec::as_slice),
        )?;
        let _ = open_kdbx(Path::new(output_ciphertext_path), verify_key)?;
        cancel_token.check()?;

        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        session.pending_rekey = Some(PendingRekey {
            credentials: SessionCredentials {
                password_utf8: std::mem::take(&mut *new_password_utf8),
                keyfile_bytes: new_keyfile_bytes
                    .as_mut()
                    .map(|kf| std::mem::take(&mut **kf)),
                raw_composite_key: None,
                use_empty_password_with_keyfile: false,
            },
            config: new_config,
        });
        Ok(())
    }

    pub fn commit_rekey_in_memory(&self) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        let pending = session.pending_rekey.take().ok_or_else(|| {
            VetraError::InternalFailure("no pending rekey transaction to commit".to_owned())
        })?;
        session.credentials = pending.credentials;
        session.db.config = pending.config;
        session.is_read_only_legacy_kdbx3 = false;
        session.is_legacy_kdbx3 = matches!(
            session.db.config.version,
            keepass::config::DatabaseVersion::KDB3(_)
        );
        self.bump_dirty();
        Ok(())
    }

    pub fn rollback_rekey_in_memory(&self) {
        if let Ok(mut guard) = self.state.write()
            && let Some(session) = guard.as_mut()
        {
            let _ = session.pending_rekey.take();
        }
    }

    // --- Group & Entry CRUD ---

    pub fn list_groups(&self) -> Result<Vec<GroupSummary>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let recycle_uuid = session.db.meta.recyclebin_uuid;
        let mut out = Vec::new();
        collect_groups(session.db.root(), None, recycle_uuid, &mut out);
        Ok(out)
    }

    pub fn create_group(
        &self,
        parent_uuid: Option<String>,
        name: String,
        icon_key: Option<String>,
    ) -> Result<String, VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let parent_id = match parent_uuid {
            Some(ref s) if !s.trim().is_empty() => parse_group_id(s)?,
            _ => session.db.root().id(),
        };

        let mut parent = session
            .db
            .group_mut(parent_id)
            .ok_or(VetraError::GroupNotFound)?;
        let mut created = parent.add_group();
        created.name = name;
        let now = Times::now();
        created.times.creation = Some(now);
        created.times.last_modification = Some(now);
        created.times.last_access = Some(now);
        apply_group_icon(&mut created, icon_key.as_deref());
        let new_uuid = created.id().uuid().to_string();

        self.bump_dirty();
        Ok(new_uuid)
    }

    pub fn delete_group(&self, group_uuid: String) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let group_id = parse_group_id(&group_uuid)?;
        if group_id == session.db.root().id() {
            return Err(VetraError::InternalFailure(
                "cannot delete root group".to_owned(),
            ));
        }

        let is_recycle_bin = session.db.meta.recyclebin_uuid == Some(group_id.uuid());
        let mut group = session
            .db
            .group_mut(group_id)
            .ok_or(VetraError::GroupNotFound)?;
        let _ = group.track_changes().remove();
        if is_recycle_bin {
            session.db.meta.recyclebin_uuid = None;
            session.db.meta.recyclebin_changed = Some(Times::now());
        }
        session.db.remove_unused_attachments();
        session.rebuild_search_index();
        self.bump_dirty();
        Ok(())
    }

    pub fn update_group(
        &self,
        group_uuid: String,
        name: String,
        icon_key: Option<String>,
    ) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let group_id = parse_group_id(&group_uuid)?;
        let mut group = session
            .db
            .group_mut(group_id)
            .ok_or(VetraError::GroupNotFound)?;
        let trimmed = name.trim();
        if !trimmed.is_empty() {
            group.name = trimmed.to_owned();
        }
        apply_group_icon(&mut group, icon_key.as_deref());
        group.times.last_modification = Some(Times::now());
        self.bump_dirty();
        Ok(())
    }

    pub fn update_group_policy(
        &self,
        group_uuid: String,
        enable_searching: bool,
        enable_auto_type: bool,
        exclude_from_security_audit: bool,
    ) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let group_id = parse_group_id(&group_uuid)?;
        let mut group = session
            .db
            .group_mut(group_id)
            .ok_or(VetraError::GroupNotFound)?;
        let now = Times::now();
        group.enable_searching = Some(enable_searching);
        group.enable_autotype = Some(enable_auto_type);
        if exclude_from_security_audit {
            group.custom_data.insert(
                health::GROUP_CUSTOM_DATA_EXCLUDE_AUDIT.to_owned(),
                keepass::db::CustomDataItem {
                    value: Some(keepass::db::CustomDataValue::String("1".to_owned())),
                    last_modification_time: Some(now),
                },
            );
        } else {
            group.custom_data.remove(health::GROUP_CUSTOM_DATA_EXCLUDE_AUDIT);
        }
        group.times.last_modification = Some(now);
        self.bump_dirty();
        Ok(())
    }

    pub fn move_group(
        &self,
        group_uuid: String,
        new_parent_uuid: String,
    ) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let group_id = parse_group_id(&group_uuid)?;
        let new_parent_id = parse_group_id(&new_parent_uuid)?;
        if group_id == session.db.root().id() {
            return Err(VetraError::InternalFailure(
                "cannot move root group".to_owned(),
            ));
        }
        if session
            .db
            .meta
            .recyclebin_uuid
            .map(GroupId::from_uuid)
            == Some(group_id)
        {
            return Err(VetraError::InternalFailure(
                "cannot move recycle bin".to_owned(),
            ));
        }
        if group_id == new_parent_id || is_group_descendant(&session.db, group_id, new_parent_id) {
            return Err(VetraError::InternalFailure(
                "cannot move group into itself or its descendant".to_owned(),
            ));
        }
        if session.db.group(new_parent_id).is_none() {
            return Err(VetraError::GroupNotFound);
        }
        let mut group = session
            .db
            .group_mut(group_id)
            .ok_or(VetraError::GroupNotFound)?;
        group
            .move_to(new_parent_id)
            .map_err(|_| VetraError::GroupNotFound)?;
        group.times.location_changed = Some(Times::now());
        self.bump_dirty();
        Ok(())
    }

    pub fn list_entries(
        &self,
        group_uuid: Option<String>,
        kind_filter: Option<EntryKind>,
        query: Option<String>,
        include_recycle_bin: bool,
    ) -> Result<Vec<EntrySummary>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let matched_uuids: Option<HashSet<String>> = query
            .as_deref()
            .map(str::trim)
            .filter(|q| !q.is_empty())
            .map(|q| session.search_index.search_uuids(q));
        let recycle_uuid = session.db.meta.recyclebin_uuid;

        let mut out = Vec::new();
        collect_entries(
            session.db.root(),
            group_uuid.as_deref(),
            kind_filter,
            matched_uuids.as_ref(),
            recycle_uuid,
            include_recycle_bin,
            &mut out,
        );
        Ok(out)
    }

    pub fn match_autofill(
        &self,
        package_name: Option<String>,
        web_domain: Option<String>,
    ) -> Result<Vec<EntrySummary>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let recycle_id = session.db.meta.recyclebin_uuid.map(GroupId::from_uuid);
        let pkg_lower = package_name.as_deref().map(str::to_ascii_lowercase);
        let dom_lower = web_domain
            .as_deref()
            .map(|d| d.trim().to_ascii_lowercase());

        let mut out = Vec::new();
        for entry in session.db.iter_all_entries() {
            if is_entry_in_recycle_bin(&entry, recycle_id) {
                continue;
            }
            let summary = entry_to_summary(&entry);
            let mut matched = false;
            if let Some(ref pkg) = pkg_lower
                && !pkg.is_empty()
                && (monica_compat::entry_matches_android_package(&entry, pkg)
                    || summary.urls.iter().any(|u| {
                        let ul = u.to_ascii_lowercase();
                        ul == format!("androidapp://{pkg}") || ul.contains(pkg)
                    }))
            {
                matched = true;
            }
            if !matched
                && let Some(ref dom) = dom_lower
                && !dom.is_empty()
                && summary.urls.iter().any(|u| url_matches_domain(u, dom))
            {
                matched = true;
            }
            if matched {
                out.push(summary);
            }
        }
        Ok(out)
    }

    pub fn get_entry_detail(&self, entry_uuid: String) -> Result<EntryDetail, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let entry = session
            .db
            .entry(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        Ok(entry_to_detail(entry))
    }

    pub fn create_entry(&self, draft: EntryDraft) -> Result<String, VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let group_id = if draft.group_uuid.trim().is_empty() {
            session.db.root().id()
        } else {
            parse_group_id(&draft.group_uuid)?
        };
        let mut group = session
            .db
            .group_mut(group_id)
            .ok_or(VetraError::GroupNotFound)?;
        let mut entry = group.add_entry();
        let now = Times::now();
        entry.times.creation = Some(now);
        entry.times.last_modification = Some(now);
        entry.times.last_access = Some(now);
        apply_draft_to_entry(&mut entry, &draft)?;
        let new_uuid = entry.id().uuid().to_string();

        session.rebuild_search_index();
        self.bump_dirty();
        Ok(new_uuid)
    }

    pub fn update_entry(&self, entry_uuid: String, draft: EntryDraft) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let entry_id = parse_entry_id(&entry_uuid)?;
        let target_group_id = if draft.group_uuid.trim().is_empty() {
            None
        } else {
            Some(parse_group_id(&draft.group_uuid)?)
        };

        validate_draft(&draft)?;
        let max_items = session.db.meta.history_max_items;
        let max_size = session.db.meta.history_max_size;
        {
            let mut entry = session
                .db
                .entry_mut(entry_id)
                .ok_or(VetraError::EntryNotFound)?;
            // Snapshot previous state into History before applying edits
            let mut snapshot: Entry = (*entry).clone();
            snapshot.history = None;
            push_unique_history_snapshot(&mut entry.history, snapshot, max_items, max_size);

            apply_draft_to_entry(&mut entry, &draft)?;
            let now = Times::now();
            entry.times.last_modification = Some(now);
            entry.times.last_access = Some(now);

            if let Some(target_gid) = target_group_id
                && entry.as_ref().parent().id() != target_gid
            {
                entry
                    .move_to(target_gid)
                    .map_err(|_| VetraError::GroupNotFound)?;
            }
        }

        session.rebuild_search_index();
        self.bump_dirty();
        Ok(())
    }

    pub fn move_entry(
        &self,
        entry_uuid: String,
        target_group_uuid: String,
    ) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let entry_id = parse_entry_id(&entry_uuid)?;
        let target_group_id = parse_group_id(&target_group_uuid)?;
        let mut entry = session
            .db
            .entry_mut(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        entry
            .move_to(target_group_id)
            .map_err(|_| VetraError::GroupNotFound)?;
        entry.times.location_changed = Some(Times::now());
        self.bump_dirty();
        Ok(())
    }

    pub fn delete_entry(&self, entry_uuid: String, permanent: bool) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let entry_id = parse_entry_id(&entry_uuid)?;
        if permanent {
            let mut entry = session
                .db
                .entry_mut(entry_id)
                .ok_or(VetraError::EntryNotFound)?;
            entry.track_changes().remove();
            session.db.remove_unused_attachments();
        } else {
            if session.db.entry(entry_id).is_none() {
                return Err(VetraError::EntryNotFound);
            }
            if let Some(recycle_id) = ensure_recycle_bin(&mut session.db) {
                let mut entry = session
                    .db
                    .entry_mut(entry_id)
                    .ok_or(VetraError::EntryNotFound)?;
                if is_entry_in_recycle_bin(&entry.as_ref(), Some(recycle_id)) {
                    entry.track_changes().remove();
                    session.db.remove_unused_attachments();
                } else {
                    entry
                        .move_to(recycle_id)
                        .map_err(|_| VetraError::GroupNotFound)?;
                    entry.times.location_changed = Some(Times::now());
                }
            } else {
                let mut entry = session
                    .db
                    .entry_mut(entry_id)
                    .ok_or(VetraError::EntryNotFound)?;
                entry.track_changes().remove();
                session.db.remove_unused_attachments();
            }
        }
        session.rebuild_search_index();
        self.bump_dirty();
        Ok(())
    }

    pub fn restore_entry(&self, entry_uuid: String) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let entry_id = parse_entry_id(&entry_uuid)?;
        let root_id = session.db.root().id();
        let target_id = {
            let entry = session
                .db
                .entry(entry_id)
                .ok_or(VetraError::EntryNotFound)?;
            entry
                .previous_parent()
                .map(|g| g.id())
                .unwrap_or(root_id)
        };
        let mut entry = session
            .db
            .entry_mut(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        entry
            .move_to(target_id)
            .map_err(|_| VetraError::GroupNotFound)?;
        entry.times.location_changed = Some(Times::now());
        session.rebuild_search_index();
        self.bump_dirty();
        Ok(())
    }

    pub fn empty_recycle_bin(&self) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        if let Some(recycle_uuid) = session.db.meta.recyclebin_uuid {
            let recycle_id = GroupId::from_uuid(recycle_uuid);
            if let Some(recycle) = session.db.group(recycle_id) {
                let entry_ids: Vec<EntryId> = recycle.entry_ids().collect();
                let child_group_ids: Vec<GroupId> = recycle.group_ids().collect();
                for eid in entry_ids {
                    if let Some(mut e) = session.db.entry_mut(eid) {
                        e.track_changes().remove();
                    }
                }
                for gid in child_group_ids {
                    if let Some(mut g) = session.db.group_mut(gid) {
                        let _ = g.track_changes().remove();
                    }
                }
                session.db.remove_unused_attachments();
                session.rebuild_search_index();
                self.bump_dirty();
            }
        }
        Ok(())
    }

    pub fn set_entry_favorite(
        &self,
        entry_uuid: String,
        is_favorite: bool,
    ) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let mut entry = session
            .db
            .entry_mut(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        if is_favorite {
            entry.set_unprotected(FIELD_VETRA_FAVORITE, "true");
            entry.set_unprotected(monica_compat::FIELD_MONICA_IS_FAVORITE, "true");
        } else {
            entry.fields.remove(FIELD_VETRA_FAVORITE);
            entry.fields.remove(monica_compat::FIELD_MONICA_IS_FAVORITE);
            entry.tags.retain(|t| !t.eq_ignore_ascii_case("favorite"));
        }
        entry.times.last_modification = Some(Times::now());
        self.bump_dirty();
        Ok(())
    }

    pub fn batch_move_entries(
        &self,
        entry_uuids: Vec<String>,
        target_group_uuid: String,
    ) -> Result<u32, VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let target_group_id = parse_group_id(&target_group_uuid)?;
        if session.db.group(target_group_id).is_none() {
            return Err(VetraError::GroupNotFound);
        }
        let now = Times::now();
        let mut moved = 0u32;
        for uuid_str in entry_uuids {
            let Ok(entry_id) = parse_entry_id(&uuid_str) else {
                continue;
            };
            if let Some(mut entry) = session.db.entry_mut(entry_id)
                && entry.move_to(target_group_id).is_ok()
            {
                entry.times.location_changed = Some(now);
                moved = moved.saturating_add(1);
            }
        }
        if moved > 0 {
            session.rebuild_search_index();
            self.bump_dirty();
        }
        Ok(moved)
    }

    pub fn batch_delete_entries(
        &self,
        entry_uuids: Vec<String>,
        permanent: bool,
    ) -> Result<u32, VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let has_existing_target = !permanent
            && entry_uuids
                .iter()
                .filter_map(|u| parse_entry_id(u).ok())
                .any(|id| session.db.entry(id).is_some());
        let recycle_id = if has_existing_target {
            ensure_recycle_bin(&mut session.db)
        } else {
            None
        };
        let now = Times::now();
        let mut count = 0u32;
        let mut removed_any = false;
        for uuid_str in entry_uuids {
            let Ok(entry_id) = parse_entry_id(&uuid_str) else {
                continue;
            };
            if let Some(mut entry) = session.db.entry_mut(entry_id) {
                if let Some(rid) = recycle_id {
                    if is_entry_in_recycle_bin(&entry.as_ref(), Some(rid)) {
                        entry.track_changes().remove();
                        removed_any = true;
                    } else if entry.move_to(rid).is_ok() {
                        entry.times.location_changed = Some(now);
                    }
                } else {
                    entry.track_changes().remove();
                    removed_any = true;
                }
                count = count.saturating_add(1);
            }
        }
        if removed_any {
            session.db.remove_unused_attachments();
        }
        if count > 0 {
            session.rebuild_search_index();
            self.bump_dirty();
        }
        Ok(count)
    }

    pub fn batch_add_tag(
        &self,
        entry_uuids: Vec<String>,
        tag: String,
    ) -> Result<u32, VetraError> {
        let normalized = monica_compat::normalize_entry_tags(&[tag]);
        if normalized.is_empty() {
            return Ok(0);
        }
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let now = Times::now();
        let mut updated = 0u32;
        for uuid_str in entry_uuids {
            let Ok(entry_id) = parse_entry_id(&uuid_str) else {
                continue;
            };
            if let Some(mut entry) = session.db.entry_mut(entry_id) {
                let mut changed = false;
                for t_new in &normalized {
                    if !entry.tags.iter().any(|t| t.eq_ignore_ascii_case(t_new)) {
                        entry.tags.push(t_new.clone());
                        changed = true;
                    }
                }
                if changed {
                    entry.times.last_modification = Some(now);
                    updated = updated.saturating_add(1);
                }
            }
        }
        if updated > 0 {
            session.rebuild_search_index();
            self.bump_dirty();
        }
        Ok(updated)
    }

    // --- Custom Icons (KDBX 4.1 <Meta><CustomIcons>) ---

    pub fn list_custom_icons(&self) -> Result<Vec<CustomIconMeta>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let mut icons: Vec<CustomIconMeta> = session
            .db
            .iter_all_custom_icons()
            .map(|icon| CustomIconMeta {
                uuid: icon.id().uuid().to_string(),
                name: icon.name.clone(),
                size_bytes: icon.data.len() as u64,
            })
            .collect();
        icons.sort_by(|a, b| a.uuid.cmp(&b.uuid));
        Ok(icons)
    }

    pub fn get_custom_icon_bytes(&self, icon_uuid: String) -> Result<Vec<u8>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let parsed = Uuid::parse_str(icon_uuid.trim())
            .map_err(|_| VetraError::EntryNotFound)?;
        let icon = session
            .db
            .custom_icon(CustomIconId::from_uuid(parsed))
            .ok_or(VetraError::EntryNotFound)?;
        Ok(icon.data.clone())
    }

    pub fn put_custom_icon(
        &self,
        image_bytes: Vec<u8>,
        name: Option<String>,
    ) -> Result<String, VetraError> {
        const MAX_ICON_BYTES: usize = 256 * 1024;
        if image_bytes.is_empty() || image_bytes.len() > MAX_ICON_BYTES {
            return Err(VetraError::AttachmentTooLarge);
        }
        if !is_valid_png_or_ico(&image_bytes) {
            return Err(VetraError::InternalFailure(
                "custom icon must be valid PNG or ICO".to_owned(),
            ));
        }
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let clean_name = name.and_then(|n| {
            let trimmed = n.trim();
            if trimmed.is_empty() {
                None
            } else {
                Some(trimmed.chars().take(64).collect())
            }
        });
        let id = session.db.add_custom_icon(image_bytes, clean_name);
        self.bump_dirty();
        Ok(id.uuid().to_string())
    }

    // --- Lock-Free Streaming Attachments & History ---

    pub fn read_attachment_to_fd(
        &self,
        entry_uuid: String,
        name: String,
        target_raw_fd: i32,
    ) -> Result<(), VetraError> {
        // Hold read lock ONLY long enough to copy attachment bytes into Zeroizing<Vec<u8>>.
        // Never hold RwLock during blocking FD writes!
        let data = {
            let guard = self.read_guard()?;
            let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
            let entry_id = parse_entry_id(&entry_uuid)?;
            let entry = session
                .db
                .entry(entry_id)
                .ok_or(VetraError::EntryNotFound)?;
            let att = entry
                .attachment_by_name(&name)
                .ok_or(VetraError::EntryNotFound)?;
            Zeroizing::new(att.data.get().to_vec())
        };
        attachments::stream_write_to_raw_fd(target_raw_fd, &data)
    }

    pub fn put_attachment_from_fd(
        &self,
        entry_uuid: String,
        name: String,
        source_raw_fd: i32,
    ) -> Result<(), VetraError> {
        let entry_id = parse_entry_id(&entry_uuid)?;
        // Pre-check lock/read-only/entry existence before streaming up to 100 MiB from FD
        {
            let guard = self.read_guard()?;
            let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
            session.require_writable()?;
            let _ = session
                .db
                .entry(entry_id)
                .ok_or(VetraError::EntryNotFound)?;
        }
        // Stream from raw_fd OUTSIDE the RwLock so slow/blocked SAF pipes never starve lock().
        let mut data = attachments::stream_read_from_raw_fd(source_raw_fd)?;

        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let is_legacy_kdbx3 = session.is_legacy_kdbx3;
        let mut entry = session
            .db
            .entry_mut(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        entry.remove_attachment_by_name(&name);
        let att_val = if is_legacy_kdbx3 {
            Value::unprotected(std::mem::take(&mut *data))
        } else {
            Value::protected(std::mem::take(&mut *data))
        };
        entry.add_attachment(name, att_val);
        entry.times.last_modification = Some(Times::now());
        self.bump_dirty();
        Ok(())
    }

    pub fn delete_attachment(&self, entry_uuid: String, name: String) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let mut entry = session
            .db
            .entry_mut(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        entry.remove_attachment_by_name(&name);
        entry.times.last_modification = Some(Times::now());
        session.db.remove_unused_attachments();
        self.bump_dirty();
        Ok(())
    }

    pub fn restore_history_version(
        &self,
        entry_uuid: String,
        timestamp_epoch_sec: i64,
    ) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let entry_id = parse_entry_id(&entry_uuid)?;

        let (target_historical, target_icon, target_attachments) = {
            let entry_ref = session
                .db
                .entry(entry_id)
                .ok_or(VetraError::EntryNotFound)?;
            let target_historical = entry_ref
                .history
                .as_ref()
                .and_then(|h| {
                    h.get_entries()
                        .iter()
                        .find(|he| {
                            he.times
                                .last_modification
                                .map(|dt| dt.and_utc().timestamp())
                                == Some(timestamp_epoch_sec)
                        })
                        .cloned()
                })
                .ok_or(VetraError::EntryNotFound)?;
            let target_icon = target_historical.icon().cloned();
            let target_attachments: Vec<(String, Value<Vec<u8>>)> = target_historical
                .attachment_ids()
                .filter_map(|(name, att_id)| {
                    session
                        .db
                        .attachment(att_id)
                        .map(|att| (name.to_owned(), att.data.clone()))
                })
                .collect();
            (target_historical, target_icon, target_attachments)
        };

        let max_items = session.db.meta.history_max_items;
        let max_size = session.db.meta.history_max_size;
        {
            let mut entry = session
                .db
                .entry_mut(entry_id)
                .ok_or(VetraError::EntryNotFound)?;

            let mut current_snapshot: Entry = (*entry).clone();
            current_snapshot.history = None;
            push_unique_history_snapshot(&mut entry.history, current_snapshot, max_items, max_size);

            entry.fields = target_historical.fields;
            entry.tags = target_historical.tags;
            entry.custom_data = target_historical.custom_data;
            entry.autotype = target_historical.autotype;
            entry.override_url = target_historical.override_url;

            match target_icon {
                Some(keepass::db::Icon::BuiltIn(id)) => entry.set_icon_builtin(id),
                Some(keepass::db::Icon::Custom(cid)) => {
                    let _ = entry.set_icon_custom(cid);
                }
                None => entry.set_icon_none(),
            }
            let existing_att_names: Vec<String> = entry
                .as_ref()
                .attachments_named()
                .map(|(n, _)| n.to_owned())
                .collect();
            for name in existing_att_names {
                entry.remove_attachment_by_name(&name);
            }
            for (name, data) in target_attachments {
                entry.add_attachment(name, data);
            }
            entry.times.last_modification = Some(Times::now());
        }

        session.rebuild_search_index();
        self.bump_dirty();
        Ok(())
    }

    pub fn get_history_entry_detail(
        &self,
        entry_uuid: String,
        timestamp_epoch_sec: i64,
    ) -> Result<HistoryEntryDetail, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let entry = session
            .db
            .entry(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        let hist = find_history_entry(&entry, timestamp_epoch_sec)
            .ok_or(VetraError::EntryNotFound)?;
        Ok(history_entry_to_detail(hist, timestamp_epoch_sec))
    }

    pub fn reveal_history_password_utf8(
        &self,
        entry_uuid: String,
        timestamp_epoch_sec: i64,
    ) -> Result<Zeroizing<Vec<u8>>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let entry = session
            .db
            .entry(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        let hist = find_history_entry(&entry, timestamp_epoch_sec)
            .ok_or(VetraError::EntryNotFound)?;
        Ok(Zeroizing::new(
            hist.get_password().unwrap_or_default().as_bytes().to_vec(),
        ))
    }

    // --- Vault Health Audit, CSV Import & Lossless Duplicate Merge ---

    pub fn audit_vault_health(
        &self,
        now_epoch_sec: i64,
        old_days: u32,
        expiring_days: u32,
    ) -> Result<VaultHealthReport, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        Ok(health::audit_vault_health(
            &session.db,
            now_epoch_sec,
            old_days,
            expiring_days,
        ))
    }

    pub fn import_csv_entries(
        &self,
        csv_utf8: Zeroizing<Vec<u8>>,
        format: CsvImportFormat,
        target_group_uuid: Option<String>,
    ) -> Result<CsvImportReport, VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let target_group_id = match target_group_uuid {
            Some(ref s) if !s.trim().is_empty() => parse_group_id(s)?,
            _ => session.db.root().id(),
        };
        if session.db.group(target_group_id).is_none() {
            return Err(VetraError::GroupNotFound);
        }
        let target_uuid_str = target_group_id.uuid().to_string();
        let (drafts, skipped_count) =
            migration::parse_csv_to_drafts(&csv_utf8, format, &target_uuid_str)?;
        let now = Times::now();
        let mut created_uuids = Vec::with_capacity(drafts.len());
        for draft in &drafts {
            let mut group = session
                .db
                .group_mut(target_group_id)
                .ok_or(VetraError::GroupNotFound)?;
            let mut entry = group.add_entry();
            entry.times.creation = Some(now);
            entry.times.last_modification = Some(now);
            entry.times.last_access = Some(now);
            apply_draft_to_entry(&mut entry, draft)?;
            created_uuids.push(entry.id().uuid().to_string());
        }
        let imported_count = u32::try_from(created_uuids.len()).unwrap_or(u32::MAX);
        if imported_count > 0 {
            session.rebuild_search_index();
            self.bump_dirty();
        }
        Ok(CsvImportReport {
            imported_count,
            skipped_count,
            created_uuids,
        })
    }

    /// Losslessly imports an unencrypted Bitwarden `.json` export, creating nested KDBX groups
    /// for Bitwarden folders and migrating logins, TOTP, custom fields, and RFC 7468 PEM Passkeys.
    pub fn import_bitwarden_json(
        &self,
        json_utf8: Zeroizing<Vec<u8>>,
        target_group_uuid: Option<String>,
    ) -> Result<CsvImportReport, VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let base_group_id = match target_group_uuid {
            Some(ref s) if !s.trim().is_empty() => parse_group_id(s)?,
            _ => session.db.root().id(),
        };
        if session.db.group(base_group_id).is_none() {
            return Err(VetraError::GroupNotFound);
        }
        let base_uuid_str = base_group_id.uuid().to_string();
        let bundle = import_migration::parse_bitwarden_json_export(&json_utf8, &base_uuid_str)?;
        let now = Times::now();
        let mut created_uuids = Vec::with_capacity(bundle.items.len());

        for (folder_path, draft) in &bundle.items {
            let dest_group_id = match folder_path {
                Some(path_str) => ensure_nested_group_path(&mut session.db, base_group_id, path_str, now)?,
                None => base_group_id,
            };
            let mut group = session
                .db
                .group_mut(dest_group_id)
                .ok_or(VetraError::GroupNotFound)?;
            let mut entry = group.add_entry();
            entry.times.creation = Some(now);
            entry.times.last_modification = Some(now);
            entry.times.last_access = Some(now);
            apply_draft_to_entry(&mut entry, draft)?;
            created_uuids.push(entry.id().uuid().to_string());
        }

        let imported_count = u32::try_from(created_uuids.len()).unwrap_or(u32::MAX);
        if imported_count > 0 {
            session.rebuild_search_index();
            self.bump_dirty();
        }
        Ok(CsvImportReport {
            imported_count,
            skipped_count: bundle.skipped_count,
            created_uuids,
        })
    }

    /// Offline batch import of a Google Authenticator `otpauth-migration://` Protobuf export URI.
    pub fn import_otpauth_migration_uri(
        &self,
        uri_utf8: Zeroizing<Vec<u8>>,
        target_group_uuid: Option<String>,
    ) -> Result<CsvImportReport, VetraError> {
        let accounts = migration::parse_otpauth_migration_uri(&uri_utf8)?;
        self.import_migrated_otp_accounts(&accounts, target_group_uuid)
    }

    /// Offline batch import of an unencrypted Stratum Authenticator `.json` export.
    pub fn import_stratum_json(
        &self,
        json_utf8: Zeroizing<Vec<u8>>,
        target_group_uuid: Option<String>,
    ) -> Result<CsvImportReport, VetraError> {
        let accounts = import_migration::parse_stratum_json_export(&json_utf8)?;
        self.import_migrated_otp_accounts(&accounts, target_group_uuid)
    }

    fn import_migrated_otp_accounts(
        &self,
        accounts: &[MigratedOtpAccount],
        target_group_uuid: Option<String>,
    ) -> Result<CsvImportReport, VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let target_group_id = match target_group_uuid {
            Some(ref s) if !s.trim().is_empty() => parse_group_id(s)?,
            _ => session.db.root().id(),
        };
        if session.db.group(target_group_id).is_none() {
            return Err(VetraError::GroupNotFound);
        }
        let target_uuid_str = target_group_id.uuid().to_string();
        let now = Times::now();
        let mut created_uuids = Vec::with_capacity(accounts.len());

        for acc in accounts {
            let title = if !acc.issuer.trim().is_empty() {
                acc.issuer.trim().to_owned()
            } else if !acc.account_name.trim().is_empty() {
                acc.account_name.trim().to_owned()
            } else {
                "Imported 2FA".to_owned()
            };
            let draft = EntryDraft {
                group_uuid: target_uuid_str.clone(),
                kind: EntryKind::TotpOnly,
                title,
                username: acc.account_name.clone(),
                password_utf8: None,
                totp_uri_utf8: Some(acc.otpauth_uri_utf8.clone()),
                urls: Vec::new(),
                tags: Vec::new(),
                notes: String::new(),
                is_favorite: false,
                icon_key: None,
                plain_custom_fields: std::collections::HashMap::new(),
                protected_custom_fields_utf8: std::collections::HashMap::new(),
                preserve_unlisted_protected_fields: true,
                expires: false,
                expiry_time_epoch_sec: None,
            };
            let mut group = session
                .db
                .group_mut(target_group_id)
                .ok_or(VetraError::GroupNotFound)?;
            let mut entry = group.add_entry();
            entry.times.creation = Some(now);
            entry.times.last_modification = Some(now);
            entry.times.last_access = Some(now);
            apply_draft_to_entry(&mut entry, &draft)?;
            created_uuids.push(entry.id().uuid().to_string());
        }

        let imported_count = u32::try_from(created_uuids.len()).unwrap_or(u32::MAX);
        if imported_count > 0 {
            session.rebuild_search_index();
            self.bump_dirty();
        }
        Ok(CsvImportReport {
            imported_count,
            skipped_count: 0,
            created_uuids,
        })
    }

    pub fn merge_duplicate_entries(
        &self,
        primary_uuid: String,
        secondary_uuids: Vec<String>,
    ) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let primary_id = parse_entry_id(&primary_uuid)?;
        if session.db.entry(primary_id).is_none() {
            return Err(VetraError::EntryNotFound);
        }

        let mut secondary_ids = Vec::new();
        for s in secondary_uuids {
            let Ok(sid) = parse_entry_id(&s) else {
                continue;
            };
            if sid != primary_id
                && session.db.entry(sid).is_some()
                && !secondary_ids.contains(&sid)
            {
                secondary_ids.push(sid);
            }
        }
        if secondary_ids.is_empty() {
            return Ok(());
        }

        // Gather all distinct metadata/fields/attachments from secondaries before mutating primary
        let mut extra_urls: Vec<String> = Vec::new();
        let mut extra_tags: Vec<String> = Vec::new();
        let mut extra_notes: Vec<String> = Vec::new();
        let mut fallback_totp: Option<(Option<String>, Option<String>, Option<String>)> = None;
        let mut extra_fields: Vec<(String, Value<String>)> = Vec::new();
        let mut extra_attachments: Vec<(String, Value<Vec<u8>>)> = Vec::new();

        for &sid in &secondary_ids {
            if let Some(sec) = session.db.entry(sid) {
                if let Some(u) = sec.get_url()
                    && !u.trim().is_empty()
                {
                    extra_urls.push(u.trim().to_owned());
                }
                for (k, v) in &sec.fields {
                    if monica_compat::is_extra_url_field_key(k) && !v.get().trim().is_empty() {
                        extra_urls.push(v.get().trim().to_owned());
                    } else if !is_managed_system_field(k) {
                        extra_fields.push((k.clone(), v.clone()));
                    }
                }
                for tag in &sec.tags {
                    if !tag.trim().is_empty() {
                        extra_tags.push(tag.clone());
                    }
                }
                if let Some(note) = sec.get("Notes")
                    && !note.trim().is_empty()
                {
                    extra_notes.push(note.trim().to_owned());
                }
                if fallback_totp.is_none()
                    && (sec.fields.contains_key("otp") || sec.fields.contains_key("TOTP Seed"))
                {
                    fallback_totp = Some((
                        sec.get("otp").map(ToOwned::to_owned),
                        sec.get("TOTP Seed").map(ToOwned::to_owned),
                        sec.get("TOTP Settings").map(ToOwned::to_owned),
                    ));
                }
                for (att_name, att_id) in sec.attachment_ids() {
                    if let Some(att) = session.db.attachment(att_id) {
                        extra_attachments.push((att_name.to_owned(), att.data.clone()));
                    }
                }
            }
        }

        // Apply lossless merge onto primary (snapshotting history first)
        let max_items = session.db.meta.history_max_items;
        let max_size = session.db.meta.history_max_size;
        {
            let mut primary = session
                .db
                .entry_mut(primary_id)
                .ok_or(VetraError::EntryNotFound)?;
            let mut snapshot: Entry = (*primary).clone();
            snapshot.history = None;
            push_unique_history_snapshot(&mut primary.history, snapshot, max_items, max_size);

            // Merge URLs
            let mut existing_urls =
                monica_compat::collect_entry_urls(primary.get_url(), &primary.fields);
            for u in extra_urls {
                if !existing_urls.iter().any(|e| e.eq_ignore_ascii_case(&u)) {
                    existing_urls.push(u);
                }
            }
            monica_compat::write_entry_urls(&mut primary, &existing_urls);

            // Merge tags
            for tag in extra_tags {
                if !primary.tags.iter().any(|t| t.eq_ignore_ascii_case(&tag)) {
                    primary.tags.push(tag);
                }
            }

            // Merge notes if distinct
            let mut combined_notes = primary.get("Notes").unwrap_or_default().to_owned();
            for n in extra_notes {
                if !combined_notes.contains(&n) {
                    if !combined_notes.is_empty() {
                        combined_notes.push_str("

---
");
                    }
                    combined_notes.push_str(&n);
                }
            }
            primary.set_unprotected("Notes", &combined_notes);

            // Merge TOTP if primary lacks one
            if !primary.fields.contains_key("otp")
                && !primary.fields.contains_key("TOTP Seed")
                && let Some((otp, seed, settings)) = fallback_totp
            {
                if let Some(v) = otp {
                    primary.set_protected("otp", v);
                }
                if let Some(v) = seed {
                    primary.set_protected("TOTP Seed", v);
                }
                if let Some(v) = settings {
                    primary.set_unprotected("TOTP Settings", v);
                }
            }

            // Merge custom fields if missing on primary
            for (k, v) in extra_fields {
                primary.fields.entry(k).or_insert(v);
            }

            // Merge attachments if missing on primary
            let existing_att_names: HashSet<String> = primary
                .as_ref()
                .attachments_named()
                .map(|(n, _)| n.to_owned())
                .collect();
            let mut added_att_names = existing_att_names;
            for (name, data) in extra_attachments {
                if added_att_names.insert(name.clone()) {
                    primary.add_attachment(name, data);
                }
            }

            primary.times.last_modification = Some(Times::now());
        }

        // Move merged secondaries into Recycle Bin (or permanently remove if Recycle Bin is disabled)
        let now = Times::now();
        if let Some(recycle_id) = ensure_recycle_bin(&mut session.db) {
            for sid in secondary_ids {
                if let Some(mut sec) = session.db.entry_mut(sid)
                    && !is_entry_in_recycle_bin(&sec.as_ref(), Some(recycle_id))
                    && sec.move_to(recycle_id).is_ok()
                {
                    sec.times.location_changed = Some(now);
                }
            }
        } else {
            let mut removed_any = false;
            for sid in secondary_ids {
                if let Some(mut sec) = session.db.entry_mut(sid) {
                    sec.track_changes().remove();
                    removed_any = true;
                }
            }
            if removed_any {
                session.db.remove_unused_attachments();
            }
        }

        session.rebuild_search_index();
        self.bump_dirty();
        Ok(())
    }

    // --- On-Demand Secret Reveal & TOTP Batch ---

    pub fn reveal_secret_utf8(
        &self,
        entry_uuid: String,
        field_key: SecretFieldKey,
        custom_field_name: Option<String>,
    ) -> Result<Zeroizing<Vec<u8>>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let entry = session
            .db
            .entry(entry_id)
            .ok_or(VetraError::EntryNotFound)?;

        let value_owned: Option<String> = match field_key {
            SecretFieldKey::Password => entry.get_password().map(ToOwned::to_owned),
            SecretFieldKey::TotpUri => entry
                .get("otp")
                .or_else(|| entry.get("TOTP Seed"))
                .or_else(|| entry.get("TimeOtp-Secret-Base32"))
                .or_else(|| entry.get("TimeOtp-Secret-Hex"))
                .or_else(|| entry.get("TimeOtp-Secret-Base64"))
                .or_else(|| entry.get("TimeOtp-Secret"))
                .or_else(|| entry.get("HmacOtp-Secret-Base32"))
                .or_else(|| entry.get("HmacOtp-Secret-Hex"))
                .or_else(|| entry.get("HmacOtp-Secret-Base64"))
                .or_else(|| entry.get("HmacOtp-Secret"))
                .map(ToOwned::to_owned),
            SecretFieldKey::CardNumber => monica_compat::read_card_number(&entry),
            SecretFieldKey::CardCvv => monica_compat::read_card_cvv(&entry),
            SecretFieldKey::CustomProtected => custom_field_name
                .as_deref()
                .and_then(|k| monica_compat::read_protected_field_with_monica_fallback(&entry, k)),
        };

        Ok(Zeroizing::new(
            value_owned.unwrap_or_default().into_bytes(),
        ))
    }

    pub fn compute_otp_batch(
        &self,
        entry_uuids: Vec<String>,
        now_epoch_sec: i64,
        steam_time_offset_sec: i64,
    ) -> Result<Vec<OtpCodeSnapshot>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let mut results = Vec::with_capacity(entry_uuids.len());

        for uuid_str in entry_uuids {
            let Ok(entry_id) = parse_entry_id(&uuid_str) else {
                continue;
            };
            let Some(entry) = session.db.entry(entry_id) else {
                continue;
            };
            let Some(cfg) = resolve_entry_otp_config(entry) else {
                continue;
            };
            if let Ok((code, period_sec, remaining_sec)) =
                generate_totp(&cfg, now_epoch_sec, steam_time_offset_sec)
            {
                results.push(OtpCodeSnapshot {
                    entry_uuid: uuid_str,
                    code,
                    period_sec,
                    remaining_sec,
                });
            }
        }
        Ok(results)
    }

    /// Generate the current HOTP code for an entry, atomically increment its counter in the
    /// database, and persist the updated KDBX file atomically when opened from a path.
    pub fn advance_hotp_counter(&self, entry_uuid: String) -> Result<OtpCodeSnapshot, VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let entry_id = parse_entry_id(&entry_uuid)?;
        let (cfg, existing_otp_uri) = {
            let entry = session
                .db
                .entry(entry_id)
                .ok_or(VetraError::EntryNotFound)?;
            let existing_otp_uri = entry.get("otp").map(ToOwned::to_owned);
            let cfg = resolve_entry_otp_config(entry).ok_or_else(|| {
                VetraError::InternalFailure("entry has no OTP configuration".to_owned())
            })?;
            if cfg.kind != OtpKind::Hotp {
                return Err(VetraError::InternalFailure(
                    "entry is not configured with HOTP".to_owned(),
                ));
            }
            (cfg, existing_otp_uri)
        };

        let advanced = crypto_advance_hotp_counter(&cfg, existing_otp_uri.as_deref())
            .map_err(|e| VetraError::InternalFailure(e.to_string()))?;

        let mut next_db = session.db.clone();
        {
            let mut entry = next_db
                .entry_mut(entry_id)
                .ok_or(VetraError::EntryNotFound)?;
            monica_compat::apply_otp_write_plan(&mut entry, &advanced.write_plan, None);
            monica_compat::sync_monica_totp_item_data(&mut entry, &advanced.updated_config);
            entry.times.last_modification = Some(Times::now());
        }

        if let Some(target_path) = session.source_path.as_deref() {
            let key = session.credentials.to_database_key()?;
            save_kdbx_atomic(&next_db, key, target_path)?;
        }

        session.db = next_db;
        self.bump_dirty();
        Ok(OtpCodeSnapshot {
            entry_uuid,
            code: advanced.code,
            period_sec: 0,
            remaining_sec: 0,
        })
    }

    // --- Passkey (KPEX_PASSKEY_* & Signal API) ---

    pub fn find_passkeys(
        &self,
        rp_id: String,
        allow_credential_ids_b64url: Vec<String>,
    ) -> Result<Vec<PasskeyMatch>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let recycle_id = session.db.meta.recyclebin_uuid.map(GroupId::from_uuid);
        let rp_norm = rp_id.trim().to_ascii_lowercase();
        let allow_set: HashSet<String> = allow_credential_ids_b64url
            .iter()
            .map(|id| normalize_credential_id_lossy(id))
            .collect();

        let mut matches = Vec::new();
        for entry in session.db.iter_all_entries() {
            if is_entry_in_recycle_bin(&entry, recycle_id) {
                continue;
            }
            let Some(cred_id) = read_passkey_credential_id(&entry) else {
                continue;
            };
            let Some(entry_rp) = read_passkey_rp_id(&entry) else {
                continue;
            };
            if !rp_norm.is_empty() && !entry_rp.eq_ignore_ascii_case(&rp_norm) {
                continue;
            }
            if !allow_set.is_empty() && !allow_set.contains(&cred_id) {
                continue;
            }
            let user_handle = read_passkey_user_handle_bytes(&entry);
            let user_name = read_passkey_username(&entry)
                .or_else(|| entry.get_username().map(str::to_owned))
                .unwrap_or_default();
            let user_display_name = read_passkey_user_display_name(&entry)
                .unwrap_or_else(|| user_name.clone());
            matches.push(PasskeyMatch {
                entry_uuid: entry.id().uuid().to_string(),
                entry_title: entry.get_title().unwrap_or_default().to_owned(),
                rp_id: entry_rp,
                credential_id_b64url: cred_id,
                user_name,
                user_display_name,
                user_handle,
                created_at_epoch_sec: entry
                    .times
                    .creation
                    .map(|dt| dt.and_utc().timestamp())
                    .unwrap_or(0),
            });
        }
        Ok(matches)
    }

    pub fn list_all_passkeys(&self) -> Result<Vec<PasskeyMatch>, VetraError> {
        self.find_passkeys(String::new(), Vec::new())
    }

    #[allow(clippy::too_many_arguments)]
    pub fn create_passkey_entry(
        &self,
        rp_id: String,
        user_name: String,
        user_display_name: String,
        user_handle: Vec<u8>,
        client_data_hash: Vec<u8>,
        user_verified: bool,
        bind_to_entry_uuid: Option<String>,
    ) -> Result<PasskeyRegistrationResult, VetraError> {
        if client_data_hash.len() != 32 {
            return Err(VetraError::InvalidPasskeyPayload(
                "client_data_hash must be 32 bytes".to_owned(),
            ));
        }
        let generated = generate_p256_passkey(&rp_id, user_verified)?;
        let user_handle_b64 = URL_SAFE_NO_PAD.encode(&user_handle);

        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let entry_uuid = if let Some(ref existing_uuid) = bind_to_entry_uuid {
            let entry_id = parse_entry_id(existing_uuid)?;
            let mut entry = session
                .db
                .entry_mut(entry_id)
                .ok_or(VetraError::EntryNotFound)?;
            write_passkey_fields(
                &mut entry,
                &rp_id,
                &user_name,
                &user_display_name,
                &user_handle_b64,
                &generated.credential_id_b64url,
                &generated.private_key_pem,
            );
            entry.times.last_modification = Some(Times::now());
            existing_uuid.clone()
        } else {
            let mut root = session.db.root_mut();
            let mut entry = root.add_entry();
            let now = Times::now();
            entry.times.creation = Some(now);
            entry.times.last_modification = Some(now);
            entry.times.last_access = Some(now);
            entry.set_unprotected("Title", &rp_id);
            entry.set_unprotected("UserName", &user_name);
            entry.set_unprotected("URL", format!("https://{rp_id}"));
            entry.set_unprotected(FIELD_VETRA_KIND, "Passkey");
            write_passkey_fields(
                &mut entry,
                &rp_id,
                &user_name,
                &user_display_name,
                &user_handle_b64,
                &generated.credential_id_b64url,
                &generated.private_key_pem,
            );
            entry.id().uuid().to_string()
        };

        session.rebuild_search_index();
        self.bump_dirty();

        Ok(PasskeyRegistrationResult {
            entry_uuid,
            credential_id_b64url: generated.credential_id_b64url,
            attestation_object: generated.attestation_object,
            authenticator_data: generated.authenticator_data,
            cose_public_key: generated.cose_public_key,
        })
    }

    pub fn sign_passkey_assertion(
        &self,
        entry_uuid: String,
        client_data_hash: Vec<u8>,
        user_verified: bool,
    ) -> Result<PasskeyAssertionResult, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let entry = session
            .db
            .entry(entry_id)
            .ok_or(VetraError::EntryNotFound)?;

        let private_key_pem = read_passkey_private_key_pem(&entry)
            .ok_or_else(|| VetraError::InvalidPasskeyPayload("missing private key PEM".to_owned()))?;
        let rp_id = read_passkey_rp_id(&entry)
            .ok_or_else(|| VetraError::InvalidPasskeyPayload("missing relying party".to_owned()))?;
        let user_handle = read_passkey_user_handle_bytes(&entry);

        let flag_be_raw = read_passkey_flag_be(&entry);
        let flag_bs_raw = read_passkey_flag_bs(&entry);
        let backup_eligible = parse_passkey_bool_flag(flag_be_raw.as_deref(), true);
        let backup_state = parse_passkey_bool_flag(flag_bs_raw.as_deref(), true);
        let (authenticator_data, signature) = sign_passkey_assertion_with_flags(
            &private_key_pem,
            &rp_id,
            &client_data_hash,
            user_verified,
            backup_eligible,
            backup_state,
        )?;

        Ok(PasskeyAssertionResult {
            authenticator_data,
            signature,
            user_handle,
        })
    }

    pub fn delete_passkey(&self, entry_uuid: String) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let mut entry = session
            .db
            .entry_mut(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        clear_passkey_fields(&mut entry);
        entry.times.last_modification = Some(Times::now());
        session.rebuild_search_index();
        self.bump_dirty();
        Ok(())
    }

    pub fn sync_passkey_accepted_ids(
        &self,
        rp_id: String,
        user_handle: Vec<u8>,
        accepted_credential_ids_b64url: Vec<String>,
    ) -> Result<u32, VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let rp_norm = rp_id.trim().to_ascii_lowercase();
        let accepted: HashSet<String> = accepted_credential_ids_b64url
            .into_iter()
            .map(|id| normalize_credential_id_lossy(&id))
            .collect();

        let mut stale_ids = Vec::new();
        for entry in session.db.iter_all_entries() {
            let Some(cred_id) = read_passkey_credential_id(&entry) else {
                continue;
            };
            let Some(entry_rp) = read_passkey_rp_id(&entry) else {
                continue;
            };
            if !entry_rp.eq_ignore_ascii_case(&rp_norm) {
                continue;
            }
            let entry_handle = read_passkey_user_handle_bytes(&entry);
            if entry_handle == user_handle && !accepted.contains(&cred_id) {
                stale_ids.push(entry.id());
            }
        }

        let mut removed = 0u32;
        for eid in stale_ids {
            if let Some(mut entry) = session.db.entry_mut(eid) {
                clear_passkey_fields(&mut entry);
                entry.times.last_modification = Some(Times::now());
                removed += 1;
            }
        }
        if removed > 0 {
            session.rebuild_search_index();
            self.bump_dirty();
        }
        Ok(removed)
    }

    /// Enables WebAuthn PRF (`KPEX_PASSKEY_HMAC`, `Protected=True`) on a Passkey entry if absent.
    pub fn enable_passkey_prf(&self, entry_uuid: String) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let mut entry = session
            .db
            .entry_mut(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        let existing_secret = {
            let entry_ref = entry.as_ref();
            entry_ref
                .get(KPEX_PASSKEY_HMAC)
                .or_else(|| entry_ref.get(KPEX_PASSKEY_PRF_SECRET))
                .map(str::trim)
                .filter(|v| !v.is_empty())
                .map(str::to_owned)
        };
        match existing_secret {
            Some(secret) => {
                entry.set_protected(KPEX_PASSKEY_HMAC, secret);
            }
            None => {
                let generated = generate_passkey_hmac_secret()?;
                entry.set_protected(KPEX_PASSKEY_HMAC, generated.to_string());
            }
        }
        entry.set_unprotected(KPEX_PASSKEY_PRF_ENABLED, "1");
        entry.times.last_modification = Some(Times::now());
        self.bump_dirty();
        Ok(())
    }

    /// Evaluates WebAuthn PRF extension outputs for a Passkey entry backed by `KPEX_PASSKEY_HMAC`.
    pub fn evaluate_passkey_prf_for_entry(
        &self,
        entry_uuid: String,
        salt_first: Vec<u8>,
        salt_second: Option<Vec<u8>>,
    ) -> Result<PasskeyPrfOutputs, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let entry = session
            .db
            .entry(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        let raw_secret = entry
            .get(KPEX_PASSKEY_HMAC)
            .or_else(|| entry.get(KPEX_PASSKEY_PRF_SECRET))
            .ok_or_else(|| {
                VetraError::InvalidPasskeyPayload("missing KPEX_PASSKEY_HMAC secret".to_owned())
            })?;
        let secret_bytes = decode_passkey_hmac_secret(raw_secret)?;
        let outputs = evaluate_passkey_prf(
            secret_bytes.as_slice(),
            &salt_first,
            salt_second.as_deref(),
        )?;
        Ok(outputs)
    }

    /// Exports Passkeys and Passwords into an in-memory encrypted FIDO CXF/CXP envelope.
    pub fn export_cxf_encrypted(
        &self,
        passphrase: &[u8],
        exporter_rp_id: &str,
    ) -> Result<Vec<u8>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        cxf_exchange::export_database_to_cxf_encrypted(&session.db, passphrase, exporter_rp_id)
    }

    /// Imports an encrypted FIDO CXF/CXP envelope strictly in memory into the open vault.
    pub fn import_cxf_encrypted(
        &self,
        encrypted_payload: &[u8],
        passphrase: &[u8],
    ) -> Result<CxfImportSummary, VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let summary = cxf_exchange::import_cxf_encrypted_into_database(
            &mut session.db,
            encrypted_payload,
            passphrase,
        )?;
        if summary.imported_passkeys > 0 || summary.imported_passwords > 0 {
            session.rebuild_search_index();
            self.bump_dirty();
        }
        Ok(summary)
    }

    // --- Steam Guard & .maFile ---

    pub fn list_steam_accounts(&self) -> Result<Vec<SteamGuardMetadata>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let recycle_id = session.db.meta.recyclebin_uuid.map(GroupId::from_uuid);
        let mut out = Vec::new();

        for entry in session.db.iter_all_entries() {
            if is_entry_in_recycle_bin(&entry, recycle_id) {
                continue;
            }
            if let Some(meta) = steam_compat::build_steam_metadata(&entry) {
                out.push(meta);
            }
        }
        Ok(out)
    }

    pub fn import_steam_mafile(
        &self,
        payload_utf8: Zeroizing<Vec<u8>>,
        passphrase_utf8: Option<Zeroizing<Vec<u8>>>,
        sda_manifest_json_utf8: Option<Vec<u8>>,
        remark: Option<String>,
    ) -> Result<String, VetraError> {
        let ma = parse_steam_mafile(
            payload_utf8.as_slice(),
            passphrase_utf8.as_deref().map(Vec::as_slice),
            sda_manifest_json_utf8.as_deref(),
        )?;

        let shared_secret_raw = decode_steam_secret_bytes(&ma.shared_secret)
            .map_err(|_| VetraError::InvalidMaFile("invalid shared_secret base64".to_owned()))?;
        let shared_secret_b32 = encode_base32(&shared_secret_raw);
        let raw_json = export_steam_mafile(&ma)?;
        let raw_json_str = Zeroizing::new(
            String::from_utf8(raw_json.to_vec())
                .map_err(|_| VetraError::InvalidMaFile("non-UTF8 maFile JSON".to_owned()))?,
        );

        let steam_id = ma
            .session
            .as_ref()
            .and_then(SteamMaSession::steam_id_string)
            .unwrap_or_default();
        let title = remark
            .filter(|r| !r.trim().is_empty())
            .unwrap_or_else(|| {
                if ma.account_name.is_empty() {
                    "Steam Guard".to_owned()
                } else {
                    format!("Steam ({})", ma.account_name)
                }
            });

        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;

        let mut root = session.db.root_mut();
        let mut entry = root.add_entry();
        let now = Times::now();
        entry.times.creation = Some(now);
        entry.times.last_modification = Some(now);
        entry.times.last_access = Some(now);

        entry.set_unprotected("Title", &title);
        entry.set_unprotected("UserName", &ma.account_name);
        entry.set_unprotected("URL", "https://store.steampowered.com");
        entry.set_unprotected(FIELD_VETRA_KIND, "SteamGuard");
        entry.set_protected(FIELD_STEAM_SHARED_SECRET, &ma.shared_secret);
        if !ma.identity_secret.is_empty() {
            entry.set_protected(FIELD_STEAM_IDENTITY_SECRET, &ma.identity_secret);
        }
        entry.set_unprotected(FIELD_STEAM_ACCOUNT_NAME, &ma.account_name);
        entry.set_unprotected(FIELD_STEAM_ID, &steam_id);
        entry.set_unprotected(FIELD_STEAM_DEVICE_ID, &ma.device_id);
        if !ma.revocation_code.is_empty() {
            entry.set_protected(FIELD_STEAM_REVOCATION_CODE, &ma.revocation_code);
        }
        if !ma.serial_number.is_empty() {
            entry.set_unprotected(FIELD_STEAM_SERIAL_NUMBER, &ma.serial_number);
        }
        if !ma.token_gid.is_empty() {
            entry.set_unprotected(FIELD_STEAM_TOKEN_GID, &ma.token_gid);
        }
        if let Some(sess) = &ma.session {
            if let Some(at) = &sess.access_token {
                entry.set_protected(FIELD_STEAM_ACCESS_TOKEN, at);
            }
            if let Some(rt) = &sess.refresh_token {
                entry.set_protected(FIELD_STEAM_REFRESH_TOKEN, rt);
            }
        }
        entry.set_protected(FIELD_STEAM_RAW_MAFILE, raw_json_str.as_str());

        // Dual-format Steam TOTP for KeePassXC / KeePassDX interoperability
        let otp_uri = Zeroizing::new(format!(
            "otpauth://totp/Steam:{}?secret={}&issuer=Steam&encoder=steam",
            ma.account_name,
            shared_secret_b32.as_str()
        ));
        entry.set_protected("otp", otp_uri.as_str());
        entry.set_protected("TOTP Seed", shared_secret_b32.as_str());
        entry.set_unprotected("TOTP Settings", "30;S");

        // Monica bidirectional Steam Guard compatibility (.maFile attachment + type markers)
        monica_compat::sync_monica_steam_mafile_attachment(&mut entry, &ma, &steam_id);

        let new_uuid = entry.id().uuid().to_string();
        session.rebuild_search_index();
        self.bump_dirty();
        Ok(new_uuid)
    }

    pub fn export_steam_mafile(&self, entry_uuid: String) -> Result<Zeroizing<Vec<u8>>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let entry = session
            .db
            .entry(entry_id)
            .ok_or(VetraError::EntryNotFound)?;

        let ma = monica_compat::build_steam_mafile_from_entry(&entry).ok_or_else(|| {
            VetraError::InvalidMaFile("entry is not a Steam Guard account".to_owned())
        })?;
        export_steam_mafile(&ma).map_err(VetraError::from)
    }

    pub fn compute_steam_confirmation_hash(
        &self,
        entry_uuid: String,
        tag: String,
        aligned_steam_time_sec: i64,
    ) -> Result<String, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let entry = session
            .db
            .entry(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        let identity_secret = entry
            .get(FIELD_STEAM_IDENTITY_SECRET)
            .filter(|s| !s.trim().is_empty())
            .map(ToOwned::to_owned)
            .or_else(|| {
                monica_compat::extract_steam_mafile_from_entry(&entry)
                    .map(|m| m.identity_secret.clone())
                    .filter(|s| !s.trim().is_empty())
            })
            .ok_or_else(|| VetraError::InvalidMaFile("missing identity_secret".to_owned()))?;
        compute_steam_confirmation_hash(&identity_secret, &tag, aligned_steam_time_sec)
            .map_err(VetraError::from)
    }

    pub fn sign_steam_login_approval(
        &self,
        entry_uuid: String,
        challenge_payload: Vec<u8>,
    ) -> Result<Vec<u8>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let entry = session
            .db
            .entry(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        let shared_secret = entry
            .get(FIELD_STEAM_SHARED_SECRET)
            .filter(|s| !s.trim().is_empty())
            .map(ToOwned::to_owned)
            .or_else(|| {
                monica_compat::extract_steam_mafile_from_entry(&entry)
                    .map(|m| m.shared_secret.clone())
                    .filter(|s| !s.trim().is_empty())
            })
            .ok_or_else(|| VetraError::InvalidMaFile("missing shared_secret".to_owned()))?;
        sign_steam_login_approval(&shared_secret, &challenge_payload).map_err(VetraError::from)
    }

    pub fn read_steam_session_tokens(
        &self,
        entry_uuid: String,
    ) -> Result<SteamSessionTokens, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let entry = session
            .db
            .entry(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        let monica_ma = monica_compat::extract_steam_mafile_from_entry(&entry);
        Ok(SteamSessionTokens {
            access_token_utf8: entry
                .get(FIELD_STEAM_ACCESS_TOKEN)
                .map(|s| s.as_bytes().to_vec())
                .or_else(|| {
                    monica_ma
                        .as_ref()
                        .and_then(|m| m.session.as_ref())
                        .and_then(|s| s.access_token.as_ref())
                        .map(|s| s.as_bytes().to_vec())
                }),
            refresh_token_utf8: entry
                .get(FIELD_STEAM_REFRESH_TOKEN)
                .map(|s| s.as_bytes().to_vec())
                .or_else(|| {
                    monica_ma
                        .as_ref()
                        .and_then(|m| m.session.as_ref())
                        .and_then(|s| s.refresh_token.as_ref())
                        .map(|s| s.as_bytes().to_vec())
                }),
        })
    }

    pub fn update_steam_session_tokens(
        &self,
        entry_uuid: String,
        access_token: SteamTokenPatch,
        refresh_token: SteamTokenPatch,
    ) -> Result<(), VetraError> {
        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let entry_id = parse_entry_id(&entry_uuid)?;
        let mut entry = session
            .db
            .entry_mut(entry_id)
            .ok_or(VetraError::EntryNotFound)?;

        let mut modified = false;
        let mut new_access: Option<String> = None;
        let mut new_refresh: Option<String> = None;
        let mut clear_access = false;
        let mut clear_refresh = false;
        match access_token {
            SteamTokenPatch::Keep => {}
            SteamTokenPatch::Set(bytes) => {
                if bytes.is_empty() {
                    return Err(VetraError::InvalidMaFile(
                        "access_token cannot be empty; use Clear to remove".to_owned(),
                    ));
                }
                let s = std::str::from_utf8(&bytes)
                    .map_err(|_| VetraError::InvalidMaFile("access_token not UTF-8".to_owned()))?;
                entry.set_protected(FIELD_STEAM_ACCESS_TOKEN, s);
                new_access = Some(s.to_owned());
                modified = true;
            }
            SteamTokenPatch::Clear => {
                entry.fields.remove(FIELD_STEAM_ACCESS_TOKEN);
                clear_access = true;
                modified = true;
            }
        }
        match refresh_token {
            SteamTokenPatch::Keep => {}
            SteamTokenPatch::Set(bytes) => {
                if bytes.is_empty() {
                    return Err(VetraError::InvalidMaFile(
                        "refresh_token cannot be empty; use Clear to remove".to_owned(),
                    ));
                }
                let s = std::str::from_utf8(&bytes)
                    .map_err(|_| VetraError::InvalidMaFile("refresh_token not UTF-8".to_owned()))?;
                entry.set_protected(FIELD_STEAM_REFRESH_TOKEN, s);
                new_refresh = Some(s.to_owned());
                modified = true;
            }
            SteamTokenPatch::Clear => {
                entry.fields.remove(FIELD_STEAM_REFRESH_TOKEN);
                clear_refresh = true;
                modified = true;
            }
        }
        if modified {
            monica_compat::update_steam_mafile_tokens(
                &mut entry,
                new_access.as_deref(),
                new_refresh.as_deref(),
                clear_access,
                clear_refresh,
            );
            entry.times.last_modification = Some(Times::now());
            self.bump_dirty();
        }
        Ok(())
    }

    // --- Persistence, Verification & Bidirectional Merge ---

    pub fn encode_kdbx_to_path(
        &self,
        output_ciphertext_path: &str,
        cancel_token: &CancelToken,
    ) -> Result<(), VetraError> {
        cancel_token.check()?;
        let (cloned_db, key) = {
            let guard = self.read_guard()?;
            let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
            session.require_writable()?;
            (session.db.clone(), session.credentials.to_database_key()?)
        };
        cancel_token.check()?;
        save_kdbx(&cloned_db, key, Path::new(output_ciphertext_path))?;
        Ok(())
    }

    pub fn verify_encoded_kdbx_file(
        &self,
        candidate_ciphertext_path: &str,
        cancel_token: &CancelToken,
    ) -> Result<(), VetraError> {
        cancel_token.check()?;
        let key = {
            let guard = self.read_guard()?;
            let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
            session.credentials.to_database_key()?
        };
        cancel_token.check()?;
        let _ = open_kdbx(Path::new(candidate_ciphertext_path), key)?;
        Ok(())
    }

    pub fn merge_kdbx_from_path(
        &self,
        remote_ciphertext_path: &str,
        cancel_token: &CancelToken,
    ) -> Result<MergeReport, VetraError> {
        cancel_token.check()?;
        let key = {
            let guard = self.read_guard()?;
            let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
            session.require_writable()?;
            session.credentials.to_database_key()?
        };
        cancel_token.check()?;
        let (remote_db, _) = open_kdbx(Path::new(remote_ciphertext_path), key)?;
        cancel_token.check()?;

        let mut guard = self.write_guard()?;
        let session = guard.as_mut().ok_or(VetraError::VaultLocked)?;
        session.require_writable()?;
        let report = merge_databases(&mut session.db, &remote_db)?;
        session.rebuild_search_index();
        self.bump_dirty();
        Ok(report)
    }

    fn read_guard(&self) -> Result<std::sync::RwLockReadGuard<'_, Option<VaultSession>>, VetraError> {
        self.state
            .read()
            .map_err(|_| VetraError::InternalFailure("vault lock poisoned".to_owned()))
    }

    fn write_guard(
        &self,
    ) -> Result<std::sync::RwLockWriteGuard<'_, Option<VaultSession>>, VetraError> {
        self.state
            .write()
            .map_err(|_| VetraError::InternalFailure("vault lock poisoned".to_owned()))
    }

    fn bump_dirty(&self) {
        self.dirty_rev.fetch_add(1, Ordering::AcqRel);
    }
}

// --- Helpers ---

fn parse_entry_id(uuid_str: &str) -> Result<EntryId, VetraError> {
    Uuid::parse_str(uuid_str.trim())
        .map(EntryId::from_uuid)
        .map_err(|_| VetraError::EntryNotFound)
}

fn parse_group_id(uuid_str: &str) -> Result<GroupId, VetraError> {
    Uuid::parse_str(uuid_str.trim())
        .map(GroupId::from_uuid)
        .map_err(|_| VetraError::GroupNotFound)
}

fn save_kdbx_atomic(
    db: &Database,
    key: DatabaseKey,
    target_path: &Path,
) -> Result<(), VetraError> {
    let parent = target_path.parent().unwrap_or_else(|| Path::new("."));
    let file_name = target_path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("vault.kdbx");
    let tmp_path = parent.join(format!(".{file_name}.{}.tmp", Uuid::new_v4()));
    if let Err(e) = save_kdbx(db, key, &tmp_path) {
        let _ = std::fs::remove_file(&tmp_path);
        return Err(VetraError::from(e));
    }
    if let Err(e) = std::fs::rename(&tmp_path, target_path) {
        let _ = std::fs::remove_file(&tmp_path);
        return Err(VetraError::IoFailure(e.to_string()));
    }
    Ok(())
}

fn ensure_recycle_bin(db: &mut Database) -> Option<GroupId> {
    if db.meta.recyclebin_enabled == Some(false) {
        return None;
    }
    if let Some(existing) = db.meta.recyclebin_uuid {
        let gid = GroupId::from_uuid(existing);
        if db.group(gid).is_some() {
            return Some(gid);
        }
    }
    let gid = {
        let mut root = db.root_mut();
        let mut bin = root.add_group();
        bin.name = "Recycle Bin".to_owned();
        bin.set_icon_builtin(43);
        bin.id()
    };
    db.meta.recyclebin_enabled = Some(true);
    db.meta.recyclebin_uuid = Some(gid.uuid());
    db.meta.recyclebin_changed = Some(Times::now());
    Some(gid)
}

fn format_icon_key(icon: Option<&Icon>) -> Option<String> {
    icon.map(|i| match i {
        Icon::BuiltIn(id) => id.to_string(),
        Icon::Custom(id) => format!("custom:{id}"),
    })
}

fn apply_group_icon(group: &mut keepass::db::GroupMut<'_>, icon_key: Option<&str>) {
    let Some(key) = icon_key else {
        return;
    };
    let trimmed = key.trim();
    if trimmed.is_empty() || trimmed.eq_ignore_ascii_case("none") {
        group.set_icon_none();
    } else if let Some(uuid_str) = trimmed.strip_prefix("custom:") {
        if let Ok(uuid) = Uuid::parse_str(uuid_str.trim()) {
            let _ = group.set_icon_custom(CustomIconId::from_uuid(uuid));
        }
    } else if let Ok(id) = trimmed.parse::<usize>() {
        group.set_icon_builtin(id);
    }
}

fn apply_entry_icon(entry: &mut keepass::db::EntryMut<'_>, icon_key: Option<&str>) {
    let Some(key) = icon_key else {
        return;
    };
    let trimmed = key.trim();
    if trimmed.is_empty() || trimmed.eq_ignore_ascii_case("none") {
        entry.set_icon_none();
    } else if let Some(uuid_str) = trimmed.strip_prefix("custom:") {
        if let Ok(uuid) = Uuid::parse_str(uuid_str.trim()) {
            let _ = entry.set_icon_custom(CustomIconId::from_uuid(uuid));
        }
    } else if let Ok(id) = trimmed.parse::<usize>() {
        entry.set_icon_builtin(id);
    }
}

fn is_stale_monica_passkey_key(key: &str) -> bool {
    let low = key.to_ascii_lowercase();
    low.starts_with("monicapasskey")
        || low.starts_with("monica_passkey")
        || low.starts_with("monica.passkey")
        || low.starts_with("monica passkey")
}

fn normalize_credential_id_lossy(raw: &str) -> String {
    normalize_credential_id_b64url(raw).unwrap_or_else(|_| raw.trim().to_owned())
}

fn read_first_non_empty_field(entry: &EntryRef<'_>, keys: &[&str]) -> Option<String> {
    for key in keys {
        if let Some(val) = entry.get(key) {
            let trimmed = val.trim();
            if !trimmed.is_empty() {
                return Some(trimmed.to_owned());
            }
        }
    }
    None
}

fn read_legacy_monica_passkey_json_str(entry: &EntryRef<'_>, json_keys: &[&str]) -> Option<String> {
    let raw = entry
        .get("MonicaPasskeyData")
        .or_else(|| entry.get("Monica Passkey Data"))?;
    let val: serde_json::Value = serde_json::from_str(raw).ok()?;
    let obj = val.as_object()?;
    for key in json_keys {
        if let Some(v) = obj.get(*key) {
            if let Some(s) = v.as_str() {
                let trimmed = s.trim();
                if !trimmed.is_empty() {
                    return Some(trimmed.to_owned());
                }
            } else if let Some(b) = v.as_bool() {
                return Some(if b { "1" } else { "0" }.to_owned());
            }
        }
    }
    None
}

fn read_passkey_credential_id(entry: &EntryRef<'_>) -> Option<String> {
    let raw = read_first_non_empty_field(
        entry,
        &[
            KPEX_PASSKEY_CREDENTIAL_ID,
            "MonicaPasskeyCredentialId",
            "Monica Passkey Credential ID",
            "Monica Passkey CredentialId",
            "monica_passkey_credential_id",
        ],
    )
    .or_else(|| read_legacy_monica_passkey_json_str(entry, &["credentialId", "credential_id"]))?;
    Some(normalize_credential_id_lossy(&raw))
}

fn read_passkey_private_key_pem(entry: &EntryRef<'_>) -> Option<String> {
    read_first_non_empty_field(
        entry,
        &[
            KPEX_PASSKEY_PRIVATE_KEY_PEM,
            "MonicaPasskeyPrivateKeyPem",
            "MonicaPasskeyPrivateKey",
            "Monica Passkey Private Key PEM",
            "Monica Passkey Private Key",
            "monica_passkey_private_key_pem",
        ],
    )
    .or_else(|| {
        read_legacy_monica_passkey_json_str(entry, &["privateKeyPem", "private_key_pem"])
    })
}

fn read_passkey_rp_id(entry: &EntryRef<'_>) -> Option<String> {
    read_first_non_empty_field(
        entry,
        &[
            KPEX_PASSKEY_RELYING_PARTY,
            "MonicaPasskeyRpId",
            "MonicaPasskeyRelyingParty",
            "Monica Passkey RP ID",
            "Monica Passkey Relying Party",
            "monica_passkey_rp_id",
        ],
    )
    .or_else(|| read_legacy_monica_passkey_json_str(entry, &["rpId", "rp_id", "relyingParty"]))
}

fn read_passkey_username(entry: &EntryRef<'_>) -> Option<String> {
    read_first_non_empty_field(
        entry,
        &[
            KPEX_PASSKEY_USERNAME,
            "MonicaPasskeyUsername",
            "MonicaPasskeyUserName",
            "Monica Passkey Username",
            "Monica Passkey UserName",
            "monica_passkey_username",
        ],
    )
    .or_else(|| read_legacy_monica_passkey_json_str(entry, &["username", "userName"]))
}

fn read_passkey_user_display_name(entry: &EntryRef<'_>) -> Option<String> {
    read_first_non_empty_field(
        entry,
        &[
            KPEX_PASSKEY_USER_DISPLAY_NAME,
            "MonicaPasskeyUserDisplayName",
            "Monica Passkey User Display Name",
            "monica_passkey_user_display_name",
        ],
    )
    .or_else(|| {
        read_legacy_monica_passkey_json_str(entry, &["userDisplayName", "user_display_name"])
    })
}

fn read_passkey_user_handle_bytes(entry: &EntryRef<'_>) -> Vec<u8> {
    read_first_non_empty_field(
        entry,
        &[
            KPEX_PASSKEY_USER_HANDLE,
            "MonicaPasskeyUserHandle",
            "Monica Passkey User Handle",
            "monica_passkey_user_handle",
        ],
    )
    .or_else(|| read_legacy_monica_passkey_json_str(entry, &["userHandle", "user_handle"]))
    .and_then(|s| URL_SAFE_NO_PAD.decode(&s).or_else(|_| BASE64_STD.decode(&s)).ok())
    .unwrap_or_default()
}

fn read_passkey_flag_be(entry: &EntryRef<'_>) -> Option<String> {
    read_first_non_empty_field(
        entry,
        &[
            KPEX_PASSKEY_FLAG_BE,
            "MonicaPasskeyFlagBe",
            "MonicaPasskeyBackupEligible",
            "Monica Passkey Flag BE",
            "Monica Passkey Backup Eligible",
            "monica_passkey_flag_be",
        ],
    )
    .or_else(|| read_legacy_monica_passkey_json_str(entry, &["backupEligible", "be"]))
}

fn read_passkey_flag_bs(entry: &EntryRef<'_>) -> Option<String> {
    read_first_non_empty_field(
        entry,
        &[
            KPEX_PASSKEY_FLAG_BS,
            "MonicaPasskeyFlagBs",
            "MonicaPasskeyBackupState",
            "Monica Passkey Flag BS",
            "Monica Passkey Backup State",
            "monica_passkey_flag_bs",
        ],
    )
    .or_else(|| read_legacy_monica_passkey_json_str(entry, &["backupState", "bs"]))
}

fn clear_stale_monica_passkey_fields(entry: &mut keepass::db::EntryMut<'_>) {
    let stale_keys: Vec<String> = entry
        .fields
        .keys()
        .filter(|k| is_stale_monica_passkey_key(k))
        .cloned()
        .collect();
    for key in stale_keys {
        entry.fields.remove(&key);
    }
}

fn enforce_passkey_storage_invariants(entry: &mut keepass::db::EntryMut<'_>) {
    if let Some(raw_pem) = entry.as_ref().get(KPEX_PASSKEY_PRIVATE_KEY_PEM).map(str::to_owned) {
        let normalized = normalize_passkey_pem_rfc7468(&raw_pem)
            .map(|z| z.to_string())
            .unwrap_or(raw_pem);
        entry.set_protected(KPEX_PASSKEY_PRIVATE_KEY_PEM, normalized);
    }
    if let Some(raw_cred_id) = entry.as_ref().get(KPEX_PASSKEY_CREDENTIAL_ID).map(str::to_owned) {
        let normalized_id = normalize_credential_id_lossy(&raw_cred_id);
        entry.set_protected(KPEX_PASSKEY_CREDENTIAL_ID, normalized_id);
    }
    if let Some(raw_hmac) = entry.as_ref().get(KPEX_PASSKEY_HMAC).map(str::to_owned) {
        entry.set_protected(KPEX_PASSKEY_HMAC, raw_hmac);
    }
    if let Some(raw_prf) = entry.as_ref().get(KPEX_PASSKEY_PRF_SECRET).map(str::to_owned) {
        entry.set_protected(KPEX_PASSKEY_PRF_SECRET, raw_prf);
    }
}

fn write_passkey_fields(
    entry: &mut keepass::db::EntryMut<'_>,
    rp_id: &str,
    user_name: &str,
    user_display_name: &str,
    user_handle_b64: &str,
    credential_id_b64url: &str,
    private_key_pem: &str,
) {
    let preserved_be = read_passkey_flag_be(&entry.as_ref());
    let preserved_bs = read_passkey_flag_bs(&entry.as_ref());
    clear_stale_monica_passkey_fields(entry);
    let normalized_cred_id = normalize_credential_id_lossy(credential_id_b64url);
    let normalized_pem = normalize_passkey_pem_rfc7468(private_key_pem)
        .map(|z| z.to_string())
        .unwrap_or_else(|_| private_key_pem.to_owned());
    entry.set_protected(KPEX_PASSKEY_CREDENTIAL_ID, normalized_cred_id);
    entry.set_protected(KPEX_PASSKEY_PRIVATE_KEY_PEM, normalized_pem);
    entry.set_unprotected(KPEX_PASSKEY_RELYING_PARTY, rp_id);
    entry.set_unprotected(KPEX_PASSKEY_USERNAME, user_name);
    entry.set_unprotected(KPEX_PASSKEY_USER_DISPLAY_NAME, user_display_name);
    entry.set_protected(KPEX_PASSKEY_USER_HANDLE, user_handle_b64);
    entry.set_unprotected(KPEX_PASSKEY_ORIGIN, format!("https://{rp_id}"));
    entry.set_unprotected(
        KPEX_PASSKEY_FLAG_BE,
        preserved_be.as_deref().unwrap_or("1"),
    );
    entry.set_unprotected(
        KPEX_PASSKEY_FLAG_BS,
        preserved_bs.as_deref().unwrap_or("1"),
    );
    if entry.as_ref().get(KPEX_PASSKEY_MARKER).is_none() {
        entry.set_unprotected(KPEX_PASSKEY_MARKER, "");
    }
}

fn clear_passkey_fields(entry: &mut keepass::db::EntryMut<'_>) {
    for key in [
        KPEX_PASSKEY_CREDENTIAL_ID,
        KPEX_PASSKEY_PRIVATE_KEY_PEM,
        KPEX_PASSKEY_RELYING_PARTY,
        KPEX_PASSKEY_USERNAME,
        KPEX_PASSKEY_USER_HANDLE,
        KPEX_PASSKEY_USER_DISPLAY_NAME,
        KPEX_PASSKEY_ORIGIN,
        KPEX_PASSKEY_FLAG_BE,
        KPEX_PASSKEY_FLAG_BS,
        KPEX_PASSKEY_MARKER,
        KPEX_PASSKEY_PRF_ENABLED,
        KPEX_PASSKEY_PRF_SECRET,
        KPEX_PASSKEY_HMAC,
    ] {
        entry.fields.remove(key);
    }
    clear_stale_monica_passkey_fields(entry);
}

fn entry_kind_to_str(kind: EntryKind) -> &'static str {
    match kind {
        EntryKind::Login => "Login",
        EntryKind::TotpOnly => "TotpOnly",
        EntryKind::Passkey => "Passkey",
        EntryKind::SteamGuard => "SteamGuard",
        EntryKind::BankCard => "BankCard",
        EntryKind::IdentityDoc => "IdentityDoc",
        EntryKind::SecureNote => "SecureNote",
    }
}

pub(crate) fn infer_entry_kind(entry: &EntryRef<'_>) -> EntryKind {
    if let Some(raw) = entry.get(FIELD_VETRA_KIND) {
        match raw {
            "Login" => return EntryKind::Login,
            "TotpOnly" => return EntryKind::TotpOnly,
            "Passkey" => return EntryKind::Passkey,
            "SteamGuard" => return EntryKind::SteamGuard,
            "BankCard" => return EntryKind::BankCard,
            "IdentityDoc" => return EntryKind::IdentityDoc,
            "SecureNote" => return EntryKind::SecureNote,
            _ => {}
        }
    }
    if let Some(monica_type) = entry.get(monica_compat::FIELD_MONICA_ITEM_TYPE) {
        match monica_type.trim().to_ascii_uppercase().as_str() {
            "NOTE" => return EntryKind::SecureNote,
            "BANK_CARD" => return EntryKind::BankCard,
            "DOCUMENT" => return EntryKind::IdentityDoc,
            "TOTP" => return EntryKind::TotpOnly,
            _ => {}
        }
    }
    if steam_compat::is_unified_steam_entry(entry) {
        return EntryKind::SteamGuard;
    }
    let has_login_creds = entry
        .get_username()
        .is_some_and(|s| !s.trim().is_empty())
        || entry
            .get_password()
            .is_some_and(|s| !s.trim().is_empty())
        || entry.get_url().is_some_and(|s| !s.trim().is_empty());
    let has_monica_login_marker = entry
        .fields
        .contains_key(monica_compat::FIELD_MONICA_LOGIN_TYPE)
        || entry.fields.contains_key("MonicaLocalId")
        || entry
            .fields
            .contains_key(monica_compat::FIELD_APP_PACKAGE_NAME);
    let has_bank_card_companion = [
        monica_compat::MONICA_CARD_HOLDER,
        monica_compat::MONICA_EXPIRY_MONTH,
        monica_compat::MONICA_EXPIRY_YEAR,
        monica_compat::MONICA_CARD_EXPIRY,
        monica_compat::MONICA_CARD_CVV,
        monica_compat::MONICA_CARD_PIN,
        monica_compat::MONICA_CARD_BANK,
        monica_compat::MONICA_CARD_BRAND,
        monica_compat::MONICA_CARD_BILLING_ADDRESS,
    ]
    .iter()
    .any(|k| entry.fields.contains_key(*k));
    if !has_login_creds
        && !has_monica_login_marker
        && (entry.fields.contains_key(FIELD_CARD_NUMBER)
            || (entry.fields.contains_key(monica_compat::MONICA_CARD_NUMBER)
                && has_bank_card_companion))
    {
        return EntryKind::BankCard;
    }
    if read_passkey_credential_id(entry).is_some()
        && entry.get_password().unwrap_or_default().is_empty()
    {
        return EntryKind::Passkey;
    }
    if monica_compat::entry_has_otp(entry)
        && entry.get_password().unwrap_or_default().is_empty()
    {
        return EntryKind::TotpOnly;
    }
    EntryKind::Login
}


fn validate_draft(draft: &EntryDraft) -> Result<(), VetraError> {
    if let Some(ref pw_bytes) = draft.password_utf8 {
        let _ = std::str::from_utf8(pw_bytes.as_slice()).map_err(|_| {
            VetraError::InternalFailure("password bytes are not valid UTF-8".to_owned())
        })?;
    }
    if let Some(ref otp_bytes) = draft.totp_uri_utf8 {
        let _ = std::str::from_utf8(otp_bytes.as_slice()).map_err(|_| {
            VetraError::InternalFailure("totp URI bytes are not valid UTF-8".to_owned())
        })?;
    }
    for v in draft.protected_custom_fields_utf8.values() {
        let _ = std::str::from_utf8(v.as_slice()).map_err(|_| {
            VetraError::InternalFailure("protected custom field bytes are not valid UTF-8".to_owned())
        })?;
    }
    Ok(())
}

fn estimate_entry_history_bytes(entry: &Entry) -> usize {
    let mut bytes = 64usize;
    for (k, v) in &entry.fields {
        bytes = bytes.saturating_add(k.len()).saturating_add(v.get().len());
    }
    for tag in &entry.tags {
        bytes = bytes.saturating_add(tag.len());
    }
    if let Some(ref ov) = entry.override_url {
        bytes = bytes.saturating_add(ov.len());
    }
    for (k, v) in &entry.custom_data {
        bytes = bytes.saturating_add(k.len());
        if let Some(ref val) = v.value {
            let vlen = match val {
                keepass::db::CustomDataValue::String(s) => s.len(),
                keepass::db::CustomDataValue::Binary(b) => b.len(),
            };
            bytes = bytes.saturating_add(vlen);
        }
    }
    bytes
}

fn oldest_history_index(entries: &[Entry]) -> usize {
    let mut oldest_idx = entries.len().saturating_sub(1);
    let mut oldest_ts = entries[oldest_idx].times.last_modification;
    for (idx, item) in entries.iter().enumerate() {
        let ts = item.times.last_modification;
        let is_older = match (ts, oldest_ts) {
            (Some(a), Some(b)) => a < b || (a == b && idx > oldest_idx),
            (None, Some(_)) => true,
            (None, None) => idx > oldest_idx,
            (Some(_), None) => false,
        };
        if is_older {
            oldest_idx = idx;
            oldest_ts = ts;
        }
    }
    oldest_idx
}

fn rebuild_history_from_entries(entries: Vec<Entry>) -> Option<History> {
    if entries.is_empty() {
        return None;
    }
    let mut h = History::default();
    for e in entries.into_iter().rev() {
        h.add_entry(e);
    }
    Some(h)
}

fn push_unique_history_snapshot(
    entry_history: &mut Option<History>,
    mut snapshot: Entry,
    max_items: Option<isize>,
    max_size: Option<isize>,
) {
    if max_items == Some(0) || max_size == Some(0) {
        *entry_history = None;
        return;
    }

    let history = entry_history.get_or_insert_with(History::default);
    let mut ts = snapshot.times.last_modification.unwrap_or_else(Times::now);
    if let Some(max_ts) = history
        .get_entries()
        .iter()
        .filter_map(|he| he.times.last_modification)
        .max()
        && ts <= max_ts
    {
        ts = max_ts + chrono::Duration::seconds(1);
    }
    snapshot.times.last_modification = Some(ts);
    history.add_entry(snapshot);

    let need_item_prune = max_items.is_some_and(|m| m > 0);
    let need_size_prune = max_size.is_some_and(|m| m > 0);
    if !need_item_prune && !need_size_prune {
        return;
    }

    let mut entries = history.get_entries().clone();
    if let Some(limit) = max_items.filter(|&m| m > 0) {
        let limit = limit as usize;
        while entries.len() > limit {
            let idx = oldest_history_index(&entries);
            entries.remove(idx);
        }
    }
    if let Some(limit) = max_size.filter(|&m| m > 0) {
        let limit = limit as usize;
        let mut total_bytes: usize = entries.iter().map(estimate_entry_history_bytes).sum();
        while total_bytes > limit && !entries.is_empty() {
            let idx = oldest_history_index(&entries);
            let removed = entries.remove(idx);
            total_bytes = total_bytes.saturating_sub(estimate_entry_history_bytes(&removed));
        }
    }
    *entry_history = rebuild_history_from_entries(entries);
}

fn set_unprotected_preserving_if_unchanged(
    entry: &mut keepass::db::EntryMut<'_>,
    key: &str,
    new_val: &str,
) {
    if entry.as_ref().get(key) == Some(new_val) {
        return;
    }
    entry.set_unprotected(key, new_val);
}

fn apply_draft_to_entry(
    entry: &mut keepass::db::EntryMut<'_>,
    draft: &EntryDraft,
) -> Result<(), VetraError> {
    let had_vetra_kind = entry.fields.contains_key(FIELD_VETRA_KIND);
    set_unprotected_preserving_if_unchanged(entry, "Title", &draft.title);
    set_unprotected_preserving_if_unchanged(entry, "UserName", &draft.username);
    set_unprotected_preserving_if_unchanged(entry, "Notes", &draft.notes);
    if draft.kind != EntryKind::Login {
        entry.set_unprotected(FIELD_VETRA_KIND, entry_kind_to_str(draft.kind));
    }

    if draft.is_favorite {
        entry.set_unprotected(FIELD_VETRA_FAVORITE, "true");
        entry.set_unprotected(monica_compat::FIELD_MONICA_IS_FAVORITE, "true");
    } else {
        entry.fields.remove(FIELD_VETRA_FAVORITE);
        entry.fields.remove(monica_compat::FIELD_MONICA_IS_FAVORITE);
    }

    if let Some(pw) = &draft.password_utf8 {
        let pw_str = std::str::from_utf8(pw)
            .map_err(|_| VetraError::InternalFailure("password is not valid UTF-8".to_owned()))?;
        entry.set_protected("Password", pw_str);
    }

    if let Some(totp_raw) = &draft.totp_uri_utf8 {
        let totp_str = std::str::from_utf8(totp_raw)
            .map_err(|_| VetraError::InternalFailure("totp_uri is not valid UTF-8".to_owned()))?;
        monica_compat::apply_totp_update(entry, totp_str, draft.kind);
    }

    // Primary URL + additional URLs (KP2A_URL, KP2A_URL_1..)
    monica_compat::write_entry_urls(entry, &draft.urls);

    entry.tags = monica_compat::normalize_entry_tags(&draft.tags);
    apply_entry_icon(entry, draft.icon_key.as_deref());

    // Expiry metadata (<Times><Expires> + <ExpiryTime>)
    entry.times.expires = Some(draft.expires);
    if let Some(epoch_sec) = draft.expiry_time_epoch_sec
        && let Some(dt) = chrono::DateTime::from_timestamp(epoch_sec, 0)
    {
        entry.times.expiry = dt.naive_utc();
    }

    let removed_custom_keys: Vec<String> = entry
        .fields
        .iter()
        .filter(|(k, v)| {
            if is_managed_system_field(k)
                || draft.plain_custom_fields.contains_key(k.as_str())
                || draft.protected_custom_fields_utf8.contains_key(k.as_str())
            {
                return false;
            }
            if draft.preserve_unlisted_protected_fields && matches!(v, Value::Protected(_)) {
                return false;
            }
            true
        })
        .map(|(k, _)| k.clone())
        .collect();
    for k in removed_custom_keys {
        entry.fields.remove(&k);
    }

    let existing_passkey_be = read_passkey_flag_be(&entry.as_ref());
    let had_existing_passkey = read_passkey_credential_id(&entry.as_ref()).is_some()
        || read_passkey_private_key_pem(&entry.as_ref()).is_some();

    let draft_writes_kpex_passkey = draft
        .plain_custom_fields
        .keys()
        .chain(draft.protected_custom_fields_utf8.keys())
        .any(|k| k.starts_with("KPEX_PASSKEY_"));

    for (k, v) in &draft.plain_custom_fields {
        entry.set_unprotected(k, v);
    }
    for (k, v_bytes) in &draft.protected_custom_fields_utf8 {
        let v_str = std::str::from_utf8(v_bytes).map_err(|_| {
            VetraError::InternalFailure(format!("protected custom field {k} is not valid UTF-8"))
        })?;
        entry.set_protected(k, v_str);
    }

    // P1-1 + Phase 2B: Clear stale MonicaPasskey* / Monica Passkey* keys AFTER writing
    // draft custom fields, preserve original BE on existing passkeys, default BE/BS="1"
    // for new passkeys, and enforce Protected="True" + RFC 7468 PEM + unpadded Base64URL.
    if draft_writes_kpex_passkey {
        clear_stale_monica_passkey_fields(entry);
        if had_existing_passkey {
            if let Some(orig_be) = existing_passkey_be.as_deref() {
                entry.set_unprotected(KPEX_PASSKEY_FLAG_BE, orig_be);
            }
        } else {
            if entry.as_ref().get(KPEX_PASSKEY_FLAG_BE).is_none() {
                entry.set_unprotected(KPEX_PASSKEY_FLAG_BE, "1");
            }
            if entry.as_ref().get(KPEX_PASSKEY_FLAG_BS).is_none() {
                entry.set_unprotected(KPEX_PASSKEY_FLAG_BS, "1");
            }
        }
    }
    enforce_passkey_storage_invariants(entry);

    // Bidirectional Monica sync for SecureNote, BankCard, and IdentityDoc
    monica_compat::sync_monica_secure_note(entry, draft);
    monica_compat::sync_monica_bank_card(entry, draft);
    monica_compat::sync_monica_document(entry, draft);

    if draft.kind == EntryKind::Login
        && (had_vetra_kind || infer_entry_kind(&entry.as_ref()) != EntryKind::Login)
    {
        entry.set_unprotected(FIELD_VETRA_KIND, entry_kind_to_str(EntryKind::Login));
    }

    Ok(())
}

fn is_managed_system_field(key: &str) -> bool {
    matches!(
        key,
        "Title" | "UserName" | "Password" | "URL" | "Notes"
    ) || key.starts_with("KPEX_PASSKEY_")
        || key.starts_with("VETRA_")
        || monica_compat::is_monica_managed_field(key)
}

fn entry_to_summary(entry: &EntryRef<'_>) -> EntrySummary {
    let kind = infer_entry_kind(entry);
    let title = entry.get_title().unwrap_or_default().to_owned();
    let subtitle = match kind {
        EntryKind::SteamGuard => entry
            .get(FIELD_STEAM_ACCOUNT_NAME)
            .filter(|s| !s.trim().is_empty())
            .map(ToOwned::to_owned)
            .or_else(|| {
                monica_compat::extract_steam_mafile_from_entry(entry)
                    .map(|m| m.account_name.clone())
                    .filter(|s| !s.trim().is_empty())
            })
            .or_else(|| entry.get_username().map(ToOwned::to_owned))
            .unwrap_or_default(),
        EntryKind::BankCard => monica_compat::read_card_number(entry)
            .map(|num| {
                let digits: String = num.chars().filter(char::is_ascii_digit).collect();
                if digits.len() >= 4 {
                    format!("•••• {}", &digits[digits.len() - 4..])
                } else {
                    digits
                }
            })
            .unwrap_or_default(),
        _ => entry.get_username().unwrap_or_default().to_owned(),
    };

    let urls = monica_compat::collect_entry_urls(entry.get_url(), &entry.fields);

    let is_favorite = entry.get(FIELD_VETRA_FAVORITE) == Some("true")
        || monica_compat::is_monica_favorite(entry)
        || entry
            .tags
            .iter()
            .any(|t| t.eq_ignore_ascii_case("favorite"));

    EntrySummary {
        uuid: entry.id().uuid().to_string(),
        group_uuid: entry.parent().id().uuid().to_string(),
        kind,
        title,
        subtitle,
        urls,
        tags: entry.tags.clone(),
        is_favorite,
        has_totp: steam_compat::entry_has_unified_otp(entry),
        has_passkey: read_passkey_credential_id(entry).is_some(),
        has_attachments: entry.attachments().next().is_some(),
        icon_key: format_icon_key(entry.icon()),
        updated_at_epoch_sec: entry
            .times
            .last_modification
            .map(|dt| dt.and_utc().timestamp())
            .unwrap_or(0),
        expires: entry.times.expires.unwrap_or(false),
        expiry_time_epoch_sec: if entry.times.expires == Some(true) {
            Some(entry.times.expiry.and_utc().timestamp())
        } else {
            None
        },
    }
}

fn entry_to_detail(entry: EntryRef<'_>) -> EntryDetail {
    let summary = entry_to_summary(&entry);
    let username = entry.get_username().unwrap_or_default().to_owned();
    let notes = monica_compat::read_effective_notes(&entry);

    let mut custom_fields = Vec::new();
    for (k, v) in &entry.fields {
        if matches!(
            k.as_str(),
            "Title" | "UserName" | "Password" | "URL" | "Notes"
        ) || monica_compat::is_extra_url_field_key(k)
        {
            continue;
        }
        let is_protected = matches!(v, Value::Protected(_));
        custom_fields.push(CustomFieldMeta {
            key: k.clone(),
            plain_value: if is_protected {
                None
            } else {
                Some(v.get().to_owned())
            },
            is_protected,
        });
    }
    monica_compat::augment_detail_custom_fields(&entry, summary.kind, &mut custom_fields);

    let attachments = entry
        .attachments_named()
        .map(|(name, att)| {
            let bytes = att.data.get();
            AttachmentMeta {
                name: name.to_owned(),
                size_bytes: bytes.len() as u64,
                sha256_hex: sha256_bytes_hex(bytes),
            }
        })
        .collect();

    let history_timestamps_epoch_sec = entry
        .history
        .as_ref()
        .map(|h| {
            h.get_entries()
                .iter()
                .filter_map(|he| he.times.last_modification.map(|dt| dt.and_utc().timestamp()))
                .collect()
        })
        .unwrap_or_default();

    let created_at_epoch_sec = entry
        .times
        .creation
        .map(|dt| dt.and_utc().timestamp())
        .unwrap_or(0);

    EntryDetail {
        summary,
        username,
        notes,
        custom_fields,
        attachments,
        history_timestamps_epoch_sec,
        created_at_epoch_sec,
    }
}

fn resolve_entry_otp_config(entry: EntryRef<'_>) -> Option<vetra_crypto::totp::OtpConfig> {
    steam_compat::resolve_unified_otp_config(&entry)
}

fn url_matches_domain(raw_url: &str, domain_lower: &str) -> bool {
    let trimmed = raw_url.trim().to_ascii_lowercase();
    let without_scheme = trimmed
        .split_once("://")
        .map(|(_, rest)| rest)
        .unwrap_or(&trimmed);
    let host = without_scheme
        .split(['/', '?', '#'])
        .next()
        .unwrap_or_default()
        .split(':')
        .next()
        .unwrap_or_default();
    host == domain_lower
        || host
            .strip_suffix(domain_lower)
            .is_some_and(|prefix| prefix.ends_with('.'))
}

fn collect_groups(
    group: GroupRef<'_>,
    parent_uuid: Option<String>,
    recycle_bin_uuid: Option<Uuid>,
    out: &mut Vec<GroupSummary>,
) {
    let group_uuid = group.id().uuid();
    let current_uuid = group_uuid.to_string();
    let entry_count = u32::try_from(group.entry_ids().count()).unwrap_or(u32::MAX);
    out.push(GroupSummary {
        uuid: current_uuid.clone(),
        parent_uuid,
        name: group.name.clone(),
        icon_key: format_icon_key(group.icon()),
        is_recycle_bin: recycle_bin_uuid == Some(group_uuid),
        entry_count,
        enable_searching: group.enable_searching.unwrap_or(true),
        enable_auto_type: group.enable_autotype.unwrap_or(true),
        exclude_from_security_audit: health::is_group_marked_exclude_audit(&group),
    });
    for child in group.groups() {
        collect_groups(child, Some(current_uuid.clone()), recycle_bin_uuid, out);
    }
}

fn group_subtree_contains_uuid(group: &GroupRef<'_>, target_uuid: &str) -> bool {
    for child in group.groups() {
        if child.id().uuid().to_string() == target_uuid || group_subtree_contains_uuid(&child, target_uuid) {
            return true;
        }
    }
    false
}

fn collect_entries(
    group: GroupRef<'_>,
    group_uuid_filter: Option<&str>,
    kind_filter: Option<EntryKind>,
    matched_uuids: Option<&HashSet<String>>,
    recycle_bin_uuid: Option<Uuid>,
    include_recycle_bin: bool,
    out: &mut Vec<EntrySummary>,
) {
    let current_uuid = group.id().uuid();
    let current_group_uuid = current_uuid.to_string();
    let is_recycle_bin = recycle_bin_uuid == Some(current_uuid);
    let explicitly_selected = group_uuid_filter
        .is_some_and(|target| target == current_group_uuid || group_subtree_contains_uuid(&group, target));

    if is_recycle_bin && !include_recycle_bin && !explicitly_selected {
        return;
    }

    let group_matches = group_uuid_filter.is_none_or(|target| target == current_group_uuid);

    if group_matches {
        for entry in group.entries() {
            let summary = entry_to_summary(&entry);
            if let Some(expected_kind) = kind_filter
                && expected_kind != summary.kind
            {
                continue;
            }
            if let Some(allowed) = matched_uuids
                && !allowed.contains(&summary.uuid)
            {
                continue;
            }
            out.push(summary);
        }
    }

    for child in group.groups() {
        collect_entries(
            child,
            group_uuid_filter,
            kind_filter,
            matched_uuids,
            recycle_bin_uuid,
            include_recycle_bin || explicitly_selected,
            out,
        );
    }
}

pub(crate) fn is_entry_in_recycle_bin(entry: &EntryRef<'_>, recycle_id: Option<GroupId>) -> bool {
    let Some(rid) = recycle_id else {
        return false;
    };
    let db = entry.database();
    let mut current_id = Some(entry.parent().id());
    while let Some(gid) = current_id {
        if gid == rid {
            return true;
        }
        current_id = db.group(gid).and_then(|g| g.parent().map(|p| p.id()));
    }
    false
}

fn is_group_descendant(db: &Database, ancestor: GroupId, candidate: GroupId) -> bool {
    let mut current_id = Some(candidate);
    while let Some(gid) = current_id {
        if gid == ancestor {
            return true;
        }
        current_id = db.group(gid).and_then(|g| g.parent().map(|p| p.id()));
    }
    false
}

fn is_valid_png_or_ico(bytes: &[u8]) -> bool {
    const PNG_MAGIC: [u8; 8] = [0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A];
    const ICO_MAGIC: [u8; 4] = [0x00, 0x00, 0x01, 0x00];
    bytes.starts_with(&PNG_MAGIC) || bytes.starts_with(&ICO_MAGIC)
}

fn find_history_entry<'a>(entry: &'a EntryRef<'_>, timestamp_epoch_sec: i64) -> Option<&'a Entry> {
    entry.history.as_ref().and_then(|h| {
        h.get_entries().iter().find(|he| {
            he.times
                .last_modification
                .map(|dt| dt.and_utc().timestamp())
                == Some(timestamp_epoch_sec)
        })
    })
}

fn history_entry_to_detail(hist: &Entry, timestamp_epoch_sec: i64) -> HistoryEntryDetail {
    let urls = monica_compat::collect_entry_urls(hist.get_url(), &hist.fields);
    let mut custom_fields = Vec::new();
    for (k, v) in &hist.fields {
        if matches!(
            k.as_str(),
            "Title" | "UserName" | "Password" | "URL" | "Notes"
        ) || monica_compat::is_extra_url_field_key(k)
        {
            continue;
        }
        let is_protected = matches!(v, Value::Protected(_));
        custom_fields.push(CustomFieldMeta {
            key: k.clone(),
            plain_value: if is_protected {
                None
            } else {
                Some(v.get().to_owned())
            },
            is_protected,
        });
    }
    HistoryEntryDetail {
        timestamp_epoch_sec,
        title: hist.get_title().unwrap_or_default().to_owned(),
        username: hist.get_username().unwrap_or_default().to_owned(),
        notes: hist.get("Notes").unwrap_or_default().to_owned(),
        urls,
        tags: hist.tags.clone(),
        custom_fields,
        has_password: hist.get_password().is_some_and(|p| !p.is_empty()),
    }
}


fn ensure_nested_group_path(
    db: &mut Database,
    base_group_id: GroupId,
    folder_path: &str,
    now: chrono::NaiveDateTime,
) -> Result<GroupId, VetraError> {
    let mut current_id = base_group_id;
    for segment in folder_path.split('/').map(str::trim).filter(|s| !s.is_empty()) {
        let existing_child = db
            .group(current_id)
            .and_then(|g| {
                g.groups()
                    .find(|child| child.name.eq_ignore_ascii_case(segment))
                    .map(|child| child.id())
            });
        if let Some(child_id) = existing_child {
            current_id = child_id;
        } else {
            let mut parent = db.group_mut(current_id).ok_or(VetraError::GroupNotFound)?;
            let mut child = parent.add_group();
            child.name = segment.to_owned();
            child.times.creation = Some(now);
            child.times.last_modification = Some(now);
            child.times.last_access = Some(now);
            current_id = child.id();
        }
    }
    Ok(current_id)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;
    use std::sync::Arc;

    fn empty_draft(group_uuid: &str, title: &str) -> EntryDraft {
        EntryDraft {
            group_uuid: group_uuid.to_owned(),
            kind: EntryKind::Login,
            title: title.to_owned(),
            username: "alice@example.com".to_owned(),
            password_utf8: Some(Zeroizing::new(b"s3cr3t!".to_vec())),
            totp_uri_utf8: None,
            urls: vec!["https://example.com".to_owned()],
            tags: vec!["work".to_owned()],
            notes: "notes".to_owned(),
            is_favorite: false,
            icon_key: None,
            plain_custom_fields: HashMap::new(),
            protected_custom_fields_utf8: HashMap::new(),
            preserve_unlisted_protected_fields: false,
            expires: false,
            expiry_time_epoch_sec: None,
        }
    }

    #[test]
    fn crud_history_search_rekey_and_merge_roundtrip() {
        let dir = std::env::temp_dir().join(format!("vetra_m1_core_{}", Uuid::new_v4()));
        assert!(std::fs::create_dir_all(&dir).is_ok());
        let vault_path = dir.join("main.kdbx");
        let path_str = vault_path.to_string_lossy().to_string();
        let token = CancelToken::new();

        let handle = create_empty_kdbx_to_path(
            &path_str,
            "Vetra M1",
            Zeroizing::new(b"master-pass".to_vec()),
            None,
            KdfPreset::Argon2idBalanced,
            &token,
        )
        .unwrap_or_else(|e| panic!("create failed: {e}"));

        // Group CRUD
        let groups = handle.list_groups().unwrap_or_else(|e| panic!("{e}"));
        let root_uuid = groups[0].uuid.clone();
        let finance_uuid = handle
            .create_group(Some(root_uuid.clone()), "Finance".to_owned(), None)
            .unwrap_or_else(|e| panic!("{e}"));

        // Entry CRUD + Chinese/Pinyin search + TOTP
        let mut draft = empty_draft(&finance_uuid, "招商银行");
        draft.totp_uri_utf8 = Some(Zeroizing::new(
            b"otpauth://totp/CMB:alice?secret=JBSWY3DPEHPK3PXP&algorithm=SHA1&digits=6&period=30"
                .to_vec(),
        ));
        let entry_uuid = handle
            .create_entry(draft.clone())
            .unwrap_or_else(|e| panic!("{e}"));

        let py_hits = handle
            .list_entries(None, None, Some("zsyh".to_owned()), false)
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(py_hits.len(), 1);
        assert_eq!(py_hits[0].uuid, entry_uuid);

        let otps = handle
            .compute_otp_batch(vec![entry_uuid.clone()], 1_700_000_000, 0)
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(otps.len(), 1);
        assert_eq!(otps[0].code.len(), 6);

        // Update -> creates History -> restore_history_version
        draft.title = "招商银行 VIP".to_owned();
        draft.password_utf8 = Some(Zeroizing::new(b"new-pass-2".to_vec()));
        handle
            .update_entry(entry_uuid.clone(), draft)
            .unwrap_or_else(|e| panic!("{e}"));
        let detail = handle
            .get_entry_detail(entry_uuid.clone())
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(detail.history_timestamps_epoch_sec.len(), 1);
        let hist_ts = detail.history_timestamps_epoch_sec[0];
        handle
            .restore_history_version(entry_uuid.clone(), hist_ts)
            .unwrap_or_else(|e| panic!("{e}"));
        let restored = handle
            .get_entry_detail(entry_uuid.clone())
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(restored.summary.title, "招商银行");

        // Rekey atomic commit
        let rekey_path = dir.join("rekeyed.kdbx");
        let rekey_str = rekey_path.to_string_lossy().to_string();
        handle
            .encode_rekeyed_kdbx_to_path(
                &rekey_str,
                Zeroizing::new(b"rotated-master-pass".to_vec()),
                None,
                KdfPreset::Argon2idBalanced,
                &token,
            )
            .unwrap_or_else(|e| panic!("{e}"));
        handle
            .commit_rekey_in_memory()
            .unwrap_or_else(|e| panic!("{e}"));

        assert!(
            verify_kdbx_password_from_path(
                &rekey_str,
                Zeroizing::new(b"rotated-master-pass".to_vec()),
                None,
                &token
            )
            .unwrap_or(false)
        );
        assert!(
            !verify_kdbx_password_from_path(
                &rekey_str,
                Zeroizing::new(b"master-pass".to_vec()),
                None,
                &token
            )
            .unwrap_or(true)
        );

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[cfg(unix)]
    #[test]
    fn raw_fd_streaming_attachment_roundtrip_without_double_close() {
        use std::os::fd::AsRawFd;

        let dir = std::env::temp_dir().join(format!("vetra_m1_fd_{}", Uuid::new_v4()));
        assert!(std::fs::create_dir_all(&dir).is_ok());
        let vault_path = dir.join("att.kdbx");
        let token = CancelToken::new();

        let handle = create_empty_kdbx_to_path(
            &vault_path.to_string_lossy(),
            "Att Vault",
            Zeroizing::new(b"att-pass".to_vec()),
            None,
            KdfPreset::Argon2idBalanced,
            &token,
        )
        .unwrap_or_else(|e| panic!("{e}"));

        let root_uuid = handle.list_groups().unwrap_or_else(|e| panic!("{e}"))[0]
            .uuid
            .clone();
        let entry_uuid = handle
            .create_entry(empty_draft(&root_uuid, "Attachment Entry"))
            .unwrap_or_else(|e| panic!("{e}"));

        // Create a 2 MiB payload file and pass its raw_fd while keeping File open (verifying no double-close)
        let src_path = dir.join("payload.bin");
        let payload = vec![0xABu8; 2 * 1024 * 1024];
        assert!(std::fs::write(&src_path, &payload).is_ok());
        {
            let src_file = std::fs::File::open(&src_path).unwrap_or_else(|e| panic!("{e}"));
            handle
                .put_attachment_from_fd(entry_uuid.clone(), "doc.bin".to_owned(), src_file.as_raw_fd())
                .unwrap_or_else(|e| panic!("{e}"));
            // src_file is still valid and closed cleanly here by Rust without EBADF
        }

        let dst_path = dir.join("out.bin");
        {
            let dst_file = std::fs::File::create(&dst_path).unwrap_or_else(|e| panic!("{e}"));
            handle
                .read_attachment_to_fd(entry_uuid.clone(), "doc.bin".to_owned(), dst_file.as_raw_fd())
                .unwrap_or_else(|e| panic!("{e}"));
        }

        let read_back = std::fs::read(&dst_path).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(read_back.len(), payload.len());
        assert_eq!(read_back, payload);

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn update_entry_deletes_removed_custom_fields_while_preserving_system_fields() {
        let dir = std::env::temp_dir().join(format!("vetra_custom_del_{}", Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap_or_else(|e| panic!("{e}"));
        let path = dir.join("vault.kdbx");
        let token = CancelToken::new();
        let handle = create_empty_kdbx_to_path(
            &path.to_string_lossy(),
            "CustomDel",
            Zeroizing::new(b"pw".to_vec()),
            None,
            KdfPreset::Argon2idBalanced,
            &token,
        )
        .unwrap_or_else(|e| panic!("{e}"));
        let root_uuid = handle.list_groups().unwrap_or_default()[0].uuid.clone();

        let mut plain = std::collections::HashMap::new();
        plain.insert("Env".to_owned(), "prod".to_owned());
        plain.insert("KeepMe".to_owned(), "yes".to_owned());
        let mut prot = std::collections::HashMap::new();
        prot.insert("ApiKey".to_owned(), Zeroizing::new(b"secret-1".to_vec()));

        let entry_uuid = handle
            .create_entry(EntryDraft {
                group_uuid: root_uuid.clone(),
                kind: EntryKind::Login,
                title: "Service".to_owned(),
                username: "ops".to_owned(),
                password_utf8: Some(Zeroizing::new(b"pw1".to_vec())),
                totp_uri_utf8: Some(Zeroizing::new(
                    b"otpauth://totp/Service:ops?secret=JBSWY3DPEHPK3PXP".to_vec(),
                )),
                urls: vec!["https://service.example".to_owned()],
                tags: vec![],
                notes: String::new(),
                is_favorite: true,
                icon_key: None,
                plain_custom_fields: plain,
                protected_custom_fields_utf8: prot,
                preserve_unlisted_protected_fields: false,
                expires: false,
                expiry_time_epoch_sec: None,
            })
            .unwrap_or_else(|e| panic!("{e}"));

        let mut updated_plain = std::collections::HashMap::new();
        updated_plain.insert("KeepMe".to_owned(), "still-yes".to_owned());
        handle
            .update_entry(
                entry_uuid.clone(),
                EntryDraft {
                    group_uuid: root_uuid,
                    kind: EntryKind::Login,
                    title: "Service".to_owned(),
                    username: "ops".to_owned(),
                    password_utf8: None,
                    totp_uri_utf8: None,
                    urls: vec!["https://service.example".to_owned()],
                    tags: vec![],
                    notes: String::new(),
                    is_favorite: true,
                    icon_key: None,
                    plain_custom_fields: updated_plain,
                    protected_custom_fields_utf8: std::collections::HashMap::new(),
                    preserve_unlisted_protected_fields: false,
                    expires: false,
                    expiry_time_epoch_sec: None,
                },
            )
            .unwrap_or_else(|e| panic!("{e}"));

        let detail = handle
            .get_entry_detail(entry_uuid)
            .unwrap_or_else(|e| panic!("{e}"));
        let keys: std::collections::HashSet<&str> = detail
            .custom_fields
            .iter()
            .map(|f| f.key.as_str())
            .collect();
        assert!(keys.contains("KeepMe"));
        assert!(!keys.contains("Env"), "removed plain custom field should be deleted");
        assert!(!keys.contains("ApiKey"), "removed protected custom field should be deleted");
        assert!(detail.summary.has_totp, "managed TOTP fields must be preserved");
        assert!(detail.summary.is_favorite, "managed VETRA_FAVORITE field must be preserved");

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn lock_zeroizes_session_even_when_rwlock_is_poisoned() {
        let dir = std::env::temp_dir().join(format!("vetra_poison_test_{}", Uuid::new_v4()));
        assert!(std::fs::create_dir_all(&dir).is_ok());
        let vault_path = dir.join("poison.kdbx");
        let path_str = vault_path.to_string_lossy().to_string();

        let token = CancelToken::new();
        let handle = Arc::new(
            create_empty_kdbx_to_path(
                &path_str,
                "Poison Vault",
                Zeroizing::new(b"secret-pass".to_vec()),
                None,
                KdfPreset::Argon2idBalanced,
                &token,
            )
            .unwrap_or_else(|e| panic!("create failed: {e}")),
        );

        let handle_for_panic = Arc::clone(&handle);
        let _ = std::thread::spawn(move || {
            let _guard = handle_for_panic.state.write();
            panic!("simulated panic while holding write lock");
        })
        .join();

        assert!(handle.state.is_poisoned());
        assert!(!handle.is_locked());

        handle.lock();
        assert!(handle.is_locked());

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn p0_1_preserve_unlisted_protected_fields_and_set_favorite_never_delete_secrets() {
        let dir = std::env::temp_dir().join(format!("vetra_m5a_p01_{}", Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap_or_else(|e| panic!("{e}"));
        let path = dir.join("p01.kdbx");
        let token = CancelToken::new();
        let handle = create_empty_kdbx_to_path(
            &path.to_string_lossy(),
            "P01",
            Zeroizing::new(b"pw".to_vec()),
            None,
            KdfPreset::Argon2idBalanced,
            &token,
        )
        .unwrap_or_else(|e| panic!("{e}"));
        let root_uuid = handle.list_groups().unwrap_or_default()[0].uuid.clone();

        let mut draft = empty_draft(&root_uuid, "Bank Card");
        draft.kind = EntryKind::BankCard;
        draft.protected_custom_fields_utf8.insert(
            "CardNumber".to_owned(),
            Zeroizing::new(b"4111222233334242".to_vec()),
        );
        draft.protected_custom_fields_utf8.insert(
            "CardCvv".to_owned(),
            Zeroizing::new(b"987".to_vec()),
        );
        let uuid = handle.create_entry(draft).unwrap_or_else(|e| panic!("{e}"));

        // Toggle favorite via dedicated API: no history bloat, protected fields intact
        handle.set_entry_favorite(uuid.clone(), true).unwrap_or_else(|e| panic!("{e}"));
        let d1 = handle.get_entry_detail(uuid.clone()).unwrap_or_else(|e| panic!("{e}"));
        assert!(d1.summary.is_favorite);
        assert!(d1.history_timestamps_epoch_sec.is_empty());

        // Update title with preserve_unlisted_protected_fields = true and empty protected map
        let mut edit = empty_draft(&root_uuid, "Bank Card Renamed");
        edit.kind = EntryKind::BankCard;
        edit.is_favorite = true;
        edit.preserve_unlisted_protected_fields = true;
        handle.update_entry(uuid.clone(), edit).unwrap_or_else(|e| panic!("{e}"));

        let card_num = handle
            .reveal_secret_utf8(uuid.clone(), SecretFieldKey::CardNumber, None)
            .unwrap_or_else(|e| panic!("{e}"));
        let cvv = handle
            .reveal_secret_utf8(uuid, SecretFieldKey::CardCvv, None)
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(card_num.as_slice(), b"4111222233334242");
        assert_eq!(cvv.as_slice(), b"987");

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn p0_2_recycle_bin_excluded_by_default_and_included_when_requested() {
        let dir = std::env::temp_dir().join(format!("vetra_m5a_p02_{}", Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap_or_else(|e| panic!("{e}"));
        let path = dir.join("p02.kdbx");
        let token = CancelToken::new();
        let handle = create_empty_kdbx_to_path(
            &path.to_string_lossy(),
            "P02",
            Zeroizing::new(b"pw".to_vec()),
            None,
            KdfPreset::Argon2idBalanced,
            &token,
        )
        .unwrap_or_else(|e| panic!("{e}"));
        let root_uuid = handle.list_groups().unwrap_or_default()[0].uuid.clone();
        let active_id = handle
            .create_entry(empty_draft(&root_uuid, "Active Login"))
            .unwrap_or_else(|e| panic!("{e}"));
        let trashed_id = handle
            .create_entry(empty_draft(&root_uuid, "Trashed Login"))
            .unwrap_or_else(|e| panic!("{e}"));

        handle.delete_entry(trashed_id.clone(), false).unwrap_or_else(|e| panic!("{e}"));

        let default_list = handle.list_entries(None, None, None, false).unwrap_or_default();
        assert_eq!(default_list.len(), 1);
        assert_eq!(default_list[0].uuid, active_id);

        let search_default = handle
            .list_entries(None, None, Some("Trashed".to_owned()), false)
            .unwrap_or_default();
        assert!(search_default.is_empty());

        let with_bin = handle.list_entries(None, None, None, true).unwrap_or_default();
        assert_eq!(with_bin.len(), 2);

        let bin_group = handle
            .list_groups()
            .unwrap_or_default()
            .into_iter()
            .find(|g| g.is_recycle_bin)
            .unwrap_or_else(|| panic!("recycle bin missing"));
        let bin_only = handle
            .list_entries(Some(bin_group.uuid), None, None, false)
            .unwrap_or_default();
        assert_eq!(bin_only.len(), 1);
        assert_eq!(bin_only[0].uuid, trashed_id);

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn m5a_groups_batch_icons_history_health_migration_csv_and_merge() {
        let dir = std::env::temp_dir().join(format!("vetra_m5a_all_{}", Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap_or_else(|e| panic!("{e}"));
        let path = dir.join("all.kdbx");
        let token = CancelToken::new();
        let handle = create_empty_kdbx_to_path(
            &path.to_string_lossy(),
            "AllM5A",
            Zeroizing::new(b"pw".to_vec()),
            None,
            KdfPreset::Argon2idBalanced,
            &token,
        )
        .unwrap_or_else(|e| panic!("{e}"));
        let root_uuid = handle.list_groups().unwrap_or_default()[0].uuid.clone();

        // Group update + move + cycle guard
        let g1 = handle
            .create_group(Some(root_uuid.clone()), "Parent".to_owned(), None)
            .unwrap_or_else(|e| panic!("{e}"));
        let g2 = handle
            .create_group(Some(g1.clone()), "Child".to_owned(), None)
            .unwrap_or_else(|e| panic!("{e}"));
        assert!(handle.move_group(g1.clone(), g2.clone()).is_err());
        handle
            .update_group(g2.clone(), "Child Renamed".to_owned(), Some("48".to_owned()))
            .unwrap_or_else(|e| panic!("{e}"));
        handle
            .move_group(g2.clone(), root_uuid.clone())
            .unwrap_or_else(|e| panic!("{e}"));

        // Custom icon PNG validation + binding
        let png = vec![0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0];
        let icon_uuid = handle
            .put_custom_icon(png.clone(), Some("bank.png".to_owned()))
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(handle.list_custom_icons().unwrap_or_default().len(), 1);
        assert_eq!(handle.get_custom_icon_bytes(icon_uuid.clone()).unwrap_or_default(), png);
        assert!(handle.put_custom_icon(b"not-an-image".to_vec(), None).is_err());

        // Entries with expiry, weak/reused password, HTTP, custom icon
        let mut e1 = empty_draft(&g1, "Dup Site");
        e1.password_utf8 = Some(Zeroizing::new(b"123456".to_vec()));
        e1.urls = vec!["http://dup.example.com".to_owned()];
        e1.icon_key = Some(format!("custom:{icon_uuid}"));
        e1.expires = true;
        e1.expiry_time_epoch_sec = Some(1_700_000_000);
        let id1 = handle.create_entry(e1.clone()).unwrap_or_else(|e| panic!("{e}"));

        let mut e2 = empty_draft(&g1, "Dup Site");
        e2.password_utf8 = Some(Zeroizing::new(b"123456".to_vec()));
        e2.urls = vec!["https://dup.example.com/alt".to_owned()];
        e2.tags = vec!["personal".to_owned()];
        e2.totp_uri_utf8 = Some(Zeroizing::new(
            b"otpauth://totp/Dup:alice?secret=JBSWY3DPEHPK3PXP".to_vec(),
        ));
        let id2 = handle.create_entry(e2).unwrap_or_else(|e| panic!("{e}"));

        // Health audit (zero plaintext)
        let report = handle
            .audit_vault_health(1_800_000_000, 180, 30)
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(report.total_login_entries, 2);
        assert_eq!(report.weak_password_uuids.len(), 2);
        assert_eq!(report.reused_password_groups.len(), 1);
        assert_eq!(report.expired_uuids, vec![id1.clone()]);
        assert_eq!(report.insecure_http_uuids, vec![id1.clone()]);
        assert_eq!(report.duplicate_candidate_groups.len(), 1);

        // Lossless duplicate merge
        handle
            .merge_duplicate_entries(id1.clone(), vec![id2.clone()])
            .unwrap_or_else(|e| panic!("{e}"));
        let merged = handle.get_entry_detail(id1.clone()).unwrap_or_else(|e| panic!("{e}"));
        assert!(merged.summary.has_totp);
        assert_eq!(merged.summary.urls.len(), 2);
        assert!(merged.summary.tags.contains(&"personal".to_owned()));
        assert_eq!(merged.history_timestamps_epoch_sec.len(), 1);

        // History preview & password reveal
        let hist_ts = merged.history_timestamps_epoch_sec[0];
        let hdet = handle
            .get_history_entry_detail(id1.clone(), hist_ts)
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(hdet.title, "Dup Site");
        assert!(hdet.has_password);
        let hpw = handle
            .reveal_history_password_utf8(id1.clone(), hist_ts)
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(hpw.as_slice(), b"123456");

        // Batch tag + batch move + CSV import
        assert_eq!(handle.batch_add_tag(vec![id1.clone()], "audited".to_owned()).unwrap_or(0), 1);
        assert_eq!(handle.batch_move_entries(vec![id1.clone()], g2.clone()).unwrap_or(0), 1);
        let csv = b"name,url,username,password,note
GitHub,https://github.com,dev,Str0ng!Pass#99,repo
";
        let csv_report = handle
            .import_csv_entries(Zeroizing::new(csv.to_vec()), CsvImportFormat::Chrome, Some(g2))
            .unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(csv_report.imported_count, 1);

        // Google Authenticator otpauth-migration:// protobuf decode
        // OtpParameters: secret=b"Hello!" (field 1), name="alice@example.com" (field 2), issuer="Example" (field 3), algo=1, digits=1, type=2
        let mut inner = Vec::new();
        inner.extend_from_slice(&[0x0A, 6]);
        inner.extend_from_slice(b"Hello!");
        inner.extend_from_slice(&[0x12, 17]);
        inner.extend_from_slice(b"alice@example.com");
        inner.extend_from_slice(&[0x1A, 7]);
        inner.extend_from_slice(b"Example");
        inner.extend_from_slice(&[0x20, 1, 0x28, 1, 0x30, 2]);
        let mut payload = vec![0x0A, inner.len() as u8];
        payload.extend_from_slice(&inner);
        let b64 = BASE64_STD.encode(&payload);
        let uri = format!("otpauth-migration://offline?data={b64}");
        let accounts = parse_otpauth_migration_uri(uri.as_bytes()).unwrap_or_else(|e| panic!("{e}"));
        assert_eq!(accounts.len(), 1);
        assert_eq!(accounts[0].issuer, "Example");
        let uri_str = std::str::from_utf8(&accounts[0].otpauth_uri_utf8).unwrap_or_default();
        assert!(uri_str.starts_with("otpauth://totp/"));

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[cfg(unix)]
    #[test]
    fn kdbx3_put_attachment_fd_nonempty_zero_byte_dedup_and_password_roundtrip() {
        use std::os::unix::io::AsRawFd;

        let dir = std::env::temp_dir().join(format!("vetra_kdbx3_att_{}", Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap_or_else(|e| panic!("{e}"));
        let path = dir.join("legacy.kdbx");

        // Build a minimal KDBX 3.1 vault on disk
        let mut cfg = keepass::config::DatabaseConfig::default();
        cfg.version = keepass::DatabaseVersion::KDB3(1);
        cfg.outer_cipher_config = keepass::config::OuterCipherConfig::AES256;
        cfg.compression_config = keepass::config::CompressionConfig::GZip;
        cfg.inner_cipher_config = keepass::config::InnerCipherConfig::Salsa20;
        cfg.kdf_config = keepass::config::KdfConfig::Aes { rounds: 100 };
        let db = keepass::Database::with_config(cfg);
        let key = keepass::DatabaseKey::new().with_password("kdbx3-pw");
        {
            let mut f = std::fs::File::create(&path).unwrap_or_else(|e| panic!("{e}"));
            db.save(&mut f, key).unwrap_or_else(|e| panic!("{e}"));
        }

        let token = CancelToken::new();
        let handle = open_kdbx_from_path(
            &path.to_string_lossy(),
            Zeroizing::new(b"kdbx3-pw".to_vec()),
            None,
            &token,
        )
        .unwrap_or_else(|e| panic!("{e}"));

        let root_uuid = handle.list_groups().unwrap_or_else(|e| panic!("{e}"))[0]
            .uuid
            .clone();
        let mut d1 = empty_draft(&root_uuid, "Legacy Entry 1");
        d1.password_utf8 = Some(Zeroizing::new(b"TopSecret-KDBX3!".to_vec()));
        let e1 = handle.create_entry(d1).unwrap_or_else(|e| panic!("{e}"));

        let mut d2 = empty_draft(&root_uuid, "Legacy Entry 2");
        d2.password_utf8 = Some(Zeroizing::new(b"SecondSecret-KDBX3!".to_vec()));
        let e2 = handle.create_entry(d2).unwrap_or_else(|e| panic!("{e}"));

        let shared_path = dir.join("shared.bin");
        let empty_path = dir.join("empty.bin");
        assert!(std::fs::write(&shared_path, b"shared-kdbx3-bytes").is_ok());
        assert!(std::fs::write(&empty_path, b"").is_ok());
        {
            let f1 = std::fs::File::open(&shared_path).unwrap_or_else(|e| panic!("{e}"));
            handle
                .put_attachment_from_fd(e1.clone(), "doc1.bin".to_owned(), f1.as_raw_fd())
                .unwrap_or_else(|e| panic!("{e}"));
            let f2 = std::fs::File::open(&shared_path).unwrap_or_else(|e| panic!("{e}"));
            handle
                .put_attachment_from_fd(e2.clone(), "doc2.bin".to_owned(), f2.as_raw_fd())
                .unwrap_or_else(|e| panic!("{e}"));
            let fe = std::fs::File::open(&empty_path).unwrap_or_else(|e| panic!("{e}"));
            handle
                .put_attachment_from_fd(e1.clone(), "empty.bin".to_owned(), fe.as_raw_fd())
                .unwrap_or_else(|e| panic!("{e}"));
        }

        handle.encode_kdbx_to_path(&path.to_string_lossy(), &token).unwrap_or_else(|e| panic!("{e}"));
        drop(handle);

        let reopened = open_kdbx_from_path(
            &path.to_string_lossy(),
            Zeroizing::new(b"kdbx3-pw".to_vec()),
            None,
            &token,
        )
        .unwrap_or_else(|e| panic!("{e}"));

        assert_eq!(
            reopened.reveal_secret_utf8(e1.clone(), SecretFieldKey::Password, None).unwrap_or_else(|e| panic!("{e}")).as_slice(),
            b"TopSecret-KDBX3!"
        );
        assert_eq!(
            reopened.reveal_secret_utf8(e2.clone(), SecretFieldKey::Password, None).unwrap_or_else(|e| panic!("{e}")).as_slice(),
            b"SecondSecret-KDBX3!"
        );

        let out_shared = dir.join("out_shared.bin");
        {
            let f = std::fs::File::create(&out_shared).unwrap_or_else(|e| panic!("{e}"));
            reopened
                .read_attachment_to_fd(e2, "doc2.bin".to_owned(), f.as_raw_fd())
                .unwrap_or_else(|e| panic!("{e}"));
        }
        assert_eq!(std::fs::read(&out_shared).unwrap_or_default(), b"shared-kdbx3-bytes");

        let out_empty = dir.join("out_empty.bin");
        {
            let f = std::fs::File::create(&out_empty).unwrap_or_else(|e| panic!("{e}"));
            reopened
                .read_attachment_to_fd(e1, "empty.bin".to_owned(), f.as_raw_fd())
                .unwrap_or_else(|e| panic!("{e}"));
        }
        assert!(std::fs::read(&out_empty).unwrap_or_default().is_empty());

        let _ = std::fs::remove_dir_all(&dir);
    }
}
