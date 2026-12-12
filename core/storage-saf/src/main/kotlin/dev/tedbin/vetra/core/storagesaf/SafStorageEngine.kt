package dev.tedbin.vetra.core.storagesaf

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
)

interface SafStorageEngine {
    suspend fun readActiveWal(vaultId: String): WalRecord?
    suspend fun recordPendingWal(record: WalRecord)
    suspend fun markConflictPendingUnlock(vaultId: String, txId: String)
    suspend fun casCommitWalSuccess(
        vaultId: String,
        committedTxId: String,
        newRemoteSha256: String,
    )
}
