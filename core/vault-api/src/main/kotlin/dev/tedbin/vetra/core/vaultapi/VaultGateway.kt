package dev.tedbin.vetra.core.vaultapi

import dev.tedbin.vetra.core.model.Argon2BenchmarkReport
import dev.tedbin.vetra.core.model.CsvImportFormat
import dev.tedbin.vetra.core.model.CsvImportReport
import dev.tedbin.vetra.core.model.CustomIconMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.HistoryEntryDetail
import dev.tedbin.vetra.core.model.KdbxHeaderInfo
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.model.MergeReport
import dev.tedbin.vetra.core.model.MigratedOtpAccount
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.PasskeyAssertionResult
import dev.tedbin.vetra.core.model.PasskeyMatch
import dev.tedbin.vetra.core.model.PasskeyRegistrationResult
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import dev.tedbin.vetra.core.model.SteamSessionTokens
import dev.tedbin.vetra.core.model.SteamTokenPatch
import dev.tedbin.vetra.core.model.VaultHealthReport

interface VaultCancelToken : AutoCloseable {
    fun cancel()
    fun isCancelled(): Boolean
    override fun close() = Unit
}

interface VaultHandle : AutoCloseable {
    // --- Session, Read-Only & Master Key ---
    fun isLocked(): Boolean
    fun isReadOnlyLegacyKdbx3(): Boolean
    fun isLegacyKdbx3(): Boolean = isReadOnlyLegacyKdbx3()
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
    fun updateGroup(groupUuid: String, name: String, iconKey: String? = null) {
        throw UnsupportedOperationException("updateGroup not implemented")
    }
    fun updateGroupPolicy(
        groupUuid: String,
        enableSearching: Boolean,
        enableAutoType: Boolean,
        excludeFromSecurityAudit: Boolean,
    ) {
        throw UnsupportedOperationException("updateGroupPolicy not implemented")
    }
    fun moveGroup(groupUuid: String, newParentUuid: String) {
        throw UnsupportedOperationException("moveGroup not implemented")
    }
    fun deleteGroup(groupUuid: String)

    fun listEntries(
        groupUuid: String? = null,
        kindFilter: EntryKind? = null,
        query: String? = null,
        includeRecycleBin: Boolean = false,
    ): List<EntrySummary>
    fun matchAutofill(packageName: String?, webDomain: String?): List<EntrySummary>
    fun getEntryDetail(entryUuid: String): EntryDetail
    fun createEntry(draft: EntryDraft): String
    fun updateEntry(entryUuid: String, draft: EntryDraft)
    fun setEntryFavorite(entryUuid: String, isFavorite: Boolean) {
        throw UnsupportedOperationException("setEntryFavorite not implemented")
    }
    fun moveEntry(entryUuid: String, targetGroupUuid: String)
    fun deleteEntry(entryUuid: String, permanent: Boolean)
    fun restoreEntry(entryUuid: String)
    fun emptyRecycleBin()

    // --- Batch Transactions ---
    fun batchMoveEntries(entryUuids: List<String>, targetGroupUuid: String): Int = 0
    fun batchDeleteEntries(entryUuids: List<String>, permanent: Boolean): Int = 0
    fun batchAddTag(entryUuids: List<String>, tag: String): Int = 0

    // --- Custom Icons ---
    fun listCustomIcons(): List<CustomIconMeta> = emptyList()
    fun getCustomIconBytes(iconUuid: String): ByteArray = ByteArray(0)
    fun putCustomIcon(imageBytes: ByteArray, name: String? = null): String {
        throw UnsupportedOperationException("putCustomIcon not implemented")
    }

    // --- Lock-Free Streaming Attachments & History ---
    fun readAttachmentToFd(entryUuid: String, name: String, targetRawFd: Int)
    fun putAttachmentFromFd(entryUuid: String, name: String, sourceRawFd: Int)
    fun deleteAttachment(entryUuid: String, name: String)
    fun restoreHistoryVersion(entryUuid: String, timestampEpochSec: Long)
    fun getHistoryEntryDetail(entryUuid: String, timestampEpochSec: Long): HistoryEntryDetail {
        throw UnsupportedOperationException("getHistoryEntryDetail not implemented")
    }
    fun revealHistoryPasswordUtf8(entryUuid: String, timestampEpochSec: Long): ByteArray = ByteArray(0)

    // --- Health Audit, CSV Import & Lossless Duplicate Merge ---
    fun auditVaultHealth(
        nowEpochSec: Long,
        oldDays: Int = 180,
        expiringDays: Int = 30,
    ): VaultHealthReport = VaultHealthReport(
        score = 100,
        totalLoginEntries = 0,
        weakPasswordUuids = emptyList(),
        reusedPasswordGroups = emptyList(),
        oldPasswordUuids = emptyList(),
        expiredUuids = emptyList(),
        expiringSoonUuids = emptyList(),
        insecureHttpUuids = emptyList(),
        missing2faUuids = emptyList(),
        duplicateCandidateGroups = emptyList(),
    )
    fun importCsvEntries(
        csvUtf8: ByteArray,
        format: CsvImportFormat,
        targetGroupUuid: String? = null,
    ): CsvImportReport = CsvImportReport(0, 0, emptyList())

    fun importBitwardenJson(
        jsonUtf8: ByteArray,
        targetGroupUuid: String? = null,
    ): CsvImportReport = CsvImportReport(0, 0, emptyList())

    fun importOtpauthMigrationUri(
        uriUtf8: ByteArray,
        targetGroupUuid: String? = null,
    ): CsvImportReport = CsvImportReport(0, 0, emptyList())

    fun importStratumJson(
        jsonUtf8: ByteArray,
        targetGroupUuid: String? = null,
    ): CsvImportReport = CsvImportReport(0, 0, emptyList())
    fun mergeDuplicateEntries(primaryUuid: String, secondaryUuids: List<String>) {
        throw UnsupportedOperationException("mergeDuplicateEntries not implemented")
    }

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
    fun listAllPasskeys(): List<PasskeyMatch> = findPasskeys("", emptyList())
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

    fun parseOtpauthMigrationUri(uriUtf8: ByteArray): List<MigratedOtpAccount> = emptyList()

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

    fun benchmarkArgon2idOneSecond(
        memoryBytes: Long = 64L * 1024L * 1024L,
        parallelism: Int = 2,
        targetMs: Long = 1000L,
    ): Argon2BenchmarkReport {
        throw UnsupportedOperationException("benchmarkArgon2idOneSecond not implemented")
    }

    fun generateXmlV2Keyx(): ByteArray {
        throw UnsupportedOperationException("generateXmlV2Keyx not implemented")
    }
}
