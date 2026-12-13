package dev.tedbin.vetra

import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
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
import dev.tedbin.vetra.core.session.WriteCoordinator
import dev.tedbin.vetra.core.storagesaf.SafSyncRuntime
import dev.tedbin.vetra.core.vaultapi.VaultCancelToken
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.settings.ConflictMergeEngine
import dev.tedbin.vetra.feature.settings.ConflictResolutionChoice
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class SyncDeadlockAndConflictTest {

    @Test
    fun lockOrderDecoupledImmediateFlushDoesNotDeadlockUnderConcurrentSafSync() = runBlocking {
        val coordinator = WriteCoordinator()
        withTimeout(3_000L) {
            val safJob = async {
                SafSyncRuntime.withSafSyncLock {
                    coordinator.withLocalWriteLock {
                        // WAL enqueue inside localWriteLock never re-acquires safSyncMutex
                        "saf-merge-done"
                    }
                }
            }
            val persistJob = async {
                coordinator.withLocalWriteLock { "local-persisted" }
                SafSyncRuntime.withSafSyncLock { "immediate-flushed" }
            }
            assertEquals("saf-merge-done", safJob.await())
            assertEquals("immediate-flushed", persistJob.await())
        }
    }

    @Test
    fun extractMeaningfulConflictsFiltersPseudoConflictsAndFlagsSensitiveFields() {
        val local = FakeConflictVaultHandle(
            entries = mapOf(
                "e-1" to FakeEntry(
                    title = "GitHub Local",
                    username = "alice",
                    password = "pw-local",
                    urls = listOf("https://github.com"),
                    tags = listOf("dev"),
                    notes = "local note",
                    totpUri = "otpauth://totp/local",
                    customFields = listOf(
                        CustomFieldMeta("LastAccessTime", "2026-12-13T10:00:00Z", isProtected = false),
                        CustomFieldMeta("UsageCount", "4", isProtected = false),
                        CustomFieldMeta("ApiToken", null, isProtected = true),
                    ),
                    protectedValues = mapOf("ApiToken" to "tok-local"),
                ),
                "e-same" to FakeEntry(
                    title = "Identical",
                    username = "bob",
                    password = "same",
                    customFields = listOf(
                        CustomFieldMeta("lastAccessTime", "100", isProtected = false),
                        CustomFieldMeta("usageCount", "1", isProtected = false),
                    ),
                ),
            ),
        )
        val external = FakeConflictVaultHandle(
            entries = mapOf(
                "e-1" to FakeEntry(
                    title = "GitHub External",
                    username = "alice",
                    password = "pw-ext",
                    urls = listOf("https://github.com"),
                    tags = listOf("dev", "work"),
                    notes = "local note",
                    totpUri = "otpauth://totp/ext",
                    customFields = listOf(
                        CustomFieldMeta("LastAccessTime", "2026-12-13T12:00:00Z", isProtected = false),
                        CustomFieldMeta("UsageCount", "9", isProtected = false),
                        CustomFieldMeta("ApiToken", null, isProtected = true),
                    ),
                    protectedValues = mapOf("ApiToken" to "tok-ext"),
                ),
                "e-same" to FakeEntry(
                    title = "Identical",
                    username = "bob",
                    password = "same",
                    customFields = listOf(
                        CustomFieldMeta("lastAccessTime", "200", isProtected = false),
                        CustomFieldMeta("usageCount", "7", isProtected = false),
                    ),
                ),
            ),
        )

        val conflicts = VetraConflictRecoveryHelper.extractMeaningfulConflicts(local, external)
        assertEquals(1, conflicts.size)
        val item = conflicts.single()
        assertEquals("e-1", item.entryUuid)
        assertEquals(setOf("LastAccessTime", "UsageCount"), item.ignoredPseudoConflictKeys)
        val diffByKey = item.diffs.associateBy { it.fieldKey }
        assertEquals(setOf("Title", "Password", "Tags", "otp", "ApiToken"), diffByKey.keys)
        assertFalse(diffByKey.getValue("Title").isSensitive)
        assertTrue(diffByKey.getValue("Password").isSensitive)
        assertTrue(diffByKey.getValue("otp").isSensitive)
        assertTrue(diffByKey.getValue("ApiToken").isSensitive)

        val resolved = ConflictMergeEngine.applyFieldResolutions(
            conflict = item,
            choices = mapOf(
                "Title" to ConflictResolutionChoice.KEEP_LOCAL,
                "Password" to ConflictResolutionChoice.USE_EXTERNAL,
                "Tags" to ConflictResolutionChoice.USE_EXTERNAL,
                "otp" to ConflictResolutionChoice.KEEP_LOCAL,
                "ApiToken" to ConflictResolutionChoice.USE_EXTERNAL,
            ),
        )
        val draft = VetraConflictRecoveryHelper.buildMergedEntryDraft(local.getEntryDetail("e-1"), resolved)
        assertEquals("GitHub Local", draft.title)
        assertEquals("pw-ext", String(draft.passwordUtf8!!, StandardCharsets.UTF_8))
        assertEquals(listOf("dev", "work"), draft.tags)
        assertEquals("otpauth://totp/local", String(draft.totpUriUtf8!!, StandardCharsets.UTF_8))
        assertEquals("tok-ext", String(draft.protectedCustomFieldsUtf8.getValue("ApiToken"), StandardCharsets.UTF_8))
        assertNull(draft.plainCustomFields["ApiToken"])
    }
}

private data class FakeEntry(
    val title: String,
    val username: String,
    val password: String,
    val urls: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val notes: String = "",
    val totpUri: String? = null,
    val customFields: List<CustomFieldMeta> = emptyList(),
    val protectedValues: Map<String, String> = emptyMap(),
)

private class FakeConflictVaultHandle(
    private val entries: Map<String, FakeEntry>,
) : VaultHandle {
    override fun isLocked(): Boolean = false
    override fun isReadOnlyLegacyKdbx3(): Boolean = false
    override fun lock() = Unit
    override fun dirtyRevision(): Long = 0L
    override fun exportRawCompositeKeyForKeystore(): ByteArray = ByteArray(32)
    override fun upgradeLegacyKdbx3ToKdbx4Path(outputCiphertextPath: String, kdfPreset: KdfPreset, cancelToken: VaultCancelToken) = Unit
    override fun commitKdbx4UpgradeInMemory() = Unit
    override fun encodeRekeyedKdbxToPath(outputCiphertextPath: String, newPasswordUtf8: ByteArray, newKeyfileBytes: ByteArray?, kdfPreset: KdfPreset, cancelToken: VaultCancelToken) = Unit
    override fun commitRekeyInMemory() = Unit
    override fun rollbackRekeyInMemory() = Unit
    override fun listGroups(): List<GroupSummary> = emptyList()
    override fun createGroup(parentUuid: String?, name: String, iconKey: String?): String = "g"
    override fun deleteGroup(groupUuid: String) = Unit
    override fun listEntries(groupUuid: String?, kindFilter: EntryKind?, query: String?, includeRecycleBin: Boolean): List<EntrySummary> =
        entries.map { (uuid, e) ->
            EntrySummary(uuid, "g1", EntryKind.Login, e.title, e.username, e.urls, e.tags, false, e.totpUri != null, false, false, null, 100L)
        }
    override fun matchAutofill(packageName: String?, webDomain: String?): List<EntrySummary> = emptyList()
    override fun getEntryDetail(entryUuid: String): EntryDetail {
        val e = entries.getValue(entryUuid)
        val summary = EntrySummary(entryUuid, "g1", EntryKind.Login, e.title, e.username, e.urls, e.tags, false, e.totpUri != null, false, false, null, 100L)
        return EntryDetail(summary, e.username, e.notes, e.customFields, emptyList(), emptyList(), 100L)
    }
    override fun createEntry(draft: EntryDraft): String = "new"
    override fun updateEntry(entryUuid: String, draft: EntryDraft) = Unit
    override fun moveEntry(entryUuid: String, targetGroupUuid: String) = Unit
    override fun deleteEntry(entryUuid: String, permanent: Boolean) = Unit
    override fun restoreEntry(entryUuid: String) = Unit
    override fun emptyRecycleBin() = Unit
    override fun readAttachmentToFd(entryUuid: String, name: String, targetRawFd: Int) = Unit
    override fun putAttachmentFromFd(entryUuid: String, name: String, sourceRawFd: Int) = Unit
    override fun deleteAttachment(entryUuid: String, name: String) = Unit
    override fun restoreHistoryVersion(entryUuid: String, timestampEpochSec: Long) = Unit
    override fun revealSecretUtf8(entryUuid: String, fieldKey: SecretFieldKey, customFieldName: String?): ByteArray {
        val e = entries.getValue(entryUuid)
        val v = when (fieldKey) {
            SecretFieldKey.Password -> e.password
            SecretFieldKey.TotpUri -> e.totpUri.orEmpty()
            SecretFieldKey.CustomProtected -> e.protectedValues[customFieldName].orEmpty()
            else -> ""
        }
        return v.toByteArray(StandardCharsets.UTF_8)
    }
    override fun computeOtpBatch(entryUuids: List<String>, nowEpochSec: Long, steamTimeOffsetSec: Long): List<OtpCodeSnapshot> = emptyList()
    override fun findPasskeys(rpId: String, allowCredentialIdsB64Url: List<String>): List<PasskeyMatch> = emptyList()
    override fun createPasskeyEntry(rpId: String, userName: String, userDisplayName: String, userHandle: ByteArray, clientDataHash: ByteArray, userVerified: Boolean, bindToEntryUuid: String?): PasskeyRegistrationResult = error("unused")
    override fun signPasskeyAssertion(entryUuid: String, clientDataHash: ByteArray, userVerified: Boolean): PasskeyAssertionResult = error("unused")
    override fun deletePasskey(entryUuid: String) = Unit
    override fun syncPasskeyAcceptedIds(rpId: String, userHandle: ByteArray, acceptedCredentialIdsB64Url: List<String>): Int = 0
    override fun listSteamAccounts(): List<SteamGuardMetadata> = emptyList()
    override fun importSteamMafile(payloadUtf8: ByteArray, passphraseUtf8: ByteArray?, sdaManifestJsonUtf8: ByteArray?, remark: String?): String = ""
    override fun exportSteamMafile(entryUuid: String): ByteArray = ByteArray(0)
    override fun computeSteamConfirmationHash(entryUuid: String, tag: String, timestampEpochSec: Long): String = ""
    override fun signSteamLoginApproval(entryUuid: String, challengePayload: ByteArray): ByteArray = ByteArray(0)
    override fun readSteamSessionTokens(entryUuid: String): SteamSessionTokens = SteamSessionTokens(null, null)
    override fun updateSteamSessionTokens(entryUuid: String, accessToken: SteamTokenPatch, refreshToken: SteamTokenPatch) = Unit
    override fun encodeKdbxToPath(outputCiphertextPath: String, cancelToken: VaultCancelToken) = Unit
    override fun verifyEncodedKdbxFile(candidateCiphertextPath: String, cancelToken: VaultCancelToken) = Unit
    override fun mergeKdbxFromPath(remoteCiphertextPath: String, cancelToken: VaultCancelToken): MergeReport = MergeReport(0, 0, 0, 0)
}
