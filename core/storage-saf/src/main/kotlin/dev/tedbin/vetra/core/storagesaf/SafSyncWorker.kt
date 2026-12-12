package dev.tedbin.vetra.core.storagesaf

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.annotation.VisibleForTesting
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-wide synchronization runtime shared between [SafSyncWorker] and foreground
 * session coordinators (`WriteCoordinator.withSafSyncLock`).
 *
 * Ensures background SAF uploads and foreground `rekeyVault` / recovery operations never
 * interleave `"wt"` writes to the same SAF document URI.
 */
object SafSyncRuntime {
    private val sharedSafSyncMutex = Mutex()
    private val runningVaults = ConcurrentHashMap.newKeySet<String>()
    private val followUpQueued = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    var eventListener: SafSyncEventListener? = null

    @VisibleForTesting
    @Volatile
    var storageEngineOverride: SafStorageEngine? = null

    @VisibleForTesting
    @Volatile
    var gatewayOverride: SafDocumentGateway? = null

    suspend fun <T> withSafSyncLock(block: suspend () -> T): T =
        sharedSafSyncMutex.withLock { block() }

    /**
     * Computes deduplicated [ExistingWorkPolicy] for [vaultId]:
     * - When no worker is actively running for [vaultId], uses [ExistingWorkPolicy.REPLACE]
     *   so rapid bursts replace any queued work without piling up chains.
     * - When a worker IS actively running, queues at most one [ExistingWorkPolicy.APPEND_OR_REPLACE]
     *   follow-up (returning `null` if one is already queued) so in-flight uploads are never
     *   cancelled and trailing writes are never dropped.
     */
    internal fun nextEnqueuePolicy(vaultId: String): ExistingWorkPolicy? {
        return if (vaultId in runningVaults) {
            if (followUpQueued.add(vaultId)) ExistingWorkPolicy.APPEND_OR_REPLACE else null
        } else {
            followUpQueued.remove(vaultId)
            ExistingWorkPolicy.REPLACE
        }
    }

    internal fun onWorkerStarted(vaultId: String) {
        runningVaults.add(vaultId)
        followUpQueued.remove(vaultId)
    }

    internal fun onWorkerFinished(vaultId: String) {
        runningVaults.remove(vaultId)
    }

    internal fun onSyncCancelled(vaultId: String) {
        followUpQueued.remove(vaultId)
    }
}

/**
 * Android ContentResolver-backed [SafDocumentGateway] using pure 64 KiB streaming I/O.
 */
class AndroidSafDocumentGateway(
    private val contentResolver: ContentResolver,
) : SafDocumentGateway {

    override suspend fun inspectRemote(safUri: String): SafRemoteMetadata = withContext(Dispatchers.IO) {
        val uri = Uri.parse(safUri)
        val lastMod = queryLastModified(uri)
        val sha = streamSha256(uri)
        SafRemoteMetadata(sha256Hex = sha, etag = null, lastModifiedEpochMs = lastMod)
    }

    override suspend fun copyRemoteToLocal(
        safUri: String,
        destinationPath: String,
    ): SafRemoteMetadata = withContext(Dispatchers.IO) {
        val uri = Uri.parse(safUri)
        val lastMod = queryLastModified(uri)
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        val destFile = File(destinationPath)
        destFile.parentFile?.mkdirs()

        val input = contentResolver.openInputStream(uri)
            ?: throw FileNotFoundException("Unable to open SAF input stream: $safUri")
        input.use { stream ->
            FileOutputStream(destFile).use { out ->
                while (true) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    out.write(buffer, 0, read)
                }
                out.flush()
                out.fd.sync()
            }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        SafRemoteMetadata(sha256Hex = sha, etag = null, lastModifiedEpochMs = lastMod)
    }

    override suspend fun writeLocalToRemoteAndVerify(
        localSnapshotPath: String,
        safUri: String,
    ): SafRemoteMetadata = withContext(Dispatchers.IO) {
        val uri = Uri.parse(safUri)
        val sourceFile = File(localSnapshotPath)
        val buffer = ByteArray(64 * 1024)
        val out = contentResolver.openOutputStream(uri, "wt")
            ?: throw FileNotFoundException("Unable to open SAF output stream: $safUri")
        out.use { stream ->
            FileInputStream(sourceFile).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    stream.write(buffer, 0, read)
                }
            }
            stream.flush()
        }
        inspectRemote(safUri)
    }

    private fun streamSha256(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        val input = contentResolver.openInputStream(uri)
            ?: throw FileNotFoundException("Unable to open SAF input stream: $uri")
        input.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun queryLastModified(uri: Uri): Long? = runCatching {
        contentResolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
        }
    }.getOrNull()
}

/**
 * WorkManager scheduler for expedited UniqueWork SAF uploads.
 */
class WorkManagerSafSyncScheduler(
    private val context: Context,
) : SafSyncScheduler {
    override fun enqueueExpeditedSync(vaultId: String) {
        val policy = SafSyncRuntime.nextEnqueuePolicy(vaultId) ?: return
        val request = OneTimeWorkRequestBuilder<SafSyncWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(Data.Builder().putString(SafSyncWorker.KEY_VAULT_ID, vaultId).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueWorkName(vaultId),
            policy,
            request,
        )
    }

    override fun cancelSync(vaultId: String) {
        SafSyncRuntime.onSyncCancelled(vaultId)
        WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(vaultId))
    }

    companion object {
        fun uniqueWorkName(vaultId: String): String = "vetra_saf_sync_$vaultId"
    }
}

/**
 * Expedited WorkManager worker that uploads pending ciphertext snapshots to remote SAF
 * under the process-wide [SafSyncRuntime.withSafSyncLock], with optimistic-locking SHA-256
 * verification, CAS commit, and sanitized terminal event dispatch.
 */
class SafSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val vaultId = inputData.getString(KEY_VAULT_ID) ?: return Result.failure()
        return SafSyncRuntime.withSafSyncLock {
            SafSyncRuntime.onWorkerStarted(vaultId)
            try {
            val storage = SafSyncRuntime.storageEngineOverride
                ?: FileBackedSafStorageEngine(applicationContext.filesDir)
            val gateway = SafSyncRuntime.gatewayOverride
                ?: AndroidSafDocumentGateway(applicationContext.contentResolver)
            val coordinator = SafUploadCoordinator(storage, gateway)

            val result = coordinator.uploadPendingWal(vaultId)
            SafSyncRuntime.eventListener?.onSyncResult(vaultId, result)
            when (result) {
                is SafSyncResult.NothingToSync,
                is SafSyncResult.Synced,
                is SafSyncResult.ConflictPendingUnlock,
                is SafSyncResult.PermissionLost,
                -> Result.success()
                is SafSyncResult.RetryableFailure -> Result.retry()
            }
            } finally {
                SafSyncRuntime.onWorkerFinished(vaultId)
            }
        }
    }

    companion object {
        const val KEY_VAULT_ID = "vault_id"
    }
}
