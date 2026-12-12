package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import dev.tedbin.vetra.core.storagesaf.WalState

@Immutable
data class SettingsUiState(
    val hardwareKeystoreTier: HardwareKeystoreTier = HardwareKeystoreTier.UNAVAILABLE,
    val isScreenRecordingActive: Boolean = false,
    val clipboardClearDelaySec: Int = 30,
    val diagnosticSizeBytes: Int = 0,
    val diagnosticPreviewText: String = "",
)

@Immutable
data class WalRecoveryUiState(
    val vaultId: String,
    val syncStatus: WalState? = null,
    val isPrivateSpaceIsolated: Boolean = false,
    val localSnapshotExists: Boolean = false,
    val statusMessage: String? = null,
)

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onOpenSteamGuard: () -> Unit,
    onOpenDedup: () -> Unit,
    onOpenWalRecovery: () -> Unit,
    onExportStandardKdbx: () -> Unit,
    onClearDiagnosticLog: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDiagnostics by remember { mutableStateOf(false) }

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

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Hardware & Anti-Surveillance", style = MaterialTheme.typography.titleSmall)
                Text("Biometric Keystore Tier: ${state.hardwareKeystoreTier.name}", style = MaterialTheme.typography.bodyMedium)
                Text("Clipboard Auto-Clear: ${state.clipboardClearDelaySec}s (EXTRA_IS_SENSITIVE)", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = if (state.isScreenRecordingActive) {
                        "Screen Recording: ACTIVE (secrets masked)"
                    } else {
                        "Screen Recording Shield: Armed (FLAG_SECURE)"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Vault Tools", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenSteamGuard) { Text("Steam Guard") }
                    Button(onClick = onOpenDedup) { Text("Dedup & Audit") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenWalRecovery) { Text("WAL Recovery") }
                    OutlinedButton(onClick = onExportStandardKdbx) { Text("Export KDBX 4.1") }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Sanitized Diagnostic Log (${state.diagnosticSizeBytes} / 524288 B)", style = MaterialTheme.typography.titleSmall)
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

@Composable
fun WalRecoveryScreen(
    state: WalRecoveryUiState,
    onRetrySafSync: () -> Unit,
    onOpenEmergencySnapshotReadOnly: () -> Unit,
    onExportLocalSnapshot: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(onClick = onBackClick) { Text("Back") }
        Text(
            text = "WAL & Storage Recovery Wizard",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Vault ID: ${state.vaultId}", style = MaterialTheme.typography.titleSmall)
                Text("WAL Sync Status: ${state.syncStatus?.name ?: "SYNCED"}", style = MaterialTheme.typography.bodyMedium)
                if (state.isPrivateSpaceIsolated) {
                    Text(
                        text = "Android Private Space / Work Profile isolation detected (SecurityException). " +
                            "Remote SAF URI cannot cross profile boundaries; use Emergency Read-Only Snapshot or Export.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                state.statusMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRetrySafSync) { Text("Retry SAF Sync") }
                    if (state.localSnapshotExists) {
                        OutlinedButton(onClick = onOpenEmergencySnapshotReadOnly) {
                            Text("Emergency Read-Only")
                        }
                    }
                }
                if (state.localSnapshotExists) {
                    OutlinedButton(onClick = onExportLocalSnapshot) {
                        Text("Export Local Ciphertext Snapshot")
                    }
                }
            }
        }
    }
}
