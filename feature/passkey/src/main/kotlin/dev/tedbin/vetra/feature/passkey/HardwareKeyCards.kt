package dev.tedbin.vetra.feature.passkey

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import dev.tedbin.vetra.feature.passkeyhardware.HardwareTransportType

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HardwareDeviceInfoCard(
    info: HardwareKeyDeviceInfo,
    index: Int = 0,
    totalCount: Int = 1,
) {
    val extended = LocalVetraExtendedColors.current
    val transportLabel = stringResource(
        if (info.transport == HardwareTransportType.NFC) R.string.hw_key_transport_nfc else R.string.hw_key_transport_usb,
    )
    VetraConnectedCard(
        index = index,
        count = totalCount,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.hw_key_info_title), style = MaterialTheme.typography.titleSmall)
            InfoGridRow(
                leftLabel = stringResource(R.string.hw_key_label_transport),
                leftValue = transportLabel,
                rightLabel = stringResource(R.string.hw_key_label_firmware),
                rightValue = info.firmwareVersion.ifBlank { "-" },
                rightMonospace = true,
            )
            InfoGridRow(
                leftLabel = stringResource(R.string.hw_key_label_aaguid),
                leftValue = info.aaguidHex.ifBlank { "-" },
                rightLabel = stringResource(R.string.hw_key_label_protocol),
                rightValue = info.protocolVersions.joinToString(", ").ifBlank { "-" },
                leftMonospace = true,
                rightMonospace = true,
            )
            InfoGridRow(
                leftLabel = stringResource(R.string.hw_key_label_pin_protocol),
                leftValue = info.pinProtocols.joinToString(", ") { "v$it" }.ifBlank { "-" },
                rightLabel = stringResource(R.string.hw_key_label_retries),
                rightValue = info.pinRetriesRemaining?.toString() ?: stringResource(R.string.hw_key_retries_unknown),
                leftMonospace = true,
                rightMonospace = true,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val badgeBg = extended.hardwareBadgeContainer
                val badgeFg = extended.hardwareBadgeContent
                if (info.supportsFido2) VetraStatusPill(stringResource(R.string.hw_key_cap_fido2), containerColor = badgeBg, contentColor = badgeFg)
                if (info.hasClientPin) VetraStatusPill(stringResource(R.string.hw_key_cap_client_pin), containerColor = badgeBg, contentColor = badgeFg)
                if (info.supportsResidentKey) VetraStatusPill(stringResource(R.string.hw_key_cap_rk), containerColor = badgeBg, contentColor = badgeFg)
                if (info.supportsUserVerification) VetraStatusPill(stringResource(R.string.hw_key_cap_uv), containerColor = badgeBg, contentColor = badgeFg)
                if (info.supportsHmacSecret) VetraStatusPill(stringResource(R.string.hw_key_cap_prf), containerColor = badgeBg, contentColor = badgeFg)
                if (info.supportsCredMgmt) VetraStatusPill(stringResource(R.string.hw_key_cap_cred_mgmt), containerColor = badgeBg, contentColor = badgeFg)
            }
        }
    }
}

@Composable
private fun InfoGridRow(
    leftLabel: String,
    leftValue: String,
    rightLabel: String,
    rightValue: String,
    leftMonospace: Boolean = false,
    rightMonospace: Boolean = false,
) {
    val monoStyle = MaterialTheme.typography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontFeatureSettings = "tnum, zero",
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(leftLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (leftMonospace) {
                VetraForceLtr { Text(leftValue, style = monoStyle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            } else {
                Text(leftValue, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(rightLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (rightMonospace) {
                VetraForceLtr { Text(rightValue, style = monoStyle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            } else {
                Text(rightValue, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun HardwarePinManagementCard(
    info: HardwareKeyDeviceInfo,
    index: Int = 0,
    totalCount: Int = 1,
    isBusy: Boolean,
    isScreenRecordingActive: Boolean,
    onSetPin: (CharArray) -> Unit,
    onChangePin: (CharArray, CharArray) -> Unit,
) {
    var mode by remember(info.aaguidHex, info.hasClientPin) { mutableStateOf(HardwarePinPolicy.defaultModeFor(info)) }
    val currentPinState = remember { TextFieldState() }
    val newPinState = remember { TextFieldState() }
    val confirmPinState = remember { TextFieldState() }
    var validationError by remember { mutableStateOf<HardwarePinValidationError?>(null) }
    val showLabel = stringResource(R.string.hw_key_pin_show)
    val hideLabel = stringResource(R.string.hw_key_pin_hide)
    DisposableEffect(Unit) {
        onDispose { currentPinState.clearText(); newPinState.clearText(); confirmPinState.clearText() }
    }

    fun submit() {
        val curChars = if (mode == HardwarePinMode.CHANGE_PIN) currentPinState.text.toZeroizableCharArray() else null
        val newChars = newPinState.text.toZeroizableCharArray()
        val confirmChars = confirmPinState.text.toZeroizableCharArray()
        validationError = HardwarePinPolicy.submitValidatedPin(mode, curChars, newChars, confirmChars) { cur, next ->
            currentPinState.clearText(); newPinState.clearText(); confirmPinState.clearText()
            if (mode == HardwarePinMode.CHANGE_PIN && cur != null) onChangePin(cur.copyOf(), next.copyOf())
            else onSetPin(next.copyOf())
        }
    }

    VetraConnectedCard(
        index = index,
        count = totalCount,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.hw_key_pin_title), style = MaterialTheme.typography.titleSmall)
            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(
                    label = stringResource(R.string.hw_key_pin_screen_recording_notice),
                    accessibilityDescription = stringResource(R.string.hw_key_pin_screen_recording_notice),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == HardwarePinMode.SET_PIN,
                    onClick = { mode = HardwarePinMode.SET_PIN; validationError = null },
                    label = { Text(stringResource(R.string.hw_key_pin_mode_set)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = mode == HardwarePinMode.CHANGE_PIN,
                    onClick = { mode = HardwarePinMode.CHANGE_PIN; validationError = null },
                    label = { Text(stringResource(R.string.hw_key_pin_mode_change)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            if (mode == HardwarePinMode.CHANGE_PIN) {
                VetraSecurePasswordField(
                    state = currentPinState, label = stringResource(R.string.hw_key_pin_current),
                    enabled = !isBusy, isScreenRecordingActive = isScreenRecordingActive,
                    revealLabel = showLabel, hideLabel = hideLabel, imeAction = ImeAction.Next,
                )
            }
            VetraSecurePasswordField(
                state = newPinState, label = stringResource(R.string.hw_key_pin_new),
                enabled = !isBusy, isScreenRecordingActive = isScreenRecordingActive,
                revealLabel = showLabel, hideLabel = hideLabel, imeAction = ImeAction.Next,
            )
            VetraSecurePasswordField(
                state = confirmPinState, label = stringResource(R.string.hw_key_pin_confirm),
                enabled = !isBusy, isScreenRecordingActive = isScreenRecordingActive,
                revealLabel = showLabel, hideLabel = hideLabel, imeAction = ImeAction.Done, onKeyboardAction = ::submit,
            )
            validationError?.let { err ->
                val resId = when (err) {
                    HardwarePinValidationError.CURRENT_PIN_REQUIRED -> R.string.hw_key_pin_err_current_required
                    HardwarePinValidationError.NEW_PIN_TOO_SHORT -> R.string.hw_key_pin_err_too_short
                    HardwarePinValidationError.NEW_PIN_TOO_LONG_UTF8 -> R.string.hw_key_pin_err_too_long
                    HardwarePinValidationError.CONFIRM_MISMATCH -> R.string.hw_key_pin_err_mismatch
                }
                Text(stringResource(resId), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Button(
                enabled = !isBusy,
                onClick = ::submit,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                val labelRes = if (mode == HardwarePinMode.CHANGE_PIN) R.string.hw_key_pin_submit_change else R.string.hw_key_pin_submit_set
                Text(stringResource(labelRes))
            }
        }
    }
}

@Composable
internal fun HardwareResidentCredentialsCard(
    credentials: List<HardwareResidentCredentialSummary>,
    index: Int = 0,
    totalCount: Int = 1,
    isBusy: Boolean,
    onRefresh: () -> Unit,
) {
    VetraConnectedCard(
        index = index,
        count = totalCount,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.hw_key_rk_title), style = MaterialTheme.typography.titleSmall)
                TextButton(
                    enabled = !isBusy,
                    onClick = onRefresh,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.hw_key_rk_refresh))
                }
            }
            if (credentials.isEmpty()) {
                Text(
                    text = stringResource(R.string.hw_key_rk_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                credentials.forEachIndexed { idx, cred ->
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = cred.rpName?.takeIf { it.isNotBlank() } ?: cred.rpId,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        VetraForceLtr {
                            Text(
                                text = "${cred.rpId} · ${cred.userName.ifBlank { cred.userDisplayName.orEmpty() }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        VetraForceLtr {
                            Text(
                                text = stringResource(R.string.hw_key_rk_cred_prefix, cred.credentialIdPrefix),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontFeatureSettings = "tnum, zero",
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
