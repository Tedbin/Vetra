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
