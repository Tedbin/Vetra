package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Composable
fun SteamGuardScreen(
    state: SteamGuardUiState,
    isScreenRecordingActive: Boolean,
    pendingEncryptedMaFileName: String? = null,
    onEvent: (SteamGuardEvent) -> Unit,
    onCopyCode: (String) -> Unit,
    onImportMaFileClick: () -> Unit,
    onExportMaFileClick: (entryUuid: String) -> Unit,
    onSubmitMaFilePassphrase: (CharArray) -> Unit = {},
    onDismissMaFilePassphrase: () -> Unit = {},
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showQrLoginDialog by remember { mutableStateOf(false) }
    var showTokenDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedButton(onClick = onBackClick) { Text("Back") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !state.isBusy,
                    onClick = { onEvent(SteamGuardEvent.AlignSteamTime) },
                ) { Text("Align Time") }
                Button(onClick = onImportMaFileClick) { Text("Import .maFile") }
            }
        }

        Text(
            text = "Steam Guard",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )

        if (state.statusMessage != null) {
            Text(state.statusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        if (state.errorMessage != null) {
            Text(
                text = state.errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (state.accounts.isEmpty()) {
            Text(
                text = "No Steam Guard accounts imported yet. Import a plaintext SDA, encrypted SDA, or Monica .maFile.",
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.accounts.forEach { acc ->
                    FilterChip(
                        selected = acc.entryUuid == state.selectedEntryUuid,
                        onClick = { onEvent(SteamGuardEvent.SelectAccount(acc.entryUuid)) },
                        label = { Text(acc.accountName.ifBlank { acc.steamId }) },
                    )
                }
            }

            val selected = state.accounts.firstOrNull { it.entryUuid == state.selectedEntryUuid }
            val otp = selected?.let { state.codeByEntryUuid[it.entryUuid] }
            if (selected != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(selected.accountName.ifBlank { selected.steamId }, style = MaterialTheme.typography.titleMedium)
                                val displayCode = if (isScreenRecordingActive) "•••••" else (otp?.code ?: "-----")
                                Text(
                                    text = displayCode,
                                    style = VetraSecretTypography.otpHero,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Remaining: ${otp?.remainingSec ?: 0}s | Offset: ${state.timeOffsetSec}s",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (otp != null) {
                                VetraOtpCountdownRing(
                                    remainingSeconds = otp.remainingSec.coerceAtLeast(0),
                                    periodSeconds = otp.periodSec.coerceAtLeast(1),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!isScreenRecordingActive && otp != null) {
                                Button(onClick = { onCopyCode(otp.code) }) { Text("Copy Code") }
                            }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = { onEvent(SteamGuardEvent.RefreshConfirmations) },
                            ) { Text("Confirmations") }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = { showQrLoginDialog = true },
                            ) { Text("QR Login") }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = { showTokenDialog = true },
                            ) { Text("Tokens") }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = { onExportMaFileClick(selected.entryUuid) },
                            ) { Text("Export .maFile") }
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.confirmations, key = { it.id }) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(item.headline, style = MaterialTheme.typography.titleSmall)
                            if (item.summary.isNotBlank()) {
                                Text(item.summary, style = MaterialTheme.typography.bodySmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !state.isBusy,
                                    onClick = { onEvent(SteamGuardEvent.RespondConfirmation(item, allow = true)) },
                                ) { Text("Allow") }
                                OutlinedButton(
                                    enabled = !state.isBusy,
                                    onClick = { onEvent(SteamGuardEvent.RespondConfirmation(item, allow = false)) },
                                ) { Text("Reject") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQrLoginDialog) {
        val qrState = remember { TextFieldState() }
        AlertDialog(
            onDismissRequest = {
                qrState.clearText()
                showQrLoginDialog = false
            },
            title = { Text("Steam QR Login Approval") },
            text = {
                VetraSecurePasswordField(
                    state = qrState,
                    label = "Steam QR Challenge URI (https://s.team/q/...)",
                    isScreenRecordingActive = isScreenRecordingActive,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chars = qrState.text.toZeroizableCharArray()
                        qrState.clearText()
                        showQrLoginDialog = false
                        onEvent(SteamGuardEvent.SignQrLoginChallenge(chars))
                    },
                ) { Text("Sign & Approve") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        qrState.clearText()
                        showQrLoginDialog = false
                    },
                ) { Text("Cancel") }
            },
        )
    }

    if (showTokenDialog) {
        val accessState = remember { TextFieldState() }
        val refreshState = remember { TextFieldState() }
        AlertDialog(
            onDismissRequest = {
                accessState.clearText()
                refreshState.clearText()
                showTokenDialog = false
            },
            title = { Text("Update Steam Session Tokens") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VetraSecurePasswordField(
                        state = accessState,
                        label = "Access Token (optional)",
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                    VetraSecurePasswordField(
                        state = refreshState,
                        label = "Refresh Token (optional)",
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val accessChars = if (accessState.text.isNotEmpty()) accessState.text.toZeroizableCharArray() else null
                        val refreshChars = if (refreshState.text.isNotEmpty()) refreshState.text.toZeroizableCharArray() else null
                        accessState.clearText()
                        refreshState.clearText()
                        showTokenDialog = false
                        onEvent(SteamGuardEvent.UpdateSessionTokens(accessChars, refreshChars))
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        accessState.clearText()
                        refreshState.clearText()
                        showTokenDialog = false
                    },
                ) { Text("Cancel") }
            },
        )
    }

    if (pendingEncryptedMaFileName != null) {
        val passphraseState = remember(pendingEncryptedMaFileName) { TextFieldState() }
        AlertDialog(
            onDismissRequest = {
                passphraseState.clearText()
                onDismissMaFilePassphrase()
            },
            title = { Text("Encrypted .maFile Passphrase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter passphrase to decrypt $pendingEncryptedMaFileName:",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    VetraSecurePasswordField(
                        state = passphraseState,
                        label = "SDA Passphrase",
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chars = passphraseState.text.toZeroizableCharArray()
                        passphraseState.clearText()
                        onSubmitMaFilePassphrase(chars)
                    },
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        passphraseState.clearText()
                        onDismissMaFilePassphrase()
                    },
                ) { Text("Cancel") }
            },
        )
    }
}
