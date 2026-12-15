package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBackClick, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                            Icon(VetraIcons.Back, contentDescription = stringResource(R.string.wal_back_desc))
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.settings_wal_recovery),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
                VetraScreenRecordingBanner(
                    visible = isScreenRecordingActive,
                    message = stringResource(R.string.m5_t2_screen_recording_mask_notice),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VetraM3eTokens.ListHorizontalPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
        ) {
            VetraConnectedCard(position = ConnectedCardPosition.Single) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val isConflict = state.syncStatus == WalState.CONFLICT_PENDING_UNLOCK
                        val statusText = when (state.syncStatus) {
                            WalState.CONFLICT_PENDING_UNLOCK -> stringResource(R.string.wal_status_conflict)
                            WalState.PENDING_SAF_COMMIT -> stringResource(R.string.wal_status_pending_saf)
                            null -> stringResource(R.string.wal_status_synced)
                        }
                        VetraForceLtr {
                            Text(
                                text = stringResource(R.string.wal_vault_id_format, state.vaultId),
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        VetraStatusPill(
                            text = statusText,
                            containerColor = if (isConflict) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                            contentColor = if (isConflict) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        )
                    }
                    val safDisplay = state.boundSafUriDisplay ?: stringResource(R.string.wal_bound_saf_uri_none)
                    VetraForceLtr {
                        Text(
                            text = stringResource(R.string.wal_bound_saf_uri_format, safDisplay),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.isPrivateSpaceIsolated) {
                        Text(
                            text = stringResource(R.string.wal_private_space_warning),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    state.statusMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            enabled = !state.isBusy && state.boundSafUriDisplay != null,
                            modifier = Modifier.heightIn(min = 48.dp),
                            onClick = onRetrySafSync,
                        ) {
                            Text(stringResource(if (state.isBusy) R.string.wal_syncing_action else R.string.wal_retry_saf_sync_action))
                        }
                        if (state.boundSafUriDisplay != null && state.isVaultUnlocked) {
                            Button(
                                enabled = !state.isBusy,
                                modifier = Modifier.heightIn(min = 48.dp),
                                onClick = onBidirectionalMerge,
                            ) {
                                Text(stringResource(R.string.wal_bidirectional_merge_action))
                            }
                        }
                    }
                    if (state.boundSafUriDisplay != null) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (state.isVaultUnlocked) {
                                OutlinedButton(
                                    enabled = !state.isBusy,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    onClick = onOverwriteRemoteWithLocal,
                                ) {
                                    Text(stringResource(R.string.m5_t2_choice_local))
                                }
                            }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                modifier = Modifier.heightIn(min = 48.dp),
                                onClick = onOverwriteLocalWithRemote,
                            ) {
                                Text(stringResource(R.string.m5_t2_choice_external))
                            }
                        }
                    }
                    if (state.localSnapshotExists) {
                        OutlinedButton(
                            enabled = !state.isBusy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            onClick = onExportLocalSnapshot,
                        ) {
                            Text(stringResource(R.string.wal_export_local_snapshot_action))
                        }
                    }
                }
            }

            VetraConnectedCard(position = ConnectedCardPosition.Single) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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

            Spacer(modifier = Modifier.navigationBarsPadding().height(20.dp))
        }
    }
}
