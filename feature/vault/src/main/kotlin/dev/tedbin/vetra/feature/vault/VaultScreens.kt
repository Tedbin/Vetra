package dev.tedbin.vetra.feature.vault

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntrySummary
import kotlinx.coroutines.launch

@Composable
fun VaultListScreen(
    state: VaultListUiState,
    onEvent: (VaultListEvent) -> Unit,
    onEntryClick: (String) -> Unit,
    onCreateEntryClick: () -> Unit,
    onUpgradeKdbx3Click: () -> Unit,
    onLockClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    isScreenRecordingActive: Boolean = false,
    onCopySensitive: (label: String, secret: String) -> Unit = { _, _ -> },
    glassState: VetraGlassState = rememberVetraGlassState(),
    onFabExpandedChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var showGroupSheet by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var isSearchExpanded by remember { mutableStateOf(state.searchQuery.isNotEmpty()) }
    var sortOrder by remember { mutableStateOf(VaultSortOrder.TITLE_ASC) }
    var groupMode by remember { mutableStateOf(VaultGroupMode.NONE) }
    var listDensity by remember { mutableStateOf(VaultListDensity.COMFORTABLE) }
    var selectedUuids by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchMoveDialog by remember { mutableStateOf(false) }
    var showBatchTagDialog by remember { mutableStateOf(false) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }
    var showEmptyBinDialog by remember { mutableStateOf(false) }
    var pendingPermanentDeleteEntry by remember { mutableStateOf<EntrySummary?>(null) }
    var batchTagInput by remember { mutableStateOf("") }
    val copiedMsg = stringResource(R.string.vault_copied_snackbar)
    val undoLabel = stringResource(R.string.delete_undo_action)
    val activeGroupName = state.groups.firstOrNull { it.uuid == state.selectedGroupUuid }?.name


    LaunchedEffect(state.batchDeleteCompletedToken) {
        if (state.batchDeleteCompletedToken > 0) {
            showBatchDeleteDialog = false
            selectedUuids = emptySet()
        }
    }

    val pendingUndo = state.pendingUndoTrash
    val trashedMsg = pendingUndo?.let { stringResource(R.string.delete_trashed_snackbar, it.entryTitle) }
    LaunchedEffect(pendingUndo) {
        if (pendingUndo != null && trashedMsg != null) {
            val result = snackbarHostState.showSnackbar(
                message = trashedMsg,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                onEvent(VaultListEvent.RestoreEntry(pendingUndo.entryUuid))
            }
            onEvent(VaultListEvent.ClearPendingUndoTrash)
        }
    }

    val sortedEntries = remember(state.entries, sortOrder) {
        when (sortOrder) {
            VaultSortOrder.TITLE_ASC -> state.entries.sortedWith(
                compareByDescending<EntrySummary> { it.isFavorite }.thenBy { it.title.lowercase() },
            )
            VaultSortOrder.TITLE_DESC -> state.entries.sortedWith(
                compareByDescending<EntrySummary> { it.isFavorite }.thenByDescending { it.title.lowercase() },
            )
            VaultSortOrder.MODIFIED_NEWEST -> state.entries.sortedByDescending { it.updatedAtEpochSec }
            VaultSortOrder.MODIFIED_OLDEST -> state.entries.sortedBy { it.updatedAtEpochSec }
            VaultSortOrder.DOMAIN -> state.entries.sortedBy { extractEntryDomain(it).lowercase() }
        }
    }

    val groupedSections = remember(sortedEntries, groupMode) {
        if (groupMode == VaultGroupMode.BY_KIND) sortedEntries.groupBy { it.kind }.toList() else emptyList()
    }

    val alphabetLetters = remember(sortedEntries, sortOrder, groupMode) {
        if (groupMode == VaultGroupMode.NONE &&
            (sortOrder == VaultSortOrder.TITLE_ASC || sortOrder == VaultSortOrder.TITLE_DESC) &&
            sortedEntries.size >= 8
        ) {
            sortedEntries.map { entry ->
                val ch = entry.title.trim().firstOrNull()?.uppercaseChar() ?: '#'
                if (ch in 'A'..'Z') ch else '#'
            }.distinct()
        } else {
            emptyList()
        }
    }

    var prevIndex by remember { mutableIntStateOf(0) }
    var prevOffset by remember { mutableIntStateOf(0) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                val isAtTop = index == 0 && offset < 24
                val scrollingUp = index < prevIndex || (index == prevIndex && offset < prevOffset - 12)
                val scrollingDown = index > prevIndex || (index == prevIndex && offset > prevOffset + 12)
                if (isAtTop || scrollingUp) onFabExpandedChange(true)
                else if (scrollingDown) onFabExpandedChange(false)
                prevIndex = index
                prevOffset = offset
            }
    }

    val pullThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    var pullAccumulatedPx by remember { mutableFloatStateOf(0f) }
    val pullToSearchConnection = remember(listState, isSearchExpanded, pullThresholdPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!isSearchExpanded &&
                    listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0 &&
                    available.y > 0f
                ) {
                    pullAccumulatedPx += available.y
                    if (pullAccumulatedPx >= pullThresholdPx) {
                        pullAccumulatedPx = 0f
                        haptics.segmentTick()
                        isSearchExpanded = true
                    }
                } else if (available.y < 0f) {
                    pullAccumulatedPx = 0f
                }
                return Offset.Zero
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VetraSearchableGlassTopBar(
                glassState = glassState,
                title = activeGroupName ?: stringResource(
                    if (state.isReadOnlyLegacyKdbx3) R.string.vault_title_readonly else R.string.vault_title,
                ),
                badgeCount = sortedEntries.size,
                searchQuery = state.searchQuery,
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                onSearchQueryChange = { onEvent(VaultListEvent.SearchQueryChanged(it)) },
                searchPlaceholder = stringResource(R.string.vault_search_hint),
                searchContentDescription = stringResource(R.string.vault_search_hint),
                clearSearchContentDescription = stringResource(R.string.vault_clear_search),
                actions = {
                    IconButton(onClick = { showSortSheet = true }) {
                        Icon(VetraExtraIcons.Sort, contentDescription = stringResource(R.string.vault_sort_button), modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { showGroupSheet = true }) {
                        Icon(VetraIcons.Folder, contentDescription = stringResource(R.string.vault_groups_button), modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onLockClick) {
                        Icon(VetraIcons.Vault, contentDescription = stringResource(R.string.vault_lock_button), modifier = Modifier.size(20.dp))
                    }
                },
            )

            if (state.isLegacyKdbx3 || state.isReadOnlyLegacyKdbx3) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.vault_upgrade_kdbx3_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Button(onClick = onUpgradeKdbx3Click) { Text(stringResource(R.string.vault_upgrade_kdbx3_action)) }
                    }
                }
            }

            VaultFilterChipsSection(state = state, onEvent = onEvent)

            if (!state.isReadOnlyLegacyKdbx3 && state.isRecycleBinSelected && sortedEntries.isNotEmpty()) {
                OutlinedButton(
                    enabled = !state.isBusy,
                    onClick = { showEmptyBinDialog = true },
                ) { Text(stringResource(R.string.vault_empty_recycle_bin)) }
            }

            state.statusMessage?.let { msg ->
                Text(text = msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            state.errorMessage?.let { err ->
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            if (sortedEntries.isEmpty()) {
                VetraEmptyStateCard(
                    icon = VetraIcons.Vault,
                    title = stringResource(R.string.vault_title),
                    subtitle = stringResource(R.string.vault_empty_entries),
                    actionLabel = if (!state.isReadOnlyLegacyKdbx3) stringResource(R.string.edit_new_entry) else null,
                    onActionClick = if (!state.isReadOnlyLegacyKdbx3) onCreateEntryClick else null,
                )
            } else {
                val toggleSelection: (String) -> Unit = { uuid ->
                    selectedUuids = if (uuid in selectedUuids) selectedUuids - uuid else selectedUuids + uuid
                }
                val onCopiedSnackbar: () -> Unit = { coroutineScope.launch { snackbarHostState.showSnackbar(copiedMsg) } }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().nestedScroll(pullToSearchConnection),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        if (groupMode == VaultGroupMode.BY_KIND) {
                            groupedSections.forEach { (kind, groupEntries) ->
                                item(key = "hdr_${kind.name}") {
                                    Text(
                                        text = stringResource(entryKindLabelRes(kind)),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp, start = 4.dp),
                                    )
                                }
                                itemsIndexed(groupEntries, key = { _, item -> item.uuid }) { idx, entry ->
                                    VaultEntryRowItem(
                                        entry = entry, index = idx, totalCount = groupEntries.size,
                                        state = state, density = listDensity, isScreenRecordingActive = isScreenRecordingActive,
                                        selectedUuids = selectedUuids, onToggleSelection = toggleSelection,
                                        onEntryClick = onEntryClick, onEvent = onEvent,
                                        onRequestPermanentDelete = { pendingPermanentDeleteEntry = it },
                                        onCopySensitive = onCopySensitive, onCopiedSnackbar = onCopiedSnackbar,
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(sortedEntries, key = { _, item -> item.uuid }) { idx, entry ->
                                VaultEntryRowItem(
                                    entry = entry, index = idx, totalCount = sortedEntries.size,
                                    state = state, density = listDensity, isScreenRecordingActive = isScreenRecordingActive,
                                    selectedUuids = selectedUuids, onToggleSelection = toggleSelection,
                                    onEntryClick = onEntryClick, onEvent = onEvent,
                                    onRequestPermanentDelete = { pendingPermanentDeleteEntry = it },
                                    onCopySensitive = onCopySensitive, onCopiedSnackbar = onCopiedSnackbar,
                                )
                            }
                        }
                        item { Spacer(modifier = Modifier.navigationBarsPadding().height(112.dp)) }
                    }

                    if (alphabetLetters.isNotEmpty()) {
                        VaultAlphabetScrollbar(
                            letters = alphabetLetters,
                            onLetterSelected = { letter ->
                                val targetIdx = sortedEntries.indexOfFirst { entry ->
                                    val ch = entry.title.trim().firstOrNull()?.uppercaseChar() ?: '#'
                                    (if (ch in 'A'..'Z') ch else '#') == letter
                                }
                                if (targetIdx >= 0) coroutineScope.launch { listState.scrollToItem(targetIdx) }
                            },
                            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 2.dp, bottom = 72.dp),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selectedUuids.isNotEmpty(),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp),
        ) {
            VaultMultiSelectFloatingBar(
                glassState = glassState,
                selectedCount = selectedUuids.size,
                onFavoriteClick = {
                    haptics.confirm()
                    onEvent(VaultListEvent.BatchSetFavorite(selectedUuids.toList(), favorite = true))
                    selectedUuids = emptySet()
                },
                onMoveClick = { showBatchMoveDialog = true },
                onTagClick = {
                    batchTagInput = ""
                    showBatchTagDialog = true
                },
                onDeleteClick = {
                    haptics.reject()
                    onEvent(VaultListEvent.ClearBatchDeleteAuthError)
                    showBatchDeleteDialog = true
                },
                onClearClick = { selectedUuids = emptySet() },
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (selectedUuids.isNotEmpty()) 164.dp else 96.dp, start = 16.dp, end = 16.dp),
        )
    }

    // Registered after VetraSearchableGlassTopBar so multi-select takes LIFO priority over search.
    BackHandler(enabled = selectedUuids.isNotEmpty()) { selectedUuids = emptySet() }

    if (showSortSheet) {
        VaultSortSheet(
            sortOrder = sortOrder, groupMode = groupMode, density = listDensity,
            onSelectSortOrder = { sortOrder = it }, onSelectGroupMode = { groupMode = it },
            onSelectDensity = { listDensity = it }, onDismiss = { showSortSheet = false },
        )
    }

    if (showGroupSheet) {
        GroupTreeSheet(
            groups = state.groups, selectedGroupUuid = state.selectedGroupUuid,
            isReadOnly = state.isReadOnlyLegacyKdbx3,
            onSelectGroup = { onEvent(VaultListEvent.SelectGroup(it)) },
            onCreateGroup = { name, parent -> onEvent(VaultListEvent.CreateGroup(name, parent)) },
            onRenameGroup = { uuid, newName -> onEvent(VaultListEvent.RenameGroup(uuid, newName)) },
            onDeleteGroup = { uuid -> onEvent(VaultListEvent.DeleteGroup(uuid)) },
            onDismiss = { showGroupSheet = false },
        )
    }

    VaultBatchDialogs(
        showBatchMoveDialog = showBatchMoveDialog, showBatchTagDialog = showBatchTagDialog,
        batchTagInput = batchTagInput, onBatchTagInputChange = { batchTagInput = it },
        groups = state.groups, selectedUuids = selectedUuids,
        onMoveToGroup = { grpUuid ->
            onEvent(VaultListEvent.BatchMoveEntries(selectedUuids.toList(), grpUuid))
            selectedUuids = emptySet()
            showBatchMoveDialog = false
        },
        onAddTag = { tag ->
            onEvent(VaultListEvent.BatchAddTag(selectedUuids.toList(), tag))
            selectedUuids = emptySet()
            showBatchTagDialog = false
        },
        onDismissMove = { showBatchMoveDialog = false },
        onDismissTag = { showBatchTagDialog = false },
    )

    VaultListDeleteOverlays(
        showEmptyBinDialog = showEmptyBinDialog,
        recycleBinItemCount = sortedEntries.size,
        pendingPermanentDeleteEntry = pendingPermanentDeleteEntry,
        showBatchDeleteDialog = showBatchDeleteDialog,
        selectedUuids = selectedUuids,
        state = state,
        isScreenRecordingActive = isScreenRecordingActive,
        onEvent = onEvent,
        onDismissEmptyBin = { showEmptyBinDialog = false },
        onDismissPermanentDelete = { pendingPermanentDeleteEntry = null },
        onDismissBatchDelete = { showBatchDeleteDialog = false },
    )
}
