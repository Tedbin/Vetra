package dev.tedbin.vetra

import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.tedbin.vetra.core.model.MergeReport
import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.VetraPreferencesStore
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.core.session.WriteCoordinator
import dev.tedbin.vetra.core.storagesaf.AndroidSafDocumentGateway
import dev.tedbin.vetra.core.storagesaf.FileBackedSafStorageEngine
import dev.tedbin.vetra.core.storagesaf.SafAtomicWriter
import dev.tedbin.vetra.core.storagesaf.SafSyncResult
import dev.tedbin.vetra.core.storagesaf.SafSyncRuntime
import dev.tedbin.vetra.core.storagesaf.SafUploadCoordinator
import dev.tedbin.vetra.core.storagesaf.VaultBaseline
import dev.tedbin.vetra.core.storagesaf.WalRecord
import dev.tedbin.vetra.core.storagesaf.WalState
import dev.tedbin.vetra.core.storagesaf.WorkManagerSafSyncScheduler
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.UUID

data class SafConflictBanner(
    val vaultId: String,
    val boundSafUri: String,
    val reason: String,
)

enum class SafConflictResolution {
    BIDIRECTIONAL_MERGE,
    KEEP_LOCAL_OVERWRITE_REMOTE,
    KEEP_REMOTE_OVERWRITE_LOCAL,
}

data class UnlockSourcePlan(
    val fileToOpen: File,
    val pendingWal: WalRecord?,
    val remoteConflictDetected: Boolean,
)

/**
 * Coordinates SAF CAS WAL priority unlock, remote ETag/SHA-256 drift detection,
 * cross-app immediate flush mode (M5-T2), rolling disaster-recovery backups,
 * and bidirectional lossless KDBX conflict resolution.
 */
class VetraSyncCoordinator(
    private val appContext: Context,
    private val vaultEngine: VaultEngine,
    private val writeCoordinator: WriteCoordinator,
    private val prefsStore: VetraPreferencesStore,
    private val diagnosticLog: SanitizedDiagnosticLog,
) {
    val safStorageEngine = FileBackedSafStorageEngine(appContext.filesDir)
    internal val safGateway = AndroidSafDocumentGateway(appContext.contentResolver)
    private val safUploadCoordinator = SafUploadCoordinator(safStorageEngine, safGateway)

    private val _activeConflict = MutableStateFlow<SafConflictBanner?>(null)
    val activeConflict: StateFlow<SafConflictBanner?> = _activeConflict.asStateFlow()

    private val _immediateFlushEnabled = MutableStateFlow(false)
    val immediateFlushEnabled: StateFlow<Boolean> = _immediateFlushEnabled.asStateFlow()

    fun setImmediateFlushMode(enabled: Boolean) {
        _immediateFlushEnabled.value = enabled
        diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Cross-app immediate flush mode set to $enabled")
    }

    fun clearConflictBanner() {
        _activeConflict.value = null
    }

    suspend fun prepareUnlockSource(
        vaultId: String,
        boundSafUri: String?,
        localFile: File,
    ): UnlockSourcePlan = withContext(Dispatchers.IO) {
        SafSyncRuntime.withSafSyncLock {
            val pendingWal = safStorageEngine.readActiveWal(vaultId)
            val walSnapshot = pendingWal?.snapshotPath?.let(::File)?.takeIf { it.isFile }

            if (pendingWal != null && walSnapshot != null) {
                var remoteConflict = pendingWal.state == WalState.CONFLICT_PENDING_UNLOCK
                if (!boundSafUri.isNullOrBlank() && !remoteConflict) {
                    val baseline = safStorageEngine.readActiveBaseline()?.takeIf { it.vaultId == vaultId }
                    val remoteMeta = runCatching { safGateway.inspectRemote(boundSafUri) }.getOrNull()
                    if (baseline != null && remoteMeta != null && isRemoteDrifted(baseline, remoteMeta.sha256Hex, remoteMeta.etag, remoteMeta.lastModifiedEpochMs)) {
                        remoteConflict = true
                    }
                }
                if (remoteConflict && !boundSafUri.isNullOrBlank()) {
                    _activeConflict.value = SafConflictBanner(
                        vaultId = vaultId,
                        boundSafUri = boundSafUri,
                        reason = "Remote SAF file changed while local WAL edits were pending.",
                    )
                } else {
                    _activeConflict.value = null
                }
                diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Unlocking from pending WAL snapshot (conflict=$remoteConflict)")
                return@withSafSyncLock UnlockSourcePlan(
                    fileToOpen = walSnapshot,
                    pendingWal = pendingWal,
                    remoteConflictDetected = remoteConflict,
                )
            }

            if (!boundSafUri.isNullOrBlank()) {
                val baseline = safStorageEngine.readActiveBaseline()?.takeIf { it.vaultId == vaultId }
                val remoteMeta = runCatching { safGateway.inspectRemote(boundSafUri) }.getOrNull()
                val needsPull = !localFile.isFile ||
                    (baseline != null && remoteMeta != null && isRemoteDrifted(baseline, remoteMeta.sha256Hex, remoteMeta.etag, remoteMeta.lastModifiedEpochMs))
                if (needsPull) {
                    val tmpFile = File(localFile.parentFile, "${localFile.name}.download.tmp")
                    runCatching {
                        val pulled = safGateway.copyRemoteToLocal(boundSafUri, tmpFile.absolutePath)
                        replaceFileAtomically(tmpFile, localFile)
                        safStorageEngine.setActiveBaseline(
                            VaultBaseline(vaultId, boundSafUri, pulled.sha256Hex, pulled.etag, pulled.lastModifiedEpochMs),
                        )
                    }.onFailure {
                        tmpFile.delete()
                        if (!localFile.isFile) throw it
                    }
                }
            }

            _activeConflict.value = null
            UnlockSourcePlan(
                fileToOpen = localFile,
                pendingWal = pendingWal,
                remoteConflictDetected = false,
            )
        }
    }

    suspend fun bindExternalSafVault(
        uri: Uri,
        vaultFileForId: (String) -> File,
        displayName: String,
    ): String = withContext(Dispatchers.IO) {
        SafSyncRuntime.withSafSyncLock {
            val prevPrefs = prefsStore.read()
            if (safStorageEngine.readActiveWal(prevPrefs.activeVaultId) != null) {
                diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Switching vault while previous vault has pending WAL")
            }
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { appContext.contentResolver.takePersistableUriPermission(uri, flags) }
            val vaultId = "saf_${uri.toString().hashCode().toUInt().toString(16)}"
            val targetFile = vaultFileForId(vaultId)
            val tmpFile = File(targetFile.parentFile, "${targetFile.name}.download.tmp")
            val remoteMeta = try {
                val meta = safGateway.copyRemoteToLocal(uri.toString(), tmpFile.absolutePath)
                replaceFileAtomically(tmpFile, targetFile)
                meta
            } catch (t: Throwable) {
                tmpFile.delete()
                throw t
            }
            safStorageEngine.setActiveBaseline(
                VaultBaseline(vaultId, uri.toString(), remoteMeta.sha256Hex, remoteMeta.etag, remoteMeta.lastModifiedEpochMs),
            )
            prefsStore.bindVault(vaultId = vaultId, safUri = uri.toString(), displayName = displayName)
            _activeConflict.value = null
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Bound external SAF vault: $displayName")
            displayName
        }
    }

    /**
     * Records a durable local WAL snapshot (+ rolling backup) and enqueues WorkManager expedited sync.
     * NEVER invokes [retrySafSync] here so callers holding `localWriteLock` or `safSyncMutex`
     * cannot trigger AB-BA or self-reentrancy deadlocks.
     */
    suspend fun enqueueSafWalIfBound(prefs: VetraSecurityPreferences, localFile: File) {
        val boundSaf = prefs.boundSafUri ?: return
        val txId = "tx_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val snapshotPath = safStorageEngine.allocateSnapshotPath(prefs.activeVaultId, txId)
        val snapshotFile = File(snapshotPath)
        localFile.copyTo(snapshotFile, overwrite = true)
        SafAtomicWriter.fsyncFile(snapshotFile)
        safStorageEngine.saveRollingBackup(prefs.activeVaultId, snapshotFile)
        safStorageEngine.recordPendingWalFromCurrentState(
            txId = txId,
            vaultId = prefs.activeVaultId,
            targetSafUri = boundSaf,
            snapshotPath = snapshotPath,
        )
        WorkManagerSafSyncScheduler(appContext).enqueueExpeditedSync(prefs.activeVaultId)
    }

    /**
     * Flushes pending WAL directly to SAF when cross-app immediate flush mode is enabled.
     * Callers MUST invoke this ONLY after releasing `localWriteLock` and while NOT holding `safSyncMutex`.
     */
    suspend fun flushImmediateIfEnabled(
        vaultId: String = prefsStore.read().activeVaultId,
    ): SafSyncResult? {
        if (!_immediateFlushEnabled.value) return null
        return runCatching { retrySafSync(vaultId) }.getOrNull()
    }

    suspend fun retrySafSync(vaultId: String = prefsStore.read().activeVaultId): SafSyncResult =
        withContext(Dispatchers.IO) {
            val res = SafSyncRuntime.withSafSyncLock {
                safUploadCoordinator.uploadPendingWal(vaultId)
            }
            if (res is SafSyncResult.Synced || res is SafSyncResult.NothingToSync) {
                _activeConflict.value = null
            } else if (res is SafSyncResult.ConflictPendingUnlock) {
                val boundSaf = prefsStore.read().boundSafUri ?: ""
                _activeConflict.value = SafConflictBanner(
                    vaultId = vaultId,
                    boundSafUri = boundSaf,
                    reason = "Remote SAF file diverged; resolve conflict using bidirectional merge or overwrite.",
                )
            }
            res
        }

    suspend fun readWalStatus(vaultId: String = prefsStore.read().activeVaultId): WalRecord? =
        withContext(Dispatchers.IO) { safStorageEngine.readActiveWal(vaultId) }

    suspend fun resolveConflict(
        strategy: SafConflictResolution,
        handle: VaultHandle?,
        localFile: File,
        onRequireRelock: suspend () -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        val prefs = prefsStore.read()
        val boundSaf = prefs.boundSafUri
            ?: return@withContext Result.failure(IllegalStateException("No SAF vault bound"))
        runCatching {
            SafSyncRuntime.withSafSyncLock {
                when (strategy) {
                    SafConflictResolution.BIDIRECTIONAL_MERGE -> {
                        val active = handle ?: error("Unlock vault before running bidirectional merge")
                        require(!active.isLocked()) { "Vault is locked" }
                        val report: MergeReport = writeCoordinator.withLocalWriteLock {
                            val remoteTmp = File(localFile.parentFile, "${localFile.name}.remote_merge.tmp")
                            val mergedTmp = File(localFile.parentFile, "${localFile.name}.merged.tmp")
                            try {
                                safGateway.copyRemoteToLocal(boundSaf, remoteTmp.absolutePath)
                                val mergeReport = vaultEngine.newCancelToken().use { token ->
                                    val r = active.mergeKdbxFromPath(remoteTmp.absolutePath, token)
                                    active.encodeKdbxToPath(mergedTmp.absolutePath, token)
                                    SafAtomicWriter.fsyncFile(mergedTmp)
                                    active.verifyEncodedKdbxFile(mergedTmp.absolutePath, token)
                                    r
                                }
                                try {
                                    uploadVerifiedAndCommitBaseline(prefs.activeVaultId, boundSaf, mergedTmp, localFile)
                                } catch (uploadErr: Throwable) {
                                    replaceFileAtomically(mergedTmp, localFile)
                                    enqueueSafWalIfBound(prefs, localFile)
                                    throw uploadErr
                                }
                                mergeReport
                            } finally {
                                remoteTmp.delete()
                                mergedTmp.delete()
                            }
                        }
                        _activeConflict.value = null
                        diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Bidirectional SAF merge completed")
                        "Merged (+${report.addedEntries} added, ${report.updatedEntries} updated, ${report.conflictedEntriesPreservedInHistory} preserved in history)"
                    }
                    SafConflictResolution.KEEP_LOCAL_OVERWRITE_REMOTE -> {
                        val active = handle ?: error("Unlock vault before overwriting remote")
                        require(!active.isLocked()) { "Vault is locked" }
                        writeCoordinator.withLocalWriteLock {
                            val localTmp = File(localFile.parentFile, "${localFile.name}.overwrite.tmp")
                            try {
                                vaultEngine.newCancelToken().use { token ->
                                    active.encodeKdbxToPath(localTmp.absolutePath, token)
                                    SafAtomicWriter.fsyncFile(localTmp)
                                    active.verifyEncodedKdbxFile(localTmp.absolutePath, token)
                                }
                                uploadVerifiedAndCommitBaseline(prefs.activeVaultId, boundSaf, localTmp, localFile)
                            } finally {
                                localTmp.delete()
                            }
                        }
                        _activeConflict.value = null
                        diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Overwrote remote SAF vault with local snapshot")
                        "Local vault uploaded and remote overwritten"
                    }
                    SafConflictResolution.KEEP_REMOTE_OVERWRITE_LOCAL -> {
                        writeCoordinator.withLocalWriteLock {
                            val remoteTmp = File(localFile.parentFile, "${localFile.name}.remote_pull.tmp")
                            try {
                                val meta = safGateway.copyRemoteToLocal(boundSaf, remoteTmp.absolutePath)
                                replaceFileAtomically(remoteTmp, localFile)
                                safStorageEngine.setActiveBaseline(
                                    VaultBaseline(prefs.activeVaultId, boundSaf, meta.sha256Hex, meta.etag, meta.lastModifiedEpochMs),
                                )
                                safStorageEngine.clearWal(prefs.activeVaultId)
                                safStorageEngine.clearVaultSnapshots(prefs.activeVaultId, keepPaths = emptySet())
                            } finally {
                                remoteTmp.delete()
                            }
                        }
                        _activeConflict.value = null
                        onRequireRelock()
                        diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Replaced local snapshot with remote SAF file")
                        "Local snapshot replaced by remote; please unlock again"
                    }
                }
            }
        }
    }

    /**
     * Pull-before-Push 3-way conflict merge: inspects remote SAF metadata before uploading.
     * If remote drifted from baseline, blocks direct overwrite, pulls the remote KDBX,
     * runs KeePass 2.x standard 3-way merge (preserving overwritten versions in `<History>`
     * and honoring `DeletedObjects`), verifies KDBX 4.1 output, and commits atomically.
     */
    suspend fun pullBeforePushThreeWayMerge(
        handle: VaultHandle,
        localFile: File,
    ): Result<MergeReport> = withContext(Dispatchers.IO) {
        val prefs = prefsStore.read()
        val boundSaf = prefs.boundSafUri
            ?: return@withContext Result.failure(IllegalStateException("No SAF vault bound"))
        runCatching {
            require(!handle.isLocked()) { "Vault is locked" }
            SafSyncRuntime.withSafSyncLock {
                writeCoordinator.withLocalWriteLock {
                    val baseline = safStorageEngine.readActiveBaseline()?.takeIf { it.vaultId == prefs.activeVaultId }
                    val remoteMeta = runCatching { safGateway.inspectRemote(boundSaf) }.getOrNull()
                    val drifted = baseline != null && remoteMeta != null &&
                        isRemoteDrifted(baseline, remoteMeta.sha256Hex, remoteMeta.etag, remoteMeta.lastModifiedEpochMs)
                    val remoteTmp = File(localFile.parentFile, "${localFile.name}.pull_merge.tmp")
                    val candidateTmp = File(localFile.parentFile, "${localFile.name}.push_merge.tmp")
                    try {
                        val report = vaultEngine.newCancelToken().use { token ->
                            val r = if (drifted) {
                                safGateway.copyRemoteToLocal(boundSaf, remoteTmp.absolutePath)
                                handle.mergeKdbxFromPath(remoteTmp.absolutePath, token)
                            } else {
                                MergeReport(0, 0, 0, 0)
                            }
                            handle.encodeKdbxToPath(candidateTmp.absolutePath, token)
                            SafAtomicWriter.fsyncFile(candidateTmp)
                            handle.verifyEncodedKdbxFile(candidateTmp.absolutePath, token)
                            r
                        }
                        uploadVerifiedAndCommitBaseline(prefs.activeVaultId, boundSaf, candidateTmp, localFile)
                        _activeConflict.value = null
                        report
                    } finally {
                        remoteTmp.delete()
                        candidateTmp.delete()
                    }
                }
            }
        }
    }

    internal suspend fun uploadVerifiedAndCommitBaseline(
        vaultId: String,
        boundSaf: String,
        candidateFile: File,
        localFile: File,
    ) {
        SafAtomicWriter.fsyncFile(candidateFile)
        safStorageEngine.saveRollingBackup(vaultId, candidateFile)
        val expectedSha = sha256FileHex(candidateFile)
        val expectedSize = candidateFile.length()
        val written = safGateway.writeLocalToRemoteAndVerify(candidateFile.absolutePath, boundSaf)
        val sizeOk = written.byteCount == null || written.byteCount == expectedSize
        require(sizeOk && written.sha256Hex.equals(expectedSha, ignoreCase = true)) {
            "SAF upload read-back integrity mismatch"
        }
        replaceFileAtomically(candidateFile, localFile)
        safStorageEngine.setActiveBaseline(
            VaultBaseline(vaultId, boundSaf, written.sha256Hex, written.etag, written.lastModifiedEpochMs),
        )
        safStorageEngine.clearWal(vaultId)
        safStorageEngine.clearVaultSnapshots(vaultId, keepPaths = emptySet())
    }

    private fun isRemoteDrifted(
        baseline: VaultBaseline,
        remoteSha256: String,
        remoteEtag: String?,
        remoteLastModified: Long?,
    ): Boolean {
        if (baseline.baseSha256.isNotBlank() && remoteSha256.isNotBlank()) {
            return baseline.baseSha256 != remoteSha256
        }
        if (!baseline.etag.isNullOrBlank() && !remoteEtag.isNullOrBlank()) {
            return baseline.etag != remoteEtag
        }
        val baseMs = baseline.lastModifiedEpochMs ?: 0L
        val remMs = remoteLastModified ?: 0L
        return baseMs > 0L && remMs > baseMs
    }

    internal fun replaceFileAtomically(tmpFile: File, targetFile: File) {
        SafAtomicWriter.fsyncFile(tmpFile)
        if (!tmpFile.renameTo(targetFile)) {
            tmpFile.copyTo(targetFile, overwrite = true)
            SafAtomicWriter.fsyncFile(targetFile)
            tmpFile.delete()
        }
    }

    internal fun sha256FileHex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
