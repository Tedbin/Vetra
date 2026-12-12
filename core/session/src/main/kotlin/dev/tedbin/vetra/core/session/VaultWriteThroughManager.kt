package dev.tedbin.vetra.core.session

import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.model.MergeReport
import dev.tedbin.vetra.core.model.VaultErrorCode
import dev.tedbin.vetra.core.model.VaultException
import dev.tedbin.vetra.core.storagesaf.CasCommitOutcome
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
 * CorruptedKdbx recovery, cross-layer atomic rekeyVault, and single-vault switch isolation
 * (Blueprint Section 4.2).
 */
class VaultWriteThroughManager(
    private val vaultEngine: VaultEngine,
    private val writeCoordinator: WriteCoordinator,
    private val storageEngine: SafStorageEngine,
    private val gateway: SafDocumentGateway,
    private val syncScheduler: SafSyncScheduler,
) {

    /**
     * Executes a vault mutation in the foreground under [WriteCoordinator.withLocalWriteLock],
     * encodes + self-verifies a local ciphertext snapshot, atomically updates the single-slot
     * PENDING_SAF_COMMIT WAL via [SafStorageEngine.recordPendingWalFromCurrentState], and
     * schedules expedited WorkManager upload.
     */
    suspend fun <T> commitLocalMutation(
        vaultId: String,
        targetSafUri: String,
        handle: VaultHandle,
        cancelToken: VaultCancelToken,
        mutate: (VaultHandle) -> T,
    ): Pair<T, WalRecord> = writeCoordinator.withLocalWriteLock {
        val result = mutate(handle)
        val txId = "tx_${UUID.randomUUID()}"
        val snapshotPath = storageEngine.allocateSnapshotPath(vaultId, txId)

        val wal = try {
            handle.encodeKdbxToPath(snapshotPath, cancelToken)
            handle.verifyEncodedKdbxFile(snapshotPath, cancelToken)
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

        syncScheduler.enqueueExpeditedSync(vaultId)
        result to wal
    }

    /**
     * WAL-first unlock (Blueprint Section 4.2):
     * - If any active WAL exists (PENDING_SAF_COMMIT or CONFLICT_PENDING_UNLOCK), opens
     *   wal.snapshotPath as the primary vault.
     * - When in CONFLICT_PENDING_UNLOCK, downloads remote ciphertext to staging and invokes
     *   mergeKdbxFromPath(); if remote is corrupted (torn write), returns
     *   [UnlockOutcome.RemoteCorruptedRecoveryAvailable] so the user can restore remote from WAL.
     * - Guarantees any opened [VaultHandle] is locked & closed if post-open steps fail.
     */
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

                            // Persist merged vault into a new WAL snapshot based on remoteMeta.sha256Hex
                            val mergedTxId = "tx_merge_${UUID.randomUUID()}"
                            val mergedSnapshot = storageEngine.allocateSnapshotPath(vaultId, mergedTxId)
                            val newWal = try {
                                handle.encodeKdbxToPath(mergedSnapshot, cancelToken)
                                handle.verifyEncodedKdbxFile(mergedSnapshot, cancelToken)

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

            // No active WAL: pull remote SAF ciphertext into staging, open, and record baseline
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

    /**
     * One-click recovery when remote SAF file suffered a torn write (`CorruptedKdbx`):
     * overwrites remote directly with the intact local WAL snapshot and advances baseline
     * via CAS so any concurrent foreground tx2 or vault switch is never clobbered.
     */
    suspend fun overwriteCorruptedRemoteWithWal(
        vaultId: String,
    ): SafRemoteMetadata = writeCoordinator.withSafSyncLock {
        val wal = storageEngine.readActiveWal(vaultId)
            ?: throw VaultException(VaultErrorCode.IoFailure, "No active WAL to recover from")
        val snapshotFile = File(wal.snapshotPath)
        if (!snapshotFile.isFile) {
            throw VaultException(VaultErrorCode.IoFailure, "WAL snapshot missing")
        }
        val expectedSha = sha256FileHex(snapshotFile)
        val written = gateway.writeLocalToRemoteAndVerify(wal.snapshotPath, wal.targetSafUri)
        if (!written.sha256Hex.equals(expectedSha, ignoreCase = true)) {
            throw VaultException(VaultErrorCode.IoFailure, "Read-back SHA-256 mismatch during WAL recovery")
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

    /**
     * Cross-layer atomic rekey_vault transaction (Blueprint Section 4.2):
     * Acquires locks in strict global order: `safSyncMutex -> localWriteMutex -> kdfMutex`.
     * 1. Verify remote SHA-256 and merge with old key if diverged.
     * 2. Encode + self-verify rekeyed ciphertext snapshot with new credentials before remote write.
     * 3. Write directly to targetSafUri in foreground and verify read-back SHA-256.
     * 4. Commit in memory (zeroing old key); once committed, never roll back or delete new snapshot.
     * 5. Clear old-key snapshots (keeping 1 new baseline) and invoke [onRekeyCommitted].
     */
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

                        val expectedSha = sha256FileHex(File(newSnapshotPath))
                        val written = gateway.writeLocalToRemoteAndVerify(newSnapshotPath, targetSafUri)
                        if (!written.sha256Hex.equals(expectedSha, ignoreCase = true)) {
                            throw VaultException(VaultErrorCode.IoFailure, "Rekey read-back SHA-256 mismatch")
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
                        // Wipe old-key snapshots, keeping only the 1 new-key baseline snapshot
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

    /**
     * Single-vault switch guard executed under [WriteCoordinator.withLocalWriteLock]:
     * blocks switching if an active WAL exists unless [force] is true.
     * On forced switch, cancels in-flight UniqueWork and clears the old vault's baseline &
     * biometric slot so any in-flight worker can never pollute the new vault.
     */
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

    /**
     * Standard KDBX export to an arbitrary SAF destination URI (e.g. from `ACTION_CREATE_DOCUMENT`).
     * Uses an isolated `kdbx_staging/` ciphertext file and releases it in `finally`, never
     * touching or polluting the active vault's WAL or baseline hash.
     */
    suspend fun exportStandardKdbx(
        handle: VaultHandle,
        destinationSafUri: String,
        cancelToken: VaultCancelToken,
    ): SafRemoteMetadata = writeCoordinator.withLocalWriteLock {
        val exportStaging = storageEngine.allocateStagingPath("export_kdbx")
        try {
            handle.encodeKdbxToPath(exportStaging, cancelToken)
            handle.verifyEncodedKdbxFile(exportStaging, cancelToken)
            gateway.writeLocalToRemoteAndVerify(exportStaging, destinationSafUri)
        } finally {
            storageEngine.releaseStagingPath(exportStaging)
        }
    }
}
