package dev.tedbin.vetra.feature.passkey

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraCrystalShieldEmblem
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraHardwareKeyGuideVector
import dev.tedbin.vetra.core.designsystem.VetraHardwareKeyTransport
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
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
    val showHardwareSection = mode == CredentialHardwareHostActivity.MODE_CREATE ||
        mode == CredentialHardwareHostActivity.MODE_ASSERT

    VetraTheme(
        themeMode = themeMode,
        amoledBlack = amoledBlack,
        colorPalette = colorPalette,
        glassEnabled = false,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .imePadding()
                    .padding(top = 12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(
                        topStart = VetraM3eTokens.ModalSheetTopRadius,
                        topEnd = VetraM3eTokens.ModalSheetTopRadius,
                    ),
                    color = VetraM3eTokens.modalSurfaceContainerColor(),
                    border = VetraM3eTokens.chromeBorderStroke(),
                    tonalElevation = 0.dp,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PasskeyHostHeader(mode = mode, rpId = rpId)
                        VetraScreenRecordingBanner(
                            visible = isScreenRecordingActive,
                            message = stringResource(R.string.passkey_host_screen_recording_warning),
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            errorText?.let { err ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = err,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }
                            }

                            if (showHardwareSection) {
                                HardwareKeyGuideSection()
                            }

                            if (!isUnlocked) {
                                val submitUnlock = {
                                    val chars = passwordState.text.toZeroizableCharArray()
                                    passwordState.clearText()
                                    onUnlockWithPassword(chars)
                                }
                                VetraSecurePasswordField(
                                    state = passwordState,
                                    label = stringResource(R.string.passkey_host_master_password),
                                    enabled = !isBusy,
                                    isScreenRecordingActive = isScreenRecordingActive,
                                    imeAction = ImeAction.Done,
                                    onKeyboardAction = submitUnlock,
                                    revealLabel = stringResource(R.string.passkey_host_reveal_secret),
                                    hideLabel = stringResource(R.string.passkey_host_hide_secret),
                                )
                                Button(
                                    enabled = !isBusy,
                                    onClick = submitUnlock,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        stringResource(
                                            if (isBusy) R.string.passkey_host_unlocking else R.string.passkey_host_unlock,
                                        ),
                                    )
                                }
                            } else {
                                PasskeyPrimaryUnlockedButton(
                                    mode = mode,
                                    isBusy = isBusy,
                                    onSavePasskey = onSavePasskey,
                                    onSignPasskey = onSignPasskey,
                                    onContinueUnlocked = onContinueUnlocked,
                                )
                            }

                            if (showHardwareSection) {
                                VetraSecurePasswordField(
                                    state = hardwarePinState,
                                    label = stringResource(R.string.passkey_host_hardware_pin_label),
                                    enabled = !isBusy,
                                    isScreenRecordingActive = isScreenRecordingActive,
                                    imeAction = ImeAction.Done,
                                    onKeyboardAction = onUseHardwareKey,
                                    revealLabel = stringResource(R.string.passkey_host_reveal_secret),
                                    hideLabel = stringResource(R.string.passkey_host_hide_secret),
                                )
                                OutlinedButton(
                                    enabled = !isBusy,
                                    onClick = onUseHardwareKey,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.passkey_host_use_hardware))
                                }
                            }
                        }

                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = {
                                passwordState.clearText()
                                hardwarePinState.clearText()
                                onCancel()
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.passkey_host_cancel))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PasskeyHostHeader(mode: String, rpId: String?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VetraCrystalShieldEmblem(
            size = 34.dp,
            primaryColor = MaterialTheme.colorScheme.primary,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.passkey_host_title),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                border = VetraM3eTokens.cardBorderStroke(),
            ) {
                VetraForceLtr {
                    Text(
                        text = rpId?.takeIf { it.isNotBlank() } ?: mode,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HardwareKeyGuideSection() {
    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().height(140.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            VetraHardwareKeyGuideVector(
                transport = VetraHardwareKeyTransport.BOTH,
                width = 148.dp,
                height = 92.dp,
                animatePulse = true,
            )
            Text(
                text = stringResource(R.string.passkey_host_nfc_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PasskeyPrimaryUnlockedButton(
    mode: String,
    isBusy: Boolean,
    onSavePasskey: () -> Unit,
    onSignPasskey: () -> Unit,
    onContinueUnlocked: () -> Unit,
) {
    when (mode) {
        CredentialHardwareHostActivity.MODE_CREATE -> Button(
            enabled = !isBusy,
            onClick = onSavePasskey,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(stringResource(if (isBusy) R.string.passkey_host_saving else R.string.passkey_host_save))
        }
        CredentialHardwareHostActivity.MODE_ASSERT -> Button(
            enabled = !isBusy,
            onClick = onSignPasskey,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(stringResource(if (isBusy) R.string.passkey_host_signing else R.string.passkey_host_sign))
        }
        else -> Button(
            enabled = !isBusy,
            onClick = onContinueUnlocked,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.passkey_host_continue))
        }
    }
}
