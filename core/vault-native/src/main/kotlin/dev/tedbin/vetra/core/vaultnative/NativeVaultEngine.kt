package dev.tedbin.vetra.core.vaultnative

import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.KdbxHeaderInfo
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.model.VaultErrorCode
import dev.tedbin.vetra.core.model.VaultException
import dev.tedbin.vetra.core.vaultapi.VaultCancelToken
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.zacsweers.metro.Inject
import uniffi.vetra_core.CancelToken as NativeCancelToken
import uniffi.vetra_core.EntryKind as NativeEntryKind
import uniffi.vetra_core.KdfPreset as NativeKdfPreset
import uniffi.vetra_core.VaultHandle as NativeVaultHandle
import uniffi.vetra_core.VetraException as NativeVetraException
import uniffi.vetra_core.createEmptyKdbxToPath as nativeCreateEmptyKdbx
import uniffi.vetra_core.inspectKdbxHeader as nativeInspectHeader
import uniffi.vetra_core.openKdbxFromPath as nativeOpenKdbx

@Inject
class NativeVaultEngine : VaultEngine {

    override fun newCancelToken(): VaultCancelToken = NativeVaultCancelToken(NativeCancelToken())

    override fun inspectKdbxHeader(ciphertextKdbxPath: String): KdbxHeaderInfo = mapErrors {
        val info = nativeInspectHeader(ciphertextKdbxPath)
        KdbxHeaderInfo(
            formatMajor = info.formatMajor.toInt(),
            formatMinor = info.formatMinor.toInt(),
            kdfMemoryBytes = info.kdfMemoryBytes.toLong(),
            kdfIterations = info.kdfIterations.toLong(),
            kdfParallelism = info.kdfParallelism.toInt(),
        )
    }

    override fun createEmptyKdbxToPath(
        outputCiphertextPath: String,
        vaultName: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray?,
        kdfPreset: KdfPreset,
    ): VaultHandle {
        val passwordCopy = passwordUtf8.copyOf()
        val keyfileCopy = keyfileBytes?.copyOf()
        return try {
            mapErrors {
                val nativeToken = requireNativeToken(cancelToken)
                val handle = nativeCreateEmptyKdbx(
                    outputCiphertextPath = outputCiphertextPath,
                    vaultName = vaultName,
                    passwordUtf8 = passwordCopy,
                    keyfileBytes = keyfileCopy,
                    kdfPreset = kdfPreset.toNative(),
                    cancelToken = nativeToken,
                )
                NativeVaultHandleAdapter(handle)
            }
        } finally {
            passwordCopy.fill(0)
            keyfileCopy?.fill(0)
        }
    }

    override fun openKdbxFromPath(
        ciphertextKdbxPath: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray?,
    ): VaultHandle {
        val passwordCopy = passwordUtf8.copyOf()
        val keyfileCopy = keyfileBytes?.copyOf()
        return try {
            mapErrors {
                val nativeToken = requireNativeToken(cancelToken)
                val handle = nativeOpenKdbx(
                    ciphertextKdbxPath = ciphertextKdbxPath,
                    passwordUtf8 = passwordCopy,
                    keyfileBytes = keyfileCopy,
                    cancelToken = nativeToken,
                )
                NativeVaultHandleAdapter(handle)
            }
        } finally {
            passwordCopy.fill(0)
            keyfileCopy?.fill(0)
        }
    }
}

private fun requireNativeToken(token: VaultCancelToken): NativeCancelToken {
    require(token is NativeVaultCancelToken) {
        "VaultCancelToken must be created by NativeVaultEngine.newCancelToken()"
    }
    return token.native
}

private class NativeVaultCancelToken(
    val native: NativeCancelToken,
) : VaultCancelToken {
    override fun cancel() = native.cancel()
    override fun isCancelled(): Boolean = native.isCancelled()
    override fun close() = native.close()
}

private class NativeVaultHandleAdapter(
    private val native: NativeVaultHandle,
) : VaultHandle {
    override fun isLocked(): Boolean = native.isLocked()
    override fun isReadOnlyLegacyKdbx3(): Boolean = native.isReadOnlyLegacyKdbx3()
    override fun lock() = native.lock()
    override fun dirtyRevision(): Long = native.dirtyRevision().toLong()
    override fun close() = native.close()

    override fun listGroups(): List<GroupSummary> = mapErrors {
        native.listGroups().map { g ->
            GroupSummary(
                uuid = g.uuid,
                parentUuid = g.parentUuid,
                name = g.name,
                iconKey = g.iconKey,
                isRecycleBin = g.isRecycleBin,
                entryCount = g.entryCount.toInt(),
            )
        }
    }

    override fun listEntries(
        groupUuid: String?,
        kindFilter: EntryKind?,
        query: String?,
    ): List<EntrySummary> = mapErrors {
        native.listEntries(
            groupUuid = groupUuid,
            kindFilter = kindFilter?.toNative(),
            query = query,
        ).map { e ->
            EntrySummary(
                uuid = e.uuid,
                groupUuid = e.groupUuid,
                kind = e.kind.toDomain(),
                title = e.title,
                subtitle = e.subtitle,
                urls = e.urls,
                tags = e.tags,
                isFavorite = e.isFavorite,
                hasTotp = e.hasTotp,
                hasPasskey = e.hasPasskey,
                hasAttachments = e.hasAttachments,
                iconKey = e.iconKey,
                updatedAtEpochSec = e.updatedAtEpochSec,
            )
        }
    }

    override fun encodeKdbxToPath(outputCiphertextPath: String, cancelToken: VaultCancelToken) = mapErrors {
        val nativeToken = requireNativeToken(cancelToken)
        native.encodeKdbxToPath(outputCiphertextPath, nativeToken)
    }

    override fun verifyEncodedKdbxFile(candidateCiphertextPath: String, cancelToken: VaultCancelToken) = mapErrors {
        val nativeToken = requireNativeToken(cancelToken)
        native.verifyEncodedKdbxFile(candidateCiphertextPath, nativeToken)
    }
}

private inline fun <T> mapErrors(block: () -> T): T = try {
    block()
} catch (e: NativeVetraException) {
    val code = when (e) {
        is NativeVetraException.InvalidCredentials -> VaultErrorCode.InvalidCredentials
        is NativeVetraException.CorruptedKdbx -> VaultErrorCode.CorruptedKdbx
        is NativeVetraException.ReadOnlyLegacyFormat -> VaultErrorCode.ReadOnlyLegacyFormat
        is NativeVetraException.VaultLocked -> VaultErrorCode.VaultLocked
        is NativeVetraException.EntryNotFound -> VaultErrorCode.EntryNotFound
        is NativeVetraException.GroupNotFound -> VaultErrorCode.GroupNotFound
        is NativeVetraException.ConflictRevision -> VaultErrorCode.ConflictRevision
        is NativeVetraException.AttachmentTooLarge -> VaultErrorCode.AttachmentTooLarge
        is NativeVetraException.CryptoFailure -> VaultErrorCode.CryptoFailure
        is NativeVetraException.IoFailure -> VaultErrorCode.IoFailure
        is NativeVetraException.InvalidMaFile -> VaultErrorCode.InvalidMaFile
        is NativeVetraException.InvalidPasskeyPayload -> VaultErrorCode.InvalidPasskeyPayload
        is NativeVetraException.Cancelled -> VaultErrorCode.Cancelled
        is NativeVetraException.InternalFailure -> VaultErrorCode.InternalFailure
    }
    throw VaultException(code, e.message, e)
}

private fun KdfPreset.toNative(): NativeKdfPreset = when (this) {
    KdfPreset.Argon2idBalanced -> NativeKdfPreset.ARGON2ID_BALANCED
    KdfPreset.Argon2idHigh -> NativeKdfPreset.ARGON2ID_HIGH
    KdfPreset.Argon2dCompat -> NativeKdfPreset.ARGON2D_COMPAT
}

private fun EntryKind.toNative(): NativeEntryKind = when (this) {
    EntryKind.Login -> NativeEntryKind.LOGIN
    EntryKind.TotpOnly -> NativeEntryKind.TOTP_ONLY
    EntryKind.Passkey -> NativeEntryKind.PASSKEY
    EntryKind.SteamGuard -> NativeEntryKind.STEAM_GUARD
    EntryKind.BankCard -> NativeEntryKind.BANK_CARD
    EntryKind.IdentityDoc -> NativeEntryKind.IDENTITY_DOC
    EntryKind.SecureNote -> NativeEntryKind.SECURE_NOTE
}

private fun NativeEntryKind.toDomain(): EntryKind = when (this) {
    NativeEntryKind.LOGIN -> EntryKind.Login
    NativeEntryKind.TOTP_ONLY -> EntryKind.TotpOnly
    NativeEntryKind.PASSKEY -> EntryKind.Passkey
    NativeEntryKind.STEAM_GUARD -> EntryKind.SteamGuard
    NativeEntryKind.BANK_CARD -> EntryKind.BankCard
    NativeEntryKind.IDENTITY_DOC -> EntryKind.IdentityDoc
    NativeEntryKind.SECURE_NOTE -> EntryKind.SecureNote
}
