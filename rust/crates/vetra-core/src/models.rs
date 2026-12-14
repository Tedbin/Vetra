use zeroize::Zeroizing;
use std::collections::HashMap;
use std::sync::atomic::{AtomicBool, Ordering};

use thiserror::Error;
use vetra_crypto::CryptoError;
use vetra_kdbx::KdbxAdapterError;
pub use vetra_kdbx::{KdbxHeaderInfo, MergeReport};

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

impl From<CryptoError> for VetraError {
    fn from(err: CryptoError) -> Self {
        match err {
            CryptoError::InvalidInput(msg) => Self::InternalFailure(msg),
            CryptoError::InvalidPasskey(msg) => Self::InvalidPasskeyPayload(msg),
            CryptoError::InvalidMaFile(msg) => Self::InvalidMaFile(msg),
            CryptoError::Crypto(msg) => Self::CryptoFailure(msg),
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

    pub(crate) fn check(&self) -> Result<(), VetraError> {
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

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SecretFieldKey {
    Password,
    TotpUri,
    CardNumber,
    CardCvv,
    CustomProtected,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum CsvImportFormat {
    Generic,
    Chrome,
    Bitwarden,
    OnePassword,
    KeePass,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct GroupSummary {
    pub uuid: String,
    pub parent_uuid: Option<String>,
    pub name: String,
    pub icon_key: Option<String>,
    pub is_recycle_bin: bool,
    pub entry_count: u32,
    pub enable_searching: bool,
    pub enable_auto_type: bool,
    pub exclude_from_security_audit: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Argon2BenchmarkReport {
    pub memory_bytes: u64,
    pub parallelism: u32,
    pub measured_ms_per_iteration: u64,
    pub recommended_iterations: u64,
    pub estimated_unlock_ms: u64,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CustomIconMeta {
    pub uuid: String,
    pub name: Option<String>,
    pub size_bytes: u64,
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
    pub expires: bool,
    pub expiry_time_epoch_sec: Option<i64>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CustomFieldMeta {
    pub key: String,
    pub plain_value: Option<String>,
    pub is_protected: bool,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct AttachmentMeta {
    pub name: String,
    pub size_bytes: u64,
    pub sha256_hex: String,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct EntryDetail {
    pub summary: EntrySummary,
    pub username: String,
    pub notes: String,
    pub custom_fields: Vec<CustomFieldMeta>,
    pub attachments: Vec<AttachmentMeta>,
    pub history_timestamps_epoch_sec: Vec<i64>,
    pub created_at_epoch_sec: i64,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct HistoryEntryDetail {
    pub timestamp_epoch_sec: i64,
    pub title: String,
    pub username: String,
    pub notes: String,
    pub urls: Vec<String>,
    pub tags: Vec<String>,
    pub custom_fields: Vec<CustomFieldMeta>,
    pub has_password: bool,
}

#[derive(Debug, Clone)]
pub struct EntryDraft {
    pub group_uuid: String,
    pub kind: EntryKind,
    pub title: String,
    pub username: String,
    pub password_utf8: Option<Zeroizing<Vec<u8>>>,
    pub totp_uri_utf8: Option<Zeroizing<Vec<u8>>>,
    pub urls: Vec<String>,
    pub tags: Vec<String>,
    pub notes: String,
    pub is_favorite: bool,
    pub icon_key: Option<String>,
    pub plain_custom_fields: HashMap<String, String>,
    pub protected_custom_fields_utf8: HashMap<String, Zeroizing<Vec<u8>>>,
    pub preserve_unlisted_protected_fields: bool,
    pub expires: bool,
    pub expiry_time_epoch_sec: Option<i64>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct OtpCodeSnapshot {
    pub entry_uuid: String,
    pub code: String,
    pub period_sec: u32,
    pub remaining_sec: u32,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PasskeyMatch {
    pub entry_uuid: String,
    pub entry_title: String,
    pub rp_id: String,
    pub credential_id_b64url: String,
    pub user_name: String,
    pub user_display_name: String,
    pub user_handle: Vec<u8>,
    pub created_at_epoch_sec: i64,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PasskeyRegistrationResult {
    pub entry_uuid: String,
    pub credential_id_b64url: String,
    pub attestation_object: Vec<u8>,
    pub authenticator_data: Vec<u8>,
    pub cose_public_key: Vec<u8>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PasskeyAssertionResult {
    pub authenticator_data: Vec<u8>,
    pub signature: Vec<u8>,
    pub user_handle: Vec<u8>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SteamGuardMetadata {
    pub entry_uuid: String,
    pub steam_id: String,
    pub account_name: String,
    pub device_id: String,
    pub has_identity_secret: bool,
    pub has_refresh_token: bool,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SteamSessionTokens {
    pub access_token_utf8: Option<Vec<u8>>,
    pub refresh_token_utf8: Option<Vec<u8>>,
}

#[derive(Debug, Clone)]
pub enum SteamTokenPatch {
    Keep,
    Set(Zeroizing<Vec<u8>>),
    Clear,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct VaultHealthReport {
    pub score: u32,
    pub total_login_entries: u32,
    pub weak_password_uuids: Vec<String>,
    pub reused_password_groups: Vec<Vec<String>>,
    pub old_password_uuids: Vec<String>,
    pub expired_uuids: Vec<String>,
    pub expiring_soon_uuids: Vec<String>,
    pub insecure_http_uuids: Vec<String>,
    pub missing_2fa_uuids: Vec<String>,
    pub duplicate_candidate_groups: Vec<Vec<String>>,
}

#[derive(Debug, Clone)]
pub struct MigratedOtpAccount {
    pub issuer: String,
    pub account_name: String,
    pub otpauth_uri_utf8: Zeroizing<Vec<u8>>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CsvImportReport {
    pub imported_count: u32,
    pub skipped_count: u32,
    pub created_uuids: Vec<String>,
}
