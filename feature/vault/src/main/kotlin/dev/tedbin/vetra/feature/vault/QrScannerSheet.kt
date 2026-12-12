package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.session.toZeroizableCharArray

/**
 * 100% offline QR / OTP URI import sheet (zero network dependencies).
 * Accepts `otpauth://`, `otpauth-migration://`, or Steam QR login challenge URIs
 * via secure non-saveable `TextFieldState` and zeroizes the transient buffer immediately.
 */
@Composable
fun QrScannerSheet(
    isScreenRecordingActive: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onSubmitUri: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    val uriState = remember { TextFieldState() }
    var localError by remember { mutableStateOf<String?>(null) }
    val emptyErrorText = stringResource(R.string.qr_error_empty)

    VetraSheet(onDismissRequest = {
        uriState.clearText()
        onDismiss()
    }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(VetraIcons.QrCode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.qr_sheet_title), style = MaterialTheme.typography.titleLarge)
            }
            Text(
                text = stringResource(R.string.qr_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            VetraSecurePasswordField(
                state = uriState,
                label = stringResource(R.string.qr_uri_label),
                isScreenRecordingActive = isScreenRecordingActive,
                revealLabel = stringResource(R.string.detail_reveal),
                hideLabel = stringResource(R.string.detail_hide),
            )

            (localError ?: errorMessage)?.let { err ->
                Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            statusMessage?.let { msg ->
                Text(text = msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        uriState.clearText()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.edit_cancel))
                }
                Button(
                    onClick = {
                        val seq = uriState.text
                        if (seq.isBlank()) {
                            localError = emptyErrorText
                            return@Button
                        }
                        localError = null
                        val chars = seq.toZeroizableCharArray()
                        uriState.clearText()
                        onSubmitUri(chars)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.qr_import_action))
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
