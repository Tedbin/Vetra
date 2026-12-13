package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Composable
internal fun SteamGuardDialogs(
    showQrLoginDialog: Boolean,
    showTokenDialog: Boolean,
    pendingEncryptedMaFileName: String?,
    isScreenRecordingActive: Boolean,
    onDismissQrLogin: () -> Unit,
    onDismissTokenDialog: () -> Unit,
    onEvent: (SteamGuardEvent) -> Unit,
    onSubmitMaFilePassphrase: (CharArray) -> Unit,
    onDismissMaFilePassphrase: () -> Unit,
) {
    if (showQrLoginDialog) {
        val qrState = remember { TextFieldState() }
        DisposableEffect(Unit) { onDispose { qrState.clearText() } }
        VetraDialog(
            onDismissRequest = { qrState.clearText(); onDismissQrLogin() },
            title = stringResource(R.string.steam_qr_dialog_title),
            icon = VetraIcons.QrCode,
            confirmButton = {
                Button(
                    onClick = {
                        val chars = qrState.text.toZeroizableCharArray()
                        qrState.clearText()
                        onDismissQrLogin()
                        onEvent(SteamGuardEvent.SignQrLoginChallenge(chars))
                    },
                ) { Text(stringResource(R.string.steam_qr_approve)) }
            },
            dismissButton = {
                TextButton(onClick = { qrState.clearText(); onDismissQrLogin() }) {
                    Text(stringResource(R.string.steam_cancel))
                }
            },
        ) {
            VetraSecurePasswordField(
                state = qrState,
                label = stringResource(R.string.steam_qr_dialog_label),
                isScreenRecordingActive = isScreenRecordingActive,
            )
        }
    }

    if (showTokenDialog) {
        val accessState = remember { TextFieldState() }
        val refreshState = remember { TextFieldState() }
        DisposableEffect(Unit) {
            onDispose {
                accessState.clearText()
                refreshState.clearText()
            }
        }
        VetraDialog(
            onDismissRequest = { accessState.clearText(); refreshState.clearText(); onDismissTokenDialog() },
            title = stringResource(R.string.steam_token_dialog_title),
            icon = VetraIcons.Key,
            confirmButton = {
                Button(
                    onClick = {
                        val accessChars = if (accessState.text.isNotEmpty()) accessState.text.toZeroizableCharArray() else null
                        val refreshChars = if (refreshState.text.isNotEmpty()) refreshState.text.toZeroizableCharArray() else null
                        accessState.clearText()
                        refreshState.clearText()
                        onDismissTokenDialog()
                        onEvent(SteamGuardEvent.UpdateSessionTokens(accessChars, refreshChars))
                    },
                ) { Text(stringResource(R.string.steam_save)) }
            },
            dismissButton = {
                TextButton(onClick = { accessState.clearText(); refreshState.clearText(); onDismissTokenDialog() }) {
                    Text(stringResource(R.string.steam_cancel))
                }
            },
        ) {
            VetraSecurePasswordField(
                state = accessState,
                label = stringResource(R.string.steam_access_token),
                isScreenRecordingActive = isScreenRecordingActive,
            )
            VetraSecurePasswordField(
                state = refreshState,
                label = stringResource(R.string.steam_refresh_token),
                isScreenRecordingActive = isScreenRecordingActive,
            )
        }
    }

    if (pendingEncryptedMaFileName != null) {
        val passphraseState = remember(pendingEncryptedMaFileName) { TextFieldState() }
        DisposableEffect(pendingEncryptedMaFileName) { onDispose { passphraseState.clearText() } }
        VetraDialog(
            onDismissRequest = { passphraseState.clearText(); onDismissMaFilePassphrase() },
            title = stringResource(R.string.steam_passphrase_title),
            icon = VetraIcons.Vault,
            confirmButton = {
                Button(
                    onClick = {
                        val chars = passphraseState.text.toZeroizableCharArray()
                        passphraseState.clearText()
                        onSubmitMaFilePassphrase(chars)
                    },
                ) { Text(stringResource(R.string.steam_import_short)) }
            },
            dismissButton = {
                TextButton(onClick = { passphraseState.clearText(); onDismissMaFilePassphrase() }) {
                    Text(stringResource(R.string.steam_cancel))
                }
            },
        ) {
            Text(
                text = stringResource(R.string.steam_passphrase_desc, pendingEncryptedMaFileName),
                style = MaterialTheme.typography.bodySmall,
            )
            VetraSecurePasswordField(
                state = passphraseState,
                label = stringResource(R.string.steam_passphrase_label),
                isScreenRecordingActive = isScreenRecordingActive,
            )
        }
    }
}
