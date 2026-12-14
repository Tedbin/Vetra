package dev.tedbin.vetra

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dev.tedbin.vetra.core.model.Argon2BenchmarkReport
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.BiometricCompositeKeyStore
import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.core.session.KdfMemoryGuard
import dev.tedbin.vetra.core.session.KdfMemoryPreflightResult
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.VetraPreferencesStore
import dev.tedbin.vetra.core.session.WriteCoordinator
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.storagesaf.FileBackedSafStorageEngine
import dev.tedbin.vetra.core.storagesaf.SafSyncResult
import dev.tedbin.vetra.core.storagesaf.SafSyncRuntime
import dev.tedbin.vetra.core.storagesaf.WalRecord
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.feature.settings.EntryConflictItem
import dev.tedbin.vetra.feature.settings.ResolvedEntryConflict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Arrays
import java.util.UUID
import javax.crypto.Cipher

sealed interface UnlockOutcome {
    data object Success : UnlockOutcome
    data class HighMemoryWarning(val reason: String) : UnlockOutcome
    data class Failure(val message: String) : UnlockOutcome
}

/**
 * Process-scoped vault lifecycle, KDBX upgrade & rekey controller.
 * SAF WAL priority unlock & conflict resolution is delegated to [VetraSyncCoordinator].
 */
class VetraVaultController(
    internal val appContext: Context,
    internal val vaultEngine: VaultEngine,
    internal val writeCoordinator: WriteCoordinator,
    internal val sessionController: VaultSessionController,
    internal val diagnosticLog: SanitizedDiagnosticLog,
) {
    val prefsStore = VetraPreferencesStore(appContext)
    val recentVaultsStore = RecentVaultsStore(appContext)
    internal val _switchingVaultTargetName = MutableStateFlow<String?>(null)
    val switchingVaultTargetName: StateFlow<String?> = _switchingVaultTargetName.asStateFlow()
    val biometricKeyStore = BiometricCompositeKeyStore(appContext.filesDir)
    val syncCoordinator = VetraSyncCoordinator(
        appContext = appContext,
        vaultEngine = vaultEngine,
        writeCoordinator = writeCoordinator,
        prefsStore = prefsStore,
        diagnosticLog = diagnosticLog,
    )
    val safStorageEngine: FileBackedSafStorageEngine get() = syncCoordinator.safStorageEngine
    val activeConflict: StateFlow<SafConflictBanner?> get() = syncCoordinator.activeConflict

    private val vaultsDir: File get() = File(appContext.filesDir, "vaults").apply { mkdirs() }

    fun activeVaultFile(vaultId: String = prefsStore.read().activeVaultId): File {
        val safeId = vaultId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
        return File(vaultsDir, "$safeId.kdbx")
    }

    suspend fun unlockWithPassword(
        passwordChars: CharArray,
        keyfileBytes: ByteArray? = null,
        highMemoryAcknowledged: Boolean = false,
    ): UnlockOutcome {
        val prefs = prefsStore.read()
        val vaultFile = activeVaultFile(prefs.activeVaultId)
        val pwBytes = passwordChars.toZeroizableUtf8Bytes()
        return try {
            val plan = syncCoordinator.prepareUnlockSource(prefs.activeVaultId, prefs.boundSafUri, vaultFile)
            val sourceFile = plan.fileToOpen
            if (sourceFile.exists()) {
                val header = withContext(Dispatchers.IO) { vaultEngine.inspectKdbxHeader(sourceFile.absolutePath) }
                when (val preflight = KdfMemoryGuard.evaluateForContext(appContext, header)) {
                    is KdfMemoryPreflightResult.HardReject -> {
                        diagnosticLog.record(DiagnosticCategory.KDF, preflight.reason)
                        return UnlockOutcome.Failure(preflight.reason)
                    }
                    is KdfMemoryPreflightResult.HighMemoryWarning -> if (!highMemoryAcknowledged) {
                        diagnosticLog.record(DiagnosticCategory.KDF, preflight.reason)
                        return UnlockOutcome.HighMemoryWarning(preflight.reason)
                    }
                    KdfMemoryPreflightResult.Safe -> Unit
                }
            }
            val handle = withContext(writeCoordinator.kdfDispatcher) {
                writeCoordinator.withKdfLock {
                    vaultEngine.newCancelToken().use { token ->
                        if (!sourceFile.exists()) {
                            vaultEngine.createEmptyKdbxToPath(
                                outputCiphertextPath = vaultFile.absolutePath,
                                vaultName = prefs.boundVaultDisplayName.removeSuffix(".kdbx"),
                                passwordUtf8 = pwBytes,
                                cancelToken = token,
                                keyfileBytes = keyfileBytes,
                                kdfPreset = KdfPreset.Argon2idBalanced,
                            )
                        } else {
                            vaultEngine.openKdbxFromPath(
                                ciphertextKdbxPath = sourceFile.absolutePath,
                                passwordUtf8 = pwBytes,
                                cancelToken = token,
                                keyfileBytes = keyfileBytes,
                            )
                        }
                    }
                }
            }
            diagnosticLog.record(DiagnosticCategory.KDF, "Vault unlocked via password")
            sessionController.attachUnlocked(handle)
            recordActiveVaultInRecent()
            UnlockOutcome.Success
        } catch (t: Throwable) {
            diagnosticLog.record(DiagnosticCategory.KDF, "Unlock failed: ${t.javaClass.simpleName}")
            UnlockOutcome.Failure(t.message ?: "Unlock failed")
        } finally {
            Arrays.fill(passwordChars, '\u0000')
            Arrays.fill(pwBytes, 0.toByte())
        }
    }

    suspend fun unlockWithBiometricCipher(cipher: Cipher): Result<Unit> = runCatching {
        val prefs = prefsStore.read()
        val vaultFile = activeVaultFile(prefs.activeVaultId)
        val plan = syncCoordinator.prepareUnlockSource(prefs.activeVaultId, prefs.boundSafUri, vaultFile)
        val sourceFile = plan.fileToOpen
        require(sourceFile.isFile) { "Vault file not found on device" }
        val header = withContext(Dispatchers.IO) { vaultEngine.inspectKdbxHeader(sourceFile.absolutePath) }
        val preflight = KdfMemoryGuard.evaluateForContext(appContext, header)
        if (preflight is KdfMemoryPreflightResult.HardReject) {
            diagnosticLog.record(DiagnosticCategory.KDF, preflight.reason)
            throw IllegalStateException(preflight.reason)
        }
        val handle = withContext(writeCoordinator.kdfDispatcher) {
            val rawKey = biometricKeyStore.unwrapCompositeKey(prefs.activeVaultId, cipher)
            try {
                writeCoordinator.withKdfLock {
                    vaultEngine.newCancelToken().use { token ->
                        vaultEngine.openKdbxWithCompositeKeyFromPath(
                            ciphertextKdbxPath = sourceFile.absolutePath,
                            rawCompositeKey = rawKey,
                            cancelToken = token,
                        )
                    }
                }
            } finally {
                Arrays.fill(rawKey, 0.toByte())
            }
        }
        diagnosticLog.record(DiagnosticCategory.SECURITY, "Vault unlocked via Class 3 biometric")
        sessionController.attachUnlocked(handle)
        recordActiveVaultInRecent()
    }

    suspend fun createNewVault(
        vaultName: String,
        passwordChars: CharArray,
        keyfileBytes: ByteArray? = null,
        kdfPreset: KdfPreset = KdfPreset.Argon2idBalanced,
    ): Result<Unit> {
        val vaultId = "vault_${UUID.randomUUID().toString().take(8)}"
        val vaultFile = activeVaultFile(vaultId)
        val pwBytes = passwordChars.toZeroizableUtf8Bytes()
        return try {
            val handle = withContext(writeCoordinator.kdfDispatcher) {
                writeCoordinator.withKdfLock {
                    vaultEngine.newCancelToken().use { token ->
                        vaultEngine.createEmptyKdbxToPath(
                            outputCiphertextPath = vaultFile.absolutePath,
                            vaultName = vaultName,
                            passwordUtf8 = pwBytes,
                            cancelToken = token,
                            keyfileBytes = keyfileBytes,
                            kdfPreset = kdfPreset,
                        )
                    }
                }
            }
            prefsStore.bindVault(vaultId = vaultId, safUri = null, displayName = "$vaultName.kdbx")
            recordActiveVaultInRecent()
            syncCoordinator.clearConflictBanner()
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Created new KDBX 4.1 vault")
            sessionController.attachUnlocked(handle)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            Arrays.fill(passwordChars, '\u0000')
            Arrays.fill(pwBytes, 0.toByte())
        }
    }

    suspend fun bindExternalSafVault(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = sanitizeDisplayName(queryDisplayName(uri), fallback = "external.kdbx")
            val bound = syncCoordinator.bindExternalSafVault(uri, ::activeVaultFile, displayName)
            recordActiveVaultInRecent()
            val detached = sessionController.detachUiSessionImmediate()
            sessionController.drainAndLock(detached, closeHandle = true)
            bound
        }
    }

    suspend fun persistActiveVault(): Result<Unit> = withContext(Dispatchers.IO) {
        val handle = sessionController.session.value?.vaultHandle
        if (handle == null || handle.isLocked()) return@withContext Result.success(Unit)
        val prefs = prefsStore.read()
        val localFile = activeVaultFile(prefs.activeVaultId)
        runCatching {
            writeCoordinator.withLocalWriteLock {
                val tmpFile = File(localFile.parentFile, "${localFile.name}.tmp")
                try {
                    vaultEngine.newCancelToken().use { token ->
                        handle.encodeKdbxToPath(tmpFile.absolutePath, token)
                        handle.verifyEncodedKdbxFile(tmpFile.absolutePath, token)
                    }
                    syncCoordinator.replaceFileAtomically(tmpFile, localFile)
                    syncCoordinator.enqueueSafWalIfBound(prefs, localFile)
                } catch (t: Throwable) {
                    tmpFile.delete()
                    throw t
                }
            }
            // P0-1 & Phase 2 P1-1: Invoke immediate SAF flush strictly AFTER releasing localWriteLock;
            // on remote drift (ConflictPendingUnlock), automatically run Pull-before-Push 3-way merge.
            if (!prefs.boundSafUri.isNullOrBlank()) {
                val flushRes = syncCoordinator.flushImmediateIfEnabled(prefs.activeVaultId)
                if (flushRes is SafSyncResult.ConflictPendingUnlock) {
                    syncCoordinator.pullBeforePushThreeWayMerge(handle, localFile)
                }
            }
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Vault persisted via write-through")
        }
    }

    suspend fun retrySafSync(): SafSyncResult {
        val res = syncCoordinator.retrySafSync()
        val handle = sessionController.session.value?.vaultHandle
        if (res is SafSyncResult.ConflictPendingUnlock && handle != null && !handle.isLocked()) {
            val merged = syncCoordinator.pullBeforePushThreeWayMerge(handle, activeVaultFile())
            if (merged.isSuccess) return SafSyncResult.Synced(newRemoteSha256 = "pull_before_push", committedTxCount = 1)
        }
        return res
    }

    suspend fun benchmarkArgon2idOneSecond(
        memoryMiB: Int = 64,
        parallelism: Int = 2,
        targetMs: Long = 1000L,
    ): Argon2BenchmarkReport = withContext(Dispatchers.Default) {
        vaultEngine.benchmarkArgon2idOneSecond(memoryMiB.toLong() * 1024L * 1024L, parallelism, targetMs)
    }

    suspend fun generateAndSaveXmlV2Keyx(): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val xmlBytes = runCatching { vaultEngine.generateXmlV2Keyx() }
                .getOrElse { XmlV2KeyxCodec.generateXmlV2KeyxBytes() }
            XmlV2KeyxCodec.verifyXmlV2KeyxBytes(xmlBytes)
            val dir = File(appContext.filesDir, "keyfiles").apply { mkdirs() }
            val out = File(dir, "vetra_key_${System.currentTimeMillis()}.keyx")
            out.writeBytes(xmlBytes)
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Generated XML v2 .keyx: ${out.name}")
            out
        }
    }

    suspend fun readWalStatus(vaultId: String = prefsStore.read().activeVaultId): WalRecord? =
        syncCoordinator.readWalStatus(vaultId)

    suspend fun resolveSafConflict(strategy: SafConflictResolution): Result<String> {
        val handle = sessionController.session.value?.vaultHandle
        val localFile = activeVaultFile()
        return syncCoordinator.resolveConflict(
            strategy = strategy,
            handle = handle,
            localFile = localFile,
            onRequireRelock = {
                val detached = sessionController.detachUiSessionImmediate()
                sessionController.drainAndLock(detached, closeHandle = true)
            },
        )
    }

    suspend fun loadConflictItemsForRecovery(): List<EntryConflictItem> =
        loadConflictItemsForRecoveryImpl()

    suspend fun applyMergedConflictResolutions(resolved: List<ResolvedEntryConflict>): Boolean =
        applyMergedConflictResolutionsImpl(resolved)

    suspend fun upgradeKdbx3ToKdbx4(): Result<Unit> = withContext(Dispatchers.IO) {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        val prefs = prefsStore.read()
        val localFile = activeVaultFile(prefs.activeVaultId)
        runCatching {
            writeCoordinator.withLocalWriteLock {
                val tmpFile = File(localFile.parentFile, "${localFile.name}.upgrade.tmp")
                val backupFile = File(localFile.parentFile, "${localFile.name}.kdbx3.bak")
                try {
                    if (localFile.isFile && !backupFile.isFile) localFile.copyTo(backupFile, overwrite = false)
                    vaultEngine.newCancelToken().use { token ->
                        handle.upgradeLegacyKdbx3ToKdbx4Path(tmpFile.absolutePath, KdfPreset.Argon2idBalanced, token)
                        handle.verifyEncodedKdbxFile(tmpFile.absolutePath, token)
                    }
                    syncCoordinator.replaceFileAtomically(tmpFile, localFile)
                    handle.commitKdbx4UpgradeInMemory()
                    syncCoordinator.enqueueSafWalIfBound(prefs, localFile)
                } catch (t: Throwable) {
                    tmpFile.delete()
                    throw t
                }
            }
            if (!prefs.boundSafUri.isNullOrBlank()) {
                syncCoordinator.flushImmediateIfEnabled(prefs.activeVaultId)
            }
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Upgraded legacy KDBX 3.1 to KDBX 4.1")
        }
    }

    suspend fun rekeyMasterPassword(
        newPasswordChars: CharArray,
        newKeyfileBytes: ByteArray? = null,
        kdfPreset: KdfPreset = KdfPreset.Argon2idBalanced,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val handle = sessionController.session.value?.vaultHandle
        if (handle == null || handle.isLocked()) {
            Arrays.fill(newPasswordChars, '\u0000')
            if (newKeyfileBytes != null) Arrays.fill(newKeyfileBytes, 0.toByte())
            return@withContext Result.failure(IllegalStateException("Vault is locked"))
        }
        val prefs = prefsStore.read()
        val localFile = activeVaultFile(prefs.activeVaultId)
        val pwBytes = newPasswordChars.toZeroizableUtf8Bytes()
        try {
            SafSyncRuntime.withSafSyncLock {
            writeCoordinator.withLocalWriteLock {
                val tmpFile = File(localFile.parentFile, "${localFile.name}.rekey.tmp")
                var committed = false
                try {
                    vaultEngine.newCancelToken().use { token ->
                        handle.encodeRekeyedKdbxToPath(tmpFile.absolutePath, pwBytes, newKeyfileBytes, kdfPreset, token)
                        val verified = vaultEngine.verifyKdbxPasswordFromPath(tmpFile.absolutePath, pwBytes, token, newKeyfileBytes)
                        require(verified) { "Rekey ciphertext verification failed before commit" }
                    }
                    val boundSaf = prefs.boundSafUri
                    if (boundSaf != null) {
                        syncCoordinator.uploadVerifiedAndCommitBaseline(prefs.activeVaultId, boundSaf, tmpFile, localFile)
                    } else {
                        syncCoordinator.replaceFileAtomically(tmpFile, localFile)
                    }
                    handle.commitRekeyInMemory()
                    committed = true
                    biometricKeyStore.clearSlot(prefs.activeVaultId)
                } catch (t: Throwable) {
                    if (!committed) runCatching { handle.rollbackRekeyInMemory() }
                    tmpFile.delete()
                    throw t
                }
            }
            }
            diagnosticLog.record(DiagnosticCategory.KDF, "Master key rekeyed successfully")
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            Arrays.fill(newPasswordChars, '\u0000')
            Arrays.fill(pwBytes, 0.toByte())
            if (newKeyfileBytes != null) Arrays.fill(newKeyfileBytes, 0.toByte())
        }
    }

    suspend fun verifyActiveMasterPassword(passwordUtf8: ByteArray): Boolean {
        val pwCopy = passwordUtf8.copyOf()
        var keyfileBytes: ByteArray? = null
        return try {
            val handle = sessionController.session.value?.vaultHandle
            if (handle == null || handle.isLocked()) return false
            val prefs = prefsStore.read()
            val localFile = activeVaultFile(prefs.activeVaultId)
            val sourceFile = if (localFile.isFile) {
                localFile
            } else {
                readWalStatus(prefs.activeVaultId)?.snapshotPath?.let(::File)?.takeIf { it.isFile } ?: return false
            }
            val keyfileUri = prefs.boundKeyfileUri
            if (!keyfileUri.isNullOrBlank()) {
                keyfileBytes = readBoundKeyfileBytesCapped(Uri.parse(keyfileUri)) ?: return false
            }
            withContext(writeCoordinator.kdfDispatcher) {
                writeCoordinator.withKdfLock {
                    vaultEngine.newCancelToken().use { token ->
                        vaultEngine.verifyKdbxPasswordFromPath(sourceFile.absolutePath, pwCopy, token, keyfileBytes)
                    }
                }
            }
        } catch (t: Throwable) {
            diagnosticLog.record(DiagnosticCategory.KDF, "Master password verify failed: ${t.javaClass.simpleName}")
            false
        } finally {
            Arrays.fill(pwCopy, 0.toByte())
            Arrays.fill(passwordUtf8, 0.toByte())
            if (keyfileBytes != null) Arrays.fill(keyfileBytes, 0.toByte())
        }
    }

    fun queryDisplayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull()

    internal fun sanitizeDisplayName(rawName: String?, fallback: String): String {
        val cleaned = rawName?.substringAfterLast('/')?.substringAfterLast('\\')?.replace("..", "_")
            ?.filter { ch -> ch.code > 0x1F && ch.code != 0x7F && ch != '/' && ch != '\\' }?.trim()?.take(128)
        return if (cleaned.isNullOrBlank()) fallback else cleaned
    }
}
