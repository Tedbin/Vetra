package dev.tedbin.vetra.core.model

enum class KdfPreset {
    Argon2idBalanced,
    Argon2idHigh,
    Argon2dCompat,
}

enum class EntryKind {
    Login,
    TotpOnly,
    Passkey,
    SteamGuard,
    BankCard,
    IdentityDoc,
    SecureNote,
}

enum class SecretFieldKey {
    Password,
    TotpUri,
    CardNumber,
    CardCvv,
    CustomProtected,
}

enum class CsvImportFormat {
    Generic,
    Chrome,
    Bitwarden,
    OnePassword,
    KeePass,
}

data class KdbxHeaderInfo(
    val formatMajor: Int,
    val formatMinor: Int,
    val kdfMemoryBytes: Long,
    val kdfIterations: Long,
    val kdfParallelism: Int,
)

data class GroupSummary(
    val uuid: String,
    val parentUuid: String?,
    val name: String,
    val iconKey: String?,
    val isRecycleBin: Boolean,
    val entryCount: Int,
    val enableSearching: Boolean = true,
    val enableAutoType: Boolean = true,
    val excludeFromSecurityAudit: Boolean = false,
)

data class Argon2BenchmarkReport(
    val memoryBytes: Long,
    val parallelism: Int,
    val measuredMsPerIteration: Long,
    val recommendedIterations: Long,
    val estimatedUnlockMs: Long,
)

data class CustomIconMeta(
    val uuid: String,
    val name: String?,
    val sizeBytes: Long,
)

data class EntrySummary(
    val uuid: String,
    val groupUuid: String,
    val kind: EntryKind,
    val title: String,
    val subtitle: String,
    val urls: List<String>,
    val tags: List<String>,
    val isFavorite: Boolean,
    val hasTotp: Boolean,
    val hasPasskey: Boolean,
    val hasAttachments: Boolean,
    val iconKey: String?,
    val updatedAtEpochSec: Long,
    val expires: Boolean = false,
    val expiryTimeEpochSec: Long? = null,
)

data class CustomFieldMeta(
    val key: String,
    val plainValue: String?,
    val isProtected: Boolean,
)

data class AttachmentMeta(
    val name: String,
    val sizeBytes: Long,
    val sha256Hex: String,
)

data class EntryDetail(
    val summary: EntrySummary,
    val username: String,
    val notes: String,
    val customFields: List<CustomFieldMeta>,
    val attachments: List<AttachmentMeta>,
    val historyTimestampsEpochSec: List<Long>,
    val createdAtEpochSec: Long,
)

data class HistoryEntryDetail(
    val timestampEpochSec: Long,
    val title: String,
    val username: String,
    val notes: String,
    val urls: List<String>,
    val tags: List<String>,
    val customFields: List<CustomFieldMeta>,
    val hasPassword: Boolean,
)

data class EntryDraft(
    val groupUuid: String,
    val kind: EntryKind,
    val title: String,
    val username: String,
    val passwordUtf8: ByteArray? = null,
    val totpUriUtf8: ByteArray? = null,
    val urls: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val notes: String = "",
    val isFavorite: Boolean = false,
    val iconKey: String? = null,
    val plainCustomFields: Map<String, String> = emptyMap(),
    val protectedCustomFieldsUtf8: Map<String, ByteArray> = emptyMap(),
    val preserveUnlistedProtectedFields: Boolean = true,
    val expires: Boolean = false,
    val expiryTimeEpochSec: Long? = null,
)

data class OtpCodeSnapshot(
    val entryUuid: String,
    val code: String,
    val periodSec: Int,
    val remainingSec: Int,
)

data class PasskeyMatch(
    val entryUuid: String,
    val entryTitle: String = "",
    val rpId: String,
    val credentialIdB64Url: String,
    val userName: String,
    val userDisplayName: String,
    val userHandle: ByteArray,
    val createdAtEpochSec: Long = 0L,
)

data class PasskeyRegistrationResult(
    val entryUuid: String,
    val credentialIdB64Url: String,
    val attestationObject: ByteArray,
    val authenticatorData: ByteArray,
    val cosePublicKey: ByteArray,
)

data class PasskeyAssertionResult(
    val authenticatorData: ByteArray,
    val signature: ByteArray,
    val userHandle: ByteArray,
)

data class SteamGuardMetadata(
    val entryUuid: String,
    val steamId: String,
    val accountName: String,
    val deviceId: String,
    val hasIdentitySecret: Boolean,
    val hasRefreshToken: Boolean,
)

data class SteamSessionTokens(
    val accessTokenUtf8: ByteArray?,
    val refreshTokenUtf8: ByteArray?,
)

sealed interface SteamTokenPatch {
    data object Keep : SteamTokenPatch
    data class Set(val valueUtf8: ByteArray) : SteamTokenPatch {
        override fun equals(other: Any?): Boolean =
            this === other || (other is Set && valueUtf8.contentEquals(other.valueUtf8))

        override fun hashCode(): Int = valueUtf8.contentHashCode()
    }
    data object Clear : SteamTokenPatch
}

data class MergeReport(
    val addedEntries: Int,
    val updatedEntries: Int,
    val deletedEntries: Int,
    val conflictedEntriesPreservedInHistory: Int,
)

data class VaultHealthReport(
    val score: Int,
    val totalLoginEntries: Int,
    val weakPasswordUuids: List<String>,
    val reusedPasswordGroups: List<List<String>>,
    val oldPasswordUuids: List<String>,
    val expiredUuids: List<String>,
    val expiringSoonUuids: List<String>,
    val insecureHttpUuids: List<String>,
    val missing2faUuids: List<String>,
    val duplicateCandidateGroups: List<List<String>>,
)

data class MigratedOtpAccount(
    val issuer: String,
    val accountName: String,
    val otpauthUriUtf8: ByteArray,
)

data class CsvImportReport(
    val importedCount: Int,
    val skippedCount: Int,
    val createdUuids: List<String>,
)

enum class VaultErrorCode {
    InvalidCredentials,
    CorruptedKdbx,
    ReadOnlyLegacyFormat,
    VaultLocked,
    EntryNotFound,
    GroupNotFound,
    ConflictRevision,
    AttachmentTooLarge,
    CryptoFailure,
    IoFailure,
    InvalidMaFile,
    InvalidPasskeyPayload,
    Cancelled,
    InternalFailure,
}

class VaultException(
    val code: VaultErrorCode,
    message: String? = null,
    cause: Throwable? = null,
) : Exception(message ?: code.name, cause)
