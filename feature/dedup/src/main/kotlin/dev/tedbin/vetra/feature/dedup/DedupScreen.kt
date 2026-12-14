package dev.tedbin.vetra.feature.dedup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Immutable
data class DedupUiState(
    val clusters: List<DuplicateCluster> = emptyList(),
    val pendingMergePlan: DedupMergePlan? = null,
    val isReadOnlyLegacyKdbx3: Boolean = false,
    val isBusy: Boolean = false,
    val lastMergedCount: Int? = null,
    val errorMessage: String? = null,
)

sealed interface DedupEvent {
    data object Rescan : DedupEvent
    data class PreviewMergePlan(
        val clusterId: String,
        val primaryEntryUuid: String,
    ) : DedupEvent
    data object ConfirmMergePlan : DedupEvent
    data object DismissMergePlan : DedupEvent
    data class MergeIntoPrimary(
        val clusterId: String,
        val primaryEntryUuid: String,
    ) : DedupEvent
}

@Composable
fun DedupPresenter(
    handle: VaultHandle,
    events: Flow<DedupEvent>,
    onPersistMutation: suspend () -> Unit = {},
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): DedupUiState {
    var clusters by remember(handle) { mutableStateOf<List<DuplicateCluster>>(emptyList()) }
    var pendingMergePlan by remember(handle) { mutableStateOf<DedupMergePlan?>(null) }
    var isBusy by remember(handle) { mutableStateOf(false) }
    var lastMergedCount by remember(handle) { mutableStateOf<Int?>(null) }
    var errorMessage by remember(handle) { mutableStateOf<String?>(null) }
    var scanTick by remember(handle) { mutableIntStateOf(0) }
    val readOnly = remember(handle) { runCatching { handle.isReadOnlyLegacyKdbx3() }.getOrDefault(false) }

    LaunchedEffect(handle, scanTick) {
        if (handle.isLocked()) {
            clusters = emptyList()
            pendingMergePlan = null
            return@LaunchedEffect
        }
        runCatching {
            clusters = withContext(ioDispatcher) { VaultDedupAnalyzer.analyze(handle) }
            errorMessage = null
        }.onFailure { err ->
            errorMessage = err.message ?: "Deduplication scan failed"
        }
    }

    LaunchedEffect(handle, events) {
        events.collect { event ->
            when (event) {
                DedupEvent.Rescan -> {
                    pendingMergePlan = null
                    scanTick += 1
                }
                DedupEvent.DismissMergePlan -> pendingMergePlan = null
                is DedupEvent.PreviewMergePlan -> {
                    val cluster = clusters.firstOrNull { it.id == event.clusterId } ?: return@collect
                    isBusy = true
                    runCatching {
                        pendingMergePlan = withContext(ioDispatcher) {
                            DedupMergePlanner.buildPlan(handle, cluster, event.primaryEntryUuid)
                        }
                        errorMessage = null
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to build merge preview"
                    }
                    isBusy = false
                }
                DedupEvent.ConfirmMergePlan -> {
                    val plan = pendingMergePlan ?: return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { DedupMergePlanner.executePlan(handle, plan) }
                        onPersistMutation()
                        lastMergedCount = plan.secondaryEntryUuids.size
                        pendingMergePlan = null
                        errorMessage = null
                        scanTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to merge duplicate entries"
                    }
                    isBusy = false
                }
                is DedupEvent.MergeIntoPrimary -> {
                    val cluster = clusters.firstOrNull { it.id == event.clusterId } ?: return@collect
                    isBusy = true
                    runCatching {
                        val plan = withContext(ioDispatcher) {
                            DedupMergePlanner.buildPlan(handle, cluster, event.primaryEntryUuid)
                        }
                        withContext(ioDispatcher) { DedupMergePlanner.executePlan(handle, plan) }
                        onPersistMutation()
                        lastMergedCount = plan.secondaryEntryUuids.size
                        pendingMergePlan = null
                        errorMessage = null
                        scanTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to merge duplicate entries"
                    }
                    isBusy = false
                }
            }
        }
    }

    return DedupUiState(
        clusters = clusters,
        pendingMergePlan = pendingMergePlan,
        isReadOnlyLegacyKdbx3 = readOnly,
        isBusy = isBusy,
        lastMergedCount = lastMergedCount,
        errorMessage = errorMessage,
    )
}

@Composable
fun DedupScreen(
    state: DedupUiState,
    onEvent: (DedupEvent) -> Unit,
    onOpenEntry: (String) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    state.pendingMergePlan?.let { plan ->
        DedupMergeWizardDialog(
            plan = plan,
            isBusy = state.isBusy,
            onConfirm = { onEvent(DedupEvent.ConfirmMergePlan) },
            onDismiss = { onEvent(DedupEvent.DismissMergePlan) },
        )
    }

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
            OutlinedButton(onClick = onBackClick) { Text(stringResource(R.string.dedup_back)) }
            OutlinedButton(
                enabled = !state.isBusy,
                onClick = { onEvent(DedupEvent.Rescan) },
            ) { Text(stringResource(R.string.dedup_rescan)) }
        }
        Text(
            text = stringResource(R.string.dedup_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        state.lastMergedCount?.let { count ->
            Text(
                text = stringResource(R.string.dedup_merge_success, count),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        state.errorMessage?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (state.isReadOnlyLegacyKdbx3) {
            Text(
                text = stringResource(R.string.dedup_readonly_hint),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (state.clusters.isEmpty()) {
            Text(
                text = stringResource(R.string.dedup_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(state.clusters, key = { it.id }) { cluster ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(cluster.label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (cluster.reason == DuplicateReason.REUSED_PASSWORD) {
                                stringResource(R.string.dedup_reused_desc, cluster.entries.size)
                            } else {
                                stringResource(R.string.dedup_duplicate_desc, cluster.entries.size)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        cluster.entries.forEach { entry ->
                            OutlinedButton(
                                onClick = { onOpenEntry(entry.uuid) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    if (entry.subtitle.isNotBlank()) "${entry.title} — ${entry.subtitle}" else entry.title,
                                )
                            }
                        }
                        if (cluster.reason == DuplicateReason.SAME_SITE_AND_USERNAME && cluster.entries.size > 1) {
                            val newest = cluster.entries.first()
                            Button(
                                enabled = !state.isBusy && !state.isReadOnlyLegacyKdbx3,
                                onClick = {
                                    onEvent(
                                        DedupEvent.PreviewMergePlan(
                                            clusterId = cluster.id,
                                            primaryEntryUuid = newest.uuid,
                                        ),
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.dedup_merge_action))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DedupMergeWizardDialog(
    plan: DedupMergePlan,
    isBusy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(stringResource(R.string.dedup_wizard_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.dedup_wizard_primary, plan.primaryEntryTitle),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(
                        R.string.dedup_wizard_history_archive,
                        plan.secondaryUuidsWithDistinctPasswords.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        R.string.dedup_wizard_fields_summary,
                        plan.mergedCustomFieldKeys.size,
                        plan.mergedAttachmentNames.size,
                        plan.mergedUrls.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(enabled = !isBusy, onClick = onConfirm) {
                Text(stringResource(R.string.dedup_wizard_confirm))
            }
        },
        dismissButton = {
            TextButton(enabled = !isBusy, onClick = onDismiss) {
                Text(stringResource(R.string.dedup_wizard_cancel))
            }
        },
    )
}
