package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import dev.tedbin.vetra.core.session.contentEqualsConstantTime
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Immutable
data class SettingsUiState(
    val hardwareKeystoreTier: HardwareKeystoreTier = HardwareKeystoreTier.UNAVAILABLE,
    val hasBiometricEnrolled: Boolean = false,
    val isReadOnlyLegacyKdbx3: Boolean = false,
    val isScreenRecordingActive: Boolean = false,
    val clipboardClearDelaySec: Int = 30,
    val autoLockBackgroundTimeoutSec: Int = 0,
    val activeVaultName: String = "Default Vault",
    val boundSafUriDisplay: String? = null,
    val selectedRekeyKeyfileName: String? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val diagnosticSizeBytes: Int = 0,
    val diagnosticPreviewText: String = "",
)

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onEnrollBiometric: () -> Unit,
    onDisableBiometric: () -> Unit,
    onRekeyMasterPassword: (newPasswordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
    onPickRekeyKeyfile: () -> Unit = {},
    onClearRekeyKeyfile: () -> Unit = {},
    onClipboardDelayChanged: (Int) -> Unit,
    onAutoLockTimeoutChanged: (Int) -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenCredentialProviderSettings: () -> Unit,
    onOpenSteamGuard: () -> Unit,
    onOpenDedup: () -> Unit,
    onOpenWalRecovery: () -> Unit,
    onExportStandardKdbx: () -> Unit,
    onSwitchVaultFile: () -> Unit,
    onClearDiagnosticLog: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDiagnostics by remember { mutableStateOf(false) }
    var showRekeyForm by remember { mutableStateOf(false) }
    var selectedKdfPreset by remember { mutableStateOf(KdfPreset.Argon2idBalanced) }
    var rekeyValidationError by remember { mutableStateOf<String?>(null) }
    // Plain remember (never rememberSaveable) so new master passwords never enter Bundles.
    val newPasswordState = remember { TextFieldState() }
    val confirmPasswordState = remember { TextFieldState() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(onClick = onBackClick) { Text("Back") }
        Text(
            text = "Settings & Security",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )

        state.statusMessage?.let { msg ->
            Text(text = msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
        state.errorMessage?.let { err ->
            Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Biometric Unlock (Class 3 CryptoObject)", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Hardware Keystore Tier: ${state.hardwareKeystoreTier.name}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = if (state.hasBiometricEnrolled) {
                        "Status: Enrolled for ${state.activeVaultName}"
                    } else {
                        "Status: Not enrolled"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !state.isBusy && state.hardwareKeystoreTier != HardwareKeystoreTier.UNAVAILABLE,
                        onClick = onEnrollBiometric,
                    ) {
                        Text(if (state.hasBiometricEnrolled) "Re-Enroll Biometric" else "Enroll Biometric")
                    }
                    if (state.hasBiometricEnrolled) {
                        OutlinedButton(
                            enabled = !state.isBusy,
                            onClick = onDisableBiometric,
                        ) {
                            Text("Disable")
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Master Key & Rekey", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(
                        enabled = !state.isBusy && !state.isReadOnlyLegacyKdbx3,
                        onClick = {
                            showRekeyForm = !showRekeyForm
                            rekeyValidationError = null
                            if (!showRekeyForm) {
                                newPasswordState.clearText()
                                confirmPasswordState.clearText()
                            }
                        },
                    ) {
                        Text(if (showRekeyForm) "Cancel" else "Change Master Password")
                    }
                }
                if (state.isReadOnlyLegacyKdbx3) {
                    Text(
                        text = "Upgrade KDBX 3.1 to KDBX 4.1 first to change master password.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (showRekeyForm && !state.isReadOnlyLegacyKdbx3) {
                    VetraSecurePasswordField(
                        state = newPasswordState,
                        label = "New Master Password",
                        enabled = !state.isBusy,
                    )
                    VetraSecurePasswordField(
                        state = confirmPasswordState,
                        label = "Confirm New Master Password",
                        enabled = !state.isBusy,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KdfPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = selectedKdfPreset == preset,
                                onClick = { selectedKdfPreset = preset },
                                label = { Text(preset.name.removePrefix("Argon2")) },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !state.isBusy, onClick = onPickRekeyKeyfile) {
                            Text(state.selectedRekeyKeyfileName?.let { "Keyfile: $it" } ?: "Attach Keyfile (Optional)")
                        }
                        if (state.selectedRekeyKeyfileName != null) {
                            OutlinedButton(enabled = !state.isBusy, onClick = onClearRekeyKeyfile) {
                                Text("Clear")
                            }
                        }
                    }
                    Text(
                        text = if (state.selectedRekeyKeyfileName == null) {
                            "No keyfile attached: new composite key will use Master Password only."
                        } else {
                            "New composite key will require both Master Password and ${state.selectedRekeyKeyfileName}."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    rekeyValidationError?.let { err ->
                        Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        enabled = !state.isBusy,
                        onClick = {
                            val pwSeq = newPasswordState.text
                            val confirmSeq = confirmPasswordState.text
                            when {
                                pwSeq.isEmpty() -> rekeyValidationError = "New password cannot be empty"
                                !pwSeq.contentEqualsConstantTime(confirmSeq) -> rekeyValidationError = "Passwords do not match"
                                else -> {
                                    val chars = pwSeq.toZeroizableCharArray()
                                    newPasswordState.clearText()
                                    confirmPasswordState.clearText()
                                    rekeyValidationError = null
                                    showRekeyForm = false
                                    onRekeyMasterPassword(chars, selectedKdfPreset)
                                }
                            }
                        },
                    ) {
                        Text("Apply New Master Key")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Anti-Surveillance & Auto-Lock", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = if (state.isScreenRecordingActive) {
                        "Screen Recording: ACTIVE (secrets masked)"
                    } else {
                        "Screen Recording Shield: Armed (FLAG_SECURE)"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("Clipboard Auto-Clear (EXTRA_IS_SENSITIVE)", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60).forEach { sec ->
                        FilterChip(
                            selected = state.clipboardClearDelaySec == sec,
                            onClick = { onClipboardDelayChanged(sec) },
                            label = { Text("${sec}s") },
                        )
                    }
                }
                Text("Background Auto-Lock Timeout", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(0 to "Immediate", 30 to "30s", 60 to "1 min", 300 to "5 min").forEach { (sec, label) ->
                        FilterChip(
                            selected = state.autoLockBackgroundTimeoutSec == sec,
                            onClick = { onAutoLockTimeoutChanged(sec) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("System Integration (Android 15–17)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenAutofillSettings) { Text("Autofill Settings") }
                    OutlinedButton(onClick = onOpenCredentialProviderSettings) { Text("Passkey Settings") }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Vault & Storage Tools", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = state.boundSafUriDisplay?.let { "SAF Binding: $it" } ?: "Storage: App Private KDBX",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenSteamGuard) { Text("Steam Guard") }
                    Button(onClick = onOpenDedup) { Text("Dedup & Audit") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenWalRecovery) { Text("WAL Recovery") }
                    OutlinedButton(onClick = onExportStandardKdbx) { Text("Export KDBX 4.1") }
                }
                OutlinedButton(onClick = onSwitchVaultFile) { Text("Switch / Bind External .kdbx") }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Sanitized Diagnostic Log (${state.diagnosticSizeBytes} / 524288 B)",
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showDiagnostics = !showDiagnostics }) {
                        Text(if (showDiagnostics) "Hide Preview" else "Preview Log")
                    }
                    OutlinedButton(onClick = onClearDiagnosticLog) { Text("Clear") }
                }
                if (showDiagnostics) {
                    Text(
                        text = state.diagnosticPreviewText.ifBlank { "(No diagnostic events recorded)" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
