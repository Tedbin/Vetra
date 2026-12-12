use std::sync::Arc;

use thiserror::Error;
use zeroize::Zeroizing;

uniffi::setup_scaffolding!("vetra_core");

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum KdfPreset {
    Argon2idBalanced,
    Argon2idHigh,
    Argon2dCompat,
}

impl From<KdfPreset> for vetra_crypto::KdfPreset {
    fn from(value: KdfPreset) -> Self {
        match value {
            KdfPreset::Argon2idBalanced => Self::Argon2idBalanced,
            KdfPreset::Argon2idHigh => Self::Argon2idHigh,
            KdfPreset::Argon2dCompat => Self::Argon2dCompat,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum EntryKind {
    Login,
    TotpOnly,
    Passkey,
    SteamGuard,
    BankCard,
    IdentityDoc,
    SecureNote,
}

impl From<EntryKind> for vetra_core::EntryKind {
    fn from(value: EntryKind) -> Self {
        match value {
            EntryKind::Login => Self::Login,
            EntryKind::TotpOnly => Self::TotpOnly,
            EntryKind::Passkey => Self::Passkey,
            EntryKind::SteamGuard => Self::SteamGuard,
            EntryKind::BankCard => Self::BankCard,
            EntryKind::IdentityDoc => Self::IdentityDoc,
            EntryKind::SecureNote => Self::SecureNote,
        }
    }
}

impl From<vetra_core::EntryKind> for EntryKind {
    fn from(value: vetra_core::EntryKind) -> Self {
        match value {
            vetra_core::EntryKind::Login => Self::Login,
            vetra_core::EntryKind::TotpOnly => Self::TotpOnly,
            vetra_core::EntryKind::Passkey => Self::Passkey,
            vetra_core::EntryKind::SteamGuard => Self::SteamGuard,
            vetra_core::EntryKind::BankCard => Self::BankCard,
            vetra_core::EntryKind::IdentityDoc => Self::IdentityDoc,
            vetra_core::EntryKind::SecureNote => Self::SecureNote,
        }
    }
}

#[derive(Debug, Error, uniffi::Error)]
#[uniffi(flat_error)]
pub enum VetraError {
    #[error("Invalid credentials")]
    InvalidCredentials,
    #[error("Corrupted KDBX")]
    CorruptedKdbx,
    #[error("Read-only legacy KDBX 3.x format")]
    ReadOnlyLegacyFormat,
    #[error("Vault locked")]
    VaultLocked,
    #[error("Entry not found")]
    EntryNotFound,
    #[error("Group not found")]
    GroupNotFound,
    #[error("Conflict revision")]
    ConflictRevision,
    #[error("Attachment too large")]
    AttachmentTooLarge,
    #[error("Crypto failure")]
    CryptoFailure,
    #[error("IO failure")]
    IoFailure,
    #[error("Invalid maFile")]
    InvalidMaFile,
    #[error("Invalid passkey payload")]
    InvalidPasskeyPayload,
    #[error("Operation cancelled")]
    Cancelled,
    #[error("Internal failure")]
    InternalFailure,
}

impl From<vetra_core::VetraError> for VetraError {
    fn from(err: vetra_core::VetraError) -> Self {
        match err {
            vetra_core::VetraError::InvalidCredentials => Self::InvalidCredentials,
            vetra_core::VetraError::CorruptedKdbx(_) => Self::CorruptedKdbx,
            vetra_core::VetraError::ReadOnlyLegacyFormat => Self::ReadOnlyLegacyFormat,
            vetra_core::VetraError::VaultLocked => Self::VaultLocked,
            vetra_core::VetraError::EntryNotFound => Self::EntryNotFound,
            vetra_core::VetraError::GroupNotFound => Self::GroupNotFound,
            vetra_core::VetraError::ConflictRevision => Self::ConflictRevision,
            vetra_core::VetraError::AttachmentTooLarge => Self::AttachmentTooLarge,
            vetra_core::VetraError::CryptoFailure(_) => Self::CryptoFailure,
            vetra_core::VetraError::IoFailure(_) => Self::IoFailure,
            vetra_core::VetraError::InvalidMaFile(_) => Self::InvalidMaFile,
            vetra_core::VetraError::InvalidPasskeyPayload(_) => Self::InvalidPasskeyPayload,
            vetra_core::VetraError::Cancelled => Self::Cancelled,
            vetra_core::VetraError::InternalFailure(_) => Self::InternalFailure,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct KdbxHeaderInfo {
    pub format_major: u32,
    pub format_minor: u32,
    pub kdf_memory_bytes: u64,
    pub kdf_iterations: u64,
    pub kdf_parallelism: u32,
}

impl From<vetra_kdbx::KdbxHeaderInfo> for KdbxHeaderInfo {
    fn from(value: vetra_kdbx::KdbxHeaderInfo) -> Self {
        Self {
            format_major: value.format_major,
            format_minor: value.format_minor,
            kdf_memory_bytes: value.kdf_memory_bytes,
            kdf_iterations: value.kdf_iterations,
            kdf_parallelism: value.kdf_parallelism,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct GroupSummary {
    pub uuid: String,
    pub parent_uuid: Option<String>,
    pub name: String,
    pub icon_key: Option<String>,
    pub is_recycle_bin: bool,
    pub entry_count: u32,
}

impl From<vetra_core::GroupSummary> for GroupSummary {
    fn from(value: vetra_core::GroupSummary) -> Self {
        Self {
            uuid: value.uuid,
            parent_uuid: value.parent_uuid,
            name: value.name,
            icon_key: value.icon_key,
            is_recycle_bin: value.is_recycle_bin,
            entry_count: value.entry_count,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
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

impl From<vetra_core::EntrySummary> for EntrySummary {
    fn from(value: vetra_core::EntrySummary) -> Self {
        Self {
            uuid: value.uuid,
            group_uuid: value.group_uuid,
            kind: value.kind.into(),
            title: value.title,
            subtitle: value.subtitle,
            urls: value.urls,
            tags: value.tags,
            is_favorite: value.is_favorite,
            has_totp: value.has_totp,
            has_passkey: value.has_passkey,
            has_attachments: value.has_attachments,
            icon_key: value.icon_key,
            updated_at_epoch_sec: value.updated_at_epoch_sec,
        }
    }
}

#[derive(uniffi::Object)]
pub struct CancelToken {
    inner: vetra_core::CancelToken,
}

#[uniffi::export]
impl CancelToken {
    #[uniffi::constructor]
    pub fn new() -> Arc<Self> {
        Arc::new(Self {
            inner: vetra_core::CancelToken::new(),
        })
    }

    pub fn cancel(&self) {
        self.inner.cancel();
    }

    pub fn is_cancelled(&self) -> bool {
        self.inner.is_cancelled()
    }
}

#[derive(uniffi::Object)]
pub struct VaultHandle {
    inner: vetra_core::VaultHandle,
}

#[uniffi::export]
impl VaultHandle {
    pub fn is_locked(&self) -> bool {
        self.inner.is_locked()
    }

    pub fn is_read_only_legacy_kdbx3(&self) -> bool {
        self.inner.is_read_only_legacy_kdbx3()
    }

    pub fn lock(&self) {
        self.inner.lock();
    }

    pub fn dirty_revision(&self) -> u64 {
        self.inner.dirty_revision()
    }

    pub fn list_groups(&self) -> Result<Vec<GroupSummary>, VetraError> {
        self.inner
            .list_groups()
            .map(|groups| groups.into_iter().map(Into::into).collect())
            .map_err(Into::into)
    }

    pub fn list_entries(
        &self,
        group_uuid: Option<String>,
        kind_filter: Option<EntryKind>,
        query: Option<String>,
    ) -> Result<Vec<EntrySummary>, VetraError> {
        self.inner
            .list_entries(group_uuid, kind_filter.map(Into::into), query)
            .map(|entries| entries.into_iter().map(Into::into).collect())
            .map_err(Into::into)
    }

    pub fn encode_kdbx_to_path(
        &self,
        output_ciphertext_path: String,
        cancel_token: Arc<CancelToken>,
    ) -> Result<(), VetraError> {
        self.inner
            .encode_kdbx_to_path(&output_ciphertext_path, &cancel_token.inner)
            .map_err(Into::into)
    }

    pub fn verify_encoded_kdbx_file(
        &self,
        candidate_ciphertext_path: String,
        cancel_token: Arc<CancelToken>,
    ) -> Result<(), VetraError> {
        self.inner
            .verify_encoded_kdbx_file(&candidate_ciphertext_path, &cancel_token.inner)
            .map_err(Into::into)
    }
}

#[uniffi::export]
pub fn inspect_kdbx_header(ciphertext_kdbx_path: String) -> Result<KdbxHeaderInfo, VetraError> {
    vetra_core::inspect_kdbx_header(&ciphertext_kdbx_path)
        .map(Into::into)
        .map_err(Into::into)
}

#[uniffi::export]
pub fn create_empty_kdbx_to_path(
    output_ciphertext_path: String,
    vault_name: String,
    password_utf8: Vec<u8>,
    keyfile_bytes: Option<Vec<u8>>,
    kdf_preset: KdfPreset,
    cancel_token: Arc<CancelToken>,
) -> Result<Arc<VaultHandle>, VetraError> {
    // First line of FFI entrypoint: move incoming sensitive Vec<u8> into Zeroizing<Vec<u8>>
    let password_utf8 = Zeroizing::new(password_utf8);
    let keyfile_bytes = keyfile_bytes.map(Zeroizing::new);

    let handle = vetra_core::create_empty_kdbx_to_path(
        &output_ciphertext_path,
        &vault_name,
        password_utf8,
        keyfile_bytes,
        kdf_preset.into(),
        &cancel_token.inner,
    )?;
    Ok(Arc::new(VaultHandle { inner: handle }))
}

#[uniffi::export]
pub fn open_kdbx_from_path(
    ciphertext_kdbx_path: String,
    password_utf8: Vec<u8>,
    keyfile_bytes: Option<Vec<u8>>,
    cancel_token: Arc<CancelToken>,
) -> Result<Arc<VaultHandle>, VetraError> {
    // First line of FFI entrypoint: move incoming sensitive Vec<u8> into Zeroizing<Vec<u8>>
    let password_utf8 = Zeroizing::new(password_utf8);
    let keyfile_bytes = keyfile_bytes.map(Zeroizing::new);

    let handle = vetra_core::open_kdbx_from_path(
        &ciphertext_kdbx_path,
        password_utf8,
        keyfile_bytes,
        &cancel_token.inner,
    )?;
    Ok(Arc::new(VaultHandle { inner: handle }))
}
