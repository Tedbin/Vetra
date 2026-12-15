package dev.tedbin.vetra.feature.dedup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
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
    data class PreviewMergePlan(val clusterId: String, val primaryEntryUuid: String) : DedupEvent
    data object ConfirmMergePlan : DedupEvent
    data object DismissMergePlan : DedupEvent
    data class MergeIntoPrimary(val clusterId: String, val primaryEntryUuid: String) : DedupEvent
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
        }.onFailure { err -> errorMessage = err.message ?: "Deduplication scan failed" }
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
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to build merge preview" }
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
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to merge duplicate entries" }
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
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to merge duplicate entries" }
                    isBusy = false
                }
            }
        }
    }

    return DedupUiState(clusters, pendingMergePlan, readOnly, isBusy, lastMergedCount, errorMessage)
}

@OptIn(ExperimentalMaterial3Api::class)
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

    val sameAccountClusters = remember(state.clusters) {
        state.clusters.filter { it.reason == DuplicateReason.SAME_SITE_AND_USERNAME }
    }
    val reusedPasswordClusters = remember(state.clusters) {
        state.clusters.filter { it.reason == DuplicateReason.REUSED_PASSWORD }
    }
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listBottomPadding = maxOf(LocalVetraBottomDockClearance.current, navBarBottom) + 16.dp

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                navigationIcon = {
                    IconButton(onClick = onBackClick, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                        Icon(
                            imageVector = VetraIcons.Back,
                            contentDescription = stringResource(R.string.dedup_back),
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                },
                title = { Text(stringResource(R.string.dedup_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    TextButton(
                        enabled = !state.isBusy,
                        modifier = Modifier.heightIn(min = 48.dp),
                        onClick = { onEvent(DedupEvent.Rescan) },
                    ) { Text(stringResource(R.string.dedup_rescan)) }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(top = 8.dp, bottom = listBottomPadding),
            verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
        ) {
            state.lastMergedCount?.let { count ->
                item(key = "merged_banner") {
                    DedupBannerCard(
                        text = stringResource(R.string.dedup_merge_success, count),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            state.errorMessage?.let { err ->
                item(key = "error_banner") {
                    DedupBannerCard(
                        text = err,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            if (state.isReadOnlyLegacyKdbx3) {
                item(key = "readonly_banner") {
                    DedupBannerCard(
                        text = stringResource(R.string.dedup_readonly_hint),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            if (state.clusters.isEmpty()) {
                item(key = "empty_state") {
                    VetraConnectedCard(
                        position = ConnectedCardPosition.Single,
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 32.dp),
                        modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            VetraEmptyIllustration(kind = VetraEmptyIllustrationKind.NO_SEARCH_RESULTS, size = 88.dp)
                            Text(
                                text = stringResource(R.string.dedup_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                val previewMerge: (String, String) -> Unit = { clusterId, primaryUuid ->
                    onEvent(DedupEvent.PreviewMergePlan(clusterId = clusterId, primaryEntryUuid = primaryUuid))
                }
                if (sameAccountClusters.isNotEmpty()) {
                    item(key = "same_account_group") {
                        DedupClusterSection(sameAccountClusters, state.isBusy, state.isReadOnlyLegacyKdbx3, onOpenEntry, previewMerge)
                    }
                }
                if (reusedPasswordClusters.isNotEmpty()) {
                    item(key = "reused_password_group") {
                        DedupClusterSection(reusedPasswordClusters, state.isBusy, state.isReadOnlyLegacyKdbx3, onOpenEntry, previewMerge)
                    }
                }
            }
        }
    }
}

@Composable
private fun DedupBannerCard(text: String, containerColor: Color, contentColor: Color) {
    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        containerColor = containerColor,
        contentColor = contentColor,
        modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
    ) { Text(text = text, style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun DedupClusterSection(
    clusters: List<DuplicateCluster>,
    isBusy: Boolean,
    isReadOnly: Boolean,
    onOpenEntry: (String) -> Unit,
    onPreviewMerge: (clusterId: String, primaryUuid: String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
    ) {
        clusters.forEach { cluster ->
            val isReused = cluster.reason == DuplicateReason.REUSED_PASSWORD
            VetraConnectedCard(position = ConnectedCardPosition.Single) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            VetraForceLtr {
                                Text(cluster.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                text = stringResource(
                                    if (isReused) R.string.dedup_reused_desc else R.string.dedup_duplicate_desc,
                                    cluster.entries.size,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        VetraStatusPill(
                            text = "${cluster.entries.size}",
                            containerColor = if (isReused) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = if (isReused) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                    cluster.entries.forEach { entry ->
                        OutlinedButton(
                            onClick = { onOpenEntry(entry.uuid) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            VetraForceLtr {
                                Text(
                                    text = if (entry.subtitle.isNotBlank()) "${entry.title} — ${entry.subtitle}" else entry.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (!isReused && cluster.entries.size > 1) {
                        Button(
                            enabled = !isBusy && !isReadOnly,
                            onClick = { onPreviewMerge(cluster.id, cluster.entries.first().uuid) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.dedup_merge_action)) }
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
    VetraDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = stringResource(R.string.dedup_wizard_title),
        icon = VetraIcons.Vault,
        confirmButton = {
            Button(enabled = !isBusy, modifier = Modifier.heightIn(min = 48.dp), onClick = onConfirm) {
                Text(stringResource(R.string.dedup_wizard_confirm))
            }
        },
        dismissButton = {
            TextButton(enabled = !isBusy, modifier = Modifier.heightIn(min = 48.dp), onClick = onDismiss) {
                Text(stringResource(R.string.dedup_wizard_cancel))
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VetraForceLtr {
                Text(stringResource(R.string.dedup_wizard_primary, plan.primaryEntryTitle), style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                text = stringResource(R.string.dedup_wizard_history_archive, plan.secondaryUuidsWithDistinctPasswords.size),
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
    }
}
