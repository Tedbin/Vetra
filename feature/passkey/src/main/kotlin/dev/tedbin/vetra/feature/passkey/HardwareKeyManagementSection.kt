package dev.tedbin.vetra.feature.passkey

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import dev.tedbin.vetra.feature.passkeyhardware.HardwareTransportType
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.util.Arrays

@Immutable
data class HardwareKeyDeviceInfo(
    val transport: HardwareTransportType,
    val aaguidHex: String,
    val firmwareVersion: String,
    val protocolVersions: List<String> = emptyList(),
    val pinProtocols: List<Int> = emptyList(),
    val pinRetriesRemaining: Int? = null,
    val hasClientPin: Boolean = false,
    val supportsResidentKey: Boolean = false,
    val supportsUserVerification: Boolean = false,
    val supportsFido2: Boolean = true,
    val supportsHmacSecret: Boolean = false,
    val supportsCredMgmt: Boolean = false,
)

@Immutable
data class HardwareResidentCredentialSummary(
    val rpId: String,
    val rpName: String? = null,
    val userName: String,
    val userDisplayName: String? = null,
    val credentialIdPrefix: String,
)

@Immutable
data class HardwareKeyManagementState(
    val isScanning: Boolean = false,
    val activeTransport: HardwareTransportType? = null,
    val deviceInfo: HardwareKeyDeviceInfo? = null,
    val residentCredentials: List<HardwareResidentCredentialSummary> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

enum class HardwarePinMode { SET_PIN, CHANGE_PIN }

enum class HardwarePinValidationError {
    CURRENT_PIN_REQUIRED, NEW_PIN_TOO_SHORT, NEW_PIN_TOO_LONG_UTF8, CONFIRM_MISMATCH,
}

/**
 * Pure CTAP2 ClientPIN validation and zeroized CharArray submission policy.
 * Never retains plaintext Strings; all CharArray buffers are wiped in `finally`.
 */
object HardwarePinPolicy {
    const val MIN_PIN_CODE_POINTS = 4
    const val MAX_PIN_UTF8_BYTES = 63

    fun defaultModeFor(deviceInfo: HardwareKeyDeviceInfo?): HardwarePinMode =
        if (deviceInfo?.hasClientPin == true) HardwarePinMode.CHANGE_PIN else HardwarePinMode.SET_PIN

    fun utf8ByteLength(chars: CharArray): Int {
        if (chars.isEmpty()) return 0
        val byteBuf = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
        val len = byteBuf.remaining()
        if (byteBuf.hasArray()) Arrays.fill(byteBuf.array(), 0.toByte())
        return len
    }

    fun validate(
        mode: HardwarePinMode,
        currentPin: CharArray?,
        newPin: CharArray,
        confirmPin: CharArray,
    ): HardwarePinValidationError? = when {
        mode == HardwarePinMode.CHANGE_PIN && (currentPin == null || currentPin.isEmpty()) ->
            HardwarePinValidationError.CURRENT_PIN_REQUIRED
        Character.codePointCount(newPin, 0, newPin.size) < MIN_PIN_CODE_POINTS ->
            HardwarePinValidationError.NEW_PIN_TOO_SHORT
        utf8ByteLength(newPin) > MAX_PIN_UTF8_BYTES ->
            HardwarePinValidationError.NEW_PIN_TOO_LONG_UTF8
        !constantTimeEquals(newPin, confirmPin) ->
            HardwarePinValidationError.CONFIRM_MISMATCH
        else -> null
    }

    inline fun submitValidatedPin(
        mode: HardwarePinMode,
        currentPin: CharArray?,
        newPin: CharArray,
        confirmPin: CharArray,
        onValid: (currentPin: CharArray?, newPin: CharArray) -> Unit,
    ): HardwarePinValidationError? {
        try {
            val error = validate(mode, currentPin, newPin, confirmPin) ?: run {
                onValid(if (mode == HardwarePinMode.CHANGE_PIN) currentPin else null, newPin)
                return null
            }
            return error
        } finally {
            if (currentPin != null) Arrays.fill(currentPin, '\u0000')
            Arrays.fill(newPin, '\u0000')
            Arrays.fill(confirmPin, '\u0000')
        }
    }

    private fun constantTimeEquals(a: CharArray, b: CharArray): Boolean {
        var diff = a.size xor b.size
        for (i in 0 until maxOf(a.size, b.size)) {
            diff = diff or ((if (i < a.size) a[i].code else 0) xor (if (i < b.size) b[i].code else 0))
        }
        return diff == 0
    }
}

@Composable
fun HardwareKeyManagementSection(
    state: HardwareKeyManagementState,
    onScanHardwareKey: (HardwareTransportType) -> Unit,
    onSetPin: (CharArray) -> Unit,
    onChangePin: (currentPin: CharArray, newPin: CharArray) -> Unit,
    onRefreshResidentCredentials: () -> Unit,
    isScreenRecordingActive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.hw_key_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.hw_key_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !state.isScanning && !state.isBusy,
                onClick = { onScanHardwareKey(HardwareTransportType.NFC) },
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.hw_key_scan_nfc)) }
            OutlinedButton(
                enabled = !state.isScanning && !state.isBusy,
                onClick = { onScanHardwareKey(HardwareTransportType.USB_HID) },
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.hw_key_scan_usb)) }
        }
        if (state.isScanning) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.hw_key_scanning), style = MaterialTheme.typography.bodySmall)
            }
        }
        state.statusMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

        val info = state.deviceInfo
        if (info == null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Text(
                    text = stringResource(R.string.hw_key_no_device),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp),
                )
            }
        } else {
            HardwareDeviceInfoCard(info = info)
            HardwarePinManagementCard(
                info = info,
                isBusy = state.isBusy || state.isScanning,
                isScreenRecordingActive = isScreenRecordingActive,
                onSetPin = onSetPin,
                onChangePin = onChangePin,
            )
            HardwareResidentCredentialsCard(
                credentials = state.residentCredentials,
                isBusy = state.isBusy || state.isScanning,
                onRefresh = onRefreshResidentCredentials,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HardwareDeviceInfoCard(info: HardwareKeyDeviceInfo) {
    val transportLabel = stringResource(
        if (info.transport == HardwareTransportType.NFC) R.string.hw_key_transport_nfc else R.string.hw_key_transport_usb,
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.hw_key_info_title), style = MaterialTheme.typography.titleSmall)
            InfoGridRow(
                stringResource(R.string.hw_key_label_transport), transportLabel,
                stringResource(R.string.hw_key_label_firmware), info.firmwareVersion.ifBlank { "-" },
            )
            InfoGridRow(
                stringResource(R.string.hw_key_label_aaguid), info.aaguidHex.ifBlank { "-" },
                stringResource(R.string.hw_key_label_protocol), info.protocolVersions.joinToString(", ").ifBlank { "-" },
            )
            InfoGridRow(
                stringResource(R.string.hw_key_label_pin_protocol), info.pinProtocols.joinToString(", ") { "v$it" }.ifBlank { "-" },
                stringResource(R.string.hw_key_label_retries), info.pinRetriesRemaining?.toString() ?: stringResource(R.string.hw_key_retries_unknown),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (info.supportsFido2) AssistChip(onClick = {}, label = { Text(stringResource(R.string.hw_key_cap_fido2)) })
                if (info.hasClientPin) AssistChip(onClick = {}, label = { Text(stringResource(R.string.hw_key_cap_client_pin)) })
                if (info.supportsResidentKey) AssistChip(onClick = {}, label = { Text(stringResource(R.string.hw_key_cap_rk)) })
                if (info.supportsUserVerification) AssistChip(onClick = {}, label = { Text(stringResource(R.string.hw_key_cap_uv)) })
                if (info.supportsHmacSecret) AssistChip(onClick = {}, label = { Text(stringResource(R.string.hw_key_cap_prf)) })
                if (info.supportsCredMgmt) AssistChip(onClick = {}, label = { Text(stringResource(R.string.hw_key_cap_cred_mgmt)) })
            }
        }
    }
}

@Composable
private fun InfoGridRow(leftLabel: String, leftValue: String, rightLabel: String, rightValue: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            Text(leftLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(leftValue, style = MaterialTheme.typography.bodySmall)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(rightLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(rightValue, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun HardwarePinManagementCard(
    info: HardwareKeyDeviceInfo,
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

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.hw_key_pin_title), style = MaterialTheme.typography.titleSmall)
            if (isScreenRecordingActive) {
                Text(
                    text = stringResource(R.string.hw_key_pin_screen_recording_notice),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == HardwarePinMode.SET_PIN,
                    onClick = { mode = HardwarePinMode.SET_PIN; validationError = null },
                    label = { Text(stringResource(R.string.hw_key_pin_mode_set)) },
                )
                FilterChip(
                    selected = mode == HardwarePinMode.CHANGE_PIN,
                    onClick = { mode = HardwarePinMode.CHANGE_PIN; validationError = null },
                    label = { Text(stringResource(R.string.hw_key_pin_mode_change)) },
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
            Button(enabled = !isBusy, onClick = ::submit, modifier = Modifier.fillMaxWidth()) {
                val labelRes = if (mode == HardwarePinMode.CHANGE_PIN) R.string.hw_key_pin_submit_change else R.string.hw_key_pin_submit_set
                Text(stringResource(labelRes))
            }
        }
    }
}

@Composable
private fun HardwareResidentCredentialsCard(
    credentials: List<HardwareResidentCredentialSummary>,
    isBusy: Boolean,
    onRefresh: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.hw_key_rk_title), style = MaterialTheme.typography.titleSmall)
                TextButton(enabled = !isBusy, onClick = onRefresh) { Text(stringResource(R.string.hw_key_rk_refresh)) }
            }
            if (credentials.isEmpty()) {
                Text(
                    text = stringResource(R.string.hw_key_rk_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                credentials.forEachIndexed { idx, cred ->
                    if (idx > 0) HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(cred.rpName?.takeIf { it.isNotBlank() } ?: cred.rpId, style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "${cred.rpId} · ${cred.userName.ifBlank { cred.userDisplayName.orEmpty() }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.hw_key_rk_cred_prefix, cred.credentialIdPrefix),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
