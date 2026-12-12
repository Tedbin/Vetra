use std::path::Path;
use std::sync::RwLock;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};

use keepass::Database;
use keepass::db::{GroupRef, Icon};
use thiserror::Error;
use vetra_crypto::KdfPreset;
use vetra_kdbx::{
    KdbxAdapterError, KdbxHeaderInfo, build_database_key, create_empty_kdbx,
    inspect_kdbx_header as kdbx_inspect_header, open_kdbx, save_kdbx,
};
use zeroize::{Zeroize, ZeroizeOnDrop, Zeroizing};

#[derive(Debug, Error)]
pub enum VetraError {
    #[error("invalid credentials")]
    InvalidCredentials,
    #[error("corrupted kdbx: {0}")]
    CorruptedKdbx(String),
    #[error("read-only legacy kdbx 3.x format")]
    ReadOnlyLegacyFormat,
    #[error("vault is locked")]
    VaultLocked,
    #[error("entry not found")]
    EntryNotFound,
    #[error("group not found")]
    GroupNotFound,
    #[error("conflict revision")]
    ConflictRevision,
    #[error("attachment too large")]
    AttachmentTooLarge,
    #[error("crypto failure: {0}")]
    CryptoFailure(String),
    #[error("io failure: {0}")]
    IoFailure(String),
    #[error("invalid maFile: {0}")]
    InvalidMaFile(String),
    #[error("invalid passkey payload: {0}")]
    InvalidPasskeyPayload(String),
    #[error("operation cancelled")]
    Cancelled,
    #[error("internal failure: {0}")]
    InternalFailure(String),
}

impl From<KdbxAdapterError> for VetraError {
    fn from(err: KdbxAdapterError) -> Self {
        match err {
            KdbxAdapterError::InvalidCredentials => Self::InvalidCredentials,
            KdbxAdapterError::CorruptedKdbx(msg) => Self::CorruptedKdbx(msg),
            KdbxAdapterError::ReadOnlyLegacyFormat => Self::ReadOnlyLegacyFormat,
            KdbxAdapterError::Io(io_err) => Self::IoFailure(io_err.to_string()),
            KdbxAdapterError::Crypto(msg) => Self::CryptoFailure(msg),
        }
    }
}

#[derive(Debug, Default)]
pub struct CancelToken {
    cancelled: AtomicBool,
}

impl CancelToken {
    pub fn new() -> Self {
        Self {
            cancelled: AtomicBool::new(false),
        }
    }

    pub fn cancel(&self) {
        self.cancelled.store(true, Ordering::Release);
    }

    pub fn is_cancelled(&self) -> bool {
        self.cancelled.load(Ordering::Acquire)
    }

    fn check(&self) -> Result<(), VetraError> {
        if self.is_cancelled() {
            Err(VetraError::Cancelled)
        } else {
            Ok(())
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum EntryKind {
    Login,
    TotpOnly,
    Passkey,
    SteamGuard,
    BankCard,
    IdentityDoc,
    SecureNote,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct GroupSummary {
    pub uuid: String,
    pub parent_uuid: Option<String>,
    pub name: String,
    pub icon_key: Option<String>,
    pub is_recycle_bin: bool,
    pub entry_count: u32,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct EntrySummary {
    pub uuid: String,
    pub group_uuid: String,
    pub kind: EntryKind,
    pub title: String,
    pub subtitle: String,
    pub urls: Vec<String>,
    pub tags: Vec<String>,
    pub is_favorite: bool,
    pub has_totp: bool,
    pub has_passkey: bool,
    pub has_attachments: bool,
    pub icon_key: Option<String>,
    pub updated_at_epoch_sec: i64,
}

#[derive(Zeroize, ZeroizeOnDrop)]
struct SessionCredentials {
    password_utf8: Vec<u8>,
    keyfile_bytes: Option<Vec<u8>>,
}

struct VaultSession {
    db: Database,
    credentials: SessionCredentials,
    is_read_only_legacy_kdbx3: bool,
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

    let session = VaultSession {
        db,
        credentials: SessionCredentials {
            password_utf8: std::mem::take(&mut *password_utf8),
            keyfile_bytes: keyfile_bytes
                .as_mut()
                .map(|kf| std::mem::take(&mut **kf)),
        },
        is_read_only_legacy_kdbx3: false,
    };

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

    let session = VaultSession {
        db,
        credentials: SessionCredentials {
            password_utf8: std::mem::take(&mut *password_utf8),
            keyfile_bytes: keyfile_bytes
                .as_mut()
                .map(|kf| std::mem::take(&mut **kf)),
        },
        is_read_only_legacy_kdbx3: is_legacy_kdbx3,
    };

    Ok(VaultHandle {
        state: RwLock::new(Some(session)),
        dirty_rev: AtomicU64::new(0),
    })
}

impl VaultHandle {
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
        // Recover unconditionally even if RwLock was poisoned by an earlier unwind,
        // guaranteeing VaultSession and SessionCredentials are dropped and zeroized.
        let mut guard = self.state.write().unwrap_or_else(|e| e.into_inner());
        let _ = guard.take();
    }

    pub fn dirty_revision(&self) -> u64 {
        self.dirty_rev.load(Ordering::Acquire)
    }

    pub fn list_groups(&self) -> Result<Vec<GroupSummary>, VetraError> {
        let guard = self
            .state
            .read()
            .map_err(|_| VetraError::InternalFailure("vault lock poisoned".to_owned()))?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let recycle_uuid = session.db.meta.recyclebin_uuid;
        let mut out = Vec::new();
        collect_groups(session.db.root(), None, recycle_uuid, &mut out);
        Ok(out)
    }

    pub fn list_entries(
        &self,
        group_uuid: Option<String>,
        kind_filter: Option<EntryKind>,
        query: Option<String>,
    ) -> Result<Vec<EntrySummary>, VetraError> {
        let guard = self
            .state
            .read()
            .map_err(|_| VetraError::InternalFailure("vault lock poisoned".to_owned()))?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let normalized_query = query.map(|q| q.to_lowercase());
        let mut out = Vec::new();
        collect_entries(
            session.db.root(),
            group_uuid.as_deref(),
            kind_filter,
            normalized_query.as_deref(),
            &mut out,
        );
        Ok(out)
    }

    pub fn encode_kdbx_to_path(
        &self,
        output_ciphertext_path: &str,
        cancel_token: &CancelToken,
    ) -> Result<(), VetraError> {
        cancel_token.check()?;
        let guard = self
            .state
            .read()
            .map_err(|_| VetraError::InternalFailure("vault lock poisoned".to_owned()))?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        if session.is_read_only_legacy_kdbx3 {
            return Err(VetraError::ReadOnlyLegacyFormat);
        }
        let key = build_database_key(
            session.credentials.password_utf8.as_slice(),
            session.credentials.keyfile_bytes.as_deref(),
        )?;
        cancel_token.check()?;
        save_kdbx(&session.db, key, Path::new(output_ciphertext_path))?;
        Ok(())
    }

    pub fn verify_encoded_kdbx_file(
        &self,
        candidate_ciphertext_path: &str,
        cancel_token: &CancelToken,
    ) -> Result<(), VetraError> {
        cancel_token.check()?;
        let guard = self
            .state
            .read()
            .map_err(|_| VetraError::InternalFailure("vault lock poisoned".to_owned()))?;
        let session = guard.as_ref().ok_or(VetraError::VaultLocked)?;
        let key = build_database_key(
            session.credentials.password_utf8.as_slice(),
            session.credentials.keyfile_bytes.as_deref(),
        )?;
        drop(guard);
        cancel_token.check()?;
        let _ = open_kdbx(Path::new(candidate_ciphertext_path), key)?;
        Ok(())
    }
}

fn format_icon_key(icon: Option<&Icon>) -> Option<String> {
    icon.map(|i| match i {
        Icon::BuiltIn(id) => id.to_string(),
        Icon::Custom(id) => format!("custom:{id}"),
    })
}

fn collect_groups(
    group: GroupRef<'_>,
    parent_uuid: Option<String>,
    recycle_bin_uuid: Option<uuid::Uuid>,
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
    query_lower: Option<&str>,
    out: &mut Vec<EntrySummary>,
) {
    let current_group_uuid = group.id().uuid().to_string();
    let group_matches = group_uuid_filter.is_none_or(|target| target == current_group_uuid);

    if group_matches {
        for entry in group.entries() {
            let title = entry.get_title().unwrap_or_default().to_owned();
            let subtitle = entry.get_username().unwrap_or_default().to_owned();
            let urls = entry
                .get_url()
                .map(|u| vec![u.to_owned()])
                .unwrap_or_default();
            let kind = EntryKind::Login;

            if let Some(expected_kind) = kind_filter
                && expected_kind != kind
            {
                continue;
            }
            if let Some(q) = query_lower
                && !q.is_empty()
                && !title.to_lowercase().contains(q)
                && !subtitle.to_lowercase().contains(q)
            {
                continue;
            }

            out.push(EntrySummary {
                uuid: entry.id().uuid().to_string(),
                group_uuid: current_group_uuid.clone(),
                kind,
                title,
                subtitle,
                urls,
                tags: entry.tags.clone(),
                is_favorite: false,
                has_totp: entry.fields.contains_key("otp")
                    || entry.fields.contains_key("TOTP Seed"),
                has_passkey: entry.fields.contains_key("KPEX_PASSKEY_CREDENTIAL_ID"),
                has_attachments: entry.attachments().next().is_some(),
                icon_key: format_icon_key(entry.icon()),
                updated_at_epoch_sec: entry
                    .times
                    .last_modification
                    .map(|dt| dt.and_utc().timestamp())
                    .unwrap_or(0),
            });
        }
    }

    for child in group.groups() {
        collect_entries(child, group_uuid_filter, kind_filter, query_lower, out);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::Arc;

    #[test]
    fn create_inspect_reopen_and_lock_vault_roundtrip() {
        let dir = std::env::temp_dir().join(format!("vetra_m0_test_{}", uuid::Uuid::new_v4()));
        assert!(std::fs::create_dir_all(&dir).is_ok());
        let vault_path = dir.join("probe.kdbx");
        let path_str = vault_path.to_string_lossy().to_string();

        let token = CancelToken::new();
        let created = create_empty_kdbx_to_path(
            &path_str,
            "Vetra M0 Vault",
            Zeroizing::new(b"correct-horse-battery-staple".to_vec()),
            None,
            KdfPreset::Argon2idBalanced,
            &token,
        );
        assert!(created.is_ok());
        if let Ok(handle) = created {
            assert!(!handle.is_locked());
            assert!(!handle.is_read_only_legacy_kdbx3());
            assert_eq!(handle.dirty_revision(), 0);

            let groups = handle.list_groups();
            assert!(groups.is_ok());
            if let Ok(g) = groups {
                assert_eq!(g.len(), 1);
                assert_eq!(g[0].name, "Vetra M0 Vault");
            }

            let header = inspect_kdbx_header(&path_str);
            assert!(header.is_ok());
            if let Ok(h) = header {
                assert_eq!(h.format_major, 4);
                assert_eq!(h.kdf_memory_bytes, 32 * 1024 * 1024);
                assert_eq!(h.kdf_iterations, 3);
                assert_eq!(h.kdf_parallelism, 2);
            }

            assert!(handle.verify_encoded_kdbx_file(&path_str, &token).is_ok());

            handle.lock();
            assert!(handle.is_locked());
            assert!(matches!(handle.list_groups(), Err(VetraError::VaultLocked)));
        }

        // Wrong password must fail with InvalidCredentials
        let bad_open = open_kdbx_from_path(
            &path_str,
            Zeroizing::new(b"wrong-password".to_vec()),
            None,
            &token,
        );
        assert!(matches!(bad_open, Err(VetraError::InvalidCredentials)));

        // Cancelled token must short-circuit before KDF
        let cancelled = CancelToken::new();
        cancelled.cancel();
        let cancel_res = open_kdbx_from_path(
            &path_str,
            Zeroizing::new(b"correct-horse-battery-staple".to_vec()),
            None,
            &cancelled,
        );
        assert!(matches!(cancel_res, Err(VetraError::Cancelled)));

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn lock_zeroizes_session_even_when_rwlock_is_poisoned() {
        let dir = std::env::temp_dir().join(format!("vetra_poison_test_{}", uuid::Uuid::new_v4()));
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
