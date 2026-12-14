package dev.tedbin.vetra

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.tedbin.vetra.core.storagesaf.LocalBackupResult
import dev.tedbin.vetra.feature.settings.AutoBackupSchedulePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

internal data class Phase3SettingsActionState(
    val statusMessage: String?,
    val errorMessage: String?,
    val feedbackNonce: Int,
    val onImportBitwardenJson: () -> Unit,
    val onImportOtpauthMigrationUri: (String) -> Unit,
    val onImportStratumJson: () -> Unit,
    val onAutoBackupPolicyChanged: (AutoBackupSchedulePolicy) -> Unit,
    val onRunAutoBackupNow: () -> Unit,
)

private const val MAX_JSON_IMPORT_BYTES = 16 * 1024 * 1024

/**
 * Composable coordinator for Phase 3 Settings actions:
 * - Bitwarden `.json` & Stratum `.json` SAF file pickers with background-lock suppression
 * - Google Authenticator `otpauth-migration://` offline URI import
 * - Local encrypted auto-backup policy persistence, WorkManager scheduling, and immediate backup
 */
@Composable
internal fun rememberPhase3SettingsActions(
    controller: VetraVaultController,
    scope: CoroutineScope,
    onBeforeLaunchExternalPicker: () -> Unit,
    onExternalPickerLaunchFailed: () -> Unit,
): Phase3SettingsActionState {
    val context = LocalContext.current
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var feedbackNonce by remember { mutableIntStateOf(0) }

    fun postStatus(msg: String) {
        statusMsg = msg
        errorMsg = null
        feedbackNonce += 1
    }

    fun postError(msg: String) {
        errorMsg = msg
        statusMsg = null
        feedbackNonce += 1
    }

    suspend fun readUriBytesCapped(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_JSON_IMPORT_BYTES) return@use null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }

    val bitwardenLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = readUriBytesCapped(uri)
            if (bytes == null) {
                postError("Failed to read Bitwarden JSON file (or exceeds 16 MiB)")
                return@launch
            }
            controller.importBitwardenJsonBytes(bytes)
                .onSuccess { rep -> postStatus("Imported ${rep.importedCount} entries from Bitwarden JSON") }
                .onFailure { err -> postError(err.message ?: "Bitwarden JSON import failed") }
        }
    }

    val stratumLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = readUriBytesCapped(uri)
            if (bytes == null) {
                postError("Failed to read Stratum JSON file (or exceeds 16 MiB)")
                return@launch
            }
            controller.importStratumJsonBytes(bytes)
                .onSuccess { rep -> postStatus("Imported ${rep.importedCount} 2FA accounts from Stratum JSON") }
                .onFailure { err -> postError(err.message ?: "Stratum JSON import failed") }
        }
    }

    return Phase3SettingsActionState(
        statusMessage = statusMsg,
        errorMessage = errorMsg,
        feedbackNonce = feedbackNonce,
        onImportBitwardenJson = {
            onBeforeLaunchExternalPicker()
            runCatching { bitwardenLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
                .onFailure {
                    onExternalPickerLaunchFailed()
                    postError("Unable to open file picker")
                }
        },
        onImportOtpauthMigrationUri = { uriText ->
            scope.launch {
                controller.importOtpauthMigrationUriText(uriText)
                    .onSuccess { rep -> postStatus("Imported ${rep.importedCount} 2FA accounts offline") }
                    .onFailure { err -> postError(err.message ?: "Google Authenticator import failed") }
            }
        },
        onImportStratumJson = {
            onBeforeLaunchExternalPicker()
            runCatching { stratumLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
                .onFailure {
                    onExternalPickerLaunchFailed()
                    postError("Unable to open file picker")
                }
        },
        onAutoBackupPolicyChanged = { policy ->
            val safe = policy.normalized()
            controller.applyAutoBackupSchedule(
                enabled = safe.isEnabled,
                intervalDays = safe.intervalDays,
                maxRetainedCount = safe.maxRetainedCount,
                requireCharging = safe.requireCharging,
            )
            postStatus(
                if (safe.isEnabled) {
                    "Local encrypted auto-backup scheduled (every ${safe.intervalDays}d, keep ${safe.maxRetainedCount})"
                } else {
                    "Local encrypted auto-backup disabled"
                },
            )
        },
        onRunAutoBackupNow = {
            scope.launch {
                controller.runLocalEncryptedBackupNow()
                    .onSuccess { res ->
                        when (res) {
                            is LocalBackupResult.Created ->
                                postStatus("Encrypted local backup created (${res.backupFile.name})")
                            is LocalBackupResult.SkippedUnchanged ->
                                postStatus("Latest local backup is already up to date")
                            is LocalBackupResult.Failed ->
                                postError(res.reason)
                        }
                    }
                    .onFailure { err -> postError(err.message ?: "Local encrypted backup failed") }
            }
        },
    )
}
