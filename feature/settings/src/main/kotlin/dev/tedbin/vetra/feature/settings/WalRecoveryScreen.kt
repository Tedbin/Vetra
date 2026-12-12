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
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.storagesaf.WalState

@Immutable
data class WalRecoveryUiState(
    val vaultId: String,
    val boundSafUriDisplay: String? = null,
    val syncStatus: WalState? = null,
    val isPrivateSpaceIsolated: Boolean = false,
    val localSnapshotExists: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
)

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
                Text(
                    text = "Bound SAF URI: ${state.boundSafUriDisplay ?: "None (local-only vault)"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "WAL Sync Status: ${state.syncStatus?.name ?: "SYNCED"}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (state.isPrivateSpaceIsolated) {
                    Text(
                        text = "Android Private Space / Work Profile isolation detected (SecurityException). " +
                            "Remote SAF URI cannot cross profile boundaries; use Emergency Read-Only Snapshot or Export.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                state.statusMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !state.isBusy && state.boundSafUriDisplay != null,
                        onClick = onRetrySafSync,
                    ) {
                        Text(if (state.isBusy) "Syncing..." else "Retry SAF Sync")
                    }
                    if (state.localSnapshotExists) {
                        OutlinedButton(
                            enabled = !state.isBusy,
                            onClick = onOpenEmergencySnapshotReadOnly,
                        ) {
                            Text("Emergency Read-Only")
                        }
                    }
                }
                if (state.localSnapshotExists) {
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = onExportLocalSnapshot,
                    ) {
                        Text("Export Local Ciphertext Snapshot")
                    }
                }
            }
        }
    }
}
