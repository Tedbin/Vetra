package dev.tedbin.vetra.feature.passkey

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraHardwareKeyGuideVector
import dev.tedbin.vetra.core.designsystem.VetraHardwareKeyTransport
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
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
    val guideTransport = when (state.activeTransport ?: state.deviceInfo?.transport) {
        HardwareTransportType.NFC -> VetraHardwareKeyTransport.NFC
        HardwareTransportType.USB_HID -> VetraHardwareKeyTransport.USB_C
        null -> VetraHardwareKeyTransport.BOTH
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        VetraConnectedCard(
            index = 0,
            count = 1,
            contentPadding = PaddingValues(16.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.hw_key_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth().semantics { heading() },
                )
                VetraHardwareKeyGuideVector(
                    transport = guideTransport,
                    animatePulse = state.isScanning,
                    width = 160.dp,
                    height = 112.dp,
                )
                Text(
                    text = stringResource(R.string.hw_key_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        enabled = !state.isScanning && !state.isBusy,
                        onClick = { onScanHardwareKey(HardwareTransportType.NFC) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.hw_key_scan_nfc))
                    }
                    OutlinedButton(
                        enabled = !state.isScanning && !state.isBusy,
                        onClick = { onScanHardwareKey(HardwareTransportType.USB_HID) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.hw_key_scan_usb))
                    }
                }
                if (state.isScanning) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.hw_key_scanning), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        state.statusMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

        val info = state.deviceInfo
        if (info == null) {
            VetraConnectedCard(
                index = 0,
                count = 1,
                contentPadding = PaddingValues(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.hw_key_no_device),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                HardwareDeviceInfoCard(info = info, index = 0, totalCount = 3)
                HardwarePinManagementCard(
                    info = info,
                    index = 1,
                    totalCount = 3,
                    isBusy = state.isBusy || state.isScanning,
                    isScreenRecordingActive = isScreenRecordingActive,
                    onSetPin = onSetPin,
                    onChangePin = onChangePin,
                )
                HardwareResidentCredentialsCard(
                    credentials = state.residentCredentials,
                    index = 2,
                    totalCount = 3,
                    isBusy = state.isBusy || state.isScanning,
                    onRefresh = onRefreshResidentCredentials,
                )
            }
        }
    }
}
