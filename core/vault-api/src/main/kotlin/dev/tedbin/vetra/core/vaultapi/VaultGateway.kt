package dev.tedbin.vetra.core.vaultapi

import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.KdbxHeaderInfo
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.model.MergeReport
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.PasskeyAssertionResult
import dev.tedbin.vetra.core.model.PasskeyMatch
import dev.tedbin.vetra.core.model.PasskeyRegistrationResult
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import dev.tedbin.vetra.core.model.SteamSessionTokens
import dev.tedbin.vetra.core.model.SteamTokenPatch

interface VaultCancelToken : AutoCloseable {
    fun cancel()
    fun isCancelled(): Boolean
    override fun close() = Unit
}

interface VaultHandle : AutoCloseable {
    // --- Session, Read-Only & Master Key ---
    fun isLocked(): Boolean
    fun isReadOnlyLegacyKdbx3(): Boolean
    fun lock()
    fun dirtyRevision(): Long
    fun exportRawCompositeKeyForKeystore(): ByteArray
    fun upgradeLegacyKdbx3ToKdbx4Path(
        outputCiphertextPath: String,
        kdfPreset: KdfPreset,
        cancelToken: VaultCancelToken,
    )
    fun commitKdbx4UpgradeInMemory()
    fun encodeRekeyedKdbxToPath(
        outputCiphertextPath: String,
        newPasswordUtf8: ByteArray,
        newKeyfileBytes: ByteArray?,
        kdfPreset: KdfPreset,
        cancelToken: VaultCancelToken,
    )
    fun commitRekeyInMemory()
    fun rollbackRekeyInMemory()

    // --- Group & Entry CRUD ---
    fun listGroups(): List<GroupSummary>
    fun createGroup(parentUuid: String?, name: String, iconKey: String? = null): String
    fun deleteGroup(groupUuid: String)

    fun listEntries(
        groupUuid: String? = null,
        kindFilter: EntryKind? = null,
        query: String? = null,
    ): List<EntrySummary>
    fun matchAutofill(packageName: String?, webDomain: String?): List<EntrySummary>
    fun getEntryDetail(entryUuid: String): EntryDetail
    fun createEntry(draft: EntryDraft): String
    fun updateEntry(entryUuid: String, draft: EntryDraft)
    fun moveEntry(entryUuid: String, targetGroupUuid: String)
    fun deleteEntry(entryUuid: String, permanent: Boolean)
    fun restoreEntry(entryUuid: String)
    fun emptyRecycleBin()

    // --- Lock-Free Streaming Attachments & History ---
    fun readAttachmentToFd(entryUuid: String, name: String, targetRawFd: Int)
    fun putAttachmentFromFd(entryUuid: String, name: String, sourceRawFd: Int)
    fun deleteAttachment(entryUuid: String, name: String)
    fun restoreHistoryVersion(entryUuid: String, timestampEpochSec: Long)

    // --- On-Demand Secret Reveal & TOTP ---
    fun revealSecretUtf8(
        entryUuid: String,
        fieldKey: SecretFieldKey,
        customFieldName: String? = null,
    ): ByteArray
    fun computeOtpBatch(
        entryUuids: List<String>,
        nowEpochSec: Long,
        steamTimeOffsetSec: Long = 0L,
    ): List<OtpCodeSnapshot>

    // --- Passkey ---
    fun findPasskeys(rpId: String, allowCredentialIdsB64Url: List<String>): List<PasskeyMatch>
    fun createPasskeyEntry(
        rpId: String,
        userName: String,
        userDisplayName: String,
        userHandle: ByteArray,
        clientDataHash: ByteArray,
        userVerified: Boolean,
        bindToEntryUuid: String? = null,
    ): PasskeyRegistrationResult
    fun signPasskeyAssertion(
        entryUuid: String,
        clientDataHash: ByteArray,
        userVerified: Boolean,
    ): PasskeyAssertionResult
    fun deletePasskey(entryUuid: String)
    fun syncPasskeyAcceptedIds(
        rpId: String,
        userHandle: ByteArray,
        acceptedCredentialIdsB64Url: List<String>,
    ): Int

    // --- Steam Guard & .maFile ---
    fun listSteamAccounts(): List<SteamGuardMetadata>
    fun importSteamMafile(
        payloadUtf8: ByteArray,
        passphraseUtf8: ByteArray? = null,
        sdaManifestJsonUtf8: ByteArray? = null,
        remark: String? = null,
    ): String
    fun exportSteamMafile(entryUuid: String): ByteArray
    fun computeSteamConfirmationHash(
        entryUuid: String,
        tag: String,
        alignedSteamTimeSec: Long,
    ): String
    fun signSteamLoginApproval(entryUuid: String, challengePayload: ByteArray): ByteArray
    fun readSteamSessionTokens(entryUuid: String): SteamSessionTokens
    fun updateSteamSessionTokens(
        entryUuid: String,
        accessToken: SteamTokenPatch = SteamTokenPatch.Keep,
        refreshToken: SteamTokenPatch = SteamTokenPatch.Keep,
    )

    // --- Persistence & Bidirectional Merge ---
    fun encodeKdbxToPath(outputCiphertextPath: String, cancelToken: VaultCancelToken)
    fun verifyEncodedKdbxFile(candidateCiphertextPath: String, cancelToken: VaultCancelToken)
    fun mergeKdbxFromPath(remoteCiphertextPath: String, cancelToken: VaultCancelToken): MergeReport

    override fun close() = Unit
}

interface VaultEngine {
    fun newCancelToken(): VaultCancelToken

    fun inspectKdbxHeader(ciphertextKdbxPath: String): KdbxHeaderInfo

    fun createEmptyKdbxToPath(
        outputCiphertextPath: String,
        vaultName: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray? = null,
        kdfPreset: KdfPreset = KdfPreset.Argon2idBalanced,
    ): VaultHandle

    fun openKdbxFromPath(
        ciphertextKdbxPath: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray? = null,
    ): VaultHandle

    fun openKdbxWithCompositeKeyFromPath(
        ciphertextKdbxPath: String,
        rawCompositeKey: ByteArray,
        cancelToken: VaultCancelToken,
    ): VaultHandle

    fun verifyKdbxPasswordFromPath(
        ciphertextKdbxPath: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray? = null,
    ): Boolean
}
