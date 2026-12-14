package dev.tedbin.vetra.core.storagesaf

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Configuration for local encrypted rolling KDBX backups.
 */
data class ScheduledVaultBackupConfig(
    val vaultId: String,
    val intervalHours: Long,
    val maxRetainedBackups: Int = DEFAULT_MAX_RETAINED_BACKUPS,
    val requireCharging: Boolean = false,
) {
    init {
        require(vaultId.isNotBlank()) { "vaultId must not be blank" }
        require(intervalHours >= MIN_INTERVAL_HOURS) { "intervalHours must be >= $MIN_INTERVAL_HOURS" }
        require(maxRetainedBackups in 1..MAX_RETAINED_BACKUPS) {
            "maxRetainedBackups must be in 1..$MAX_RETAINED_BACKUPS"
        }
    }

    companion object {
        const val MIN_INTERVAL_HOURS: Long = 1L
        const val DEFAULT_MAX_RETAINED_BACKUPS: Int = 7
        const val MAX_RETAINED_BACKUPS: Int = 30
    }
}

sealed interface LocalBackupResult {
    data class Created(
        val backupFile: File,
        val sha256Hex: String,
        val byteCount: Long,
        val prunedCount: Int,
    ) : LocalBackupResult

    data class SkippedUnchanged(
        val latestBackupFile: File,
        val sha256Hex: String,
    ) : LocalBackupResult

    data class Failed(
        val reason: String,
    ) : LocalBackupResult
}

/**
 * Pure local encrypted KDBX backup engine with atomic temp+fsync+rename writes,
 * KDBX magic-header verification, SHA-256 deduplication, and rolling retention pruning.
 *
 * Security invariant: copies ONLY already-encrypted `.kdbx` ciphertext snapshots;
 * never touches or serializes vault plaintext.
 */
class LocalEncryptedVaultBackupEngine(
    private val backupRootDir: File,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun createRollingBackup(
        vaultId: String,
        sourceCiphertextFile: File,
        maxRetainedBackups: Int = ScheduledVaultBackupConfig.DEFAULT_MAX_RETAINED_BACKUPS,
    ): LocalBackupResult = withContext(Dispatchers.IO) {
        if (!sourceCiphertextFile.isFile || sourceCiphertextFile.length() < KDBX_MAGIC_HEADER.size) {
            return@withContext LocalBackupResult.Failed("Source encrypted KDBX snapshot is missing or empty")
        }
        if (!hasValidKdbxMagic(sourceCiphertextFile)) {
            return@withContext LocalBackupResult.Failed("Source file is not a valid encrypted KDBX container")
        }

        val safeVaultId = sanitizeVaultId(vaultId)
        val vaultBackupDir = File(backupRootDir, safeVaultId).apply { mkdirs() }
        val (sourceSha, sourceBytes) = computeSha256AndSize(sourceCiphertextFile)

        // Skip duplicate backup if newest existing backup already has identical SHA-256
        val existingBackups = listBackupsNewestFirst(vaultBackupDir)
        val newest = existingBackups.firstOrNull()
        if (newest != null && newest.length() == sourceBytes) {
            val (newestSha, _) = computeSha256AndSize(newest)
            if (newestSha == sourceSha) {
                return@withContext LocalBackupResult.SkippedUnchanged(newest, sourceSha)
            }
        }

        val timestamp = formatUtcTimestamp(clockEpochMs())
        val shortSha = sourceSha.take(8)
        val targetFile = File(vaultBackupDir, "${safeVaultId}_${timestamp}_${shortSha}.kdbx")
        val tempFile = File(vaultBackupDir, ".${targetFile.name}.tmp")

        try {
            copyAtomicallyWithFsync(sourceCiphertextFile, tempFile)
            val (writtenSha, writtenBytes) = computeSha256AndSize(tempFile)
            if (writtenSha != sourceSha || writtenBytes != sourceBytes) {
                tempFile.delete()
                return@withContext LocalBackupResult.Failed("Backup integrity verification mismatch")
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.delete()
                return@withContext LocalBackupResult.Failed("Atomic rename failed for local backup")
            }
            val pruned = pruneOldBackups(
                vaultBackupDir = vaultBackupDir,
                maxRetained = maxRetainedBackups.coerceIn(1, ScheduledVaultBackupConfig.MAX_RETAINED_BACKUPS),
            )
            LocalBackupResult.Created(
                backupFile = targetFile,
                sha256Hex = writtenSha,
                byteCount = writtenBytes,
                prunedCount = pruned,
            )
        } catch (err: Exception) {
            tempFile.delete()
            LocalBackupResult.Failed(err.message ?: "Local backup failed")
        }
    }

    fun listBackupsNewestFirst(vaultId: String): List<File> {
        val dir = File(backupRootDir, sanitizeVaultId(vaultId))
        return listBackupsNewestFirst(dir)
    }

    private fun listBackupsNewestFirst(vaultBackupDir: File): List<File> {
        if (!vaultBackupDir.isDirectory) return emptyList()
        return vaultBackupDir
            .listFiles { f -> f.isFile && f.name.endsWith(".kdbx") && !f.name.startsWith(".") }
            ?.sortedWith(compareByDescending<File> { it.name }.thenByDescending { it.lastModified() })
            ?: emptyList()
    }

    private fun pruneOldBackups(vaultBackupDir: File, maxRetained: Int): Int {
        val ordered = listBackupsNewestFirst(vaultBackupDir)
        if (ordered.size <= maxRetained) return 0
        var pruned = 0
        for (obsolete in ordered.drop(maxRetained)) {
            if (obsolete.delete()) {
                pruned += 1
            }
        }
        return pruned
    }

    private fun hasValidKdbxMagic(file: File): Boolean {
        val header = ByteArray(KDBX_MAGIC_HEADER.size)
        FileInputStream(file).use { input ->
            if (input.read(header) != header.size) return false
        }
        return header.contentEquals(KDBX_MAGIC_HEADER)
    }

    private fun copyAtomicallyWithFsync(source: File, tempDest: File) {
        val buffer = ByteArray(64 * 1024)
        FileInputStream(source).use { input ->
            FileOutputStream(tempDest).use { out ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                }
                out.flush()
                out.fd.sync()
            }
        }
    }

    private fun computeSha256AndSize(file: File): Pair<String, Long> {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                total += read
            }
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        return hex to total
    }

    private fun sanitizeVaultId(vaultId: String): String =
        vaultId.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "default" }

    private fun formatUtcTimestamp(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(epochMs))
    }

    companion object {
        // KeePass KDBX 3.x/4.x 8-byte signature: 0x9AA2D903 + 0xB54BFB67 (little-endian)
        private val KDBX_MAGIC_HEADER = byteArrayOf(
            0x03, 0xD9.toByte(), 0xA2.toByte(), 0x9A.toByte(),
            0x67, 0xFB.toByte(), 0x4B, 0xB5.toByte(),
        )
    }
}

/**
 * WorkManager scheduler for periodic local encrypted vault backups.
 */
class WorkManagerVaultBackupScheduler(
    private val context: Context,
) {
    fun schedule(config: ScheduledVaultBackupConfig) {
        val constraints = Constraints.Builder()
            .setRequiresCharging(config.requireCharging)
            .setRequiresStorageNotLow(true)
            .build()
        val data = Data.Builder()
            .putString(ScheduledVaultBackupWorker.KEY_VAULT_ID, config.vaultId)
            .putInt(ScheduledVaultBackupWorker.KEY_MAX_RETAINED, config.maxRetainedBackups)
            .build()
        val request = PeriodicWorkRequestBuilder<ScheduledVaultBackupWorker>(
            config.intervalHours,
            TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .setInputData(data)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            uniqueWorkName(config.vaultId),
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun cancel(vaultId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(vaultId))
    }

    companion object {
        fun uniqueWorkName(vaultId: String): String = "vetra_local_backup_$vaultId"
    }
}

/**
 * Periodic WorkManager worker that creates rolling local encrypted KDBX backups under
 * [SafSyncRuntime.withSafSyncLock] to guarantee snapshot consistency.
 */
class ScheduledVaultBackupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val vaultId = inputData.getString(KEY_VAULT_ID) ?: return Result.failure()
        val maxRetained = inputData.getInt(
            KEY_MAX_RETAINED,
            ScheduledVaultBackupConfig.DEFAULT_MAX_RETAINED_BACKUPS,
        )
        return SafSyncRuntime.withSafSyncLock {
            val sourceFile = sourceFileResolverOverride?.invoke(vaultId)
                ?: File(File(applicationContext.filesDir, "vaults"), "$vaultId.kdbx")
            val engine = backupEngineOverride
                ?: LocalEncryptedVaultBackupEngine(File(applicationContext.filesDir, "vault_backups"))
            when (engine.createRollingBackup(vaultId, sourceFile, maxRetained)) {
                is LocalBackupResult.Created,
                is LocalBackupResult.SkippedUnchanged,
                -> Result.success()
                is LocalBackupResult.Failed -> Result.retry()
            }
        }
    }

    companion object {
        const val KEY_VAULT_ID = "vault_id"
        const val KEY_MAX_RETAINED = "max_retained"

        @VisibleForTesting
        @Volatile
        var backupEngineOverride: LocalEncryptedVaultBackupEngine? = null

        @VisibleForTesting
        @Volatile
        var sourceFileResolverOverride: ((String) -> File)? = null
    }
}
