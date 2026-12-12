package dev.tedbin.vetra

import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import dev.tedbin.vetra.core.session.DiagnosticCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.Arrays

/**
 * Attachment streaming, KDBX export, and Steam `.maFile` I/O extensions for [VetraVaultController].
 */
suspend fun VetraVaultController.exportStandardKdbxToUri(destUri: Uri): Result<Unit> =
    withContext(Dispatchers.IO) {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        runCatching {
            val stagingPath = safStorageEngine.allocateStagingPath("export")
            try {
                vaultEngine.newCancelToken().use { token ->
                    handle.encodeKdbxToPath(stagingPath, token)
                }
                copyLocalFileToUri(File(stagingPath), destUri)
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

suspend fun VetraVaultController.addAttachmentFromUri(entryUuid: String, sourceUri: Uri): Result<String> =
    withContext(Dispatchers.IO) {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        runCatching {
            val name = queryDisplayName(sourceUri) ?: "attachment_${System.currentTimeMillis()}"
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

fun VetraVaultController.issueAttachmentPreviewIntent(entryUuid: String, attachmentName: String): Result<Intent> =
    runCatching {
        val handle = sessionController.session.value?.vaultHandle
            ?: error("Vault is locked")
        val ext = attachmentName.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        val grant = VetraAttachmentProvider.tokenRegistry.issueGrant(
            entryUuid = entryUuid,
            attachmentName = attachmentName,
            mimeType = mime,
            handle = handle,
        )
        val contentUri = VetraAttachmentProvider.buildAttachmentUri(appContext, grant.token)
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

suspend fun VetraVaultController.importSteamMaFile(
    payloadBytes: ByteArray,
    passphraseChars: CharArray?,
): Result<String> = withContext(Dispatchers.IO) {
    val handle = sessionController.session.value?.vaultHandle
        ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
    val passBytes = passphraseChars?.concatToString()?.encodeToByteArray()
    try {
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
    }
}

suspend fun VetraVaultController.exportSteamMaFileToUri(entryUuid: String, destUri: Uri): Result<Unit> =
    withContext(Dispatchers.IO) {
        val handle = sessionController.session.value?.vaultHandle
            ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        val exported = runCatching { handle.exportSteamMafile(entryUuid) }
            .getOrElse { return@withContext Result.failure(it) }
        try {
            val out = appContext.contentResolver.openOutputStream(destUri, "wt")
                ?: error("Unable to open destination file")
            out.use { it.write(exported) }
            diagnosticLog.record(DiagnosticCategory.STEAM, "Exported Steam .maFile")
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            Arrays.fill(exported, 0.toByte())
        }
    }

internal fun VetraVaultController.copyLocalFileToUri(src: File, destUri: Uri) {
    val out = appContext.contentResolver.openOutputStream(destUri, "wt")
        ?: error("Unable to open destination URI for writing")
    out.use { output ->
        FileInputStream(src).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                output.write(buf, 0, read)
            }
            output.flush()
        }
    }
}
