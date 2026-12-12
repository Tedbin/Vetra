package dev.tedbin.vetra.feature.vault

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraGlassCard
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.contentEqualsConstantTime
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Composable
fun VaultUnlockScreen(
    glassState: VetraGlassState,
    activeVaultName: String,
    boundSafUriDisplay: String?,
    selectedKeyfileName: String?,
    isUnlocking: Boolean,
    errorMessage: String?,
    hasBiometricSlot: Boolean,
    onUnlockWithPassword: (CharArray) -> Unit,
    onUnlockWithBiometric: () -> Unit,
    onPickKeyfile: () -> Unit,
    onClearKeyfile: () -> Unit,
    onPickVaultFile: () -> Unit,
    onCreateNewVault: (vaultName: String, passwordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Plain remember (never rememberSaveable) so master password is NEVER saved in Bundles.
    val passwordState = remember { TextFieldState() }
    var showCreateDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Vetra",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = if (boundSafUriDisplay != null) {
                "Active Vault: $activeVaultName (SAF synced)"
            } else {
                "Active Vault: $activeVaultName (Local private storage)"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        VetraGlassCard(glassState = glassState, modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Unlock Single-KDBX Vault",
                    style = MaterialTheme.typography.titleMedium,
                )
                VetraSecurePasswordField(
                    state = passwordState,
                    label = "Master Password",
                    enabled = !isUnlocking,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !isUnlocking, onClick = onPickKeyfile) {
                        Text(selectedKeyfileName?.let { "Keyfile: $it" } ?: "Attach Keyfile (Optional)")
                    }
                    if (selectedKeyfileName != null) {
                        TextButton(enabled = !isUnlocking, onClick = onClearKeyfile) {
                            Text("Clear")
                        }
                    }
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        enabled = !isUnlocking,
                        onClick = {
                            val chars = passwordState.text.toZeroizableCharArray()
                            passwordState.clearText()
                            onUnlockWithPassword(chars)
                        },
                    ) {
                        Text(if (isUnlocking) "Unlocking..." else "Unlock")
                    }
                    if (hasBiometricSlot) {
                        OutlinedButton(
                            enabled = !isUnlocking,
                            onClick = onUnlockWithBiometric,
                        ) {
                            Text("Biometric")
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(enabled = !isUnlocking, onClick = onPickVaultFile) {
                Text("Open / Bind .kdbx")
            }
            OutlinedButton(enabled = !isUnlocking, onClick = { showCreateDialog = true }) {
                Text("New Vault")
            }
        }
    }

    if (showCreateDialog) {
        CreateVaultDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, chars, preset ->
                showCreateDialog = false
                onCreateNewVault(name, chars, preset)
            },
        )
    }
}

@Composable
private fun CreateVaultDialog(
    onDismiss: () -> Unit,
    onConfirm: (vaultName: String, passwordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
) {
    var vaultName by remember { mutableStateOf("Personal Vault") }
    var selectedPreset by remember { mutableStateOf(KdfPreset.Argon2idBalanced) }
    var localError by remember { mutableStateOf<String?>(null) }
    val pwState = remember { TextFieldState() }
    val confirmState = remember { TextFieldState() }

    AlertDialog(
        onDismissRequest = {
            pwState.clearText()
            confirmState.clearText()
            onDismiss()
        },
        title = { Text("Create New KDBX 4.1 Vault") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vaultName,
                    onValueChange = { vaultName = it },
                    label = { Text("Vault Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VetraSecurePasswordField(state = pwState, label = "Master Password")
                VetraSecurePasswordField(state = confirmState, label = "Confirm Password")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    KdfPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedPreset == preset,
                            onClick = { selectedPreset = preset },
                            label = { Text(preset.name.removePrefix("Argon2")) },
                        )
                    }
                }
                if (localError != null) {
                    Text(
                        text = localError!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val pwSeq = pwState.text
                    val confirmSeq = confirmState.text
                    when {
                        vaultName.isBlank() -> localError = "Vault name is required"
                        pwSeq.isEmpty() -> localError = "Master password is required"
                        !pwSeq.contentEqualsConstantTime(confirmSeq) -> localError = "Passwords do not match"
                        else -> {
                            val chars = pwSeq.toZeroizableCharArray()
                            pwState.clearText()
                            confirmState.clearText()
                            onConfirm(vaultName.trim(), chars, selectedPreset)
                        }
                    }
                },
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    pwState.clearText()
                    confirmState.clearText()
                    onDismiss()
                },
            ) {
                Text("Cancel")
            }
        },
    )
}
