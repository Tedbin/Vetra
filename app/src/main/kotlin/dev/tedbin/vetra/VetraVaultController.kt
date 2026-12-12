package dev.tedbin.vetra

import android.content.Context
import android.content.Intent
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
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.core.session.WriteCoordinator
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.storagesaf.AndroidSafDocumentGateway
import dev.tedbin.vetra.core.storagesaf.FileBackedSafStorageEngine
import dev.tedbin.vetra.core.storagesaf.SafSyncResult
import dev.tedbin.vetra.core.storagesaf.SafSyncRuntime
import dev.tedbin.vetra.core.storagesaf.SafUploadCoordinator
import dev.tedbin.vetra.core.storagesaf.VaultBaseline
import dev.tedbin.vetra.core.storagesaf.WalRecord
import dev.tedbin.vetra.core.storagesaf.WorkManagerSafSyncScheduler
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Arrays
import java.util.UUID
import javax.crypto.Cipher

sealed interface UnlockOutcome {
    data object Success : UnlockOutcome
    data class HighMemoryWarning(val reason: String) : UnlockOutcome
    data class Failure(val message: String) : UnlockOutcome
}

/**
 * Process-scoped vault lifecycle, SAF CAS WAL write-through, KDBX upgrade & rekey controller.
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
    val safStorageEngine = FileBackedSafStorageEngine(appContext.filesDir)
    private val safGateway = AndroidSafDocumentGateway(appContext.contentResolver)
    private val safUploadCoordinator = SafUploadCoordinator(safStorageEngine, safGateway)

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
            ensureLocalCiphertextFromSafIfNeeded(prefs.activeVaultId, prefs.boundSafUri, vaultFile)
            if (vaultFile.exists() && !highMemoryAcknowledged) {
                val header = withContext(Dispatchers.IO) {
                    vaultEngine.inspectKdbxHeader(vaultFile.absolutePath)
                }
                val preflight = KdfMemoryGuard.evaluateForContext(appContext, header)
                if (preflight is KdfMemoryPreflightResult.HighMemoryWarning) {
                    diagnosticLog.record(DiagnosticCategory.KDF, preflight.reason)
                    return UnlockOutcome.HighMemoryWarning(preflight.reason)
                }
            }
            val handle = withContext(writeCoordinator.kdfDispatcher) {
                writeCoordinator.withKdfLock {
                    vaultEngine.newCancelToken().use { token ->
                        if (!vaultFile.exists()) {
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
                                ciphertextKdbxPath = vaultFile.absolutePath,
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
        ensureLocalCiphertextFromSafIfNeeded(prefs.activeVaultId, prefs.boundSafUri, vaultFile)
        require(vaultFile.isFile) { "Vault file not found on device" }
        val handle = withContext(writeCoordinator.kdfDispatcher) {
            val rawKey = biometricKeyStore.unwrapCompositeKey(prefs.activeVaultId, cipher)
            try {
                writeCoordinator.withKdfLock {
                    vaultEngine.newCancelToken().use { token ->
                        vaultEngine.openKdbxWithCompositeKeyFromPath(
                            ciphertextKdbxPath = vaultFile.absolutePath,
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
            val prevPrefs = prefsStore.read()
            if (safStorageEngine.readActiveWal(prevPrefs.activeVaultId) != null) {
                diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Switching vault while previous vault has pending WAL")
            }
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { appContext.contentResolver.takePersistableUriPermission(uri, flags) }
            val displayName = sanitizeDisplayName(queryDisplayName(uri), fallback = "external.kdbx")
            val vaultId = "saf_${uri.toString().hashCode().toUInt().toString(16)}"
            val targetFile = activeVaultFile(vaultId)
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
                VaultBaseline(
                    vaultId = vaultId,
                    targetSafUri = uri.toString(),
                    baseSha256 = remoteMeta.sha256Hex,
                    etag = remoteMeta.etag,
                    lastModifiedEpochMs = remoteMeta.lastModifiedEpochMs,
                ),
            )
            prefsStore.bindVault(vaultId = vaultId, safUri = uri.toString(), displayName = displayName)
            val detached = sessionController.detachUiSessionImmediate()
            sessionController.drainAndLock(detached, closeHandle = true)
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Bound external SAF vault: $displayName")
            displayName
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
                    replaceFileAtomically(tmpFile, localFile)
                    enqueueSafWalIfBound(prefs, localFile)
                } catch (t: Throwable) {
                    tmpFile.delete()
                    throw t
                }
            }
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Vault persisted via write-through")
        }
    }

    suspend fun retrySafSync(): SafSyncResult = withContext(Dispatchers.IO) {
        val vaultId = prefsStore.read().activeVaultId
        SafSyncRuntime.withSafSyncLock {
            safUploadCoordinator.uploadPendingWal(vaultId)
        }
    }

    suspend fun readWalStatus(vaultId: String = prefsStore.read().activeVaultId): WalRecord? =
        withContext(Dispatchers.IO) { safStorageEngine.readActiveWal(vaultId) }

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
                    replaceFileAtomically(tmpFile, localFile)
                    handle.commitKdbx4UpgradeInMemory()
                    enqueueSafWalIfBound(prefs, localFile)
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
                        val expectedSha = sha256FileHex(tmpFile)
                        val written = safGateway.writeLocalToRemoteAndVerify(tmpFile.absolutePath, boundSaf)
                        require(written.sha256Hex.equals(expectedSha, ignoreCase = true)) {
                            "Rekey SAF upload read-back SHA-256 mismatch"
                        }
                        safStorageEngine.setActiveBaseline(
                            VaultBaseline(
                                vaultId = prefs.activeVaultId,
                                targetSafUri = boundSaf,
                                baseSha256 = written.sha256Hex,
                                etag = written.etag,
                                lastModifiedEpochMs = written.lastModifiedEpochMs,
                            ),
                        )
                        safStorageEngine.clearWal(prefs.activeVaultId)
                        safStorageEngine.clearVaultSnapshots(prefs.activeVaultId, keepPaths = emptySet())
                    }
                    replaceFileAtomically(tmpFile, localFile)
                    handle.commitRekeyInMemory()
                    committed = true
                    biometricKeyStore.clearSlot(prefs.activeVaultId)
                } catch (t: Throwable) {
                    if (!committed) {
                        runCatching { handle.rollbackRekeyInMemory() }
                    }
                    tmpFile.delete()
                    throw t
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

    private suspend fun enqueueSafWalIfBound(prefs: VetraSecurityPreferences, localFile: File) {
        val boundSaf = prefs.boundSafUri ?: return
        val txId = "tx_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val snapshotPath = safStorageEngine.allocateSnapshotPath(prefs.activeVaultId, txId)
        localFile.copyTo(File(snapshotPath), overwrite = true)
        safStorageEngine.recordPendingWalFromCurrentState(
            txId = txId,
            vaultId = prefs.activeVaultId,
            targetSafUri = boundSaf,
            snapshotPath = snapshotPath,
        )
        WorkManagerSafSyncScheduler(appContext).enqueueExpeditedSync(prefs.activeVaultId)
    }

    private fun replaceFileAtomically(tmpFile: File, targetFile: File) {
        if (!tmpFile.renameTo(targetFile)) {
            tmpFile.copyTo(targetFile, overwrite = true)
            tmpFile.delete()
        }
    }

    private fun sha256FileHex(file: File): String {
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

    private suspend fun ensureLocalCiphertextFromSafIfNeeded(
        vaultId: String,
        boundSafUri: String?,
        localFile: File,
    ) {
        if (localFile.isFile || boundSafUri.isNullOrBlank()) return
        withContext(Dispatchers.IO) {
            val tmpFile = File(localFile.parentFile, "${localFile.name}.download.tmp")
            val meta = try {
                val m = safGateway.copyRemoteToLocal(boundSafUri, tmpFile.absolutePath)
                replaceFileAtomically(tmpFile, localFile)
                m
            } catch (t: Throwable) {
                tmpFile.delete()
                throw t
            }
            safStorageEngine.setActiveBaseline(
                VaultBaseline(
                    vaultId = vaultId,
                    targetSafUri = boundSafUri,
                    baseSha256 = meta.sha256Hex,
                    etag = meta.etag,
                    lastModifiedEpochMs = meta.lastModifiedEpochMs,
                ),
            )
        }
    }
}
