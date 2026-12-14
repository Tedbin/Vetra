package dev.tedbin.vetra.core.storagesaf

import java.io.File
import java.io.FileNotFoundException

/**
 * Optimistic-locking SAF upload engine executed under safSyncMutex (Blueprint Section 4.2).
 *
 * - Re-computes remote SHA-256 (+ ETag check when provided) before touching targetSafUri.
 * - On mismatch (offline multi-device edit or prior torn write), aborts overwrite immediately
 *   and transitions WAL to CONFLICT_PENDING_UNLOCK without deleting the local WAL snapshot.
 * - Persists a rolling disaster-recovery backup before writing to SAF so any read-back mismatch
 *   or write error preserves a durable local recovery copy.
 * - On writeback + read-back byte-count & SHA-256 verification, performs CAS commit; if foreground
 *   write-through wrote tx2 while tx1 was uploading, advances tx2's expectedBaseSha256 to H1
 *   and immediately loops to upload tx2.
 */
class SafUploadCoordinator(
    private val storageEngine: SafStorageEngine,
    private val gateway: SafDocumentGateway,
) {
    suspend fun uploadPendingWal(vaultId: String): SafSyncResult {
        var committedCount = 0
        var lastSha = ""

        while (true) {
            val wal = storageEngine.readActiveWal(vaultId) ?: return if (committedCount > 0) {
                SafSyncResult.Synced(lastSha, committedCount)
            } else {
                SafSyncResult.NothingToSync
            }

            if (wal.state != WalState.PENDING_SAF_COMMIT) {
                return SafSyncResult.ConflictPendingUnlock(wal, wal.expectedBaseSha256)
            }

            val snapshotFile = File(wal.snapshotPath)
            if (!snapshotFile.isFile) {
                return SafSyncResult.RetryableFailure("WAL snapshot missing: ${wal.snapshotPath}")
            }
            val expectedLocalSha = sha256FileHex(snapshotFile)
            val expectedLocalSize = snapshotFile.length()

            val remoteMeta = try {
                gateway.inspectRemote(wal.targetSafUri)
            } catch (sec: SecurityException) {
                val crossSpace = sec.message?.contains("user", ignoreCase = true) == true ||
                    sec.message?.contains("profile", ignoreCase = true) == true
                return SafSyncResult.PermissionLost(wal.targetSafUri, crossSpace)
            } catch (_: FileNotFoundException) {
                return SafSyncResult.PermissionLost(wal.targetSafUri, isCrossProfileOrPrivateSpace = false)
            } catch (e: Exception) {
                return SafSyncResult.RetryableFailure("Failed to inspect remote SAF document", e)
            }

            val hashMatches = remoteMeta.sha256Hex.equals(wal.expectedBaseSha256, ignoreCase = true)
            val etagMatches = wal.expectedEtag == null ||
                remoteMeta.etag == null ||
                wal.expectedEtag == remoteMeta.etag

            if (!hashMatches || !etagMatches) {
                storageEngine.markConflictPendingUnlock(vaultId, wal.txId)
                val updated = storageEngine.readActiveWal(vaultId)
                    ?: wal.copy(state = WalState.CONFLICT_PENDING_UNLOCK)
                return SafSyncResult.ConflictPendingUnlock(updated, remoteMeta.sha256Hex)
            }

            storageEngine.saveRollingBackup(vaultId, snapshotFile)

            val writtenMeta = try {
                gateway.writeLocalToRemoteAndVerify(wal.snapshotPath, wal.targetSafUri)
            } catch (sec: SecurityException) {
                val crossSpace = sec.message?.contains("user", ignoreCase = true) == true ||
                    sec.message?.contains("profile", ignoreCase = true) == true
                return SafSyncResult.PermissionLost(wal.targetSafUri, crossSpace)
            } catch (_: FileNotFoundException) {
                return SafSyncResult.PermissionLost(wal.targetSafUri, isCrossProfileOrPrivateSpace = false)
            } catch (e: Exception) {
                return SafSyncResult.RetryableFailure("Failed to write snapshot to SAF", e)
            }

            val sizeMatches = writtenMeta.byteCount == null || writtenMeta.byteCount == expectedLocalSize
            if (!sizeMatches || !writtenMeta.sha256Hex.equals(expectedLocalSha, ignoreCase = true)) {
                return SafSyncResult.RetryableFailure(
                    "Read-back integrity mismatch after SAF write: expected=($expectedLocalSize,$expectedLocalSha) " +
                        "actual=(${writtenMeta.byteCount},${writtenMeta.sha256Hex})",
                )
            }

            committedCount += 1
            lastSha = writtenMeta.sha256Hex

            when (
                storageEngine.casCommitWalSuccess(
                    vaultId = vaultId,
                    committedTxId = wal.txId,
                    newRemoteSha256 = writtenMeta.sha256Hex,
                    newEtag = writtenMeta.etag,
                    newLastModifiedEpochMs = writtenMeta.lastModifiedEpochMs,
                )
            ) {
                is CasCommitOutcome.Completed -> {
                    storageEngine.pruneSnapshots(vaultId)
                    return SafSyncResult.Synced(lastSha, committedCount)
                }
                is CasCommitOutcome.VaultSwitched -> {
                    return SafSyncResult.Synced(lastSha, committedCount)
                }
                is CasCommitOutcome.AdvancedNextTx -> {
                    // Loop immediately to upload the newer write-through transaction tx2
                }
            }
        }
    }
}
