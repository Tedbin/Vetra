package dev.tedbin.vetra

import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.MimeTypeMap
import dev.tedbin.vetra.core.model.CsvImportFormat
import dev.tedbin.vetra.core.model.CsvImportReport
import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.storagesaf.LocalBackupResult
import dev.tedbin.vetra.core.storagesaf.LocalEncryptedVaultBackupEngine
import dev.tedbin.vetra.core.storagesaf.SafAtomicWriter
import dev.tedbin.vetra.core.storagesaf.SafSyncRuntime
import dev.tedbin.vetra.core.storagesaf.ScheduledVaultBackupConfig
import dev.tedbin.vetra.core.storagesaf.WorkManagerVaultBackupScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Arrays

/**
 * Attachment streaming, KDBX export, CSV import, diagnostic export, and Steam `.maFile` I/O
 * extensions for [VetraVaultController].
 */
suspend fun VetraVaultController.exportStandardKdbxToUri(destUri: Uri): Result<Unit> =
    withContext(Dispatchers.IO) {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        runCatching {
            val stagingPath = safStorageEngine.allocateStagingPath("export")
            try {
                val stagingFile = File(stagingPath)
                vaultEngine.newCancelToken().use { token ->
                    handle.encodeKdbxToPath(stagingPath, token)
                    SafAtomicWriter.fsyncFile(stagingFile)
                    handle.verifyEncodedKdbxFile(stagingPath, token)
                }
                copyLocalFileToUri(stagingFile, destUri)
                diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Exported standard KDBX 4.1")
            } finally {
                safStorageEngine.releaseStagingPath(stagingPath)
            }
        }
    }

suspend fun VetraVaultController.exportLocalSnapshotToUri(destUri: Uri): Result<Unit> =
    withContext(Dispatchers.IO) {
        runCatching {
            val localFile = activeVaultFile()
            require(localFile.isFile) { "No local ciphertext snapshot exists" }
            copyLocalFileToUri(localFile, destUri)
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Exported local ciphertext snapshot")
        }
    }

suspend fun VetraVaultController.importCsvBytes(
    csvBytes: ByteArray,
    format: CsvImportFormat,
): Result<CsvImportReport> = withContext(Dispatchers.IO) {
    try {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        if (handle.isReadOnlyLegacyKdbx3()) {
            return@withContext Result.failure(IllegalStateException("Read-only KDBX 3.1 vault cannot import CSV"))
        }
        val report = handle.importCsvEntries(csvBytes, format, targetGroupUuid = null)
        if (report.importedCount > 0) {
            persistActiveVault().getOrThrow()
        }
        diagnosticLog.record(
            DiagnosticCategory.SAF_WAL,
            "Imported ${report.importedCount} entries from ${format.name} CSV (skipped=${report.skippedCount})",
        )
        Result.success(report)
    } catch (t: Throwable) {
        Result.failure(t)
    } finally {
        Arrays.fill(csvBytes, 0.toByte())
    }
}

suspend fun VetraVaultController.exportDiagnosticsToUri(destUri: Uri): Result<Unit> =
    withContext(Dispatchers.IO) {
        runCatching {
            val text = diagnosticLog.exportText()
            SafAtomicWriter.writeBytesToContentResolverAtomically(
                contentResolver = appContext.contentResolver,
                uri = destUri,
                payload = text.toByteArray(Charsets.UTF_8),
            )
            Unit
        }
    }

suspend fun VetraVaultController.addAttachmentFromUri(entryUuid: String, sourceUri: Uri): Result<String> =
    withContext(Dispatchers.IO) {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        runCatching {
            val name = sanitizeDisplayName(
                rawName = queryDisplayName(sourceUri),
                fallback = "attachment_${System.currentTimeMillis()}.bin",
            )
            val pfd = appContext.contentResolver.openFileDescriptor(sourceUri, "r")
                ?: error("Unable to open selected file")
            pfd.use { fd ->
                handle.putAttachmentFromFd(entryUuid, name, fd.fd)
            }
            persistActiveVault().getOrThrow()
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Attachment added")
            name
        }
    }

suspend fun VetraVaultController.issueAttachmentPreviewIntent(
    entryUuid: String,
    attachmentName: String,
): Result<Intent> = withContext(Dispatchers.IO) {
    runCatching {
        val handle = sessionController.session.value?.vaultHandle
            ?: error("Vault is locked")
        check(!handle.isLocked()) { "Vault is locked" }
        val safeName = sanitizeDisplayName(attachmentName, fallback = "attachment.bin")
        val sizeBytes = runCatching {
            handle.getEntryDetail(entryUuid).attachments.firstOrNull { it.name == attachmentName }?.sizeBytes
        }.getOrNull()
        val ext = safeName.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        val grant = VetraAttachmentProvider.tokenRegistry.issueGrant(
            entryUuid = entryUuid,
            attachmentName = attachmentName,
            mimeType = mime,
            sizeBytes = sizeBytes,
            handle = handle,
        )
        val contentUri = VetraAttachmentProvider.buildAttachmentUri(appContext, grant.token)
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

suspend fun VetraVaultController.importSteamMaFile(
    payloadBytes: ByteArray,
    passphraseChars: CharArray?,
    zeroizePayloadOnReturn: Boolean = true,
): Result<String> = withContext(Dispatchers.IO) {
    var passBytes: ByteArray? = null
    try {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        passBytes = passphraseChars?.toZeroizableUtf8Bytes()
        val entryUuid = handle.importSteamMafile(
            payloadUtf8 = payloadBytes,
            passphraseUtf8 = passBytes,
        )
        persistActiveVault().getOrThrow()
        diagnosticLog.record(DiagnosticCategory.STEAM, "Imported Steam .maFile")
        Result.success(entryUuid)
    } catch (t: Throwable) {
        Result.failure(t)
    } finally {
        if (passphraseChars != null) Arrays.fill(passphraseChars, '\u0000')
        if (passBytes != null) Arrays.fill(passBytes, 0.toByte())
        if (zeroizePayloadOnReturn) Arrays.fill(payloadBytes, 0.toByte())
    }
}

suspend fun VetraVaultController.exportSteamMaFileToUri(entryUuid: String, destUri: Uri): Result<Unit> =
    withContext(Dispatchers.IO) {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        val exported = runCatching { handle.exportSteamMafile(entryUuid) }
            .getOrElse { return@withContext Result.failure(it) }
        try {
            SafAtomicWriter.writeBytesToContentResolverAtomically(
                contentResolver = appContext.contentResolver,
                uri = destUri,
                payload = exported,
            )
            diagnosticLog.record(DiagnosticCategory.STEAM, "Exported Steam .maFile")
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            Arrays.fill(exported, 0.toByte())
        }
    }

internal fun VetraVaultController.copyLocalFileToUri(src: File, destUri: Uri) {
    val outcome = SafAtomicWriter.writeToContentResolverAtomically(
        contentResolver = appContext.contentResolver,
        uri = destUri,
        sourceFile = src,
    )
    SafAtomicWriter.verifyContentResolverReadBack(
        contentResolver = appContext.contentResolver,
        uri = destUri,
        expectedByteCount = outcome.bytesWritten,
        expectedSha256Hex = outcome.sha256Hex,
    )
}

private const val MAX_VERIFY_KEYFILE_BYTES: Int = 10 * 1024 * 1024
private const val CARD_FRONT_PHOTO_ATTACHMENT: String = "vetra_card_front.jpg"

internal suspend fun VetraVaultController.readBoundKeyfileBytesCapped(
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

suspend fun VetraVaultController.saveCardPhotoAttachment(
    entryUuid: String,
    jpegBytes: ByteArray,
): Result<Unit> = withContext(Dispatchers.IO) {
    val handle = sessionController.session.value?.vaultHandle
        ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
    if (handle.isReadOnlyLegacyKdbx3()) {
        return@withContext Result.failure(IllegalStateException("Legacy KDBX 3.1 vault is read-only"))
    }
    val tmp = File(appContext.cacheDir, "card_photo_${System.nanoTime()}.jpg")
    try {
        tmp.writeBytes(jpegBytes)
        ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            handle.putAttachmentFromFd(entryUuid, CARD_FRONT_PHOTO_ATTACHMENT, pfd.fd)
        }
        persistActiveVault()
    } catch (t: Throwable) {
        Result.failure(t)
    } finally {
        runCatching { tmp.delete() }
    }
}

suspend fun VetraVaultController.importBitwardenJsonBytes(
    jsonBytes: ByteArray,
): Result<CsvImportReport> = withContext(Dispatchers.IO) {
    try {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        if (handle.isReadOnlyLegacyKdbx3()) {
            return@withContext Result.failure(IllegalStateException("Read-only KDBX 3.1 vault cannot import Bitwarden JSON"))
        }
        val report = handle.importBitwardenJson(jsonBytes, targetGroupUuid = null)
        if (report.importedCount > 0) persistActiveVault().getOrThrow()
        diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Imported ${report.importedCount} entries from Bitwarden JSON")
        Result.success(report)
    } catch (t: Throwable) {
        Result.failure(t)
    } finally {
        Arrays.fill(jsonBytes, 0.toByte())
    }
}

suspend fun VetraVaultController.importOtpauthMigrationUriText(
    uriText: String,
): Result<CsvImportReport> = withContext(Dispatchers.IO) {
    val bytes = uriText.trim().toByteArray(Charsets.UTF_8)
    try {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        if (handle.isReadOnlyLegacyKdbx3()) {
            return@withContext Result.failure(IllegalStateException("Read-only KDBX 3.1 vault cannot import 2FA migration"))
        }
        val report = handle.importOtpauthMigrationUri(bytes, targetGroupUuid = null)
        if (report.importedCount > 0) persistActiveVault().getOrThrow()
        diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Imported ${report.importedCount} 2FA accounts from Google Authenticator")
        Result.success(report)
    } catch (t: Throwable) {
        Result.failure(t)
    } finally {
        Arrays.fill(bytes, 0.toByte())
    }
}

suspend fun VetraVaultController.importStratumJsonBytes(
    jsonBytes: ByteArray,
): Result<CsvImportReport> = withContext(Dispatchers.IO) {
    try {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        if (handle.isReadOnlyLegacyKdbx3()) {
            return@withContext Result.failure(IllegalStateException("Read-only KDBX 3.1 vault cannot import Stratum JSON"))
        }
        val report = handle.importStratumJson(jsonBytes, targetGroupUuid = null)
        if (report.importedCount > 0) persistActiveVault().getOrThrow()
        diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Imported ${report.importedCount} 2FA accounts from Stratum JSON")
        Result.success(report)
    } catch (t: Throwable) {
        Result.failure(t)
    } finally {
        Arrays.fill(jsonBytes, 0.toByte())
    }
}

fun VetraVaultController.applyAutoBackupSchedule(
    enabled: Boolean,
    intervalDays: Int,
    maxRetainedCount: Int,
    requireCharging: Boolean,
) {
    val safeDays = intervalDays.coerceIn(1, 30)
    val safeRetained = maxRetainedCount.coerceIn(1, ScheduledVaultBackupConfig.MAX_RETAINED_BACKUPS)
    prefsStore.updateAutoBackup(
        enabled = enabled,
        intervalDays = safeDays,
        maxRetainedCount = safeRetained,
        requireCharging = requireCharging,
    )
    val vaultId = prefsStore.read().activeVaultId
    val scheduler = WorkManagerVaultBackupScheduler(appContext)
    if (enabled) {
        scheduler.schedule(
            ScheduledVaultBackupConfig(
                vaultId = vaultId,
                intervalHours = safeDays.toLong() * 24L,
                maxRetainedBackups = safeRetained,
                requireCharging = requireCharging,
            ),
        )
        diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Scheduled local encrypted backup every ${safeDays}d (keep=$safeRetained)")
    } else {
        scheduler.cancel(vaultId)
        diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Cancelled local encrypted auto-backup")
    }
}

suspend fun VetraVaultController.runLocalEncryptedBackupNow(
    maxRetainedCount: Int = prefsStore.read().autoBackupMaxRetainedCount,
): Result<LocalBackupResult> = withContext(Dispatchers.IO) {
    runCatching {
        val vaultId = prefsStore.read().activeVaultId
        val source = activeVaultFile(vaultId)
        val engine = LocalEncryptedVaultBackupEngine(File(appContext.filesDir, "vault_backups"))
        SafSyncRuntime.withSafSyncLock {
            engine.createRollingBackup(vaultId, source, maxRetainedCount)
        }.also { res ->
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Local encrypted backup result: ${res::class.simpleName}")
        }
    }
}
