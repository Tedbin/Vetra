package dev.tedbin.vetra.core.storagesaf

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ScheduledVaultBackupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun createsAtomicEncryptedBackupDeduplicatesUnchangedAndPrunesRollingRetention() = runTest {
        val backupRoot = tempFolder.newFolder("vault_backups")
        val sourceFile = File(tempFolder.root, "primary.kdbx")

        var fakeNowMs = 1_775_000_000_000L
        val engine = LocalEncryptedVaultBackupEngine(
            backupRootDir = backupRoot,
            clockEpochMs = { fakeNowMs },
        )

        // 1. Rejects non-KDBX plaintext file
        sourceFile.writeBytes("not a kdbx file".toByteArray())
        val invalid = engine.createRollingBackup("primary", sourceFile, maxRetainedBackups = 2)
        assertTrue(invalid is LocalBackupResult.Failed)

        // 2. Creates valid KDBX backup #1
        writeMockKdbx(sourceFile, byteArrayOf(1, 2, 3, 4))
        val first = engine.createRollingBackup("primary", sourceFile, maxRetainedBackups = 2)
        assertTrue(first is LocalBackupResult.Created)
        assertEquals(0, (first as LocalBackupResult.Created).prunedCount)
        assertEquals(1, engine.listBackupsNewestFirst("primary").size)

        // 3. Identical ciphertext is skipped without creating duplicate copy
        fakeNowMs += 10_000L
        val skipped = engine.createRollingBackup("primary", sourceFile, maxRetainedBackups = 2)
        assertTrue(skipped is LocalBackupResult.SkippedUnchanged)
        assertEquals(1, engine.listBackupsNewestFirst("primary").size)

        // 4. Modified ciphertext creates backup #2 and #3; retention = 2 prunes oldest
        fakeNowMs += 10_000L
        writeMockKdbx(sourceFile, byteArrayOf(5, 6, 7, 8))
        val second = engine.createRollingBackup("primary", sourceFile, maxRetainedBackups = 2)
        assertTrue(second is LocalBackupResult.Created)
        assertEquals(2, engine.listBackupsNewestFirst("primary").size)

        fakeNowMs += 10_000L
        writeMockKdbx(sourceFile, byteArrayOf(9, 10, 11, 12))
        val third = engine.createRollingBackup("primary", sourceFile, maxRetainedBackups = 2)
        assertTrue(third is LocalBackupResult.Created)
        assertEquals(1, (third as LocalBackupResult.Created).prunedCount)
        assertEquals(2, engine.listBackupsNewestFirst("primary").size)
    }

    private fun writeMockKdbx(file: File, payload: ByteArray) {
        val header = byteArrayOf(
            0x03, 0xD9.toByte(), 0xA2.toByte(), 0x9A.toByte(),
            0x67, 0xFB.toByte(), 0x4B, 0xB5.toByte(),
        )
        file.writeBytes(header + payload)
    }
}
