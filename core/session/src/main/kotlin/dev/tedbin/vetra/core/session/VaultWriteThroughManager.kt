package dev.tedbin.vetra.core.session

import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.model.MergeReport
import dev.tedbin.vetra.core.model.VaultErrorCode
import dev.tedbin.vetra.core.model.VaultException
import dev.tedbin.vetra.core.storagesaf.CasCommitOutcome
import dev.tedbin.vetra.core.storagesaf.SafAtomicWriter
import dev.tedbin.vetra.core.storagesaf.SafDocumentGateway
import dev.tedbin.vetra.core.storagesaf.SafRemoteMetadata
import dev.tedbin.vetra.core.storagesaf.SafStorageEngine
import dev.tedbin.vetra.core.storagesaf.SafSyncScheduler
import dev.tedbin.vetra.core.storagesaf.VaultBaseline
import dev.tedbin.vetra.core.storagesaf.WalRecord
import dev.tedbin.vetra.core.storagesaf.WalState
import dev.tedbin.vetra.core.storagesaf.sha256FileHex
import dev.tedbin.vetra.core.vaultapi.VaultCancelToken
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed interface UnlockOutcome {
    data class UnlockedClean(
        val handle: VaultHandle,
        val remoteMetadata: SafRemoteMetadata,
    ) : UnlockOutcome

    data class UnlockedFromWal(
        val handle: VaultHandle,
        val wal: WalRecord,
    ) : UnlockOutcome

    data class UnlockedWithConflictMerged(
        val handle: VaultHandle,
        val mergeReport: MergeReport,
        val newPendingWal: WalRecord,
    ) : UnlockOutcome

    data class RemoteCorruptedRecoveryAvailable(
        val handle: VaultHandle,
        val intactWal: WalRecord,
    ) : UnlockOutcome
}

sealed interface SwitchVaultDecision {
    data object ReadyToSwitch : SwitchVaultDecision
    data class BlockedByActiveWal(val wal: WalRecord) : SwitchVaultDecision
}

/**
 * Coordinates foreground write-through, WAL-first unlock with conflict merge and torn-write
 * CorruptedKdbx recovery, cross-layer atomic rekeyVault, single-vault switch isolation,
 * rolling disaster-recovery backups, and cross-app immediate flush mode.
 */
class VaultWriteThroughManager(
    private val vaultEngine: VaultEngine,
    private val writeCoordinator: WriteCoordinator,
    private val storageEngine: SafStorageEngine,
    private val gateway: SafDocumentGateway,
    private val syncScheduler: SafSyncScheduler,
    immediateFlushMode: Boolean = false,
) {
    @Volatile
    var immediateFlushEnabled: Boolean = immediateFlushMode
        private set

    fun setImmediateFlushMode(enabled: Boolean) {
        immediateFlushEnabled = enabled
    }

    suspend fun <T> commitLocalMutation(
        vaultId: String,
        targetSafUri: String,
        handle: VaultHandle,
        cancelToken: VaultCancelToken,
        mutate: (VaultHandle) -> T,
    ): Pair<T, WalRecord> {
        val (result, wal) = writeCoordinator.withLocalWriteLock {
            val mutated = mutate(handle)
            val txId = "tx_${UUID.randomUUID()}"
            val snapshotPath = storageEngine.allocateSnapshotPath(vaultId, txId)

            val recordedWal = try {
                handle.encodeKdbxToPath(snapshotPath, cancelToken)
                val snapshotFile = File(snapshotPath)
                SafAtomicWriter.fsyncFile(snapshotFile)
                handle.verifyEncodedKdbxFile(snapshotPath, cancelToken)
                storageEngine.saveRollingBackup(vaultId, snapshotFile)
                storageEngine.recordPendingWalFromCurrentState(
                    txId = txId,
                    vaultId = vaultId,
                    targetSafUri = targetSafUri,
                    snapshotPath = snapshotPath,
                )
            } catch (t: Throwable) {
                File(snapshotPath).delete()
                throw t
            }
            mutated to recordedWal
        }

        if (!immediateFlushEnabled) {
            syncScheduler.enqueueExpeditedSync(vaultId)
            return result to wal
        }

        val finalWal = flushPendingWalImmediately(vaultId, wal)
        return result to finalWal
    }

    private suspend fun flushPendingWalImmediately(
        vaultId: String,
        wal: WalRecord,
    ): WalRecord = writeCoordinator.withSafSyncLock {
        val snapshotFile = File(wal.snapshotPath)
        if (!snapshotFile.isFile) {
            syncScheduler.enqueueExpeditedSync(vaultId)
            return@withSafSyncLock wal
        }
        try {
            val remoteMeta = gateway.inspectRemote(wal.targetSafUri)
            if (wal.expectedBaseSha256.isNotBlank() &&
                !remoteMeta.sha256Hex.equals(wal.expectedBaseSha256, ignoreCase = true)
            ) {
                storageEngine.markConflictPendingUnlock(vaultId, wal.txId)
                return@withSafSyncLock storageEngine.readActiveWal(vaultId)
                    ?: wal.copy(state = WalState.CONFLICT_PENDING_UNLOCK)
            }
            val expectedSha = sha256FileHex(snapshotFile)
            val expectedSize = snapshotFile.length()
            val written = gateway.writeLocalToRemoteAndVerify(wal.snapshotPath, wal.targetSafUri)
            val sizeOk = written.byteCount == null || written.byteCount == expectedSize
            if (!sizeOk || !written.sha256Hex.equals(expectedSha, ignoreCase = true)) {
                syncScheduler.enqueueExpeditedSync(vaultId)
                return@withSafSyncLock wal
            }
            when (
                storageEngine.casCommitWalSuccess(
                    vaultId = vaultId,
                    committedTxId = wal.txId,
                    newRemoteSha256 = written.sha256Hex,
                    newEtag = written.etag,
                    newLastModifiedEpochMs = written.lastModifiedEpochMs,
                )
            ) {
                is CasCommitOutcome.Completed -> storageEngine.pruneSnapshots(vaultId)
                is CasCommitOutcome.AdvancedNextTx -> syncScheduler.enqueueExpeditedSync(vaultId)
                is CasCommitOutcome.VaultSwitched -> Unit
            }
            wal
        } catch (_: Throwable) {
            syncScheduler.enqueueExpeditedSync(vaultId)
            wal
        }
    }

    suspend fun unlockVault(
        vaultId: String,
        targetSafUri: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray? = null,
    ): UnlockOutcome = writeCoordinator.withKdfLock {
        withContext(writeCoordinator.kdfDispatcher) {
            val activeWal = storageEngine.readActiveWal(vaultId)
            if (activeWal != null && File(activeWal.snapshotPath).isFile) {
                val handle = vaultEngine.openKdbxFromPath(
                    ciphertextKdbxPath = activeWal.snapshotPath,
                    passwordUtf8 = passwordUtf8,
                    cancelToken = cancelToken,
                    keyfileBytes = keyfileBytes,
                )

                try {
                    if (activeWal.state == WalState.CONFLICT_PENDING_UNLOCK) {
                        val remoteStaging = storageEngine.allocateStagingPath("conflict_remote")
                        try {
                            val remoteMeta = gateway.copyRemoteToLocal(activeWal.targetSafUri, remoteStaging)
                            val mergeReport = try {
                                handle.mergeKdbxFromPath(remoteStaging, cancelToken)
                            } catch (ve: VaultException) {
                                if (ve.code == VaultErrorCode.CorruptedKdbx) {
                                    return@withContext UnlockOutcome.RemoteCorruptedRecoveryAvailable(
                                        handle = handle,
                                        intactWal = activeWal,
                                    )
                                }
                                throw ve
                            }

                            val mergedTxId = "tx_merge_${UUID.randomUUID()}"
                            val mergedSnapshot = storageEngine.allocateSnapshotPath(vaultId, mergedTxId)
                            val newWal = try {
                                handle.encodeKdbxToPath(mergedSnapshot, cancelToken)
                                val mergedFile = File(mergedSnapshot)
                                SafAtomicWriter.fsyncFile(mergedFile)
                                handle.verifyEncodedKdbxFile(mergedSnapshot, cancelToken)
                                storageEngine.saveRollingBackup(vaultId, mergedFile)
                                val record = WalRecord(
                                    txId = mergedTxId,
                                    vaultId = vaultId,
                                    targetSafUri = activeWal.targetSafUri,
                                    snapshotPath = mergedSnapshot,
                                    expectedBaseSha256 = remoteMeta.sha256Hex,
                                    state = WalState.PENDING_SAF_COMMIT,
                                    expectedEtag = remoteMeta.etag,
                                    expectedLastModifiedEpochMs = remoteMeta.lastModifiedEpochMs,
                                )
                                storageEngine.recordPendingWal(record)
                                record
                            } catch (t: Throwable) {
                                File(mergedSnapshot).delete()
                                throw t
                            }

                            syncScheduler.enqueueExpeditedSync(vaultId)
                            return@withContext UnlockOutcome.UnlockedWithConflictMerged(
                                handle = handle,
                                mergeReport = mergeReport,
                                newPendingWal = newWal,
                            )
                        } finally {
                            storageEngine.releaseStagingPath(remoteStaging)
                        }
                    } else {
                        syncScheduler.enqueueExpeditedSync(vaultId)
                        return@withContext UnlockOutcome.UnlockedFromWal(handle, activeWal)
                    }
                } catch (t: Throwable) {
                    runCatching { handle.lock() }
                    runCatching { handle.close() }
                    throw t
                }
            }

            val stagingPath = storageEngine.allocateStagingPath("unlock_remote")
            try {
                val remoteMeta = gateway.copyRemoteToLocal(targetSafUri, stagingPath)
                val handle = vaultEngine.openKdbxFromPath(
                    ciphertextKdbxPath = stagingPath,
                    passwordUtf8 = passwordUtf8,
                    cancelToken = cancelToken,
                    keyfileBytes = keyfileBytes,
                )
                try {
                    storageEngine.setActiveBaseline(
                        VaultBaseline(
                            vaultId = vaultId,
                            targetSafUri = targetSafUri,
                            baseSha256 = remoteMeta.sha256Hex,
                            etag = remoteMeta.etag,
                            lastModifiedEpochMs = remoteMeta.lastModifiedEpochMs,
                        ),
                    )
                } catch (t: Throwable) {
                    runCatching { handle.lock() }
                    runCatching { handle.close() }
                    throw t
                }
                UnlockOutcome.UnlockedClean(handle, remoteMeta)
            } finally {
                storageEngine.releaseStagingPath(stagingPath)
            }
        }
    }

    suspend fun overwriteCorruptedRemoteWithWal(
        vaultId: String,
    ): SafRemoteMetadata = writeCoordinator.withSafSyncLock {
        val wal = storageEngine.readActiveWal(vaultId)
            ?: throw VaultException(VaultErrorCode.IoFailure, "No active WAL to recover from")
        val snapshotFile = File(wal.snapshotPath)
        if (!snapshotFile.isFile) {
            throw VaultException(VaultErrorCode.IoFailure, "WAL snapshot missing")
        }
        storageEngine.saveRollingBackup(vaultId, snapshotFile)
        val expectedSha = sha256FileHex(snapshotFile)
        val expectedSize = snapshotFile.length()
        val written = gateway.writeLocalToRemoteAndVerify(wal.snapshotPath, wal.targetSafUri)
        val sizeOk = written.byteCount == null || written.byteCount == expectedSize
        if (!sizeOk || !written.sha256Hex.equals(expectedSha, ignoreCase = true)) {
            throw VaultException(VaultErrorCode.IoFailure, "Read-back integrity mismatch during WAL recovery")
        }
        when (
            storageEngine.casCommitWalSuccess(
                vaultId = vaultId,
                committedTxId = wal.txId,
                newRemoteSha256 = written.sha256Hex,
                newEtag = written.etag,
                newLastModifiedEpochMs = written.lastModifiedEpochMs,
            )
        ) {
            is CasCommitOutcome.Completed -> storageEngine.pruneSnapshots(vaultId)
            is CasCommitOutcome.AdvancedNextTx -> syncScheduler.enqueueExpeditedSync(vaultId)
            is CasCommitOutcome.VaultSwitched -> Unit
        }
        written
    }

    suspend fun rekeyVault(
        vaultId: String,
        targetSafUri: String,
        handle: VaultHandle,
        newPasswordUtf8: ByteArray,
        newKeyfileBytes: ByteArray?,
        kdfPreset: KdfPreset,
        cancelToken: VaultCancelToken,
        onRekeyCommitted: suspend () -> Unit = {},
    ): SafRemoteMetadata = writeCoordinator.withSafSyncLock {
        writeCoordinator.withLocalWriteLock {
            writeCoordinator.withKdfLock {
                withContext(writeCoordinator.kdfDispatcher) {
                    val baseline = storageEngine.readActiveBaseline()
                    val remoteMeta = gateway.inspectRemote(targetSafUri)
                    if (baseline != null &&
                        baseline.vaultId == vaultId &&
                        !remoteMeta.sha256Hex.equals(baseline.baseSha256, ignoreCase = true)
                    ) {
                        val mergeStaging = storageEngine.allocateStagingPath("rekey_premerge")
                        try {
                            gateway.copyRemoteToLocal(targetSafUri, mergeStaging)
                            handle.mergeKdbxFromPath(mergeStaging, cancelToken)
                        } finally {
                            storageEngine.releaseStagingPath(mergeStaging)
                        }
                    }

                    val rekeyTxId = "tx_rekey_${UUID.randomUUID()}"
                    val newSnapshotPath = storageEngine.allocateSnapshotPath(vaultId, rekeyTxId)
                    var committed = false
                    try {
                        handle.encodeRekeyedKdbxToPath(
                            outputCiphertextPath = newSnapshotPath,
                            newPasswordUtf8 = newPasswordUtf8,
                            newKeyfileBytes = newKeyfileBytes,
                            kdfPreset = kdfPreset,
                            cancelToken = cancelToken,
                        )
                        val newSnapshotFile = File(newSnapshotPath)
                        SafAtomicWriter.fsyncFile(newSnapshotFile)
                        val verified = vaultEngine.verifyKdbxPasswordFromPath(
                            ciphertextKdbxPath = newSnapshotPath,
                            passwordUtf8 = newPasswordUtf8,
                            cancelToken = cancelToken,
                            keyfileBytes = newKeyfileBytes,
                        )
                        if (!verified) {
                            throw VaultException(
                                VaultErrorCode.CryptoFailure,
                                "Rekey snapshot self-verification failed before remote write",
                            )
                        }
                        storageEngine.saveRollingBackup(vaultId, newSnapshotFile)

                        val expectedSha = sha256FileHex(newSnapshotFile)
                        val expectedSize = newSnapshotFile.length()
                        val written = gateway.writeLocalToRemoteAndVerify(newSnapshotPath, targetSafUri)
                        val sizeOk = written.byteCount == null || written.byteCount == expectedSize
                        if (!sizeOk || !written.sha256Hex.equals(expectedSha, ignoreCase = true)) {
                            throw VaultException(VaultErrorCode.IoFailure, "Rekey read-back integrity mismatch")
                        }

                        handle.commitRekeyInMemory()
                        committed = true

                        storageEngine.setActiveBaseline(
                            VaultBaseline(
                                vaultId = vaultId,
                                targetSafUri = targetSafUri,
                                baseSha256 = written.sha256Hex,
                                etag = written.etag,
                                lastModifiedEpochMs = written.lastModifiedEpochMs,
                            ),
                        )
                        storageEngine.clearWal(vaultId)
                        storageEngine.clearVaultSnapshots(vaultId, keepPaths = setOf(newSnapshotPath))
                        onRekeyCommitted()
                        written
                    } catch (t: Throwable) {
                        if (!committed) {
                            handle.rollbackRekeyInMemory()
                            File(newSnapshotPath).delete()
                        }
                        throw t
                    }
                }
            }
        }
    }

    suspend fun prepareSwitchVault(
        currentVaultId: String,
        force: Boolean,
        onClearOldBiometricSlot: suspend () -> Unit = {},
    ): SwitchVaultDecision = writeCoordinator.withLocalWriteLock {
        val activeWal = storageEngine.readActiveWal(currentVaultId)
        if (activeWal != null && !force) {
            return@withLocalWriteLock SwitchVaultDecision.BlockedByActiveWal(activeWal)
        }
        syncScheduler.cancelSync(currentVaultId)
        storageEngine.clearActiveBaselineIfMatches(currentVaultId)
        onClearOldBiometricSlot()
        SwitchVaultDecision.ReadyToSwitch
    }

    suspend fun exportStandardKdbx(
        handle: VaultHandle,
        destinationSafUri: String,
        cancelToken: VaultCancelToken,
    ): SafRemoteMetadata = writeCoordinator.withLocalWriteLock {
        val exportStaging = storageEngine.allocateStagingPath("export_kdbx")
        try {
            handle.encodeKdbxToPath(exportStaging, cancelToken)
            SafAtomicWriter.fsyncFile(File(exportStaging))
            handle.verifyEncodedKdbxFile(exportStaging, cancelToken)
            gateway.writeLocalToRemoteAndVerify(exportStaging, destinationSafUri)
        } finally {
            storageEngine.releaseStagingPath(exportStaging)
        }
    }
}
