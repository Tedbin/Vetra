package dev.tedbin.vetra.feature.passkey

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Composable
internal fun CredentialHardwareHostContent(
    mode: String,
    rpId: String?,
    statusText: String,
    errorText: String?,
    isBusy: Boolean,
    isUnlocked: Boolean,
    isScreenRecordingActive: Boolean,
    themeMode: VetraThemeMode,
    amoledBlack: Boolean,
    colorPalette: VetraColorPalette,
    hardwarePinState: TextFieldState,
    onUnlockWithPassword: (CharArray) -> Unit,
    onSavePasskey: () -> Unit,
    onSignPasskey: () -> Unit,
    onContinueUnlocked: () -> Unit,
    onUseHardwareKey: () -> Unit,
    onCancel: () -> Unit,
) {
    // Non-saveable TextFieldState so master password never enters Android SavedState.
    val passwordState = remember { TextFieldState() }
    DisposableEffect(Unit) {
        onDispose {
            passwordState.clearText()
            hardwarePinState.clearText()
        }
    }
    VetraTheme(
        themeMode = themeMode,
        amoledBlack = amoledBlack,
        colorPalette = colorPalette,
        glassEnabled = false,
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val baseTitle = stringResource(R.string.passkey_host_title)
                Text(
                    text = if (rpId.isNullOrBlank()) "$baseTitle ($mode)" else "$baseTitle · $rpId",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(text = statusText, style = MaterialTheme.typography.bodyMedium)
                errorText?.let { err ->
                    Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (!isUnlocked) {
                    VetraSecurePasswordField(
                        state = passwordState,
                        label = stringResource(R.string.passkey_host_master_password),
                        enabled = !isBusy,
                        isScreenRecordingActive = isScreenRecordingActive,
                        revealLabel = stringResource(R.string.passkey_host_reveal_secret),
                        hideLabel = stringResource(R.string.passkey_host_hide_secret),
                    )
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            val chars = passwordState.text.toZeroizableCharArray()
                            passwordState.clearText()
                            onUnlockWithPassword(chars)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(
                                if (isBusy) R.string.passkey_host_unlocking else R.string.passkey_host_unlock,
                            ),
                        )
                    }
                } else {
                    when (mode) {
                        CredentialHardwareHostActivity.MODE_CREATE -> Button(
                            enabled = !isBusy,
                            onClick = onSavePasskey,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                stringResource(
                                    if (isBusy) R.string.passkey_host_saving else R.string.passkey_host_save,
                                ),
                            )
                        }
                        CredentialHardwareHostActivity.MODE_ASSERT -> Button(
                            enabled = !isBusy,
                            onClick = onSignPasskey,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                stringResource(
                                    if (isBusy) R.string.passkey_host_signing else R.string.passkey_host_sign,
                                ),
                            )
                        }
                        else -> Button(
                            enabled = !isBusy,
                            onClick = onContinueUnlocked,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.passkey_host_continue))
                        }
                    }
                }

                if (mode == CredentialHardwareHostActivity.MODE_CREATE || mode == CredentialHardwareHostActivity.MODE_ASSERT) {
                    VetraSecurePasswordField(
                        state = hardwarePinState,
                        label = stringResource(R.string.passkey_host_hardware_pin_label),
                        enabled = !isBusy,
                        isScreenRecordingActive = isScreenRecordingActive,
                        revealLabel = stringResource(R.string.passkey_host_reveal_secret),
                        hideLabel = stringResource(R.string.passkey_host_hide_secret),
                    )
                    Text(
                        text = stringResource(R.string.passkey_host_nfc_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = onUseHardwareKey,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.passkey_host_use_hardware))
                    }
                }

                OutlinedButton(
                    enabled = !isBusy,
                    onClick = {
                        passwordState.clearText()
                        hardwarePinState.clearText()
                        onCancel()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.passkey_host_cancel))
                }
            }
        }
    }
}
