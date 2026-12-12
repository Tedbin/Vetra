mod attachments;
pub mod models;
mod pinyin_table;
mod search;

use std::collections::HashSet;
use std::path::Path;
use std::sync::RwLock;
use std::sync::atomic::{AtomicU64, Ordering};

use base64::Engine;
use base64::engine::general_purpose::{STANDARD as BASE64_STD, URL_SAFE_NO_PAD};
use keepass::config::DatabaseConfig;
use keepass::db::{Entry, EntryId, EntryRef, GroupId, GroupRef, History, Icon, Times, Value};
use keepass::{Database, DatabaseKey};
use uuid::Uuid;
use vetra_crypto::passkey::{
    KPEX_PASSKEY_CREDENTIAL_ID, KPEX_PASSKEY_ORIGIN, KPEX_PASSKEY_PRIVATE_KEY_PEM,
    KPEX_PASSKEY_RELYING_PARTY, KPEX_PASSKEY_USER_DISPLAY_NAME, KPEX_PASSKEY_USER_HANDLE,
    KPEX_PASSKEY_USERNAME, generate_p256_passkey, sign_passkey_assertion,
};
use vetra_crypto::steam::{
    SteamMaFile, SteamMaSession, compute_steam_confirmation_hash, export_steam_mafile,
    parse_steam_mafile, sign_steam_login_approval,
};
use vetra_crypto::totp::{
    encode_base32, format_keepass_totp_settings, generate_totp, parse_keepass_totp_fields,
    parse_otpauth_uri,
};
use vetra_crypto::{KdfPreset, sha256_bytes_hex};
use vetra_kdbx::{
    build_database_key, build_database_key_from_raw_composite, config_for_preset, create_empty_kdbx,
    export_raw_composite_key, inspect_kdbx_header as kdbx_inspect_header, merge_databases,
    open_kdbx, save_kdbx, save_kdbx_upgraded_v41, verify_kdbx_password,
};
use zeroize::{Zeroize, ZeroizeOnDrop, Zeroizing};

pub use models::*;
use search::VaultSearchIndex;

const FIELD_VETRA_KIND: &str = "VETRA_KIND";
const FIELD_VETRA_FAVORITE: &str = "VETRA_FAVORITE";
const FIELD_CARD_NUMBER: &str = "CardNumber";
const FIELD_CARD_CVV: &str = "CardCvv";

const FIELD_STEAM_SHARED_SECRET: &str = "VETRA_STEAM_SHARED_SECRET";
const FIELD_STEAM_IDENTITY_SECRET: &str = "VETRA_STEAM_IDENTITY_SECRET";
const FIELD_STEAM_ACCOUNT_NAME: &str = "VETRA_STEAM_ACCOUNT_NAME";
const FIELD_STEAM_ID: &str = "VETRA_STEAM_ID";
const FIELD_STEAM_DEVICE_ID: &str = "VETRA_STEAM_DEVICE_ID";
const FIELD_STEAM_REVOCATION_CODE: &str = "VETRA_STEAM_REVOCATION_CODE";
const FIELD_STEAM_SERIAL_NUMBER: &str = "VETRA_STEAM_SERIAL_NUMBER";
const FIELD_STEAM_TOKEN_GID: &str = "VETRA_STEAM_TOKEN_GID";
const FIELD_STEAM_ACCESS_TOKEN: &str = "VETRA_STEAM_ACCESS_TOKEN";
const FIELD_STEAM_REFRESH_TOKEN: &str = "VETRA_STEAM_REFRESH_TOKEN";
const FIELD_STEAM_RAW_MAFILE: &str = "VETRA_STEAM_RAW_MAFILE";

#[derive(Zeroize, ZeroizeOnDrop)]
struct SessionCredentials {
    password_utf8: Vec<u8>,
    keyfile_bytes: Option<Vec<u8>>,
    raw_composite_key: Option<Vec<u8>>,
}

impl SessionCredentials {
    fn to_database_key(&self) -> Result<DatabaseKey, VetraError> {
        if let Some(raw) = &self.raw_composite_key {
            return build_database_key_from_raw_composite(raw).map_err(VetraError::from);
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
    is_read_only_legacy_kdbx3: bool,
    pending_upgrade_config: Option<DatabaseConfig>,
    pending_rekey: Option<PendingRekey>,
    search_index: VaultSearchIndex,
}

impl VaultSession {
    fn new(db: Database, credentials: SessionCredentials, is_read_only_legacy_kdbx3: bool) -> Self {
        let mut entries = Vec::new();
        collect_entries(db.root(), None, None, None, &mut entries);
        let search_index = VaultSearchIndex::build(&entries);
        Self {
            db,
            credentials,
            is_read_only_legacy_kdbx3,
            pending_upgrade_config: None,
            pending_rekey: None,
            search_index,
        }
    }

    fn rebuild_search_index(&mut self) {
        let mut entries = Vec::new();
        collect_entries(self.db.root(), None, None, None, &mut entries);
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
        },
        false,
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
    let (db, is_legacy_kdbx3) = open_kdbx(Path::new(ciphertext_kdbx_path), key)?;
    cancel_token.check()?;

    let session = VaultSession::new(
        db,
        SessionCredentials {
            password_utf8: std::mem::take(&mut *password_utf8),
            keyfile_bytes: keyfile_bytes
                .as_mut()
                .map(|kf| std::mem::take(&mut **kf)),
            raw_composite_key: None,
        },
        is_legacy_kdbx3,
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
    let (db, is_legacy_kdbx3) = open_kdbx(Path::new(ciphertext_kdbx_path), key)?;
    cancel_token.check()?;

    let session = VaultSession::new(
        db,
        SessionCredentials {
            password_utf8: Vec::new(),
            keyfile_bytes: None,
            raw_composite_key: Some(std::mem::take(&mut *raw_composite_key)),
        },
        is_legacy_kdbx3,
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
    let valid = verify_kdbx_password(Path::new(ciphertext_kdbx_path), key)?;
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

        let mut group = session
            .db
            .group_mut(group_id)
            .ok_or(VetraError::GroupNotFound)?;
        let _ = group.track_changes().remove();
        session.db.remove_unused_attachments();
        session.rebuild_search_index();
        self.bump_dirty();
        Ok(())
    }

    pub fn list_entries(
        &self,
        group_uuid: Option<String>,
        kind_filter: Option<EntryKind>,
        query: Option<String>,
    ) -> Result<Vec<EntrySummary>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let matched_uuids: Option<HashSet<String>> = query
            .as_deref()
            .map(str::trim)
            .filter(|q| !q.is_empty())
            .map(|q| session.search_index.search_uuids(q));

        let mut out = Vec::new();
        collect_entries(
            session.db.root(),
            group_uuid.as_deref(),
            kind_filter,
            matched_uuids.as_ref(),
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
            if recycle_id.is_some_and(|rid| entry.parent().id() == rid) {
                continue;
            }
            let summary = entry_to_summary(&entry);
            let mut matched = false;
            if let Some(ref pkg) = pkg_lower
                && !pkg.is_empty()
                && summary.urls.iter().any(|u| {
                    let ul = u.to_ascii_lowercase();
                    ul == format!("androidapp://{pkg}") || ul.contains(pkg)
                })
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
        {
            let mut entry = session
                .db
                .entry_mut(entry_id)
                .ok_or(VetraError::EntryNotFound)?;
            // Snapshot previous state into History before applying edits
            let mut snapshot: Entry = (*entry).clone();
            snapshot.history = None;
            let history = entry.history.get_or_insert_with(History::default);
            push_unique_history_snapshot(history, snapshot);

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
            let recycle_id = ensure_recycle_bin(&mut session.db);
            let mut entry = session
                .db
                .entry_mut(entry_id)
                .ok_or(VetraError::EntryNotFound)?;
            if entry.as_ref().parent().id() == recycle_id {
                entry.track_changes().remove();
                session.db.remove_unused_attachments();
            } else {
                entry
                    .move_to(recycle_id)
                    .map_err(|_| VetraError::GroupNotFound)?;
                entry.times.location_changed = Some(Times::now());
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
        let mut entry = session
            .db
            .entry_mut(entry_id)
            .ok_or(VetraError::EntryNotFound)?;
        entry.remove_attachment_by_name(&name);
        entry.add_attachment(name, Value::protected(std::mem::take(&mut *data)));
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

        {
            let mut entry = session
                .db
                .entry_mut(entry_id)
                .ok_or(VetraError::EntryNotFound)?;

            let mut current_snapshot: Entry = (*entry).clone();
            current_snapshot.history = None;
            let history = entry.history.get_or_insert_with(History::default);
            push_unique_history_snapshot(history, current_snapshot);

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

        let value_opt = match field_key {
            SecretFieldKey::Password => entry.get_password(),
            SecretFieldKey::TotpUri => entry.get("otp").or_else(|| entry.get("TOTP Seed")),
            SecretFieldKey::CardNumber => entry.get(FIELD_CARD_NUMBER),
            SecretFieldKey::CardCvv => entry.get(FIELD_CARD_CVV),
            SecretFieldKey::CustomProtected => custom_field_name
                .as_deref()
                .and_then(|k| entry.get(k)),
        };

        Ok(Zeroizing::new(
            value_opt.unwrap_or_default().as_bytes().to_vec(),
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
        let allow_set: HashSet<&str> = allow_credential_ids_b64url
            .iter()
            .map(String::as_str)
            .collect();

        let mut matches = Vec::new();
        for entry in session.db.iter_all_entries() {
            if recycle_id.is_some_and(|rid| entry.parent().id() == rid) {
                continue;
            }
            let Some(cred_id) = entry.get(KPEX_PASSKEY_CREDENTIAL_ID) else {
                continue;
            };
            let Some(entry_rp) = entry.get(KPEX_PASSKEY_RELYING_PARTY) else {
                continue;
            };
            if !rp_norm.is_empty() && !entry_rp.eq_ignore_ascii_case(&rp_norm) {
                continue;
            }
            if !allow_set.is_empty() && !allow_set.contains(cred_id) {
                continue;
            }
            let user_handle = entry
                .get(KPEX_PASSKEY_USER_HANDLE)
                .and_then(|s| URL_SAFE_NO_PAD.decode(s).or_else(|_| BASE64_STD.decode(s)).ok())
                .unwrap_or_default();
            matches.push(PasskeyMatch {
                entry_uuid: entry.id().uuid().to_string(),
                rp_id: entry_rp.to_owned(),
                credential_id_b64url: cred_id.to_owned(),
                user_name: entry
                    .get(KPEX_PASSKEY_USERNAME)
                    .or_else(|| entry.get_username())
                    .unwrap_or_default()
                    .to_owned(),
                user_display_name: entry
                    .get(KPEX_PASSKEY_USER_DISPLAY_NAME)
                    .or_else(|| entry.get(KPEX_PASSKEY_USERNAME))
                    .unwrap_or_default()
                    .to_owned(),
                user_handle,
            });
        }
        Ok(matches)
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

        let private_key_pem = entry
            .get(KPEX_PASSKEY_PRIVATE_KEY_PEM)
            .ok_or_else(|| VetraError::InvalidPasskeyPayload("missing private key PEM".to_owned()))?;
        let rp_id = entry
            .get(KPEX_PASSKEY_RELYING_PARTY)
            .ok_or_else(|| VetraError::InvalidPasskeyPayload("missing relying party".to_owned()))?;
        let user_handle = entry
            .get(KPEX_PASSKEY_USER_HANDLE)
            .and_then(|s| URL_SAFE_NO_PAD.decode(s).or_else(|_| BASE64_STD.decode(s)).ok())
            .unwrap_or_default();

        let (authenticator_data, signature) =
            sign_passkey_assertion(private_key_pem, rp_id, &client_data_hash, user_verified)?;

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
        for key in [
            KPEX_PASSKEY_CREDENTIAL_ID,
            KPEX_PASSKEY_PRIVATE_KEY_PEM,
            KPEX_PASSKEY_RELYING_PARTY,
            KPEX_PASSKEY_USERNAME,
            KPEX_PASSKEY_USER_HANDLE,
            KPEX_PASSKEY_USER_DISPLAY_NAME,
            KPEX_PASSKEY_ORIGIN,
        ] {
            entry.fields.remove(key);
        }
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
        let accepted: HashSet<String> = accepted_credential_ids_b64url.into_iter().collect();

        let mut stale_ids = Vec::new();
        for entry in session.db.iter_all_entries() {
            let Some(cred_id) = entry.get(KPEX_PASSKEY_CREDENTIAL_ID) else {
                continue;
            };
            let Some(entry_rp) = entry.get(KPEX_PASSKEY_RELYING_PARTY) else {
                continue;
            };
            if !entry_rp.eq_ignore_ascii_case(&rp_norm) {
                continue;
            }
            let entry_handle = entry
                .get(KPEX_PASSKEY_USER_HANDLE)
                .and_then(|s| URL_SAFE_NO_PAD.decode(s).or_else(|_| BASE64_STD.decode(s)).ok())
                .unwrap_or_default();
            if entry_handle == user_handle && !accepted.contains(cred_id) {
                stale_ids.push(entry.id());
            }
        }

        let mut removed = 0u32;
        for eid in stale_ids {
            if let Some(mut entry) = session.db.entry_mut(eid) {
                for key in [
                    KPEX_PASSKEY_CREDENTIAL_ID,
                    KPEX_PASSKEY_PRIVATE_KEY_PEM,
                    KPEX_PASSKEY_RELYING_PARTY,
                    KPEX_PASSKEY_USERNAME,
                    KPEX_PASSKEY_USER_HANDLE,
                    KPEX_PASSKEY_USER_DISPLAY_NAME,
                    KPEX_PASSKEY_ORIGIN,
                ] {
                    entry.fields.remove(key);
                }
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

    // --- Steam Guard & .maFile ---

    pub fn list_steam_accounts(&self) -> Result<Vec<SteamGuardMetadata>, VetraError> {
        let guard = self.read_guard()?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let recycle_id = session.db.meta.recyclebin_uuid.map(GroupId::from_uuid);
        let mut out = Vec::new();

        for entry in session.db.iter_all_entries() {
            if recycle_id.is_some_and(|rid| entry.parent().id() == rid) {
                continue;
            }
            if entry.get(FIELD_STEAM_SHARED_SECRET).is_none() {
                continue;
            }
            out.push(SteamGuardMetadata {
                entry_uuid: entry.id().uuid().to_string(),
                steam_id: entry.get(FIELD_STEAM_ID).unwrap_or_default().to_owned(),
                account_name: entry
                    .get(FIELD_STEAM_ACCOUNT_NAME)
                    .or_else(|| entry.get_username())
                    .unwrap_or_default()
                    .to_owned(),
                device_id: entry.get(FIELD_STEAM_DEVICE_ID).unwrap_or_default().to_owned(),
                has_identity_secret: entry
                    .get(FIELD_STEAM_IDENTITY_SECRET)
                    .is_some_and(|s| !s.trim().is_empty()),
                has_refresh_token: entry
                    .get(FIELD_STEAM_REFRESH_TOKEN)
                    .is_some_and(|s| !s.trim().is_empty()),
            });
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

        let shared_secret_raw = Zeroizing::new(
            BASE64_STD
                .decode(ma.shared_secret.trim())
                .map_err(|_| VetraError::InvalidMaFile("invalid shared_secret base64".to_owned()))?,
        );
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

        let shared_secret = entry
            .get(FIELD_STEAM_SHARED_SECRET)
            .ok_or_else(|| VetraError::InvalidMaFile("entry is not a Steam Guard account".to_owned()))?;

        let mut ma = entry
            .get(FIELD_STEAM_RAW_MAFILE)
            .and_then(|raw| serde_json::from_str::<SteamMaFile>(raw).ok())
            .unwrap_or_else(|| SteamMaFile {
                shared_secret: shared_secret.to_owned(),
                serial_number: entry
                    .get(FIELD_STEAM_SERIAL_NUMBER)
                    .unwrap_or_default()
                    .to_owned(),
                revocation_code: entry
                    .get(FIELD_STEAM_REVOCATION_CODE)
                    .unwrap_or_default()
                    .to_owned(),
                uri: entry.get("otp").unwrap_or_default().to_owned(),
                server_time: None,
                account_name: entry
                    .get(FIELD_STEAM_ACCOUNT_NAME)
                    .unwrap_or_default()
                    .to_owned(),
                token_gid: entry.get(FIELD_STEAM_TOKEN_GID).unwrap_or_default().to_owned(),
                identity_secret: entry
                    .get(FIELD_STEAM_IDENTITY_SECRET)
                    .unwrap_or_default()
                    .to_owned(),
                secret_1: String::new(),
                status: 1,
                device_id: entry.get(FIELD_STEAM_DEVICE_ID).unwrap_or_default().to_owned(),
                fully_enrolled: true,
                session: None,
            });

        // Reflect latest session tokens
        let access_token = entry.get(FIELD_STEAM_ACCESS_TOKEN).map(ToOwned::to_owned);
        let refresh_token = entry.get(FIELD_STEAM_REFRESH_TOKEN).map(ToOwned::to_owned);
        let steam_id = entry
            .get(FIELD_STEAM_ID)
            .filter(|s| !s.is_empty())
            .map(|s| serde_json::Value::String(s.to_owned()));
        if access_token.is_some() || refresh_token.is_some() || steam_id.is_some() {
            let sess = ma.session.get_or_insert_with(SteamMaSession::default);
            if steam_id.is_some() {
                sess.steam_id = steam_id;
            }
            sess.access_token = access_token;
            sess.refresh_token = refresh_token;
        }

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
            .ok_or_else(|| VetraError::InvalidMaFile("missing identity_secret".to_owned()))?;
        compute_steam_confirmation_hash(identity_secret, &tag, aligned_steam_time_sec)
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
            .ok_or_else(|| VetraError::InvalidMaFile("missing shared_secret".to_owned()))?;
        sign_steam_login_approval(shared_secret, &challenge_payload).map_err(VetraError::from)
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
        Ok(SteamSessionTokens {
            access_token_utf8: entry
                .get(FIELD_STEAM_ACCESS_TOKEN)
                .map(|s| s.as_bytes().to_vec()),
            refresh_token_utf8: entry
                .get(FIELD_STEAM_REFRESH_TOKEN)
                .map(|s| s.as_bytes().to_vec()),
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
                modified = true;
            }
            SteamTokenPatch::Clear => {
                entry.fields.remove(FIELD_STEAM_ACCESS_TOKEN);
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
                modified = true;
            }
            SteamTokenPatch::Clear => {
                entry.fields.remove(FIELD_STEAM_REFRESH_TOKEN);
                modified = true;
            }
        }
        if modified {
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

fn ensure_recycle_bin(db: &mut Database) -> GroupId {
    if let Some(existing) = db.meta.recyclebin_uuid {
        let gid = GroupId::from_uuid(existing);
        if db.group(gid).is_some() {
            return gid;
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
    gid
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
    if let Ok(id) = key.parse::<usize>() {
        group.set_icon_builtin(id);
    }
}

fn apply_entry_icon(entry: &mut keepass::db::EntryMut<'_>, icon_key: Option<&str>) {
    let Some(key) = icon_key else {
        return;
    };
    if let Ok(id) = key.parse::<usize>() {
        entry.set_icon_builtin(id);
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
    entry.set_unprotected(KPEX_PASSKEY_CREDENTIAL_ID, credential_id_b64url);
    entry.set_protected(KPEX_PASSKEY_PRIVATE_KEY_PEM, private_key_pem);
    entry.set_unprotected(KPEX_PASSKEY_RELYING_PARTY, rp_id);
    entry.set_unprotected(KPEX_PASSKEY_USERNAME, user_name);
    entry.set_unprotected(KPEX_PASSKEY_USER_DISPLAY_NAME, user_display_name);
    entry.set_unprotected(KPEX_PASSKEY_USER_HANDLE, user_handle_b64);
    entry.set_unprotected(KPEX_PASSKEY_ORIGIN, format!("https://{rp_id}"));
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

fn infer_entry_kind(entry: &EntryRef<'_>) -> EntryKind {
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
    if entry.get(FIELD_STEAM_SHARED_SECRET).is_some() {
        return EntryKind::SteamGuard;
    }
    if entry.get(KPEX_PASSKEY_CREDENTIAL_ID).is_some()
        && entry.get_password().unwrap_or_default().is_empty()
    {
        return EntryKind::Passkey;
    }
    if (entry.fields.contains_key("otp") || entry.fields.contains_key("TOTP Seed"))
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

fn push_unique_history_snapshot(history: &mut History, mut snapshot: Entry) {
    let mut ts = snapshot.times.last_modification.unwrap_or_else(Times::now);
    while history
        .get_entries()
        .iter()
        .any(|he| he.times.last_modification == Some(ts))
    {
        ts += chrono::Duration::seconds(1);
    }
    snapshot.times.last_modification = Some(ts);
    history.add_entry(snapshot);
}

fn apply_draft_to_entry(
    entry: &mut keepass::db::EntryMut<'_>,
    draft: &EntryDraft,
) -> Result<(), VetraError> {
    entry.set_unprotected("Title", &draft.title);
    entry.set_unprotected("UserName", &draft.username);
    entry.set_unprotected("Notes", &draft.notes);
    entry.set_unprotected(FIELD_VETRA_KIND, entry_kind_to_str(draft.kind));

    if draft.is_favorite {
        entry.set_unprotected(FIELD_VETRA_FAVORITE, "true");
    } else {
        entry.fields.remove(FIELD_VETRA_FAVORITE);
    }

    if let Some(pw) = &draft.password_utf8 {
        let pw_str = std::str::from_utf8(pw)
            .map_err(|_| VetraError::InternalFailure("password is not valid UTF-8".to_owned()))?;
        entry.set_protected("Password", pw_str);
    }

    if let Some(totp_raw) = &draft.totp_uri_utf8 {
        let totp_str = std::str::from_utf8(totp_raw)
            .map_err(|_| VetraError::InternalFailure("totp_uri is not valid UTF-8".to_owned()))?;
        if totp_str.trim().is_empty() {
            entry.fields.remove("otp");
            entry.fields.remove("TOTP Seed");
            entry.fields.remove("TOTP Settings");
        } else {
            entry.set_protected("otp", totp_str);
            if let Ok(cfg) = parse_otpauth_uri(totp_str) {
                let seed_b32 = encode_base32(&cfg.secret);
                entry.set_protected("TOTP Seed", seed_b32.as_str());
                entry.set_unprotected("TOTP Settings", format_keepass_totp_settings(&cfg));
            }
        }
    }

    // Primary URL + additional URLs (KP2A_URL_1..)
    let old_extra_urls: Vec<String> = entry
        .fields
        .keys()
        .filter(|k| k.starts_with("KP2A_URL_"))
        .cloned()
        .collect();
    for k in old_extra_urls {
        entry.fields.remove(&k);
    }
    if let Some(first) = draft.urls.first() {
        entry.set_unprotected("URL", first);
    } else {
        entry.fields.remove("URL");
    }
    for (idx, extra) in draft.urls.iter().skip(1).enumerate() {
        entry.set_unprotected(format!("KP2A_URL_{}", idx + 1), extra);
    }

    entry.tags = draft.tags.clone();
    apply_entry_icon(entry, draft.icon_key.as_deref());

    let removed_custom_keys: Vec<String> = entry
        .fields
        .keys()
        .filter(|k| {
            !is_managed_system_field(k)
                && !draft.plain_custom_fields.contains_key(k.as_str())
                && !draft.protected_custom_fields_utf8.contains_key(k.as_str())
        })
        .cloned()
        .collect();
    for k in removed_custom_keys {
        entry.fields.remove(&k);
    }

    for (k, v) in &draft.plain_custom_fields {
        entry.set_unprotected(k, v);
    }
    for (k, v_bytes) in &draft.protected_custom_fields_utf8 {
        let v_str = std::str::from_utf8(v_bytes).map_err(|_| {
            VetraError::InternalFailure(format!("protected custom field {k} is not valid UTF-8"))
        })?;
        entry.set_protected(k, v_str);
    }
    Ok(())
}

fn is_managed_system_field(key: &str) -> bool {
    matches!(
        key,
        "Title"
            | "UserName"
            | "Password"
            | "URL"
            | "Notes"
            | "otp"
            | "TOTP Seed"
            | "TOTP Settings"
    ) || key.starts_with("KP2A_URL_")
        || key.starts_with("KPEX_PASSKEY_")
        || key.starts_with("VETRA_")
}

fn entry_to_summary(entry: &EntryRef<'_>) -> EntrySummary {
    let kind = infer_entry_kind(entry);
    let title = entry.get_title().unwrap_or_default().to_owned();
    let subtitle = match kind {
        EntryKind::SteamGuard => entry
            .get(FIELD_STEAM_ACCOUNT_NAME)
            .or_else(|| entry.get_username())
            .unwrap_or_default()
            .to_owned(),
        EntryKind::BankCard => entry
            .get(FIELD_CARD_NUMBER)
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

    let mut urls = Vec::new();
    if let Some(u) = entry.get_url()
        && !u.trim().is_empty()
    {
        urls.push(u.to_owned());
    }
    for (k, v) in &entry.fields {
        if k.starts_with("KP2A_URL_") && !v.get().trim().is_empty() {
            urls.push(v.get().to_owned());
        }
    }

    let is_favorite = entry.get(FIELD_VETRA_FAVORITE) == Some("true")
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
        has_totp: entry.fields.contains_key("otp") || entry.fields.contains_key("TOTP Seed"),
        has_passkey: entry.fields.contains_key(KPEX_PASSKEY_CREDENTIAL_ID),
        has_attachments: entry.attachments().next().is_some(),
        icon_key: format_icon_key(entry.icon()),
        updated_at_epoch_sec: entry
            .times
            .last_modification
            .map(|dt| dt.and_utc().timestamp())
            .unwrap_or(0),
    }
}

fn entry_to_detail(entry: EntryRef<'_>) -> EntryDetail {
    let summary = entry_to_summary(&entry);
    let username = entry.get_username().unwrap_or_default().to_owned();
    let notes = entry.get("Notes").unwrap_or_default().to_owned();

    let mut custom_fields = Vec::new();
    for (k, v) in &entry.fields {
        if matches!(
            k.as_str(),
            "Title" | "UserName" | "Password" | "URL" | "Notes"
        ) || k.starts_with("KP2A_URL_")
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
    if let Some(otp_uri) = entry.get("otp")
        && let Ok(cfg) = parse_otpauth_uri(otp_uri)
    {
        return Some(cfg);
    }
    if let Some(seed) = entry.get("TOTP Seed")
        && let Ok(cfg) = parse_keepass_totp_fields(seed, entry.get("TOTP Settings"))
    {
        return Some(cfg);
    }
    None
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
    });
    for child in group.groups() {
        collect_groups(child, Some(current_uuid.clone()), recycle_bin_uuid, out);
    }
}

fn collect_entries(
    group: GroupRef<'_>,
    group_uuid_filter: Option<&str>,
    kind_filter: Option<EntryKind>,
    matched_uuids: Option<&HashSet<String>>,
    out: &mut Vec<EntrySummary>,
) {
    let current_group_uuid = group.id().uuid().to_string();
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
        collect_entries(child, group_uuid_filter, kind_filter, matched_uuids, out);
    }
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
            .list_entries(None, None, Some("zsyh".to_owned()))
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
}
