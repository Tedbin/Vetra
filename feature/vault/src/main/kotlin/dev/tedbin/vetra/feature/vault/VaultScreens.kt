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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryKind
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
    onOpenWalletCards: () -> Unit = {},
    onOpenSecureNotes: () -> Unit = {},
    isScreenRecordingActive: Boolean = false,
    onCopySensitive: (label: String, secret: String) -> Unit = { _, _ -> },
    glassState: VetraGlassState = rememberVetraGlassState(),
    onFabExpandedChange: (Boolean) -> Unit = {},
    initialSortOrder: VaultSortOrder = VaultSortOrder.TITLE_ASC,
    initialGroupMode: VaultGroupMode = VaultGroupMode.NONE,
    initialListDensity: VaultListDensity = VaultListDensity.COMFORTABLE,
    initialShowQuickCopyActions: Boolean = true,
    onSortOrderChanged: (VaultSortOrder) -> Unit = {},
    onGroupModeChanged: (VaultGroupMode) -> Unit = {},
    onListDensityChanged: (VaultListDensity) -> Unit = {},
    entryCardModifier: @Composable (String) -> Modifier = { Modifier },
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var showGroupSheet by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var isSearchExpanded by remember { mutableStateOf(state.searchQuery.isNotEmpty()) }
    var walletFilterActive by remember { mutableStateOf(false) }
    var walletSubFilter by remember { mutableStateOf(VaultWalletSubFilter.ALL_WALLET) }
    var sortOrder by remember(initialSortOrder) { mutableStateOf(initialSortOrder) }
    var groupMode by remember(initialGroupMode) { mutableStateOf(initialGroupMode) }
    var listDensity by remember(initialListDensity) { mutableStateOf(initialListDensity) }
    var showQuickCopyActions by remember(initialShowQuickCopyActions) { mutableStateOf(initialShowQuickCopyActions) }
    var selectedUuids by remember { mutableStateOf<Set<String>>(emptySet()) }
    var expandedDomains by remember { mutableStateOf<Set<String>>(emptySet()) }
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
            val result = snackbarHostState.showSnackbar(message = trashedMsg, actionLabel = undoLabel, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) onEvent(VaultListEvent.RestoreEntry(pendingUndo.entryUuid))
            onEvent(VaultListEvent.ClearPendingUndoTrash)
        }
    }

    val walletFilteredEntries = remember(state.entries, walletFilterActive, walletSubFilter) {
        filterVaultEntriesForWallet(state.entries, walletFilterActive, walletSubFilter)
    }

    val sortedEntries = remember(walletFilteredEntries, sortOrder) {
        when (sortOrder) {
            VaultSortOrder.TITLE_ASC -> walletFilteredEntries.sortedWith(
                compareByDescending<EntrySummary> { it.isFavorite }.thenBy { it.title.lowercase() },
            )
            VaultSortOrder.TITLE_DESC -> walletFilteredEntries.sortedWith(
                compareByDescending<EntrySummary> { it.isFavorite }.thenByDescending { it.title.lowercase() },
            )
            VaultSortOrder.MODIFIED_NEWEST -> walletFilteredEntries.sortedByDescending { it.updatedAtEpochSec }
            VaultSortOrder.MODIFIED_OLDEST -> walletFilteredEntries.sortedBy { it.updatedAtEpochSec }
            VaultSortOrder.DOMAIN -> walletFilteredEntries.sortedBy { extractEntryDomain(it).lowercase() }
        }
    }

    val groupedSections = remember(sortedEntries, groupMode) {
        if (groupMode == VaultGroupMode.BY_KIND) sortedEntries.groupBy { it.kind }.toList() else emptyList()
    }

    val smartStackedSlots = remember(sortedEntries, expandedDomains, groupMode, state.isRecycleBinSelected, state.searchQuery) {
        buildSmartStackedItems(
            entries = sortedEntries,
            expandedDomains = expandedDomains,
            enableStacking = groupMode == VaultGroupMode.NONE && !state.isRecycleBinSelected && state.searchQuery.isBlank(),
        )
    }

    val alphabetLetters = remember(sortedEntries, sortOrder) {
        if ((sortOrder == VaultSortOrder.TITLE_ASC || sortOrder == VaultSortOrder.TITLE_DESC) && sortedEntries.size >= 8) {
            sortedEntries.map { entryAlphabetBucket(it.title) }.distinct()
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
    val pullProgress = PullToSearchPhysics.progress(pullAccumulatedPx, pullThresholdPx)
    val pullToSearchConnection = remember(listState, isSearchExpanded, pullThresholdPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!isSearchExpanded &&
                    listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0 &&
                    available.y > 0f
                ) {
                    pullAccumulatedPx = PullToSearchPhysics.applyDamping(pullAccumulatedPx, available.y, pullThresholdPx)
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
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = VetraM3eTokens.ListHorizontalPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!isSearchExpanded) {
                    FilledTonalIconButton(onClick = { showGroupSheet = true }) {
                        Icon(VetraIcons.Folder, contentDescription = stringResource(R.string.vault_groups_button), modifier = Modifier.size(20.dp))
                    }
                }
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
                    modifier = Modifier.weight(1f),
                    actions = {
                        IconButton(onClick = { haptics.segmentTick(); showQuickCopyActions = !showQuickCopyActions }) {
                            Icon(
                                imageVector = VetraIcons.Copy,
                                contentDescription = stringResource(R.string.vault_copy_password),
                                tint = if (showQuickCopyActions) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        IconButton(onClick = { showSortSheet = true }) { Icon(VetraExtraIcons.Sort, contentDescription = stringResource(R.string.vault_sort_button), modifier = Modifier.size(20.dp)) }
                        IconButton(onClick = onLockClick) { Icon(VetraIcons.Vault, contentDescription = stringResource(R.string.vault_lock_button), modifier = Modifier.size(20.dp)) }
                    },
                )
            }

            VaultPullToSearchIndicator(progress = pullProgress)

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

            VaultFilterChipsSection(
                state = state, walletFilterActive = walletFilterActive, walletSubFilter = walletSubFilter,
                onWalletFilterChanged = { active -> walletFilterActive = active; if (!active) walletSubFilter = VaultWalletSubFilter.ALL_WALLET },
                onWalletSubFilterChanged = { walletSubFilter = it }, onEvent = onEvent,
            )

            if (!state.isReadOnlyLegacyKdbx3 && state.isRecycleBinSelected && sortedEntries.isNotEmpty()) {
                OutlinedButton(enabled = !state.isBusy, onClick = { showEmptyBinDialog = true }) { Text(stringResource(R.string.vault_empty_recycle_bin)) }
            }

            state.statusMessage?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            state.errorMessage?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

            if (sortedEntries.isEmpty()) {
                VaultThreeStateEmptyCard(
                    emptyKind = resolveVaultEmptyState(
                        isRecycleBinSelected = state.isRecycleBinSelected,
                        searchQuery = state.searchQuery,
                        selectedKind = state.selectedKind ?: if (walletFilterActive) EntryKind.BankCard else null,
                        selectedTag = state.selectedTag,
                        favoritesOnly = state.favoritesOnly,
                    ),
                    isReadOnly = state.isReadOnlyLegacyKdbx3,
                    onCreateEntryClick = onCreateEntryClick,
                    onClearFiltersClick = {
                        isSearchExpanded = false
                        walletFilterActive = false
                        walletSubFilter = VaultWalletSubFilter.ALL_WALLET
                        onEvent(VaultListEvent.SearchQueryChanged(""))
                        onEvent(VaultListEvent.SelectKind(null))
                        onEvent(VaultListEvent.SelectTag(null))
                        onEvent(VaultListEvent.ToggleFavoritesOnly(false))
                    },
                )
            } else {
                val quickCopyConfig = VaultQuickCopyConfig(
                    enabled = showQuickCopyActions,
                    onCopyUsername = { entry ->
                        if (entry.subtitle.isNotBlank()) {
                            onCopySensitive("Username", entry.subtitle)
                            coroutineScope.launch { snackbarHostState.showSnackbar(copiedMsg) }
                        }
                    },
                )
                CompositionLocalProvider(
                    LocalVaultEntryCardModifier provides entryCardModifier,
                    LocalVaultQuickCopyConfig provides quickCopyConfig,
                ) {
                    VaultEntriesListBody(
                        listState = listState,
                        pullToSearchConnection = pullToSearchConnection,
                        groupMode = groupMode,
                        groupedSections = groupedSections,
                        smartStackedSlots = smartStackedSlots,
                        alphabetLetters = alphabetLetters,
                        state = state,
                        listDensity = listDensity,
                        isScreenRecordingActive = isScreenRecordingActive,
                        selectedUuids = selectedUuids,
                        onToggleSelection = { uuid ->
                            selectedUuids = if (uuid in selectedUuids) selectedUuids - uuid else selectedUuids + uuid
                        },
                        onToggleDomainExpand = { domain ->
                            haptics.segmentTick()
                            expandedDomains = if (domain in expandedDomains) expandedDomains - domain else expandedDomains + domain
                        },
                        onEntryClick = onEntryClick,
                        onEvent = onEvent,
                        onRequestPermanentDelete = { pendingPermanentDeleteEntry = it },
                        onCopySensitive = onCopySensitive,
                        onCopiedSnackbar = { coroutineScope.launch { snackbarHostState.showSnackbar(copiedMsg) } },
                        onAlphabetLetterSelected = { letter ->
                            val targetIdx = if (groupMode == VaultGroupMode.BY_KIND) {
                                resolveGroupedAlphabetLazyIndex(groupedSections, letter)
                            } else {
                                resolveAlphabetTargetLazyIndex(smartStackedSlots, letter)
                            }
                            if (targetIdx >= 0) coroutineScope.launch { listState.scrollToItem(targetIdx) }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = selectedUuids.isNotEmpty(),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp),
        ) {
            VaultMultiSelectActionBar(
                selectedCount = selectedUuids.size,
                totalCount = sortedEntries.size,
                onToggleSelectAll = {
                    val allIds = sortedEntries.map { it.uuid }.toSet()
                    selectedUuids = if (selectedUuids.size >= allIds.size) emptySet() else allIds
                },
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
            onSelectSortOrder = { sortOrder = it; onSortOrderChanged(it) },
            onSelectGroupMode = { groupMode = it; onGroupModeChanged(it) },
            onSelectDensity = { listDensity = it; onListDensityChanged(it) },
            onDismiss = { showSortSheet = false },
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
