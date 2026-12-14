package dev.tedbin.vetra.core.storagesaf

import java.io.File

const val MIN_ROLLING_BACKUP_COUNT = 3
const val DEFAULT_ROLLING_BACKUP_COUNT = 5
const val MAX_ROLLING_BACKUP_COUNT = 7

enum class WalState {
    PENDING_SAF_COMMIT,
    CONFLICT_PENDING_UNLOCK,
}

/**
 * Self-contained per-vault single-slot WAL record (Blueprint Section 4.2).
 * Never depends on a mutable global currentSafUri.
 */
data class WalRecord(
    val txId: String,
    val vaultId: String,
    val targetSafUri: String,
    val snapshotPath: String,
    val expectedBaseSha256: String,
    val state: WalState,
    val expectedEtag: String? = null,
    val expectedLastModifiedEpochMs: Long? = null,
)

data class VaultBaseline(
    val vaultId: String,
    val targetSafUri: String,
    val baseSha256: String,
    val etag: String? = null,
    val lastModifiedEpochMs: Long? = null,
)

data class SafRemoteMetadata(
    val sha256Hex: String,
    val etag: String? = null,
    val lastModifiedEpochMs: Long? = null,
    val byteCount: Long? = null,
)

sealed interface CasCommitOutcome {
    data class Completed(val newBaseSha256: String) : CasCommitOutcome
    data class AdvancedNextTx(val nextWal: WalRecord) : CasCommitOutcome
    data object VaultSwitched : CasCommitOutcome
}

sealed interface SafSyncResult {
    data object NothingToSync : SafSyncResult
    data class Synced(val newRemoteSha256: String, val committedTxCount: Int) : SafSyncResult
    data class ConflictPendingUnlock(
        val wal: WalRecord,
        val observedRemoteSha256: String,
    ) : SafSyncResult
    data class PermissionLost(val safUri: String, val isCrossProfileOrPrivateSpace: Boolean) : SafSyncResult
    data class RetryableFailure(val reason: String, val cause: Throwable? = null) : SafSyncResult
}

/**
 * Sanitized callback for background [SafSyncWorker] terminal outcomes (e.g. conflict or
 * permission loss notifications). Never carries plaintext or secret material.
 */
fun interface SafSyncEventListener {
    fun onSyncResult(vaultId: String, result: SafSyncResult)
}

interface SafDocumentGateway {
    suspend fun inspectRemote(safUri: String): SafRemoteMetadata
    suspend fun copyRemoteToLocal(safUri: String, destinationPath: String): SafRemoteMetadata
    suspend fun writeLocalToRemoteAndVerify(
        localSnapshotPath: String,
        safUri: String,
    ): SafRemoteMetadata
}

interface SafSyncScheduler {
    fun enqueueExpeditedSync(vaultId: String)
    fun cancelSync(vaultId: String)
}

interface SafStorageEngine {
    suspend fun readActiveBaseline(): VaultBaseline?
    suspend fun setActiveBaseline(baseline: VaultBaseline)
    suspend fun clearActiveBaselineIfMatches(vaultId: String)

    suspend fun readActiveWal(vaultId: String): WalRecord?
    suspend fun recordPendingWal(record: WalRecord)

    /**
     * Atomically reads the current WAL/baseline under the metadata lock, refuses to silently
     * downgrade an unresolved [WalState.CONFLICT_PENDING_UNLOCK] record, and persists a new
     * [WalState.PENDING_SAF_COMMIT] WAL record without a TOCTOU gap against [casCommitWalSuccess].
     */
    suspend fun recordPendingWalFromCurrentState(
        txId: String,
        vaultId: String,
        targetSafUri: String,
        snapshotPath: String,
    ): WalRecord

    suspend fun markConflictPendingUnlock(vaultId: String, txId: String)
    suspend fun clearWal(vaultId: String)
    suspend fun casCommitWalSuccess(
        vaultId: String,
        committedTxId: String,
        newRemoteSha256: String,
        newEtag: String? = null,
        newLastModifiedEpochMs: Long? = null,
    ): CasCommitOutcome

    fun allocateSnapshotPath(vaultId: String, txId: String): String
    fun allocateStagingPath(namePrefix: String): String
    fun releaseStagingPath(path: String) = Unit
    suspend fun pruneSnapshots(vaultId: String, keepRecentCount: Int = 2)
    suspend fun clearVaultSnapshots(vaultId: String, keepPaths: Set<String> = emptySet())
    suspend fun sweepStagingDirectory(exemptPaths: Set<String> = emptySet())

    /**
     * Saves a durable, fsynced timestamp-named disaster-recovery copy in the app-private
     * rolling backup directory and prunes copies older than [maxBackups] (clamped to 3..7).
     */
    suspend fun saveRollingBackup(
        vaultId: String,
        sourceFile: File,
        maxBackups: Int = DEFAULT_ROLLING_BACKUP_COUNT,
    ): File = sourceFile

    suspend fun listRollingBackups(vaultId: String): List<File> = emptyList()

    suspend fun pruneRollingBackups(
        vaultId: String,
        maxBackups: Int = DEFAULT_ROLLING_BACKUP_COUNT,
    ) = Unit
}
