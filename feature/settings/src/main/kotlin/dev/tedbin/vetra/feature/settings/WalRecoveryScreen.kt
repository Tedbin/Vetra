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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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
    val isVaultUnlocked: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
)

@Composable
fun WalRecoveryScreen(
    state: WalRecoveryUiState,
    onRetrySafSync: () -> Unit,
    onBidirectionalMerge: () -> Unit = {},
    onOverwriteRemoteWithLocal: () -> Unit = {},
    onOverwriteLocalWithRemote: () -> Unit = {},
    onExportLocalSnapshot: () -> Unit,
    onBackClick: () -> Unit,
    conflictItems: List<EntryConflictItem> = emptyList(),
    onApplyMergedConflicts: (List<ResolvedEntryConflict>) -> Unit = {},
    immediateFlushEnabled: Boolean = false,
    onToggleImmediateFlush: (Boolean) -> Unit = {},
    isScreenRecordingActive: Boolean = false,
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
                            "Remote SAF URI cannot cross profile boundaries; export ciphertext snapshot to recover.",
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
                    if (state.boundSafUriDisplay != null && state.isVaultUnlocked) {
                        Button(
                            enabled = !state.isBusy,
                            onClick = onBidirectionalMerge,
                        ) {
                            Text("Bidirectional Merge")
                        }
                    }
                }
                if (state.boundSafUriDisplay != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.isVaultUnlocked) {
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = onOverwriteRemoteWithLocal,
                            ) {
                                Text("Keep Local")
                            }
                        }
                        OutlinedButton(
                            enabled = !state.isBusy,
                            onClick = onOverwriteLocalWithRemote,
                        ) {
                            Text("Keep Remote")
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

        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.m5_t2_immediate_flush_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(R.string.m5_t2_immediate_flush_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = immediateFlushEnabled,
                    enabled = !state.isBusy,
                    onCheckedChange = onToggleImmediateFlush,
                )
            }
        }

        if (conflictItems.isNotEmpty()) {
            ConflictMergeCenter(
                conflictItems = conflictItems,
                onApplyMergedConflicts = onApplyMergedConflicts,
                isScreenRecordingActive = isScreenRecordingActive,
                isBusy = state.isBusy,
            )
        }
    }
}
