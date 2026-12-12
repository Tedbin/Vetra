package dev.tedbin.vetra.core.storagesaf

import androidx.work.ExistingWorkPolicy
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

class SafWalAndSyncTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `continuous write-through CAS advances tx2 expectedBaseSha256 without self-conflict or lost write`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("vetra_storage"))
        val vaultId = "vault-alpha"
        val safUri = "content://com.android.externalstorage.documents/document/primary%3Avault.kdbx"

        val remote = InMemorySafGateway()
        val initialBytes = "kdbx-v0-initial".toByteArray()
        val h0 = remote.seedRemote(safUri, initialBytes, etag = "etag-0", lastModifiedMs = 1000L)
        storage.setActiveBaseline(VaultBaseline(vaultId, safUri, h0, "etag-0", 1000L))

        // Foreground writes tx1
        val snap1 = File(storage.allocateSnapshotPath(vaultId, "tx1")).apply {
            writeBytes("kdbx-v1-tx1".toByteArray())
        }
        val h1 = sha256FileHex(snap1)
        storage.recordPendingWal(
            WalRecord(
                txId = "tx1",
                vaultId = vaultId,
                targetSafUri = safUri,
                snapshotPath = snap1.absolutePath,
                expectedBaseSha256 = h0,
                state = WalState.PENDING_SAF_COMMIT,
                expectedEtag = "etag-0",
                expectedLastModifiedEpochMs = 1000L,
            ),
        )

        // Foreground writes tx2 while tx1 is being written to SAF
        val snap2 = File(storage.allocateSnapshotPath(vaultId, "tx2")).apply {
            writeBytes("kdbx-v2-tx2".toByteArray())
        }
        val h2 = sha256FileHex(snap2)
        var injectedTx2 = false
        remote.onBeforeWrite = {
            if (!injectedTx2) {
                injectedTx2 = true
                storage.recordPendingWal(
                    WalRecord(
                        txId = "tx2",
                        vaultId = vaultId,
                        targetSafUri = safUri,
                        snapshotPath = snap2.absolutePath,
                        expectedBaseSha256 = h0, // Still references h0 when foreground wrote it
                        state = WalState.PENDING_SAF_COMMIT,
                        expectedEtag = "etag-0",
                        expectedLastModifiedEpochMs = 1000L,
                    ),
                )
            }
        }

        val coordinator = SafUploadCoordinator(storage, remote)
        val result = coordinator.uploadPendingWal(vaultId)

        assertTrue("Expected Synced, got $result", result is SafSyncResult.Synced)
        val synced = result as SafSyncResult.Synced
        assertEquals(2, synced.committedTxCount)
        assertEquals(h2, synced.newRemoteSha256)
        assertEquals("kdbx-v2-tx2", remote.readBytes(safUri).decodeToString())
        assertNull("WAL must be cleared after tx2 completes", storage.readActiveWal(vaultId))
        val finalBaseline = requireNotNull(storage.readActiveBaseline())
        assertEquals(h2, finalBaseline.baseSha256)
        assertTrue("h1 should differ from h2", h1 != h2)
    }

    @Test
    fun `offline remote modification aborts overwrite transitions to CONFLICT_PENDING_UNLOCK and preserves snapshot under GC`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("vetra_storage"))
        val vaultId = "vault-conflict"
        val safUri = "content://provider/doc/conflict.kdbx"

        val remote = InMemorySafGateway()
        val h0 = remote.seedRemote(safUri, "kdbx-v0".toByteArray(), etag = "e0", lastModifiedMs = 1000L)
        storage.setActiveBaseline(VaultBaseline(vaultId, safUri, h0, "e0", 1000L))

        val snapLocal = File(storage.allocateSnapshotPath(vaultId, "tx_local")).apply {
            writeBytes("kdbx-local-edit".toByteArray())
        }
        storage.recordPendingWal(
            WalRecord(
                txId = "tx_local",
                vaultId = vaultId,
                targetSafUri = safUri,
                snapshotPath = snapLocal.absolutePath,
                expectedBaseSha256 = h0,
                state = WalState.PENDING_SAF_COMMIT,
                expectedEtag = "e0",
                expectedLastModifiedEpochMs = 1000L,
            ),
        )

        // Another device modifies remote SAF file while phone is offline
        val remoteNewSha = remote.seedRemote(safUri, "kdbx-other-device-edit".toByteArray(), etag = "e1", lastModifiedMs = 2000L)

        val coordinator = SafUploadCoordinator(storage, remote)
        val result = coordinator.uploadPendingWal(vaultId)

        assertTrue("Expected ConflictPendingUnlock, got $result", result is SafSyncResult.ConflictPendingUnlock)
        val conflict = result as SafSyncResult.ConflictPendingUnlock
        assertEquals(remoteNewSha, conflict.observedRemoteSha256)
        assertEquals(WalState.CONFLICT_PENDING_UNLOCK, conflict.wal.state)
        // Remote file MUST NOT be overwritten
        assertEquals("kdbx-other-device-edit", remote.readBytes(safUri).decodeToString())

        // Create 15 extra snapshots to trigger snapshot GC; active WAL snapshot MUST survive
        repeat(15) { i ->
            val extra = File(storage.allocateSnapshotPath(vaultId, "extra_$i"))
            extra.writeBytes("extra-$i".toByteArray())
            extra.setLastModified(System.currentTimeMillis() + i * 1000L)
        }
        storage.pruneSnapshots(vaultId, keepRecentCount = 5)
        assertTrue("Active conflict WAL snapshot must be exempt from GC", snapLocal.isFile)
    }

    @Test
    fun `single-vault switch during in-flight upload prevents old upload from polluting new vault baseline`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("vetra_storage"))
        val vaultA = "vault-A"
        val vaultB = "vault-B"
        val uriA = "content://provider/doc/a.kdbx"
        val uriB = "content://provider/doc/b.kdbx"

        val remote = InMemorySafGateway()
        val hA0 = remote.seedRemote(uriA, "a-v0".toByteArray())
        val hB0 = remote.seedRemote(uriB, "b-v0".toByteArray())
        storage.setActiveBaseline(VaultBaseline(vaultA, uriA, hA0))

        val snapA1 = File(storage.allocateSnapshotPath(vaultA, "txA1")).apply {
            writeBytes("a-v1".toByteArray())
        }
        storage.recordPendingWal(
            WalRecord(
                txId = "txA1",
                vaultId = vaultA,
                targetSafUri = uriA,
                snapshotPath = snapA1.absolutePath,
                expectedBaseSha256 = hA0,
                state = WalState.PENDING_SAF_COMMIT,
            ),
        )

        // Simulate user force-switching to Vault B while Vault A upload is in flight
        remote.onBeforeWrite = {
            storage.setActiveBaseline(VaultBaseline(vaultB, uriB, hB0))
        }

        val coordinator = SafUploadCoordinator(storage, remote)
        val result = coordinator.uploadPendingWal(vaultA)
        assertTrue(result is SafSyncResult.Synced)

        // Active baseline must remain Vault B with hB0 (unpolluted by Vault A's hA1)
        val activeBaseline = requireNotNull(storage.readActiveBaseline())
        assertEquals(vaultB, activeBaseline.vaultId)
        assertEquals(hB0, activeBaseline.baseSha256)
    }

    @Test
    fun `permission lost distinguishes cross-profile private space SecurityException and deleted FileNotFoundException`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("vetra_storage"))
        val vaultId = "vault-perm"
        val safUri = "content://provider/doc/private.kdbx"
        val snap = File(storage.allocateSnapshotPath(vaultId, "tx1")).apply {
            writeBytes("data".toByteArray())
        }
        storage.recordPendingWal(
            WalRecord(
                txId = "tx1",
                vaultId = vaultId,
                targetSafUri = safUri,
                snapshotPath = snap.absolutePath,
                expectedBaseSha256 = "base",
                state = WalState.PENDING_SAF_COMMIT,
            ),
        )

        val secGateway = object : SafDocumentGateway {
            override suspend fun inspectRemote(safUri: String): SafRemoteMetadata {
                throw SecurityException("Permission Denial: cross-user profile access denied")
            }
            override suspend fun copyRemoteToLocal(safUri: String, destinationPath: String): SafRemoteMetadata =
                throw UnsupportedOperationException()
            override suspend fun writeLocalToRemoteAndVerify(localSnapshotPath: String, safUri: String): SafRemoteMetadata =
                throw UnsupportedOperationException()
        }
        val secResult = SafUploadCoordinator(storage, secGateway).uploadPendingWal(vaultId)
        assertTrue(secResult is SafSyncResult.PermissionLost)
        assertTrue((secResult as SafSyncResult.PermissionLost).isCrossProfileOrPrivateSpace)
        assertNotNull("WAL must remain intact on permission loss", storage.readActiveWal(vaultId))

        val fnfGateway = object : SafDocumentGateway {
            override suspend fun inspectRemote(safUri: String): SafRemoteMetadata {
                throw FileNotFoundException("Document deleted remotely")
            }
            override suspend fun copyRemoteToLocal(safUri: String, destinationPath: String): SafRemoteMetadata =
                throw UnsupportedOperationException()
            override suspend fun writeLocalToRemoteAndVerify(localSnapshotPath: String, safUri: String): SafRemoteMetadata =
                throw UnsupportedOperationException()
        }
        val fnfResult = SafUploadCoordinator(storage, fnfGateway).uploadPendingWal(vaultId)
        assertTrue(fnfResult is SafSyncResult.PermissionLost)
        assertFalse((fnfResult as SafSyncResult.PermissionLost).isCrossProfileOrPrivateSpace)
    }

    @Test
    fun `recordPendingWalFromCurrentState eliminates TOCTOU across instances and preserves CONFLICT_PENDING_UNLOCK`() = runTest {
        val dir = tempFolder.newFolder("shared_mutex_storage")
        // Two distinct FileBackedSafStorageEngine instances pointing at the same baseDir
        // must share the process-wide per-directory metadataMutex.
        val engineA = FileBackedSafStorageEngine(dir)
        val engineB = FileBackedSafStorageEngine(dir)
        val vaultId = "vault-toctou"
        val safUri = "content://provider/doc/toctou.kdbx"

        engineA.setActiveBaseline(VaultBaseline(vaultId, safUri, "sha-v0", "etag-0", 1000L))
        val snap1 = File(engineA.allocateSnapshotPath(vaultId, "tx1")).apply { writeBytes("v1".toByteArray()) }
        val wal1 = engineA.recordPendingWalFromCurrentState("tx1", vaultId, safUri, snap1.absolutePath)
        assertEquals("sha-v0", wal1.expectedBaseSha256)
        assertEquals("etag-0", wal1.expectedEtag)

        // Worker (engineB) marks tx1 as CONFLICT_PENDING_UNLOCK
        engineB.markConflictPendingUnlock(vaultId, "tx1")
        assertEquals(WalState.CONFLICT_PENDING_UNLOCK, engineA.readActiveWal(vaultId)?.state)

        // Subsequent foreground write MUST NOT silently downgrade CONFLICT_PENDING_UNLOCK
        val snap2 = File(engineA.allocateSnapshotPath(vaultId, "tx2")).apply { writeBytes("v2".toByteArray()) }
        var rejected = false
        try {
            engineA.recordPendingWalFromCurrentState("tx2", vaultId, safUri, snap2.absolutePath)
        } catch (_: IllegalStateException) {
            rejected = true
        }
        assertTrue("Expected CONFLICT_PENDING_UNLOCK downgrade to be rejected", rejected)
        assertEquals(WalState.CONFLICT_PENDING_UNLOCK, engineB.readActiveWal(vaultId)?.state)
    }

    @Test
    fun `write phase FileNotFoundException maps to PermissionLost instead of RetryableFailure`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("write_fnf_storage"))
        val vaultId = "vault-write-fnf"
        val safUri = "content://provider/doc/deleted_mid_upload.kdbx"
        val snap = File(storage.allocateSnapshotPath(vaultId, "tx1")).apply { writeBytes("payload".toByteArray()) }
        storage.recordPendingWal(
            WalRecord("tx1", vaultId, safUri, snap.absolutePath, "base-sha", WalState.PENDING_SAF_COMMIT),
        )

        val gateway = object : SafDocumentGateway {
            override suspend fun inspectRemote(safUri: String): SafRemoteMetadata =
                SafRemoteMetadata(sha256Hex = "base-sha")
            override suspend fun copyRemoteToLocal(safUri: String, destinationPath: String): SafRemoteMetadata =
                throw UnsupportedOperationException()
            override suspend fun writeLocalToRemoteAndVerify(localSnapshotPath: String, safUri: String): SafRemoteMetadata {
                throw FileNotFoundException("SAF document removed before write")
            }
        }
        val result = SafUploadCoordinator(storage, gateway).uploadPendingWal(vaultId)
        assertTrue("Expected PermissionLost, got $result", result is SafSyncResult.PermissionLost)
        assertFalse((result as SafSyncResult.PermissionLost).isCrossProfileOrPrivateSpace)
    }

    @Test
    fun sweepStagingDirectoryExemptsActiveAndExplicitStagingPaths() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder())
        val activePath = storage.allocateStagingPath("unlock_active")
        File(activePath).writeBytes("active-staging".toByteArray())
        val orphanFile = File(File(activePath).parentFile, "stale_orphan.kdbx")
        orphanFile.writeBytes("stale".toByteArray())

        storage.sweepStagingDirectory()
        assertTrue("Active staging path must survive sweep", File(activePath).isFile)
        assertFalse("Orphan staging file must be deleted by sweep", orphanFile.exists())

        storage.releaseStagingPath(activePath)
        assertFalse("Released staging path should be deleted", File(activePath).exists())
    }

    @Test
    fun safSyncRuntimeDeduplicatesEnqueuePolicyWhileWorkerRunning() {
        val v = "vault_dedup_test"
        try {
            assertEquals(ExistingWorkPolicy.REPLACE, SafSyncRuntime.nextEnqueuePolicy(v))
            SafSyncRuntime.onWorkerStarted(v)
            assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, SafSyncRuntime.nextEnqueuePolicy(v))
            assertEquals(null, SafSyncRuntime.nextEnqueuePolicy(v))
            SafSyncRuntime.onWorkerFinished(v)
            assertEquals(ExistingWorkPolicy.REPLACE, SafSyncRuntime.nextEnqueuePolicy(v))
        } finally {
            SafSyncRuntime.onWorkerFinished(v)
            SafSyncRuntime.onSyncCancelled(v)
        }
    }
}

private class InMemorySafGateway : SafDocumentGateway {
    private data class RemoteDoc(
        val bytes: ByteArray,
        val sha256Hex: String,
        val etag: String?,
        val lastModifiedMs: Long?,
    )

    private val docs = mutableMapOf<String, RemoteDoc>()
    private var versionCounter = 0
    var onBeforeWrite: (suspend () -> Unit)? = null

    fun seedRemote(
        uri: String,
        bytes: ByteArray,
        etag: String? = null,
        lastModifiedMs: Long? = null,
    ): String {
        val tmp = File.createTempFile("seed_", ".bin")
        try {
            tmp.writeBytes(bytes)
            val sha = sha256FileHex(tmp)
            docs[uri] = RemoteDoc(bytes.copyOf(), sha, etag, lastModifiedMs)
            return sha
        } finally {
            tmp.delete()
        }
    }

    fun readBytes(uri: String): ByteArray = requireNotNull(docs[uri]).bytes

    override suspend fun inspectRemote(safUri: String): SafRemoteMetadata {
        val doc = docs[safUri] ?: throw FileNotFoundException(safUri)
        return SafRemoteMetadata(
            sha256Hex = doc.sha256Hex,
            etag = doc.etag,
            lastModifiedEpochMs = doc.lastModifiedMs,
        )
    }

    override suspend fun copyRemoteToLocal(safUri: String, destinationPath: String): SafRemoteMetadata {
        val doc = docs[safUri] ?: throw FileNotFoundException(safUri)
        File(destinationPath).writeBytes(doc.bytes)
        return inspectRemote(safUri)
    }

    override suspend fun writeLocalToRemoteAndVerify(localSnapshotPath: String, safUri: String): SafRemoteMetadata {
        onBeforeWrite?.invoke()
        val bytes = File(localSnapshotPath).readBytes()
        versionCounter += 1
        val newEtag = "etag-written-$versionCounter"
        val newLastMod = 2000L + versionCounter * 1000L
        seedRemote(safUri, bytes, etag = newEtag, lastModifiedMs = newLastMod)
        return inspectRemote(safUri)
    }
}
