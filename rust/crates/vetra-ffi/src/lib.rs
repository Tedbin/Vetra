use std::collections::HashMap;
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

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum SecretFieldKey {
    Password,
    TotpUri,
    CardNumber,
    CardCvv,
    CustomProtected,
}

impl From<SecretFieldKey> for vetra_core::SecretFieldKey {
    fn from(value: SecretFieldKey) -> Self {
        match value {
            SecretFieldKey::Password => Self::Password,
            SecretFieldKey::TotpUri => Self::TotpUri,
            SecretFieldKey::CardNumber => Self::CardNumber,
            SecretFieldKey::CardCvv => Self::CardCvv,
            SecretFieldKey::CustomProtected => Self::CustomProtected,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum CsvImportFormat {
    Generic,
    Chrome,
    Bitwarden,
    OnePassword,
    KeePass,
}

impl From<CsvImportFormat> for vetra_core::CsvImportFormat {
    fn from(value: CsvImportFormat) -> Self {
        match value {
            CsvImportFormat::Generic => Self::Generic,
            CsvImportFormat::Chrome => Self::Chrome,
            CsvImportFormat::Bitwarden => Self::Bitwarden,
            CsvImportFormat::OnePassword => Self::OnePassword,
            CsvImportFormat::KeePass => Self::KeePass,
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

impl From<vetra_core::KdbxHeaderInfo> for KdbxHeaderInfo {
    fn from(v: vetra_core::KdbxHeaderInfo) -> Self {
        Self {
            format_major: v.format_major,
            format_minor: v.format_minor,
            kdf_memory_bytes: v.kdf_memory_bytes,
            kdf_iterations: v.kdf_iterations,
            kdf_parallelism: v.kdf_parallelism,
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
    pub enable_searching: bool,
    pub enable_auto_type: bool,
    pub exclude_from_security_audit: bool,
}

impl From<vetra_core::GroupSummary> for GroupSummary {
    fn from(v: vetra_core::GroupSummary) -> Self {
        Self {
            uuid: v.uuid,
            parent_uuid: v.parent_uuid,
            name: v.name,
            icon_key: v.icon_key,
            is_recycle_bin: v.is_recycle_bin,
            entry_count: v.entry_count,
            enable_searching: v.enable_searching,
            enable_auto_type: v.enable_auto_type,
            exclude_from_security_audit: v.exclude_from_security_audit,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Argon2BenchmarkReport {
    pub memory_bytes: u64,
    pub parallelism: u32,
    pub measured_ms_per_iteration: u64,
    pub recommended_iterations: u64,
    pub estimated_unlock_ms: u64,
}

impl From<vetra_core::Argon2BenchmarkReport> for Argon2BenchmarkReport {
    fn from(v: vetra_core::Argon2BenchmarkReport) -> Self {
        Self {
            memory_bytes: v.memory_bytes,
            parallelism: v.parallelism,
            measured_ms_per_iteration: v.measured_ms_per_iteration,
            recommended_iterations: v.recommended_iterations,
            estimated_unlock_ms: v.estimated_unlock_ms,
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
    pub expires: bool,
    pub expiry_time_epoch_sec: Option<i64>,
}

impl From<vetra_core::EntrySummary> for EntrySummary {
    fn from(v: vetra_core::EntrySummary) -> Self {
        Self {
            uuid: v.uuid,
            group_uuid: v.group_uuid,
            kind: v.kind.into(),
            title: v.title,
            subtitle: v.subtitle,
            urls: v.urls,
            tags: v.tags,
            is_favorite: v.is_favorite,
            has_totp: v.has_totp,
            has_passkey: v.has_passkey,
            has_attachments: v.has_attachments,
            icon_key: v.icon_key,
            updated_at_epoch_sec: v.updated_at_epoch_sec,
            expires: v.expires,
            expiry_time_epoch_sec: v.expiry_time_epoch_sec,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct CustomFieldMeta {
    pub key: String,
    pub plain_value: Option<String>,
    pub is_protected: bool,
}

impl From<vetra_core::CustomFieldMeta> for CustomFieldMeta {
    fn from(v: vetra_core::CustomFieldMeta) -> Self {
        Self {
            key: v.key,
            plain_value: v.plain_value,
            is_protected: v.is_protected,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct AttachmentMeta {
    pub name: String,
    pub size_bytes: u64,
    pub sha256_hex: String,
}

impl From<vetra_core::AttachmentMeta> for AttachmentMeta {
    fn from(v: vetra_core::AttachmentMeta) -> Self {
        Self {
            name: v.name,
            size_bytes: v.size_bytes,
            sha256_hex: v.sha256_hex,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct EntryDetail {
    pub summary: EntrySummary,
    pub username: String,
    pub notes: String,
    pub custom_fields: Vec<CustomFieldMeta>,
    pub attachments: Vec<AttachmentMeta>,
    pub history_timestamps_epoch_sec: Vec<i64>,
    pub created_at_epoch_sec: i64,
}

impl From<vetra_core::EntryDetail> for EntryDetail {
    fn from(v: vetra_core::EntryDetail) -> Self {
        Self {
            summary: v.summary.into(),
            username: v.username,
            notes: v.notes,
            custom_fields: v.custom_fields.into_iter().map(Into::into).collect(),
            attachments: v.attachments.into_iter().map(Into::into).collect(),
            history_timestamps_epoch_sec: v.history_timestamps_epoch_sec,
            created_at_epoch_sec: v.created_at_epoch_sec,
        }
    }
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct EntryDraft {
    pub group_uuid: String,
    pub kind: EntryKind,
    pub title: String,
    pub username: String,
    pub password_utf8: Option<Vec<u8>>,
    pub totp_uri_utf8: Option<Vec<u8>>,
    pub urls: Vec<String>,
    pub tags: Vec<String>,
    pub notes: String,
    pub is_favorite: bool,
    pub icon_key: Option<String>,
    pub plain_custom_fields: HashMap<String, String>,
    pub protected_custom_fields_utf8: HashMap<String, Vec<u8>>,
    pub preserve_unlisted_protected_fields: bool,
    pub expires: bool,
    pub expiry_time_epoch_sec: Option<i64>,
}

impl From<EntryDraft> for vetra_core::EntryDraft {
    fn from(v: EntryDraft) -> Self {
        Self {
            group_uuid: v.group_uuid,
            kind: v.kind.into(),
            title: v.title,
            username: v.username,
            password_utf8: v.password_utf8.map(Zeroizing::new),
            totp_uri_utf8: v.totp_uri_utf8.map(Zeroizing::new),
            urls: v.urls,
            tags: v.tags,
            notes: v.notes,
            is_favorite: v.is_favorite,
            icon_key: v.icon_key,
            plain_custom_fields: v.plain_custom_fields,
            protected_custom_fields_utf8: v
                .protected_custom_fields_utf8
                .into_iter()
                .map(|(k, val)| (k, Zeroizing::new(val)))
                .collect(),
            preserve_unlisted_protected_fields: v.preserve_unlisted_protected_fields,
            expires: v.expires,
            expiry_time_epoch_sec: v.expiry_time_epoch_sec,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct OtpCodeSnapshot {
    pub entry_uuid: String,
    pub code: String,
    pub period_sec: u32,
    pub remaining_sec: u32,
}

impl From<vetra_core::OtpCodeSnapshot> for OtpCodeSnapshot {
    fn from(v: vetra_core::OtpCodeSnapshot) -> Self {
        Self {
            entry_uuid: v.entry_uuid,
            code: v.code,
            period_sec: v.period_sec,
            remaining_sec: v.remaining_sec,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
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

impl From<vetra_core::PasskeyMatch> for PasskeyMatch {
    fn from(v: vetra_core::PasskeyMatch) -> Self {
        Self {
            entry_uuid: v.entry_uuid,
            entry_title: v.entry_title,
            rp_id: v.rp_id,
            credential_id_b64url: v.credential_id_b64url,
            user_name: v.user_name,
            user_display_name: v.user_display_name,
            user_handle: v.user_handle,
            created_at_epoch_sec: v.created_at_epoch_sec,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PasskeyRegistrationResult {
    pub entry_uuid: String,
    pub credential_id_b64url: String,
    pub attestation_object: Vec<u8>,
    pub authenticator_data: Vec<u8>,
    pub cose_public_key: Vec<u8>,
}

impl From<vetra_core::PasskeyRegistrationResult> for PasskeyRegistrationResult {
    fn from(v: vetra_core::PasskeyRegistrationResult) -> Self {
        Self {
            entry_uuid: v.entry_uuid,
            credential_id_b64url: v.credential_id_b64url,
            attestation_object: v.attestation_object,
            authenticator_data: v.authenticator_data,
            cose_public_key: v.cose_public_key,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PasskeyAssertionResult {
    pub authenticator_data: Vec<u8>,
    pub signature: Vec<u8>,
    pub user_handle: Vec<u8>,
}

impl From<vetra_core::PasskeyAssertionResult> for PasskeyAssertionResult {
    fn from(v: vetra_core::PasskeyAssertionResult) -> Self {
        Self {
            authenticator_data: v.authenticator_data,
            signature: v.signature,
            user_handle: v.user_handle,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SteamGuardMetadata {
    pub entry_uuid: String,
    pub steam_id: String,
    pub account_name: String,
    pub device_id: String,
    pub has_identity_secret: bool,
    pub has_refresh_token: bool,
}

impl From<vetra_core::SteamGuardMetadata> for SteamGuardMetadata {
    fn from(v: vetra_core::SteamGuardMetadata) -> Self {
        Self {
            entry_uuid: v.entry_uuid,
            steam_id: v.steam_id,
            account_name: v.account_name,
            device_id: v.device_id,
            has_identity_secret: v.has_identity_secret,
            has_refresh_token: v.has_refresh_token,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SteamSessionTokens {
    pub access_token_utf8: Option<Vec<u8>>,
    pub refresh_token_utf8: Option<Vec<u8>>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum SteamTokenPatch {
    Keep,
    Set { value_utf8: Vec<u8> },
    Clear,
}

impl From<SteamTokenPatch> for vetra_core::SteamTokenPatch {
    fn from(value: SteamTokenPatch) -> Self {
        match value {
            SteamTokenPatch::Keep => Self::Keep,
            SteamTokenPatch::Set { value_utf8 } => Self::Set(Zeroizing::new(value_utf8)),
            SteamTokenPatch::Clear => Self::Clear,
        }
    }
}

impl From<vetra_core::SteamSessionTokens> for SteamSessionTokens {
    fn from(v: vetra_core::SteamSessionTokens) -> Self {
        Self {
            access_token_utf8: v.access_token_utf8,
            refresh_token_utf8: v.refresh_token_utf8,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct MergeReport {
    pub added_entries: u32,
    pub updated_entries: u32,
    pub deleted_entries: u32,
    pub conflicted_entries_preserved_in_history: u32,
}

impl From<vetra_core::MergeReport> for MergeReport {
    fn from(v: vetra_core::MergeReport) -> Self {
        Self {
            added_entries: v.added_entries,
            updated_entries: v.updated_entries,
            deleted_entries: v.deleted_entries,
            conflicted_entries_preserved_in_history: v.conflicted_entries_preserved_in_history,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct CustomIconMeta {
    pub uuid: String,
    pub name: Option<String>,
    pub size_bytes: u64,
}

impl From<vetra_core::CustomIconMeta> for CustomIconMeta {
    fn from(v: vetra_core::CustomIconMeta) -> Self {
        Self {
            uuid: v.uuid,
            name: v.name,
            size_bytes: v.size_bytes,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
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

impl From<vetra_core::HistoryEntryDetail> for HistoryEntryDetail {
    fn from(v: vetra_core::HistoryEntryDetail) -> Self {
        Self {
            timestamp_epoch_sec: v.timestamp_epoch_sec,
            title: v.title,
            username: v.username,
            notes: v.notes,
            urls: v.urls,
            tags: v.tags,
            custom_fields: v.custom_fields.into_iter().map(Into::into).collect(),
            has_password: v.has_password,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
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

impl From<vetra_core::VaultHealthReport> for VaultHealthReport {
    fn from(v: vetra_core::VaultHealthReport) -> Self {
        Self {
            score: v.score,
            total_login_entries: v.total_login_entries,
            weak_password_uuids: v.weak_password_uuids,
            reused_password_groups: v.reused_password_groups,
            old_password_uuids: v.old_password_uuids,
            expired_uuids: v.expired_uuids,
            expiring_soon_uuids: v.expiring_soon_uuids,
            insecure_http_uuids: v.insecure_http_uuids,
            missing_2fa_uuids: v.missing_2fa_uuids,
            duplicate_candidate_groups: v.duplicate_candidate_groups,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct MigratedOtpAccount {
    pub issuer: String,
    pub account_name: String,
    pub otpauth_uri_utf8: Vec<u8>,
}

impl From<vetra_core::MigratedOtpAccount> for MigratedOtpAccount {
    fn from(v: vetra_core::MigratedOtpAccount) -> Self {
        Self {
            issuer: v.issuer,
            account_name: v.account_name,
            otpauth_uri_utf8: v.otpauth_uri_utf8.to_vec(),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct CsvImportReport {
    pub imported_count: u32,
    pub skipped_count: u32,
    pub created_uuids: Vec<String>,
}

impl From<vetra_core::CsvImportReport> for CsvImportReport {
    fn from(v: vetra_core::CsvImportReport) -> Self {
        Self {
            imported_count: v.imported_count,
            skipped_count: v.skipped_count,
            created_uuids: v.created_uuids,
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

    pub fn export_raw_composite_key_for_keystore(&self) -> Result<Vec<u8>, VetraError> {
        self.inner
            .export_raw_composite_key_for_keystore()
            .map(|z| z.to_vec())
            .map_err(Into::into)
    }

    pub fn upgrade_legacy_kdbx3_to_kdbx4_path(
        &self,
        output_ciphertext_path: String,
        kdf_preset: KdfPreset,
        cancel_token: Arc<CancelToken>,
    ) -> Result<(), VetraError> {
        self.inner
            .upgrade_legacy_kdbx3_to_kdbx4_path(
                &output_ciphertext_path,
                kdf_preset.into(),
                &cancel_token.inner,
            )
            .map_err(Into::into)
    }

    pub fn commit_kdbx4_upgrade_in_memory(&self) -> Result<(), VetraError> {
        self.inner
            .commit_kdbx4_upgrade_in_memory()
            .map_err(Into::into)
    }

    pub fn encode_rekeyed_kdbx_to_path(
        &self,
        output_ciphertext_path: String,
        new_password_utf8: Vec<u8>,
        new_keyfile_bytes: Option<Vec<u8>>,
        kdf_preset: KdfPreset,
        cancel_token: Arc<CancelToken>,
    ) -> Result<(), VetraError> {
        let new_password_utf8 = Zeroizing::new(new_password_utf8);
        let new_keyfile_bytes = new_keyfile_bytes.map(Zeroizing::new);
        self.inner
            .encode_rekeyed_kdbx_to_path(
                &output_ciphertext_path,
                new_password_utf8,
                new_keyfile_bytes,
                kdf_preset.into(),
                &cancel_token.inner,
            )
            .map_err(Into::into)
    }

    pub fn commit_rekey_in_memory(&self) -> Result<(), VetraError> {
        self.inner.commit_rekey_in_memory().map_err(Into::into)
    }

    pub fn rollback_rekey_in_memory(&self) {
        self.inner.rollback_rekey_in_memory();
    }

    pub fn list_groups(&self) -> Result<Vec<GroupSummary>, VetraError> {
        self.inner
            .list_groups()
            .map(|groups| groups.into_iter().map(Into::into).collect())
            .map_err(Into::into)
    }

    pub fn create_group(
        &self,
        parent_uuid: Option<String>,
        name: String,
        icon_key: Option<String>,
    ) -> Result<String, VetraError> {
        self.inner
            .create_group(parent_uuid, name, icon_key)
            .map_err(Into::into)
    }

    pub fn delete_group(&self, group_uuid: String) -> Result<(), VetraError> {
        self.inner.delete_group(group_uuid).map_err(Into::into)
    }

    pub fn update_group(
        &self,
        group_uuid: String,
        name: String,
        icon_key: Option<String>,
    ) -> Result<(), VetraError> {
        self.inner
            .update_group(group_uuid, name, icon_key)
            .map_err(Into::into)
    }

    pub fn update_group_policy(
        &self,
        group_uuid: String,
        enable_searching: bool,
        enable_auto_type: bool,
        exclude_from_security_audit: bool,
    ) -> Result<(), VetraError> {
        self.inner
            .update_group_policy(
                group_uuid,
                enable_searching,
                enable_auto_type,
                exclude_from_security_audit,
            )
            .map_err(Into::into)
    }

    pub fn move_group(
        &self,
        group_uuid: String,
        new_parent_uuid: String,
    ) -> Result<(), VetraError> {
        self.inner
            .move_group(group_uuid, new_parent_uuid)
            .map_err(Into::into)
    }

    pub fn list_entries(
        &self,
        group_uuid: Option<String>,
        kind_filter: Option<EntryKind>,
        query: Option<String>,
        include_recycle_bin: bool,
    ) -> Result<Vec<EntrySummary>, VetraError> {
        self.inner
            .list_entries(
                group_uuid,
                kind_filter.map(Into::into),
                query,
                include_recycle_bin,
            )
            .map(|entries| entries.into_iter().map(Into::into).collect())
            .map_err(Into::into)
    }

    pub fn set_entry_favorite(
        &self,
        entry_uuid: String,
        is_favorite: bool,
    ) -> Result<(), VetraError> {
        self.inner
            .set_entry_favorite(entry_uuid, is_favorite)
            .map_err(Into::into)
    }

    pub fn batch_move_entries(
        &self,
        entry_uuids: Vec<String>,
        target_group_uuid: String,
    ) -> Result<u32, VetraError> {
        self.inner
            .batch_move_entries(entry_uuids, target_group_uuid)
            .map_err(Into::into)
    }

    pub fn batch_delete_entries(
        &self,
        entry_uuids: Vec<String>,
        permanent: bool,
    ) -> Result<u32, VetraError> {
        self.inner
            .batch_delete_entries(entry_uuids, permanent)
            .map_err(Into::into)
    }

    pub fn batch_add_tag(
        &self,
        entry_uuids: Vec<String>,
        tag: String,
    ) -> Result<u32, VetraError> {
        self.inner
            .batch_add_tag(entry_uuids, tag)
            .map_err(Into::into)
    }

    pub fn list_custom_icons(&self) -> Result<Vec<CustomIconMeta>, VetraError> {
        self.inner
            .list_custom_icons()
            .map(|items| items.into_iter().map(Into::into).collect())
            .map_err(Into::into)
    }

    pub fn get_custom_icon_bytes(&self, icon_uuid: String) -> Result<Vec<u8>, VetraError> {
        self.inner
            .get_custom_icon_bytes(icon_uuid)
            .map_err(Into::into)
    }

    pub fn put_custom_icon(
        &self,
        image_bytes: Vec<u8>,
        name: Option<String>,
    ) -> Result<String, VetraError> {
        self.inner
            .put_custom_icon(image_bytes, name)
            .map_err(Into::into)
    }

    pub fn match_autofill(
        &self,
        package_name: Option<String>,
        web_domain: Option<String>,
    ) -> Result<Vec<EntrySummary>, VetraError> {
        self.inner
            .match_autofill(package_name, web_domain)
            .map(|entries| entries.into_iter().map(Into::into).collect())
            .map_err(Into::into)
    }

    pub fn get_entry_detail(&self, entry_uuid: String) -> Result<EntryDetail, VetraError> {
        self.inner
            .get_entry_detail(entry_uuid)
            .map(Into::into)
            .map_err(Into::into)
    }

    pub fn create_entry(&self, draft: EntryDraft) -> Result<String, VetraError> {
        self.inner.create_entry(draft.into()).map_err(Into::into)
    }

    pub fn update_entry(&self, entry_uuid: String, draft: EntryDraft) -> Result<(), VetraError> {
        self.inner
            .update_entry(entry_uuid, draft.into())
            .map_err(Into::into)
    }

    pub fn move_entry(
        &self,
        entry_uuid: String,
        target_group_uuid: String,
    ) -> Result<(), VetraError> {
        self.inner
            .move_entry(entry_uuid, target_group_uuid)
            .map_err(Into::into)
    }

    pub fn delete_entry(&self, entry_uuid: String, permanent: bool) -> Result<(), VetraError> {
        self.inner
            .delete_entry(entry_uuid, permanent)
            .map_err(Into::into)
    }

    pub fn restore_entry(&self, entry_uuid: String) -> Result<(), VetraError> {
        self.inner.restore_entry(entry_uuid).map_err(Into::into)
    }

    pub fn empty_recycle_bin(&self) -> Result<(), VetraError> {
        self.inner.empty_recycle_bin().map_err(Into::into)
    }

    pub fn read_attachment_to_fd(
        &self,
        entry_uuid: String,
        name: String,
        target_raw_fd: i32,
    ) -> Result<(), VetraError> {
        self.inner
            .read_attachment_to_fd(entry_uuid, name, target_raw_fd)
            .map_err(Into::into)
    }

    pub fn put_attachment_from_fd(
        &self,
        entry_uuid: String,
        name: String,
        source_raw_fd: i32,
    ) -> Result<(), VetraError> {
        self.inner
            .put_attachment_from_fd(entry_uuid, name, source_raw_fd)
            .map_err(Into::into)
    }

    pub fn delete_attachment(&self, entry_uuid: String, name: String) -> Result<(), VetraError> {
        self.inner
            .delete_attachment(entry_uuid, name)
            .map_err(Into::into)
    }

    pub fn restore_history_version(
        &self,
        entry_uuid: String,
        timestamp_epoch_sec: i64,
    ) -> Result<(), VetraError> {
        self.inner
            .restore_history_version(entry_uuid, timestamp_epoch_sec)
            .map_err(Into::into)
    }

    pub fn get_history_entry_detail(
        &self,
        entry_uuid: String,
        timestamp_epoch_sec: i64,
    ) -> Result<HistoryEntryDetail, VetraError> {
        self.inner
            .get_history_entry_detail(entry_uuid, timestamp_epoch_sec)
            .map(Into::into)
            .map_err(Into::into)
    }

    pub fn reveal_history_password_utf8(
        &self,
        entry_uuid: String,
        timestamp_epoch_sec: i64,
    ) -> Result<Vec<u8>, VetraError> {
        self.inner
            .reveal_history_password_utf8(entry_uuid, timestamp_epoch_sec)
            .map(|z| z.to_vec())
            .map_err(Into::into)
    }

    pub fn audit_vault_health(
        &self,
        now_epoch_sec: i64,
        old_days: u32,
        expiring_days: u32,
    ) -> Result<VaultHealthReport, VetraError> {
        self.inner
            .audit_vault_health(now_epoch_sec, old_days, expiring_days)
            .map(Into::into)
            .map_err(Into::into)
    }

    pub fn import_csv_entries(
        &self,
        csv_utf8: Vec<u8>,
        format: CsvImportFormat,
        target_group_uuid: Option<String>,
    ) -> Result<CsvImportReport, VetraError> {
        let csv_utf8 = Zeroizing::new(csv_utf8);
        self.inner
            .import_csv_entries(csv_utf8, format.into(), target_group_uuid)
            .map(Into::into)
            .map_err(Into::into)
    }

    pub fn import_bitwarden_json(
        &self,
        json_utf8: Vec<u8>,
        target_group_uuid: Option<String>,
    ) -> Result<CsvImportReport, VetraError> {
        let json_utf8 = Zeroizing::new(json_utf8);
        self.inner
            .import_bitwarden_json(json_utf8, target_group_uuid)
            .map(Into::into)
            .map_err(Into::into)
    }

    pub fn import_otpauth_migration_uri(
        &self,
        uri_utf8: Vec<u8>,
        target_group_uuid: Option<String>,
    ) -> Result<CsvImportReport, VetraError> {
        let uri_utf8 = Zeroizing::new(uri_utf8);
        self.inner
            .import_otpauth_migration_uri(uri_utf8, target_group_uuid)
            .map(Into::into)
            .map_err(Into::into)
    }

    pub fn import_stratum_json(
        &self,
        json_utf8: Vec<u8>,
        target_group_uuid: Option<String>,
    ) -> Result<CsvImportReport, VetraError> {
        let json_utf8 = Zeroizing::new(json_utf8);
        self.inner
            .import_stratum_json(json_utf8, target_group_uuid)
            .map(Into::into)
            .map_err(Into::into)
    }

    pub fn merge_duplicate_entries(
        &self,
        primary_uuid: String,
        secondary_uuids: Vec<String>,
    ) -> Result<(), VetraError> {
        self.inner
            .merge_duplicate_entries(primary_uuid, secondary_uuids)
            .map_err(Into::into)
    }

    pub fn list_all_passkeys(&self) -> Result<Vec<PasskeyMatch>, VetraError> {
        self.inner
            .list_all_passkeys()
            .map(|items| items.into_iter().map(Into::into).collect())
            .map_err(Into::into)
    }

    pub fn reveal_secret_utf8(
        &self,
        entry_uuid: String,
        field_key: SecretFieldKey,
        custom_field_name: Option<String>,
    ) -> Result<Vec<u8>, VetraError> {
        self.inner
            .reveal_secret_utf8(entry_uuid, field_key.into(), custom_field_name)
            .map(|z| z.to_vec())
            .map_err(Into::into)
    }

    pub fn compute_otp_batch(
        &self,
        entry_uuids: Vec<String>,
        now_epoch_sec: i64,
        steam_time_offset_sec: i64,
    ) -> Result<Vec<OtpCodeSnapshot>, VetraError> {
        self.inner
            .compute_otp_batch(entry_uuids, now_epoch_sec, steam_time_offset_sec)
            .map(|items| items.into_iter().map(Into::into).collect())
            .map_err(Into::into)
    }

    pub fn find_passkeys(
        &self,
        rp_id: String,
        allow_credential_ids_b64url: Vec<String>,
    ) -> Result<Vec<PasskeyMatch>, VetraError> {
        self.inner
            .find_passkeys(rp_id, allow_credential_ids_b64url)
            .map(|items| items.into_iter().map(Into::into).collect())
            .map_err(Into::into)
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
        self.inner
            .create_passkey_entry(
                rp_id,
                user_name,
                user_display_name,
                user_handle,
                client_data_hash,
                user_verified,
                bind_to_entry_uuid,
            )
            .map(Into::into)
            .map_err(Into::into)
    }

    pub fn sign_passkey_assertion(
        &self,
        entry_uuid: String,
        client_data_hash: Vec<u8>,
        user_verified: bool,
    ) -> Result<PasskeyAssertionResult, VetraError> {
        self.inner
            .sign_passkey_assertion(entry_uuid, client_data_hash, user_verified)
            .map(Into::into)
            .map_err(Into::into)
    }

    pub fn delete_passkey(&self, entry_uuid: String) -> Result<(), VetraError> {
        self.inner.delete_passkey(entry_uuid).map_err(Into::into)
    }

    pub fn sync_passkey_accepted_ids(
        &self,
        rp_id: String,
        user_handle: Vec<u8>,
        accepted_credential_ids_b64url: Vec<String>,
    ) -> Result<u32, VetraError> {
        self.inner
            .sync_passkey_accepted_ids(rp_id, user_handle, accepted_credential_ids_b64url)
            .map_err(Into::into)
    }

    pub fn list_steam_accounts(&self) -> Result<Vec<SteamGuardMetadata>, VetraError> {
        self.inner
            .list_steam_accounts()
            .map(|items| items.into_iter().map(Into::into).collect())
            .map_err(Into::into)
    }

    pub fn import_steam_mafile(
        &self,
        payload_utf8: Vec<u8>,
        passphrase_utf8: Option<Vec<u8>>,
        sda_manifest_json_utf8: Option<Vec<u8>>,
        remark: Option<String>,
    ) -> Result<String, VetraError> {
        let payload_utf8 = Zeroizing::new(payload_utf8);
        let passphrase_utf8 = passphrase_utf8.map(Zeroizing::new);
        self.inner
            .import_steam_mafile(payload_utf8, passphrase_utf8, sda_manifest_json_utf8, remark)
            .map_err(Into::into)
    }

    pub fn export_steam_mafile(&self, entry_uuid: String) -> Result<Vec<u8>, VetraError> {
        self.inner
            .export_steam_mafile(entry_uuid)
            .map(|z| z.to_vec())
            .map_err(Into::into)
    }

    pub fn compute_steam_confirmation_hash(
        &self,
        entry_uuid: String,
        tag: String,
        aligned_steam_time_sec: i64,
    ) -> Result<String, VetraError> {
        self.inner
            .compute_steam_confirmation_hash(entry_uuid, tag, aligned_steam_time_sec)
            .map_err(Into::into)
    }

    pub fn sign_steam_login_approval(
        &self,
        entry_uuid: String,
        challenge_payload: Vec<u8>,
    ) -> Result<Vec<u8>, VetraError> {
        self.inner
            .sign_steam_login_approval(entry_uuid, challenge_payload)
            .map_err(Into::into)
    }

    pub fn read_steam_session_tokens(
        &self,
        entry_uuid: String,
    ) -> Result<SteamSessionTokens, VetraError> {
        self.inner
            .read_steam_session_tokens(entry_uuid)
            .map(Into::into)
            .map_err(Into::into)
    }

    pub fn update_steam_session_tokens(
        &self,
        entry_uuid: String,
        access_token: SteamTokenPatch,
        refresh_token: SteamTokenPatch,
    ) -> Result<(), VetraError> {
        self.inner
            .update_steam_session_tokens(entry_uuid, access_token.into(), refresh_token.into())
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

    pub fn merge_kdbx_from_path(
        &self,
        remote_ciphertext_path: String,
        cancel_token: Arc<CancelToken>,
    ) -> Result<MergeReport, VetraError> {
        self.inner
            .merge_kdbx_from_path(&remote_ciphertext_path, &cancel_token.inner)
            .map(Into::into)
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

#[uniffi::export]
pub fn open_kdbx_with_composite_key_from_path(
    ciphertext_kdbx_path: String,
    raw_composite_key: Vec<u8>,
    cancel_token: Arc<CancelToken>,
) -> Result<Arc<VaultHandle>, VetraError> {
    let raw_composite_key = Zeroizing::new(raw_composite_key);

    let handle = vetra_core::open_kdbx_with_composite_key_from_path(
        &ciphertext_kdbx_path,
        raw_composite_key,
        &cancel_token.inner,
    )?;
    Ok(Arc::new(VaultHandle { inner: handle }))
}

#[uniffi::export]
pub fn verify_kdbx_password_from_path(
    ciphertext_kdbx_path: String,
    password_utf8: Vec<u8>,
    keyfile_bytes: Option<Vec<u8>>,
    cancel_token: Arc<CancelToken>,
) -> Result<bool, VetraError> {
    let password_utf8 = Zeroizing::new(password_utf8);
    let keyfile_bytes = keyfile_bytes.map(Zeroizing::new);

    vetra_core::verify_kdbx_password_from_path(
        &ciphertext_kdbx_path,
        password_utf8,
        keyfile_bytes,
        &cancel_token.inner,
    )
    .map_err(Into::into)
}

#[uniffi::export]
pub fn parse_otpauth_migration_uri(uri_utf8: Vec<u8>) -> Result<Vec<MigratedOtpAccount>, VetraError> {
    let uri_utf8 = Zeroizing::new(uri_utf8);
    vetra_core::parse_otpauth_migration_uri(&uri_utf8)
        .map(|items| items.into_iter().map(Into::into).collect())
        .map_err(Into::into)
}

#[uniffi::export]
pub fn benchmark_argon2id_one_second(
    memory_bytes: u64,
    parallelism: u32,
    target_ms: u64,
) -> Result<Argon2BenchmarkReport, VetraError> {
    vetra_core::benchmark_argon2id_one_second(memory_bytes, parallelism, target_ms)
        .map(Into::into)
        .map_err(Into::into)
}

#[uniffi::export]
pub fn generate_xml_v2_keyx() -> Result<Vec<u8>, VetraError> {
    vetra_core::generate_xml_v2_keyx().map_err(Into::into)
}
