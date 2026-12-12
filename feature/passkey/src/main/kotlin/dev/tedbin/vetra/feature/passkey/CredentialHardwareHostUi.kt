package dev.tedbin.vetra.feature.passkey

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Composable
internal fun CredentialHardwareHostContent(
    mode: String,
    rpId: String?,
    statusText: String,
    errorText: String?,
    isBusy: Boolean,
    isUnlocked: Boolean,
    onUnlockWithPassword: (CharArray) -> Unit,
    onSavePasskey: () -> Unit,
    onSignPasskey: () -> Unit,
    onContinueUnlocked: () -> Unit,
    onUseHardwareKey: () -> Unit,
    onCancel: () -> Unit,
) {
    // Non-saveable TextFieldState so master password never enters Android SavedState.
    val passwordState = remember { TextFieldState() }
    VetraTheme {
        Surface {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (rpId.isNullOrBlank()) "Vetra Passkey ($mode)" else "Vetra Passkey · $rpId",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(text = statusText, style = MaterialTheme.typography.bodyMedium)
                errorText?.let { err ->
                    Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (!isUnlocked) {
                    VetraSecurePasswordField(
                        state = passwordState,
                        label = "Master Password",
                        enabled = !isBusy,
                    )
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            val chars = passwordState.text.toZeroizableCharArray()
                            passwordState.clearText()
                            onUnlockWithPassword(chars)
                        },
                    ) {
                        Text(if (isBusy) "Unlocking..." else "Unlock Vault")
                    }
                } else {
                    when (mode) {
                        CredentialHardwareHostActivity.MODE_CREATE -> Button(
                            enabled = !isBusy,
                            onClick = onSavePasskey,
                        ) {
                            Text(if (isBusy) "Saving..." else "Save Passkey to Vetra Vault")
                        }
                        CredentialHardwareHostActivity.MODE_ASSERT -> Button(
                            enabled = !isBusy,
                            onClick = onSignPasskey,
                        ) {
                            Text(if (isBusy) "Signing..." else "Sign with Vetra Passkey")
                        }
                        else -> Button(
                            enabled = !isBusy,
                            onClick = onContinueUnlocked,
                        ) {
                            Text("Continue with Unlocked Vault")
                        }
                    }
                    OutlinedButton(enabled = !isBusy, onClick = onUseHardwareKey) {
                        Text("Use USB / NFC Hardware Key")
                    }
                }
                OutlinedButton(enabled = !isBusy, onClick = onCancel) {
                    Text("Cancel")
                }
            }
        }
    }
}
