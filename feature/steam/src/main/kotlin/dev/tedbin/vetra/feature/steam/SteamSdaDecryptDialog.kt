package dev.tedbin.vetra.feature.steam

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Base64

internal data class PendingOfflineMaFile(
    val fileName: String,
    val payloadBytes: ByteArray,
    val requiresManifest: Boolean,
) {
    fun zeroize() {
        payloadBytes.fill(0)
    }
}

/**
 * Pure offline heuristic matching Rust `is_encrypted_mafile_payload`:
 * returns `(isEncrypted, requiresManifest)`.
 */
internal fun detectEncryptedMaFilePayload(payload: ByteArray): Pair<Boolean, Boolean> {
    val text = runCatching { payload.decodeToString() }.getOrNull()?.trim().orEmpty()
    if (text.isEmpty()) return false to false
    if (text.startsWith("{")) {
        val hasPlainSecret = text.contains("\"shared_secret\"") && !text.contains("\"ciphertext\"")
        if (hasPlainSecret) return false to false
        val isEncryptedEnvelope = text.contains("\"encrypted\"") || text.contains("\"ciphertext\"")
        return isEncryptedEnvelope to false
    }
    val compact = text.filterNot { it.isWhitespace() }
    val decoded = runCatching { Base64.getDecoder().decode(compact) }.getOrNull()
    val isSdaCiphertext = decoded != null && decoded.size >= 16 && decoded.size % 16 == 0
    return isSdaCiphertext to isSdaCiphertext
}

internal fun readSteamDocumentCapped(
    context: Context,
    uri: Uri,
    fallbackName: String,
    maxBytes: Int = 512 * 1024,
): Pair<ByteArray, String>? {
    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                buf.fill(0)
                return null
            }
            out.write(buf, 0, read)
        }
        buf.fill(0)
        out.toByteArray()
    } ?: return null
    val rawName = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
    val safeName = rawName?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackName
    return bytes to safeName
}

@Composable
internal fun SteamSdaDecryptDialog(
    pending: PendingOfflineMaFile,
    isScreenRecordingActive: Boolean,
    onDecryptOffline: (payloadBytes: ByteArray, passphraseChars: CharArray, manifestBytes: ByteArray?) -> Unit,
    onBeforeLaunchExternalPicker: () -> Unit = {},
    onExternalPickerLaunchFailed: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val passphraseState = remember(pending.fileName) { TextFieldState() }
    var manifestBytes by remember(pending.fileName) { mutableStateOf<ByteArray?>(null) }
    var manifestName by remember(pending.fileName) { mutableStateOf<String?>(null) }

    fun clearLocal() {
        passphraseState.clearText()
        manifestBytes?.fill(0)
        manifestBytes = null
        manifestName = null
    }

    DisposableEffect(pending.fileName) {
        onDispose { clearLocal() }
    }

    val pickManifestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                readSteamDocumentCapped(context, uri, fallbackName = "manifest.json")
            } ?: return@launch
            manifestBytes?.fill(0)
            manifestBytes = loaded.first
            manifestName = loaded.second
        }
    }

    val canDecrypt = passphraseState.text.isNotBlank() && (!pending.requiresManifest || manifestBytes != null)

    VetraDialog(
        onDismissRequest = {
            clearLocal()
            pending.zeroize()
            onDismiss()
        },
        title = stringResource(R.string.steam_sda_decrypt_title),
        icon = VetraIcons.Security,
        confirmButton = {
            Button(
                enabled = canDecrypt,
                onClick = {
                    val passChars = passphraseState.text.toZeroizableCharArray()
                    val payloadCopy = pending.payloadBytes.copyOf()
                    val manifestCopy = manifestBytes?.copyOf()
                    clearLocal()
                    pending.zeroize()
                    onDecryptOffline(payloadCopy, passChars, manifestCopy)
                },
            ) {
                Text(stringResource(R.string.steam_sda_decrypt_action), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    clearLocal()
                    pending.zeroize()
                    onDismiss()
                },
            ) {
                Text(stringResource(R.string.steam_cancel), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = pending.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                VetraStatusPill(
                    text = stringResource(R.string.steam_sda_offline_badge),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Text(
                text = stringResource(
                    if (pending.requiresManifest) R.string.steam_sda_decrypt_desc else R.string.steam_sda_manifest_optional_hint,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = {
                    onBeforeLaunchExternalPicker()
                    runCatching { pickManifestLauncher.launch(arrayOf("application/json", "*/*")) }
                        .onFailure { onExternalPickerLaunchFailed() }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = manifestName?.let { stringResource(R.string.steam_sda_manifest_selected, it) }
                        ?: stringResource(R.string.steam_sda_pick_manifest),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            VetraSecurePasswordField(
                state = passphraseState,
                label = stringResource(R.string.steam_passphrase_label),
                isScreenRecordingActive = isScreenRecordingActive,
            )
        }
    }
}

@Composable
internal fun LegacyMaFilePassphraseDialog(
    fileName: String,
    isScreenRecordingActive: Boolean,
    onSubmit: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    val passphraseState = remember(fileName) { TextFieldState() }
    DisposableEffect(fileName) { onDispose { passphraseState.clearText() } }
    VetraDialog(
        onDismissRequest = { passphraseState.clearText(); onDismiss() },
        title = stringResource(R.string.steam_passphrase_title),
        icon = VetraIcons.Vault,
        confirmButton = {
            Button(
                onClick = {
                    val chars = passphraseState.text.toZeroizableCharArray()
                    passphraseState.clearText()
                    onSubmit(chars)
                },
            ) { Text(stringResource(R.string.steam_import_short), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
        },
        dismissButton = {
            TextButton(onClick = { passphraseState.clearText(); onDismiss() }) {
                Text(stringResource(R.string.steam_cancel), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        },
    ) {
        Text(
            text = stringResource(R.string.steam_passphrase_desc, fileName),
            style = MaterialTheme.typography.bodySmall,
        )
        VetraSecurePasswordField(
            state = passphraseState,
            label = stringResource(R.string.steam_passphrase_label),
            isScreenRecordingActive = isScreenRecordingActive,
        )
    }
}

@Composable
internal fun RecoveryCodeConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.steam_recovery_confirm_title),
        icon = VetraIcons.Security,
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(stringResource(R.string.steam_recovery_confirm_action), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.steam_cancel), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        },
    ) {
        Text(
            text = stringResource(R.string.steam_recovery_confirm_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
