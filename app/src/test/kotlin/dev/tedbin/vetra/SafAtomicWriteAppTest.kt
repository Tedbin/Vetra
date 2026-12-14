package dev.tedbin.vetra

import dev.tedbin.vetra.core.storagesaf.FileBackedSafStorageEngine
import dev.tedbin.vetra.core.storagesaf.SafAtomicWriter
import dev.tedbin.vetra.core.storagesaf.SafDocumentGateway
import dev.tedbin.vetra.core.storagesaf.SafReadBackMismatchException
import dev.tedbin.vetra.core.storagesaf.SafRemoteMetadata
import dev.tedbin.vetra.core.storagesaf.SafSyncResult
import dev.tedbin.vetra.core.storagesaf.SafUploadCoordinator
import dev.tedbin.vetra.core.storagesaf.VaultBaseline
import dev.tedbin.vetra.core.storagesaf.WalRecord
import dev.tedbin.vetra.core.storagesaf.WalState
import dev.tedbin.vetra.core.storagesaf.sha256FileHex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

class SafAtomicWriteAppTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun deleteLargeAttachmentShrinksRemoteSafWithoutTrailingBytesOnRwtAndWtFallback() {
        val remoteFile = tempFolder.newFile("app_remote_vault.kdbx")
        val initialWithAttachment = ByteArray(128 * 1024) { 0xCC.toByte() }
        remoteFile.writeBytes(initialWithAttachment)

        val shrunkAfterDelete = ByteArray(2048) { i -> (i % 251).toByte() }
        val localSnapshot = tempFolder.newFile("app_shrunk_snapshot.kdbx").apply {
            writeBytes(shrunkAfterDelete)
        }

        val outcome = SafAtomicWriter.writeStreamAtomically(
            openOutputStream = { mode ->
                if (mode == "rwt") throw UnsupportedOperationException("rwt unsupported")
                val raf = RandomAccessFile(remoteFile, "rw")
                raf.seek(0L)
                object : FileOutputStream(raf.fd) {
                    override fun close() {
                        try {
                            super.close()
                        } finally {
                            raf.close()
                        }
                    }
                }
            },
            sourceFile = localSnapshot,
        )

        assertEquals("wt", outcome.modeUsed)
        assertTrue(outcome.truncatedExplicitly)
        assertEquals(shrunkAfterDelete.size.toLong(), remoteFile.length())
        assertArrayEquals(shrunkAfterDelete, remoteFile.readBytes())
        SafAtomicWriter.verifyReadBack(
            expectedByteCount = outcome.bytesWritten,
            expectedSha256Hex = outcome.sha256Hex,
            actual = SafRemoteMetadata(sha256Hex = sha256FileHex(remoteFile), byteCount = remoteFile.length()),
        )
    }

    @Test
    fun readBackMismatchThrowsSafReadBackMismatchException() {
        var threw = false
        try {
            SafAtomicWriter.verifyReadBack(
                expectedByteCount = 4096L,
                expectedSha256Hex = "abc123",
                actual = SafRemoteMetadata(sha256Hex = "abc123", byteCount = 8192L),
            )
        } catch (_: SafReadBackMismatchException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun concurrentRemoteDriftBlocksOverwriteAndPreservesLocalSnapshot() = runBlocking {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("app_drift"))
        val vaultId = "app-vault-1"
        val safUri = "content://provider/app_vault.kdbx"
        val remoteFile = tempFolder.newFile("app_remote_drift.kdbx").apply {
            writeBytes("remote-v0".toByteArray())
        }
        val h0 = sha256FileHex(remoteFile)
        storage.setActiveBaseline(VaultBaseline(vaultId, safUri, h0))

        val snap = File(storage.allocateSnapshotPath(vaultId, "tx1")).apply {
            writeBytes("local-v1".toByteArray())
        }
        storage.recordPendingWal(
            WalRecord("tx1", vaultId, safUri, snap.absolutePath, h0, WalState.PENDING_SAF_COMMIT),
        )

        remoteFile.writeBytes("external-monica-v2".toByteArray())
        val externalSha = sha256FileHex(remoteFile)

        val gateway = object : SafDocumentGateway {
            override suspend fun inspectRemote(safUri: String) =
                SafRemoteMetadata(sha256Hex = sha256FileHex(remoteFile), byteCount = remoteFile.length())

            override suspend fun copyRemoteToLocal(safUri: String, destinationPath: String) =
                throw UnsupportedOperationException()

            override suspend fun writeLocalToRemoteAndVerify(localSnapshotPath: String, safUri: String) =
                throw AssertionError("Must not overwrite drifted remote SAF file")
        }

        val result = SafUploadCoordinator(storage, gateway).uploadPendingWal(vaultId)
        assertTrue(result is SafSyncResult.ConflictPendingUnlock)
        assertEquals(externalSha, (result as SafSyncResult.ConflictPendingUnlock).observedRemoteSha256)
        assertEquals("external-monica-v2", remoteFile.readBytes().decodeToString())
    }
}
