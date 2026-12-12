package dev.tedbin.vetra.core.session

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
import dev.tedbin.vetra.core.vaultapi.VaultCancelToken
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VetraSessionTest {

    private fun testController(
        coordinator: WriteCoordinator = WriteCoordinator(),
    ): VaultSessionController {
        val factory = object : UnlockedVaultGraph.Factory {
            override fun create(vaultHandle: VaultHandle): UnlockedVaultGraph =
                object : UnlockedVaultGraph {
                    override val vaultHandle: VaultHandle = vaultHandle
                }
        }
        return VaultSessionController(factory, coordinator)
    }

    @Test
    fun `attachUnlocked replaces and locks previous handle atomically`() {
        val controller = testController()
        val first = RecordingVaultHandle()
        val second = RecordingVaultHandle()

        val g1 = controller.attachUnlocked(first)
        assertSame(first, g1.vaultHandle)
        assertFalse(first.isLocked())

        val g2 = controller.attachUnlocked(second)
        assertSame(second, g2.vaultHandle)
        assertSame(g2, controller.session.value)
        assertTrue(first.isLocked())
        assertTrue(first.closed)
        assertFalse(second.isLocked())
    }

    @Test
    fun `detachUiSessionImmediate clears StateFlow synchronously and returns handle`() {
        val controller = testController()
        val handle = RecordingVaultHandle()
        controller.attachUnlocked(handle)

        val detached = controller.detachUiSessionImmediate()
        assertNull(controller.session.value)
        assertSame(handle, detached)
        assertFalse(handle.isLocked())
    }

    @Test
    fun `drainAndLock still locks native handle if coroutine is cancelled while awaiting drain`() = runTest {
        val coordinator = WriteCoordinator()
        val controller = testController(coordinator)
        val handle = RecordingVaultHandle()

        val writeStarted = CompletableDeferred<Unit>()
        val releaseWrite = CompletableDeferred<Unit>()
        val writerJob = launch {
            coordinator.withLocalWriteLock {
                writeStarted.complete(Unit)
                releaseWrite.await()
            }
        }
        writeStarted.await()

        val lockJob = launch {
            controller.drainAndLock(handle, timeoutMs = 10_000L, closeHandle = true)
        }
        testScheduler.runCurrent()
        assertFalse(handle.isLocked())

        // Cancel the lockJob while it is suspended waiting for localWriteMutex
        lockJob.cancel()
        lockJob.join()

        assertTrue("Handle must be locked even when drainAndLock is cancelled", handle.isLocked())
        assertTrue("Handle must be closed when closeHandle=true", handle.closed)

        releaseWrite.complete(Unit)
        writerJob.join()
    }

    @Test
    fun `WriteCoordinator localWriteMutex and safSyncMutex do not block each other`() = runTest {
        val coordinator = WriteCoordinator()
        val safStarted = CompletableDeferred<Unit>()
        val releaseSaf = CompletableDeferred<Unit>()

        val safJob = launch {
            coordinator.withSafSyncLock {
                safStarted.complete(Unit)
                releaseSaf.await()
            }
        }
        safStarted.await()

        val localResult = coordinator.withLocalWriteLock { "local-fast-commit" }
        assertEquals("local-fast-commit", localResult)

        releaseSaf.complete(Unit)
        safJob.join()
    }

    @Test
    fun `awaitLocalWritesDrained returns false when timeout expires`() = runTest {
        val coordinator = WriteCoordinator()
        val writeStarted = CompletableDeferred<Unit>()
        val releaseWrite = CompletableDeferred<Unit>()

        val writerJob = launch {
            coordinator.withLocalWriteLock {
                writeStarted.complete(Unit)
                releaseWrite.await()
            }
        }
        writeStarted.await()

        val drained = coordinator.awaitLocalWritesDrained(timeoutMs = 50L)
        assertFalse(drained)

        releaseWrite.complete(Unit)
        writerJob.join()

        assertTrue(coordinator.awaitLocalWritesDrained(timeoutMs = 50L))
    }
}

internal open class StubVaultHandle : VaultHandle {
    private var locked = false
    var closed = false
        private set

    override fun isLocked(): Boolean = locked
    override fun isReadOnlyLegacyKdbx3(): Boolean = false
    override fun lock() {
        locked = true
    }
    override fun close() {
        closed = true
    }
    override fun dirtyRevision(): Long = 0L
    override fun exportRawCompositeKeyForKeystore(): ByteArray = ByteArray(32)
    override fun upgradeLegacyKdbx3ToKdbx4Path(
        outputCiphertextPath: String,
        kdfPreset: KdfPreset,
        cancelToken: VaultCancelToken,
    ) = Unit
    override fun commitKdbx4UpgradeInMemory() = Unit
    override fun encodeRekeyedKdbxToPath(
        outputCiphertextPath: String,
        newPasswordUtf8: ByteArray,
        newKeyfileBytes: ByteArray?,
        kdfPreset: KdfPreset,
        cancelToken: VaultCancelToken,
    ) = Unit
    override fun commitRekeyInMemory() = Unit
    override fun rollbackRekeyInMemory() = Unit
    override fun listGroups(): List<GroupSummary> = emptyList()
    override fun createGroup(parentUuid: String?, name: String, iconKey: String?): String = "group-1"
    override fun deleteGroup(groupUuid: String) = Unit
    override fun listEntries(
        groupUuid: String?,
        kindFilter: EntryKind?,
        query: String?,
        includeRecycleBin: Boolean,
    ): List<EntrySummary> = emptyList()
    override fun matchAutofill(packageName: String?, webDomain: String?): List<EntrySummary> = emptyList()
    override fun getEntryDetail(entryUuid: String): EntryDetail =
        throw UnsupportedOperationException("Not used in stub")
    override fun createEntry(draft: EntryDraft): String = "entry-1"
    override fun updateEntry(entryUuid: String, draft: EntryDraft) = Unit
    override fun moveEntry(entryUuid: String, targetGroupUuid: String) = Unit
    override fun deleteEntry(entryUuid: String, permanent: Boolean) = Unit
    override fun restoreEntry(entryUuid: String) = Unit
    override fun emptyRecycleBin() = Unit
    override fun readAttachmentToFd(entryUuid: String, name: String, targetRawFd: Int) = Unit
    override fun putAttachmentFromFd(entryUuid: String, name: String, sourceRawFd: Int) = Unit
    override fun deleteAttachment(entryUuid: String, name: String) = Unit
    override fun restoreHistoryVersion(entryUuid: String, timestampEpochSec: Long) = Unit
    override fun revealSecretUtf8(
        entryUuid: String,
        fieldKey: SecretFieldKey,
        customFieldName: String?,
    ): ByteArray = ByteArray(0)
    override fun computeOtpBatch(
        entryUuids: List<String>,
        nowEpochSec: Long,
        steamTimeOffsetSec: Long,
    ): List<OtpCodeSnapshot> = emptyList()
    override fun findPasskeys(rpId: String, allowCredentialIdsB64Url: List<String>): List<PasskeyMatch> = emptyList()
    override fun createPasskeyEntry(
        rpId: String,
        userName: String,
        userDisplayName: String,
        userHandle: ByteArray,
        clientDataHash: ByteArray,
        userVerified: Boolean,
        bindToEntryUuid: String?,
    ): PasskeyRegistrationResult = throw UnsupportedOperationException("Not used in stub")
    override fun signPasskeyAssertion(
        entryUuid: String,
        clientDataHash: ByteArray,
        userVerified: Boolean,
    ): PasskeyAssertionResult = throw UnsupportedOperationException("Not used in stub")
    override fun deletePasskey(entryUuid: String) = Unit
    override fun syncPasskeyAcceptedIds(
        rpId: String,
        userHandle: ByteArray,
        acceptedCredentialIdsB64Url: List<String>,
    ): Int = 0
    override fun listSteamAccounts(): List<SteamGuardMetadata> = emptyList()
    override fun importSteamMafile(
        payloadUtf8: ByteArray,
        passphraseUtf8: ByteArray?,
        sdaManifestJsonUtf8: ByteArray?,
        remark: String?,
    ): String = "steam-1"
    override fun exportSteamMafile(entryUuid: String): ByteArray = ByteArray(0)
    override fun computeSteamConfirmationHash(
        entryUuid: String,
        tag: String,
        alignedSteamTimeSec: Long,
    ): String = ""
    override fun signSteamLoginApproval(entryUuid: String, challengePayload: ByteArray): ByteArray = ByteArray(0)
    override fun readSteamSessionTokens(entryUuid: String): SteamSessionTokens =
        SteamSessionTokens(null, null)
    override fun updateSteamSessionTokens(
        entryUuid: String,
        accessToken: SteamTokenPatch,
        refreshToken: SteamTokenPatch,
    ) = Unit
    override fun encodeKdbxToPath(outputCiphertextPath: String, cancelToken: VaultCancelToken) = Unit
    override fun verifyEncodedKdbxFile(candidateCiphertextPath: String, cancelToken: VaultCancelToken) = Unit
    override fun mergeKdbxFromPath(remoteCiphertextPath: String, cancelToken: VaultCancelToken): MergeReport =
        MergeReport(0, 0, 0, 0)
}

private class RecordingVaultHandle : StubVaultHandle()
