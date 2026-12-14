package dev.tedbin.vetra.core.storagesaf

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

class SafAtomicWriteTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `shrinking file after deleting large attachment uses rwt and leaves zero trailing dirty bytes`() {
        val remoteTarget = tempFolder.newFile("remote_vault_rwt.kdbx")
        val initialLarge = ByteArray(256 * 1024) { 0xAA.toByte() }
        remoteTarget.writeBytes(initialLarge)

        val smallPayload = ByteArray(4096) { i -> (i and 0xFF).toByte() }
        val localSource = tempFolder.newFile("local_small_rwt.kdbx").apply { writeBytes(smallPayload) }

        val requestedModes = mutableListOf<String>()
        val outcome = SafAtomicWriter.writeStreamAtomically(
            openOutputStream = { mode ->
                requestedModes += mode
                val raf = RandomAccessFile(remoteTarget, "rw")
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
            sourceFile = localSource,
            targetDescription = "content://provider/rwt.kdbx",
        )

        assertEquals(listOf("rwt"), requestedModes)
        assertEquals("rwt", outcome.modeUsed)
        assertEquals(smallPayload.size.toLong(), outcome.bytesWritten)
        assertTrue(outcome.truncatedExplicitly)
        assertTrue(outcome.fsynced)
        assertEquals(smallPayload.size.toLong(), remoteTarget.length())
        assertArrayEquals(smallPayload, remoteTarget.readBytes())

        val actualMeta = SafRemoteMetadata(
            sha256Hex = sha256FileHex(remoteTarget),
            byteCount = remoteTarget.length(),
        )
        SafAtomicWriter.verifyReadBack(outcome.bytesWritten, outcome.sha256Hex, actualMeta)
    }

    @Test
    fun `rwt unsupported falls back to wt with explicit FileChannel truncate eliminating trailing dirty bytes`() {
        val exceptions = listOf(
            UnsupportedOperationException("Provider does not support rwt"),
            SecurityException("Mode rwt denied by provider"),
            IllegalArgumentException("Invalid mode rwt"),
        )
        for ((idx, rwtError) in exceptions.withIndex()) {
            val remoteTarget = tempFolder.newFile("remote_fallback_$idx.kdbx")
            remoteTarget.writeBytes(ByteArray(192 * 1024) { 0x5A.toByte() })

            val shrunkPayload = ByteArray(3072) { i -> ((i * 7) and 0xFF).toByte() }
            val localSource = tempFolder.newFile("local_shrunk_$idx.kdbx").apply { writeBytes(shrunkPayload) }

            val requestedModes = mutableListOf<String>()
            val outcome = SafAtomicWriter.writeStreamAtomically(
                openOutputStream = { mode ->
                    requestedModes += mode
                    if (mode == "rwt") throw rwtError
                    val raf = RandomAccessFile(remoteTarget, "rw")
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
                sourceFile = localSource,
                targetDescription = "content://provider/fallback_$idx.kdbx",
            )

            assertEquals(listOf("rwt", "wt"), requestedModes)
            assertEquals("wt", outcome.modeUsed)
            assertEquals(shrunkPayload.size.toLong(), outcome.bytesWritten)
            assertTrue("Must explicitly truncate on wt fallback", outcome.truncatedExplicitly)
            assertTrue("Must fsync on wt fallback", outcome.fsynced)
            assertEquals(
                "Target file must shrink to exact payload size with zero trailing dirty bytes",
                shrunkPayload.size.toLong(),
                remoteTarget.length(),
            )
            assertArrayEquals(shrunkPayload, remoteTarget.readBytes())
            assertEquals(outcome.sha256Hex, sha256FileHex(remoteTarget))
        }
    }

    @Test
    fun `genuine permission loss propagates SecurityException when both rwt and wt fail`() {
        val localSource = tempFolder.newFile("perm_src.kdbx").apply { writeBytes("payload".toByteArray()) }
        var threwSecurity = false
        try {
            SafAtomicWriter.writeStreamAtomically(
                openOutputStream = { _ -> throw SecurityException("Permission Denial: cross-user access") },
                sourceFile = localSource,
            )
        } catch (_: SecurityException) {
            threwSecurity = true
        }
        assertTrue("SecurityException must propagate when both rwt and wt are denied", threwSecurity)
    }

    @Test
    fun `read-back byte count or digest mismatch fails upload and preserves rolling backup`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("readback_mismatch"))
        val vaultId = "vault-mismatch"
        val safUri = "content://provider/doc/mismatch.kdbx"
        val snap = File(storage.allocateSnapshotPath(vaultId, "tx1")).apply {
            writeBytes("valid-local-snapshot-bytes".toByteArray())
        }
        val expectedSha = sha256FileHex(snap)
        storage.recordPendingWal(
            WalRecord("tx1", vaultId, safUri, snap.absolutePath, "base-sha", WalState.PENDING_SAF_COMMIT),
        )

        val corruptingGateway = object : SafDocumentGateway {
            override suspend fun inspectRemote(safUri: String): SafRemoteMetadata =
                SafRemoteMetadata(sha256Hex = "base-sha", byteCount = 100L)

            override suspend fun copyRemoteToLocal(safUri: String, destinationPath: String): SafRemoteMetadata =
                throw UnsupportedOperationException()

            override suspend fun writeLocalToRemoteAndVerify(
                localSnapshotPath: String,
                safUri: String,
            ): SafRemoteMetadata {
                return SafRemoteMetadata(sha256Hex = expectedSha, byteCount = snap.length() + 4096L)
            }
        }

        val result = SafUploadCoordinator(storage, corruptingGateway).uploadPendingWal(vaultId)
        assertTrue("Expected RetryableFailure on byte-count mismatch, got $result", result is SafSyncResult.RetryableFailure)
        assertNotNull("WAL must be preserved on read-back mismatch", storage.readActiveWal(vaultId))

        val backups = storage.listRollingBackups(vaultId)
        assertEquals("Rolling disaster-recovery backup must be preserved", 1, backups.size)
        assertArrayEquals(snap.readBytes(), backups.first().readBytes())
    }

    @Test
    fun `rolling disaster-recovery backups retain 3 to 7 most recent copies and prune oldest`() = runTest {
        val storage = FileBackedSafStorageEngine(tempFolder.newFolder("rolling_backups"))
        val vaultId = "vault-rolling"

        for (i in 1..10) {
            val f = tempFolder.newFile("snap_$i.kdbx").apply { writeBytes("payload-$i".toByteArray()) }
            storage.saveRollingBackup(vaultId, f)
        }
        val keptDefault = storage.listRollingBackups(vaultId)
        assertEquals(DEFAULT_ROLLING_BACKUP_COUNT, keptDefault.size)
        assertEquals("payload-10", keptDefault.first().readBytes().decodeToString())
        assertEquals("payload-6", keptDefault.last().readBytes().decodeToString())

        storage.pruneRollingBackups(vaultId, maxBackups = 1)
        assertEquals(MIN_ROLLING_BACKUP_COUNT, storage.listRollingBackups(vaultId).size)

        for (i in 11..20) {
            val f = tempFolder.newFile("snap_$i.kdbx").apply { writeBytes("payload-$i".toByteArray()) }
            storage.saveRollingBackup(vaultId, f, maxBackups = 12)
        }
        val keptMax = storage.listRollingBackups(vaultId)
        assertEquals(MAX_ROLLING_BACKUP_COUNT, keptMax.size)
        assertEquals("payload-20", keptMax.first().readBytes().decodeToString())
    }

    @Test
    fun `verifyKdbx4HeaderStructure validates KDBX 4 magic and rejects truncated or legacy files`() {
        val validKdbx4 = tempFolder.newFile("valid_kdbx4.kdbx").apply {
            val bytes = ByteArray(64)
            bytes[0] = 0x03; bytes[1] = 0xD9.toByte(); bytes[2] = 0xA2.toByte(); bytes[3] = 0x9A.toByte()
            bytes[4] = 0x67; bytes[5] = 0xFB.toByte(); bytes[6] = 0x4B; bytes[7] = 0xB5.toByte()
            bytes[8] = 0x01; bytes[9] = 0x00
            bytes[10] = 0x04; bytes[11] = 0x00
            writeBytes(bytes)
        }
        assertTrue(SafAtomicWriter.verifyKdbx4HeaderStructure(validKdbx4))

        val truncated = tempFolder.newFile("truncated.kdbx").apply { writeBytes(ByteArray(10)) }
        assertFalse(SafAtomicWriter.verifyKdbx4HeaderStructure(truncated))

        val kdbx3 = tempFolder.newFile("legacy_kdbx3.kdbx").apply {
            val bytes = ByteArray(64)
            bytes[0] = 0x03; bytes[1] = 0xD9.toByte(); bytes[2] = 0xA2.toByte(); bytes[3] = 0x9A.toByte()
            bytes[4] = 0x67; bytes[5] = 0xFB.toByte(); bytes[6] = 0x4B; bytes[7] = 0xB5.toByte()
            bytes[10] = 0x03; bytes[11] = 0x00
            writeBytes(bytes)
        }
        assertFalse(SafAtomicWriter.verifyKdbx4HeaderStructure(kdbx3))
    }
}
