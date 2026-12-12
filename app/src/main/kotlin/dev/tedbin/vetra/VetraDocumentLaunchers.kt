package dev.tedbin.vetra

import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import dev.tedbin.vetra.core.model.CsvImportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Arrays

/**
 * Encapsulates all SAF OpenDocument / CreateDocument ActivityResult launchers and
 * ephemeral keyfile / encrypted `.maFile` byte buffers so [MainActivity] stays focused
 * on lifecycle, security flags, and composition.
 *
 * Security invariant: Only the non-secret SAF URI + display name of a bound keyfile are
 * persisted via [VetraPreferencesStore.updateBoundKeyfile]; raw keyfile bytes are kept
 * strictly in memory and zeroized on lock/destroy/clear.
 */
class VetraDocumentLaunchers(
    private val activity: FragmentActivity,
    private val vetraAppProvider: () -> VetraApplication,
    private val controllerProvider: () -> VetraVaultController,
    private val onPrefsUpdated: () -> Unit,
    private val onResetHighMemoryAck: () -> Unit,
    private val onUnlockBusyChanged: (Boolean) -> Unit,
    private val onUnlockError: (String?) -> Unit,
    private val onSettingsStatus: (String?) -> Unit,
    private val onSettingsError: (String?) -> Unit,
) {
    val selectedKeyfileNameState = mutableStateOf<String?>(null)
    val pendingEncryptedMaFileNameState = mutableStateOf<String?>(null)
    val steamReloadNonce = mutableIntStateOf(0)
    val attachmentReloadNonce = mutableIntStateOf(0)

    var selectedKeyfileBytes: ByteArray? = null
        private set
    private var pendingEncryptedMaFileBytes: ByteArray? = null
    private var pendingAttachmentEntryUuid: String? = null
    private var pendingExportMaFileEntryUuid: String? = null
    private var pendingCsvFormat: CsvImportFormat = CsvImportFormat.Chrome

    private val pickExternalKdbxLauncher = activity.registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        activity.lifecycleScope.launch {
            onUnlockBusyChanged(true)
            onUnlockError(null)
            controllerProvider().bindExternalSafVault(uri)
                .onSuccess { name ->
                    onPrefsUpdated()
                    onResetHighMemoryAck()
                    clearSelectedKeyfile(clearPersisted = true)
                    onSettingsStatus("Switched to $name")
                }
                .onFailure { err ->
                    onUnlockError(err.message ?: "Failed to bind .kdbx file")
                }
            onUnlockBusyChanged(false)
        }
    }

    private val pickKeyfileLauncher = activity.registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        activity.lifecycleScope.launch {
            val controller = controllerProvider()
            runCatching {
                activity.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val loaded = withContext(Dispatchers.IO) {
                val bytes = readUriBytesCapped(uri, 1024 * 1024)
                val name = if (bytes != null) controller.queryDisplayName(uri) else null
                bytes to name
            }
            val (bytes, name) = loaded
            if (bytes != null) {
                val displayName = controller.sanitizeDisplayName(name, fallback = "keyfile")
                clearSelectedKeyfile(clearPersisted = false)
                selectedKeyfileBytes = bytes
                selectedKeyfileNameState.value = displayName
                controller.prefsStore.updateBoundKeyfile(uri.toString(), displayName)
                onPrefsUpdated()
            } else {
                onUnlockError("Unable to read keyfile (max 1 MiB)")
            }
        }
    }

    private val pickAttachmentLauncher = activity.registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val entryUuid = pendingAttachmentEntryUuid
        pendingAttachmentEntryUuid = null
        if (uri == null || entryUuid == null) return@registerForActivityResult
        activity.lifecycleScope.launch {
            controllerProvider().addAttachmentFromUri(entryUuid, uri)
                .onSuccess { attachmentReloadNonce.intValue += 1 }
                .onFailure { err -> onSettingsError(err.message) }
        }
    }

    private val pickMaFileLauncher = activity.registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        activity.lifecycleScope.launch {
            val controller = controllerProvider()
            val loaded = withContext(Dispatchers.IO) {
                val bytes = readUriBytesCapped(uri, 512 * 1024)
                val name = if (bytes != null) controller.queryDisplayName(uri) else null
                bytes to name
            }
            val bytes = loaded.first ?: return@launch
            val displayName = controller.sanitizeDisplayName(loaded.second, fallback = "account.maFile")
            var handedOffToPending = false
            try {
                controller.importSteamMaFile(bytes, passphraseChars = null, zeroizePayloadOnReturn = false)
                    .onSuccess {
                        steamReloadNonce.intValue += 1
                    }
                    .onFailure {
                        pendingEncryptedMaFileBytes?.fill(0)
                        pendingEncryptedMaFileBytes = bytes
                        pendingEncryptedMaFileNameState.value = displayName
                        handedOffToPending = true
                    }
            } finally {
                if (!handedOffToPending) {
                    Arrays.fill(bytes, 0.toByte())
                }
            }
        }
    }

    private val pickCsvLauncher = activity.registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val fmt = pendingCsvFormat
        activity.lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) { readUriBytesCapped(uri, 16 * 1024 * 1024) }
            if (bytes == null) {
                onSettingsError("Unable to read CSV file (max 16 MiB)")
                return@launch
            }
            controllerProvider().importCsvBytes(bytes, fmt)
                .onSuccess { report ->
                    onSettingsError(null)
                    onSettingsStatus("Imported ${report.importedCount} entries from ${fmt.name} CSV (skipped ${report.skippedCount})")
                }
                .onFailure { err ->
                    onSettingsError(err.message ?: "CSV import failed")
                }
        }
    }

    private val exportStandardKdbxLauncher = activity.registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        activity.lifecycleScope.launch {
            controllerProvider().exportStandardKdbxToUri(uri)
                .onSuccess { onSettingsStatus("Exported standard KDBX 4.1 successfully") }
                .onFailure { err -> onSettingsError(err.message ?: "Export failed") }
        }
    }

    private val exportLocalSnapshotLauncher = activity.registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        activity.lifecycleScope.launch {
            controllerProvider().exportLocalSnapshotToUri(uri)
                .onSuccess { onSettingsStatus("Exported local ciphertext snapshot") }
                .onFailure { err -> onSettingsError(err.message ?: "Snapshot export failed") }
        }
    }

    private val exportMaFileLauncher = activity.registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val entryUuid = pendingExportMaFileEntryUuid
        pendingExportMaFileEntryUuid = null
        if (uri == null || entryUuid == null) return@registerForActivityResult
        activity.lifecycleScope.launch {
            controllerProvider().exportSteamMaFileToUri(entryUuid, uri)
                .onSuccess { onSettingsStatus("Exported Steam .maFile") }
                .onFailure { err -> onSettingsError(err.message ?: "Export .maFile failed") }
        }
    }

    private val exportDiagnosticsLauncher = activity.registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        activity.lifecycleScope.launch {
            controllerProvider().exportDiagnosticsToUri(uri)
                .onSuccess {
                    onSettingsError(null)
                    onSettingsStatus("Exported sanitized diagnostic log")
                }
                .onFailure { err -> onSettingsError(err.message ?: "Diagnostic log export failed") }
        }
    }

    fun restorePersistedKeyfileIfBound() {
        val controller = controllerProvider()
        val prefs = controller.prefsStore.read()
        val uriStr = prefs.boundKeyfileUri ?: return
        if (selectedKeyfileBytes != null) return
        val parsedUri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return
        activity.lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) { readUriBytesCapped(parsedUri, 1024 * 1024) }
            if (bytes != null) {
                selectedKeyfileBytes?.fill(0)
                selectedKeyfileBytes = bytes
                selectedKeyfileNameState.value = prefs.boundKeyfileDisplayName ?: "keyfile"
            } else {
                controller.prefsStore.updateBoundKeyfile(null, null)
                onPrefsUpdated()
            }
        }
    }

    fun launchPickKeyfile() {
        vetraAppProvider().suppressNextBackgroundLockOnce()
        pickKeyfileLauncher.launch(arrayOf("*/*"))
    }

    fun launchPickExternalKdbx() {
        vetraAppProvider().suppressNextBackgroundLockOnce()
        pickExternalKdbxLauncher.launch(arrayOf("*/*"))
    }

    fun launchImportCsv(format: CsvImportFormat) {
        pendingCsvFormat = format
        vetraAppProvider().suppressNextBackgroundLockOnce()
        pickCsvLauncher.launch(arrayOf("text/*", "application/csv", "*/*"))
    }

    fun launchExportStandardKdbx() {
        vetraAppProvider().suppressNextBackgroundLockOnce()
        exportStandardKdbxLauncher.launch("vetra-export.kdbx")
    }

    fun launchExportLocalSnapshot() {
        vetraAppProvider().suppressNextBackgroundLockOnce()
        exportLocalSnapshotLauncher.launch("vetra-snapshot.kdbx")
    }

    fun launchExportDiagnostics() {
        vetraAppProvider().suppressNextBackgroundLockOnce()
        exportDiagnosticsLauncher.launch("vetra-diagnostics.txt")
    }

    fun launchAddAttachment(entryUuid: String) {
        pendingAttachmentEntryUuid = entryUuid
        vetraAppProvider().suppressNextBackgroundLockOnce()
        pickAttachmentLauncher.launch(arrayOf("*/*"))
    }

    fun launchImportSteamMaFile() {
        vetraAppProvider().suppressNextBackgroundLockOnce()
        pickMaFileLauncher.launch(arrayOf("*/*"))
    }

    fun launchExportSteamMaFile(entryUuid: String) {
        pendingExportMaFileEntryUuid = entryUuid
        vetraAppProvider().suppressNextBackgroundLockOnce()
        exportMaFileLauncher.launch("steam-guard.maFile")
    }

    fun submitMaFilePassphrase(passChars: CharArray) {
        val payload = pendingEncryptedMaFileBytes
        pendingEncryptedMaFileBytes = null
        pendingEncryptedMaFileNameState.value = null
        if (payload == null) {
            Arrays.fill(passChars, '\u0000')
            return
        }
        activity.lifecycleScope.launch {
            try {
                controllerProvider().importSteamMaFile(payload, passChars, zeroizePayloadOnReturn = true)
                    .onSuccess { steamReloadNonce.intValue += 1 }
                    .onFailure { err -> onSettingsError(err.message) }
            } finally {
                Arrays.fill(payload, 0.toByte())
            }
        }
    }

    fun dismissMaFilePassphrase() {
        pendingEncryptedMaFileBytes?.fill(0)
        pendingEncryptedMaFileBytes = null
        pendingEncryptedMaFileNameState.value = null
    }

    fun clearSelectedKeyfile(clearPersisted: Boolean = false) {
        selectedKeyfileBytes?.fill(0)
        selectedKeyfileBytes = null
        selectedKeyfileNameState.value = null
        if (clearPersisted) {
            controllerProvider().prefsStore.updateBoundKeyfile(null, null)
            onPrefsUpdated()
        }
    }

    fun close() {
        clearSelectedKeyfile(clearPersisted = false)
        dismissMaFilePassphrase()
    }

    private fun readUriBytesCapped(uri: Uri, maxBytes: Int): ByteArray? = runCatching {
        activity.contentResolver.openInputStream(uri)?.use { stream ->
            val buf = stream.readNBytes(maxBytes + 1)
            if (buf.size > maxBytes) null else buf
        }
    }.getOrNull()
}
