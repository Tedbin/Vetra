package dev.tedbin.vetra

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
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
    private val writeCoordinator: WriteCoordinator,
    internal val sessionController: VaultSessionController,
    internal val diagnosticLog: SanitizedDiagnosticLog,
) {
    val prefsStore = VetraPreferencesStore(appContext)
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
                val header = withContext(Dispatchers.IO) {
                    vaultEngine.inspectKdbxHeader(sourceFile.absolutePath)
                }
                when (val preflight = KdfMemoryGuard.evaluateForContext(appContext, header)) {
                    is KdfMemoryPreflightResult.HardReject -> {
                        diagnosticLog.record(DiagnosticCategory.KDF, preflight.reason)
                        return UnlockOutcome.Failure(preflight.reason)
                    }
                    is KdfMemoryPreflightResult.HighMemoryWarning -> {
                        if (!highMemoryAcknowledged) {
                            diagnosticLog.record(DiagnosticCategory.KDF, preflight.reason)
                            return UnlockOutcome.HighMemoryWarning(preflight.reason)
                        }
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
        val header = withContext(Dispatchers.IO) {
            vaultEngine.inspectKdbxHeader(sourceFile.absolutePath)
        }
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
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Vault persisted via write-through")
        }
    }

    suspend fun retrySafSync(): SafSyncResult = syncCoordinator.retrySafSync()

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
                    if (localFile.isFile && !backupFile.isFile) {
                        localFile.copyTo(backupFile, overwrite = false)
                    }
                    vaultEngine.newCancelToken().use { token ->
                        handle.upgradeLegacyKdbx3ToKdbx4Path(
                            outputCiphertextPath = tmpFile.absolutePath,
                            kdfPreset = KdfPreset.Argon2idBalanced,
                            cancelToken = token,
                        )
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
                        handle.encodeRekeyedKdbxToPath(
                            outputCiphertextPath = tmpFile.absolutePath,
                            newPasswordUtf8 = pwBytes,
                            newKeyfileBytes = newKeyfileBytes,
                            kdfPreset = kdfPreset,
                            cancelToken = token,
                        )
                        val verified = vaultEngine.verifyKdbxPasswordFromPath(
                            ciphertextKdbxPath = tmpFile.absolutePath,
                            passwordUtf8 = pwBytes,
                            cancelToken = token,
                            keyfileBytes = newKeyfileBytes,
                        )
                        require(verified) { "Rekey ciphertext verification failed before commit" }
                    }
                    val boundSaf = prefs.boundSafUri
                    if (boundSaf != null) {
                        syncCoordinator.uploadVerifiedAndCommitBaseline(
                            vaultId = prefs.activeVaultId,
                            boundSaf = boundSaf,
                            candidateFile = tmpFile,
                            localFile = localFile,
                        )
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


    /**
     * Verifies the active vault's master password (and bound keyfile if configured) without
     * unlocking or mutating session state. Always zeroizes input and temporary buffers.
     */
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
                readWalStatus(prefs.activeVaultId)?.snapshotPath?.let(::File)?.takeIf { it.isFile }
                    ?: return false
            }
            val keyfileUri = prefs.boundKeyfileUri
            if (!keyfileUri.isNullOrBlank()) {
                keyfileBytes = readBoundKeyfileBytesCapped(Uri.parse(keyfileUri)) ?: return false
            }
            withContext(writeCoordinator.kdfDispatcher) {
                writeCoordinator.withKdfLock {
                    vaultEngine.newCancelToken().use { token ->
                        vaultEngine.verifyKdbxPasswordFromPath(
                            ciphertextKdbxPath = sourceFile.absolutePath,
                            passwordUtf8 = pwCopy,
                            cancelToken = token,
                            keyfileBytes = keyfileBytes,
                        )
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

    private suspend fun readBoundKeyfileBytesCapped(
        uri: Uri,
        maxBytes: Int = MAX_VERIFY_KEYFILE_BYTES,
    ): ByteArray? = withContext(Dispatchers.IO) {
        val buf = ByteArray(8192)
        try {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) return@withContext null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        } catch (_: Throwable) {
            null
        } finally {
            Arrays.fill(buf, 0.toByte())
        }
    }

    fun queryDisplayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull()

    internal fun sanitizeDisplayName(rawName: String?, fallback: String): String {
        val cleaned = rawName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.replace("..", "_")
            ?.filter { ch -> ch.code > 0x1F && ch.code != 0x7F && ch != '/' && ch != '\\' }
            ?.trim()
            ?.take(128)
        return if (cleaned.isNullOrBlank()) fallback else cleaned
    }

    private companion object {
        const val MAX_VERIFY_KEYFILE_BYTES: Int = 10 * 1024 * 1024
    }
}
