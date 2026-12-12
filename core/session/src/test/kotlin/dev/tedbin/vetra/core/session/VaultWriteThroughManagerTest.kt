package dev.tedbin.vetra.core.session

import dev.tedbin.vetra.core.model.KdbxHeaderInfo
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.model.MergeReport
import dev.tedbin.vetra.core.model.VaultErrorCode
import dev.tedbin.vetra.core.model.VaultException
import dev.tedbin.vetra.core.storagesaf.FileBackedSafStorageEngine
import dev.tedbin.vetra.core.storagesaf.SafDocumentGateway
import dev.tedbin.vetra.core.storagesaf.SafRemoteMetadata
import dev.tedbin.vetra.core.storagesaf.SafSyncScheduler
import dev.tedbin.vetra.core.storagesaf.VaultBaseline
import dev.tedbin.vetra.core.storagesaf.WalRecord
import dev.tedbin.vetra.core.storagesaf.WalState
import dev.tedbin.vetra.core.storagesaf.sha256FileHex
import dev.tedbin.vetra.core.vaultapi.VaultCancelToken
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileNotFoundException

class VaultWriteThroughManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `foreground write-through under localWriteMutex does not block on slow safSyncMutex`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("wt_storage"))
        val gateway = FakeSessionSafGateway()
        val scheduler = RecordingSyncScheduler()
        val coordinator = WriteCoordinator()
        val engine = FakeSessionVaultEngine()
        val manager = VaultWriteThroughManager(engine, coordinator, storage, gateway, scheduler)

        val vaultId = "vault-1"
        val safUri = "content://provider/vault.kdbx"
        val h0 = gateway.seed(safUri, "remote-v0".toByteArray())
        storage.setActiveBaseline(VaultBaseline(vaultId, safUri, h0))

        val safStarted = CompletableDeferred<Unit>()
        val releaseSaf = CompletableDeferred<Unit>()
        val safJob = launch {
            coordinator.withSafSyncLock {
                safStarted.complete(Unit)
                releaseSaf.await()
            }
        }
        safStarted.await()

        val handle = FakeSessionVaultHandle("local-v1")
        val (returned, wal) = manager.commitLocalMutation(
            vaultId = vaultId,
            targetSafUri = safUri,
            handle = handle,
            cancelToken = engine.newCancelToken(),
        ) {
            "mutated-ok"
        }

        assertEquals("mutated-ok", returned)
        assertEquals(WalState.PENDING_SAF_COMMIT, wal.state)
        assertEquals(h0, wal.expectedBaseSha256)
        assertTrue(File(wal.snapshotPath).isFile)
        assertEquals(listOf(vaultId), scheduler.enqueuedVaultIds)

        releaseSaf.complete(Unit)
        safJob.join()
    }

    @Test
    fun `WAL-first unlock merges CONFLICT_PENDING_UNLOCK and creates new PENDING_SAF_COMMIT WAL`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("merge_storage"))
        val gateway = FakeSessionSafGateway()
        val scheduler = RecordingSyncScheduler()
        val coordinator = WriteCoordinator()
        val engine = FakeSessionVaultEngine(mergeResult = MergeReport(addedEntries = 2, updatedEntries = 1, deletedEntries = 0, conflictedEntriesPreservedInHistory = 1))
        val manager = VaultWriteThroughManager(engine, coordinator, storage, gateway, scheduler)

        val vaultId = "vault-merge"
        val safUri = "content://provider/merge.kdbx"
        val remoteNewSha = gateway.seed(safUri, "remote-other-device".toByteArray(), etag = "e-remote")

        val conflictSnap = File(storage.allocateSnapshotPath(vaultId, "tx_conflict")).apply {
            writeBytes("local-unsynced-changes".toByteArray())
        }
        storage.recordPendingWal(
            WalRecord(
                txId = "tx_conflict",
                vaultId = vaultId,
                targetSafUri = safUri,
                snapshotPath = conflictSnap.absolutePath,
                expectedBaseSha256 = "old-base",
                state = WalState.PENDING_SAF_COMMIT,
            ),
        )
        storage.markConflictPendingUnlock(vaultId, "tx_conflict")

        val outcome = manager.unlockVault(
            vaultId = vaultId,
            targetSafUri = safUri,
            passwordUtf8 = "master".toByteArray(),
            cancelToken = engine.newCancelToken(),
        )

        assertTrue("Expected UnlockedWithConflictMerged, got $outcome", outcome is UnlockOutcome.UnlockedWithConflictMerged)
        val merged = outcome as UnlockOutcome.UnlockedWithConflictMerged
        assertEquals(2, merged.mergeReport.addedEntries)
        assertEquals(1, merged.mergeReport.conflictedEntriesPreservedInHistory)
        assertEquals(WalState.PENDING_SAF_COMMIT, merged.newPendingWal.state)
        assertEquals(remoteNewSha, merged.newPendingWal.expectedBaseSha256)
        assertEquals("e-remote", merged.newPendingWal.expectedEtag)
        assertEquals(listOf(vaultId), scheduler.enqueuedVaultIds)
    }

    @Test
    fun `torn-write CorruptedKdbx on conflict unlock offers recovery and overwrites remote from intact WAL`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("torn_storage"))
        val gateway = FakeSessionSafGateway()
        val scheduler = RecordingSyncScheduler()
        val coordinator = WriteCoordinator()
        val engine = FakeSessionVaultEngine(failMergeWithCorrupted = true)
        val manager = VaultWriteThroughManager(engine, coordinator, storage, gateway, scheduler)

        val vaultId = "vault-torn"
        val safUri = "content://provider/torn.kdbx"
        storage.setActiveBaseline(VaultBaseline(vaultId, safUri, "old-base"))
        gateway.seed(safUri, "CORRUPTED_TRUNCATED_BYTES".toByteArray())

        val intactSnap = File(storage.allocateSnapshotPath(vaultId, "tx_intact")).apply {
            writeBytes("INTACT_LOCAL_WAL_CIPHERTEXT".toByteArray())
        }
        val intactSha = sha256FileHex(intactSnap)
        storage.recordPendingWal(
            WalRecord(
                txId = "tx_intact",
                vaultId = vaultId,
                targetSafUri = safUri,
                snapshotPath = intactSnap.absolutePath,
                expectedBaseSha256 = "old-base",
                state = WalState.PENDING_SAF_COMMIT,
            ),
        )
        storage.markConflictPendingUnlock(vaultId, "tx_intact")

        val outcome = manager.unlockVault(
            vaultId = vaultId,
            targetSafUri = safUri,
            passwordUtf8 = "master".toByteArray(),
            cancelToken = engine.newCancelToken(),
        )
        assertTrue(
            "Expected RemoteCorruptedRecoveryAvailable, got $outcome",
            outcome is UnlockOutcome.RemoteCorruptedRecoveryAvailable,
        )

        // User taps one-click recovery
        val recovered = manager.overwriteCorruptedRemoteWithWal(vaultId)
        assertEquals(intactSha, recovered.sha256Hex)
        assertEquals("INTACT_LOCAL_WAL_CIPHERTEXT", gateway.readBytes(safUri).decodeToString())
        assertNull("WAL should be cleared after recovery", storage.readActiveWal(vaultId))
        assertEquals(intactSha, storage.readActiveBaseline()?.baseSha256)
    }

    @Test
    fun `rekeyVault commits atomically on success and rolls back in memory on remote failure`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("rekey_storage"))
        val gateway = FakeSessionSafGateway()
        val scheduler = RecordingSyncScheduler()
        val coordinator = WriteCoordinator()
        val engine = FakeSessionVaultEngine()
        val manager = VaultWriteThroughManager(engine, coordinator, storage, gateway, scheduler)

        val vaultId = "vault-rekey"
        val safUri = "content://provider/rekey.kdbx"
        val h0 = gateway.seed(safUri, "old-key-kdbx".toByteArray())
        storage.setActiveBaseline(VaultBaseline(vaultId, safUri, h0))

        // Failure case: remote write fails -> rollbackRekeyInMemory must be invoked
        gateway.failWrites = true
        val failingHandle = FakeSessionVaultHandle("new-key-kdbx")
        var biometricCleared = false
        var threw = false
        try {
            manager.rekeyVault(
                vaultId = vaultId,
                targetSafUri = safUri,
                handle = failingHandle,
                newPasswordUtf8 = "new-pw".toByteArray(),
                newKeyfileBytes = null,
                kdfPreset = KdfPreset.Argon2idBalanced,
                cancelToken = engine.newCancelToken(),
                onRekeyCommitted = { biometricCleared = true },
            )
        } catch (_: Exception) {
            threw = true
        }
        assertTrue(threw)
        assertTrue("Must rollback in-memory key on write failure", failingHandle.rekeyRolledBack)
        assertFalse("Must not commit in-memory key on write failure", failingHandle.rekeyCommitted)
        assertFalse("Must not clear biometric binding on failure", biometricCleared)

        // Success case: pre-existing old-key snapshot is wiped, keeping only the 1 new-key baseline
        val oldSnap = File(storage.allocateSnapshotPath(vaultId, "old_snap")).apply {
            writeBytes("old-key-snapshot".toByteArray())
        }
        gateway.failWrites = false
        val okHandle = FakeSessionVaultHandle("rekeyed-ciphertext")
        val written = manager.rekeyVault(
            vaultId = vaultId,
            targetSafUri = safUri,
            handle = okHandle,
            newPasswordUtf8 = "new-pw".toByteArray(),
            newKeyfileBytes = null,
            kdfPreset = KdfPreset.Argon2idHigh,
            cancelToken = engine.newCancelToken(),
            onRekeyCommitted = { biometricCleared = true },
        )
        assertTrue(okHandle.rekeyCommitted)
        assertFalse(okHandle.rekeyRolledBack)
        assertTrue(biometricCleared)
        assertEquals("rekeyed-ciphertext", gateway.readBytes(safUri).decodeToString())
        assertEquals(written.sha256Hex, storage.readActiveBaseline()?.baseSha256)
        assertFalse("Old-key snapshot must be deleted after rekey", oldSnap.exists())
    }

    @Test
    fun `prepareSwitchVault blocks on active WAL unless forced and clears old baseline on force`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("switch_storage"))
        val gateway = FakeSessionSafGateway()
        val scheduler = RecordingSyncScheduler()
        val coordinator = WriteCoordinator()
        val engine = FakeSessionVaultEngine()
        val manager = VaultWriteThroughManager(engine, coordinator, storage, gateway, scheduler)

        val vaultId = "vault-old"
        val safUri = "content://provider/old.kdbx"
        storage.setActiveBaseline(VaultBaseline(vaultId, safUri, "sha-old"))
        val snap = File(storage.allocateSnapshotPath(vaultId, "tx1")).apply { writeBytes("x".toByteArray()) }
        storage.recordPendingWal(
            WalRecord("tx1", vaultId, safUri, snap.absolutePath, "sha-old", WalState.PENDING_SAF_COMMIT),
        )

        val blocked = manager.prepareSwitchVault(vaultId, force = false)
        assertTrue(blocked is SwitchVaultDecision.BlockedByActiveWal)
        assertNotNull(storage.readActiveBaseline())

        var bioCleared = false
        val forced = manager.prepareSwitchVault(vaultId, force = true) { bioCleared = true }
        assertEquals(SwitchVaultDecision.ReadyToSwitch, forced)
        assertTrue(bioCleared)
        assertEquals(listOf(vaultId), scheduler.cancelledVaultIds)
        assertNull(storage.readActiveBaseline())
    }

    @Test
    fun `unlockVault locks and closes opened handle when conflict merge fails`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("leak_storage"))
        val gateway = FakeSessionSafGateway()
        val scheduler = RecordingSyncScheduler()
        val coordinator = WriteCoordinator()
        val engine = FakeSessionVaultEngine(failMergeWithIo = true)
        val manager = VaultWriteThroughManager(engine, coordinator, storage, gateway, scheduler)

        val vaultId = "vault-leak-guard"
        val safUri = "content://provider/leak.kdbx"
        gateway.seed(safUri, "remote-bytes".toByteArray())
        val snap = File(storage.allocateSnapshotPath(vaultId, "tx_c")).apply { writeBytes("local".toByteArray()) }
        storage.recordPendingWal(WalRecord("tx_c", vaultId, safUri, snap.absolutePath, "old", WalState.PENDING_SAF_COMMIT))
        storage.markConflictPendingUnlock(vaultId, "tx_c")

        var threw = false
        try {
            manager.unlockVault(vaultId, safUri, "pw".toByteArray(), engine.newCancelToken())
        } catch (_: VaultException) {
            threw = true
        }
        assertTrue(threw)
        val opened = requireNotNull(engine.lastOpenedHandle)
        assertTrue("Opened handle must be locked on post-open failure", opened.handleLocked)
        assertTrue("Opened handle must be closed on post-open failure", opened.handleClosed)
    }

    @Test
    fun `rekeyVault aborts before remote write on verify failure and does not rollback after commitRekeyInMemory`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("rekey_verify_storage"))
        val gateway = FakeSessionSafGateway()
        val scheduler = RecordingSyncScheduler()
        val coordinator = WriteCoordinator()

        val vaultId = "vault-rekey-guard"
        val safUri = "content://provider/rekey_guard.kdbx"
        val h0 = gateway.seed(safUri, "original-remote".toByteArray())
        storage.setActiveBaseline(VaultBaseline(vaultId, safUri, h0))

        // 1) Pre-write verification fails -> remote must stay untouched and memory rolled back
        val badVerifyEngine = FakeSessionVaultEngine(verifyPasswordResult = false)
        val badManager = VaultWriteThroughManager(badVerifyEngine, coordinator, storage, gateway, scheduler)
        val handle1 = FakeSessionVaultHandle("bad-rekey-payload")
        var verifyThrew = false
        try {
            badManager.rekeyVault(
                vaultId, safUri, handle1, "new-pw".toByteArray(), null,
                KdfPreset.Argon2idBalanced, badVerifyEngine.newCancelToken(),
            )
        } catch (ve: VaultException) {
            verifyThrew = ve.code == VaultErrorCode.CryptoFailure
        }
        assertTrue("Expected CryptoFailure when pre-write verify fails", verifyThrew)
        assertTrue(handle1.rekeyRolledBack)
        assertFalse(handle1.rekeyCommitted)
        assertEquals("original-remote", gateway.readBytes(safUri).decodeToString())

        // 2) Post-commit onRekeyCommitted throws -> must NOT rollback in-memory key
        val okEngine = FakeSessionVaultEngine(verifyPasswordResult = true)
        val okManager = VaultWriteThroughManager(okEngine, coordinator, storage, gateway, scheduler)
        val handle2 = FakeSessionVaultHandle("committed-rekey-payload")
        var callbackThrew = false
        try {
            okManager.rekeyVault(
                vaultId, safUri, handle2, "new-pw".toByteArray(), null,
                KdfPreset.Argon2idBalanced, okEngine.newCancelToken(),
                onRekeyCommitted = { throw IllegalStateException("Keystore transiently unavailable") },
            )
        } catch (_: IllegalStateException) {
            callbackThrew = true
        }
        assertTrue(callbackThrew)
        assertTrue(handle2.rekeyCommitted)
        assertFalse("Must NOT rollback memory after commitRekeyInMemory succeeded", handle2.rekeyRolledBack)
    }

    @Test
    fun `overwriteCorruptedRemoteWithWal uses CAS to preserve concurrent tx2 and re-enqueue sync`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("recover_cas_storage"))
        val gateway = FakeSessionSafGateway()
        val scheduler = RecordingSyncScheduler()
        val coordinator = WriteCoordinator()
        val engine = FakeSessionVaultEngine()
        val manager = VaultWriteThroughManager(engine, coordinator, storage, gateway, scheduler)

        val vaultId = "vault-recover-cas"
        val safUri = "content://provider/recover_cas.kdbx"
        storage.setActiveBaseline(VaultBaseline(vaultId, safUri, "old-base"))
        gateway.seed(safUri, "CORRUPTED".toByteArray())

        val snap1 = File(storage.allocateSnapshotPath(vaultId, "tx1")).apply { writeBytes("INTACT_TX1".toByteArray()) }
        val sha1 = sha256FileHex(snap1)
        storage.recordPendingWal(WalRecord("tx1", vaultId, safUri, snap1.absolutePath, "old-base", WalState.PENDING_SAF_COMMIT))
        storage.markConflictPendingUnlock(vaultId, "tx1")

        // Simulate concurrent foreground tx2 arriving while tx1 recovery write is in flight
        val snap2 = File(storage.allocateSnapshotPath(vaultId, "tx2")).apply { writeBytes("NEWER_TX2".toByteArray()) }
        gateway.onBeforeWrite = {
            storage.recordPendingWal(WalRecord("tx2", vaultId, safUri, snap2.absolutePath, "old-base", WalState.PENDING_SAF_COMMIT))
        }

        val written = manager.overwriteCorruptedRemoteWithWal(vaultId)
        assertEquals(sha1, written.sha256Hex)
        val remainingWal = requireNotNull(storage.readActiveWal(vaultId))
        assertEquals("tx2", remainingWal.txId)
        assertEquals("tx2 expectedBaseSha256 must advance to tx1's written SHA", sha1, remainingWal.expectedBaseSha256)
        assertEquals(listOf(vaultId), scheduler.enqueuedVaultIds)
    }
}

private class RecordingSyncScheduler : SafSyncScheduler {
    val enqueuedVaultIds = mutableListOf<String>()
    val cancelledVaultIds = mutableListOf<String>()

    override fun enqueueExpeditedSync(vaultId: String) {
        enqueuedVaultIds += vaultId
    }

    override fun cancelSync(vaultId: String) {
        cancelledVaultIds += vaultId
    }
}

private class FakeSessionSafGateway : SafDocumentGateway {
    private data class Doc(val bytes: ByteArray, val sha: String, val etag: String?, val lastMod: Long?)
    private val map = mutableMapOf<String, Doc>()
    var failWrites = false
    var onBeforeWrite: (suspend () -> Unit)? = null

    fun seed(uri: String, bytes: ByteArray, etag: String? = null, lastMod: Long? = null): String {
        val f = File.createTempFile("sess_seed_", ".bin")
        try {
            f.writeBytes(bytes)
            val sha = sha256FileHex(f)
            map[uri] = Doc(bytes.copyOf(), sha, etag, lastMod)
            return sha
        } finally {
            f.delete()
        }
    }

    fun readBytes(uri: String): ByteArray = requireNotNull(map[uri]).bytes

    override suspend fun inspectRemote(safUri: String): SafRemoteMetadata {
        val doc = map[safUri] ?: throw FileNotFoundException(safUri)
        return SafRemoteMetadata(doc.sha, doc.etag, doc.lastMod)
    }

    override suspend fun copyRemoteToLocal(safUri: String, destinationPath: String): SafRemoteMetadata {
        val doc = map[safUri] ?: throw FileNotFoundException(safUri)
        File(destinationPath).writeBytes(doc.bytes)
        return inspectRemote(safUri)
    }

    override suspend fun writeLocalToRemoteAndVerify(localSnapshotPath: String, safUri: String): SafRemoteMetadata {
        onBeforeWrite?.invoke()
        if (failWrites) throw VaultException(VaultErrorCode.IoFailure, "simulated remote write failure")
        val bytes = File(localSnapshotPath).readBytes()
        seed(safUri, bytes, etag = "written-etag", lastMod = 9999L)
        return inspectRemote(safUri)
    }
}

private class FakeSessionVaultEngine(
    private val mergeResult: MergeReport = MergeReport(0, 0, 0, 0),
    private val failMergeWithCorrupted: Boolean = false,
    private val failMergeWithIo: Boolean = false,
    private val verifyPasswordResult: Boolean = true,
) : VaultEngine {
    var lastOpenedHandle: FakeSessionVaultHandle? = null
    override fun newCancelToken(): VaultCancelToken = object : VaultCancelToken {
        override fun cancel() = Unit
        override fun isCancelled(): Boolean = false
    }

    override fun inspectKdbxHeader(ciphertextKdbxPath: String): KdbxHeaderInfo =
        KdbxHeaderInfo(4, 1, 32L * 1024 * 1024, 3, 2)

    override fun createEmptyKdbxToPath(
        outputCiphertextPath: String,
        vaultName: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray?,
        kdfPreset: KdfPreset,
    ): VaultHandle = FakeSessionVaultHandle("empty", mergeResult, failMergeWithCorrupted)

    override fun openKdbxFromPath(
        ciphertextKdbxPath: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray?,
    ): VaultHandle = FakeSessionVaultHandle("merged-payload", mergeResult, failMergeWithCorrupted, failMergeWithIo).also {
        lastOpenedHandle = it
    }

    override fun openKdbxWithCompositeKeyFromPath(
        ciphertextKdbxPath: String,
        rawCompositeKey: ByteArray,
        cancelToken: VaultCancelToken,
    ): VaultHandle = FakeSessionVaultHandle("bio-payload", mergeResult, failMergeWithCorrupted)

    override fun verifyKdbxPasswordFromPath(
        ciphertextKdbxPath: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray?,
    ): Boolean = verifyPasswordResult
}

private class FakeSessionVaultHandle(
    private val encodedPayload: String,
    private val mergeResult: MergeReport = MergeReport(0, 0, 0, 0),
    private val failMergeWithCorrupted: Boolean = false,
    private val failMergeWithIo: Boolean = false,
) : StubVaultHandle() {
    var rekeyCommitted = false
    var rekeyRolledBack = false
    var handleLocked = false
    var handleClosed = false

    override fun lock() {
        handleLocked = true
    }

    override fun close() {
        handleClosed = true
    }

    override fun encodeKdbxToPath(outputCiphertextPath: String, cancelToken: VaultCancelToken) {
        File(outputCiphertextPath).writeBytes(encodedPayload.toByteArray())
    }

    override fun encodeRekeyedKdbxToPath(
        outputCiphertextPath: String,
        newPasswordUtf8: ByteArray,
        newKeyfileBytes: ByteArray?,
        kdfPreset: KdfPreset,
        cancelToken: VaultCancelToken,
    ) {
        File(outputCiphertextPath).writeBytes(encodedPayload.toByteArray())
    }

    override fun commitRekeyInMemory() {
        rekeyCommitted = true
    }

    override fun rollbackRekeyInMemory() {
        rekeyRolledBack = true
    }

    override fun mergeKdbxFromPath(remoteCiphertextPath: String, cancelToken: VaultCancelToken): MergeReport {
        if (failMergeWithCorrupted) {
            throw VaultException(VaultErrorCode.CorruptedKdbx, "truncated remote")
        }
        if (failMergeWithIo) {
            throw VaultException(VaultErrorCode.IoFailure, "simulated merge failure")
        }
        return mergeResult
    }
}
