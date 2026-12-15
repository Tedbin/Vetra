package dev.tedbin.vetra.feature.vault

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.MonicaExpressiveLazyListScrollbar
import dev.tedbin.vetra.core.designsystem.MonicaPullSearchIndicator
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.monicaPullToSearch
import dev.tedbin.vetra.core.designsystem.rememberMonicaPullToSearchState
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
    initialStackMode: VaultStackMode = VaultStackMode.AUTO,
    initialCardContentMode: VaultCardContentMode = VaultCardContentMode.SHOW_ALL,
    onStackModeChanged: (VaultStackMode) -> Unit = {},
    onCardContentModeChanged: (VaultCardContentMode) -> Unit = {},
    onScanQrClick: (() -> Unit)? = null,
    onOpenRecycleBinClick: (() -> Unit)? = null,
    onShowQuickCopyActionsChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = rememberVetraHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    var showGroupSheet by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var isSearchExpanded by remember { mutableStateOf(state.searchQuery.isNotEmpty()) }
    var walletFilterActive by remember { mutableStateOf(false) }
    var walletSubFilter by remember { mutableStateOf(VaultWalletSubFilter.ALL_WALLET) }
    var quickFacetFilter by remember { mutableStateOf(VaultQuickFacetFilter.NONE) }
    var sortOrder by remember(initialSortOrder) { mutableStateOf(initialSortOrder) }
    var groupMode by remember(initialGroupMode) { mutableStateOf(initialGroupMode) }
    var listDensity by remember(initialListDensity) { mutableStateOf(initialListDensity) }
    var stackMode by remember(initialStackMode) { mutableStateOf(initialStackMode) }
    var cardContentMode by remember(initialCardContentMode) { mutableStateOf(initialCardContentMode) }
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
    val untitledFallback = stringResource(R.string.vault_entry_untitled)
    val activeGroupName = state.groups.firstOrNull { it.uuid == state.selectedGroupUuid }?.name
    val recycleBinGroup = remember(state.groups) { state.groups.firstOrNull { it.isRecycleBin } }

    val measuredTopBarHeightDp = with(density) {
        if (measuredTopBarHeightPx > 0) measuredTopBarHeightPx.toDp() else VetraTopBarTokens.ContentHeight
    }
    val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val effectiveBottomClearance = maxOf(LocalVetraBottomDockClearance.current, navBarBottomPadding)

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

    val walletFilteredEntries = remember(state.entries, walletFilterActive, walletSubFilter, quickFacetFilter) {
        filterEntriesByQuickFacet(filterVaultEntriesForWallet(state.entries, walletFilterActive, walletSubFilter), quickFacetFilter)
    }
    val sortedEntries = remember(walletFilteredEntries, sortOrder, untitledFallback) {
        sortVaultEntries(walletFilteredEntries, sortOrder, untitledFallback)
    }
    val groupedSections = remember(sortedEntries, groupMode) {
        if (groupMode == VaultGroupMode.BY_KIND) sortedEntries.groupBy { it.kind }.toList() else emptyList()
    }
    val smartStackedSlots = remember(sortedEntries, expandedDomains, groupMode, stackMode, state.isRecycleBinSelected, state.searchQuery) {
        buildSmartStackedItems(
            entries = sortedEntries,
            expandedDomains = expandedDomains,
            enableStacking = stackMode == VaultStackMode.AUTO && groupMode == VaultGroupMode.NONE && !state.isRecycleBinSelected && state.searchQuery.isBlank(),
        )
    }

    val showKdbx3Banner = state.isLegacyKdbx3 || state.isReadOnlyLegacyKdbx3
    val showEmptyBinButton = !state.isReadOnlyLegacyKdbx3 && state.isRecycleBinSelected && sortedEntries.isNotEmpty()
    val leadingItemCount = remember(isScreenRecordingActive, showKdbx3Banner, showEmptyBinButton, state.statusMessage, state.errorMessage) {
        computeVaultLeadingItemCount(isScreenRecordingActive, showKdbx3Banner, showEmptyBinButton, state.statusMessage != null, state.errorMessage != null)
    }

    var prevIndex by remember { mutableIntStateOf(0) }
    var prevOffset by remember { mutableIntStateOf(0) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                val isAtTop = index == 0 && offset < 24
                val scrollingUp = index < prevIndex || (index == prevIndex && offset < prevOffset - 12)
                val scrollingDown = index > prevIndex || (index == prevIndex && offset > prevOffset + 12)
                if (isAtTop || scrollingUp) onFabExpandedChange(true) else if (scrollingDown) onFabExpandedChange(false)
                prevIndex = index; prevOffset = offset
            }
    }

    val pullToSearchState = rememberMonicaPullToSearchState(isSearchExpanded = isSearchExpanded, onSearchTriggered = { isSearchExpanded = true })
    val quickCopyConfig = VaultQuickCopyConfig(
        enabled = showQuickCopyActions,
        onCopyUsername = { entry ->
            if (entry.subtitle.isNotBlank()) {
                onCopySensitive("Username", entry.subtitle)
                coroutineScope.launch { snackbarHostState.showSnackbar(copiedMsg) }
            }
        },
    )

    Box(modifier = modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalVaultEntryCardModifier provides entryCardModifier,
            LocalVaultQuickCopyConfig provides quickCopyConfig,
            LocalVaultCardContentMode provides cardContentMode,
        ) {
            VaultEntriesListBody(
                listState = listState, glassState = glassState,
                contentPadding = PaddingValues(start = VetraM3eTokens.ListHorizontalPadding, end = VetraM3eTokens.ListHorizontalPadding, top = measuredTopBarHeightDp + 8.dp, bottom = effectiveBottomClearance + 24.dp),
                groupMode = groupMode, groupedSections = groupedSections, smartStackedSlots = smartStackedSlots,
                state = state, listDensity = listDensity, isScreenRecordingActive = isScreenRecordingActive,
                selectedUuids = selectedUuids,
                onToggleSelection = { uuid -> selectedUuids = if (uuid in selectedUuids) selectedUuids - uuid else selectedUuids + uuid },
                onToggleDomainExpand = { domain -> haptics.segmentTick(); expandedDomains = if (domain in expandedDomains) expandedDomains - domain else expandedDomains + domain },
                onEntryClick = onEntryClick, onEvent = onEvent,
                onRequestPermanentDelete = { pendingPermanentDeleteEntry = it },
                onCopySensitive = onCopySensitive,
                onCopiedSnackbar = { coroutineScope.launch { snackbarHostState.showSnackbar(copiedMsg) } },
                leadingItems = {
                    if (isScreenRecordingActive) {
                        item(key = "screen_recording_banner") { VetraScreenRecordingBanner(visible = true, message = stringResource(R.string.detail_screen_recording_warning)) }
                    }
                    if (showKdbx3Banner) {
                        item(key = "kdbx3_upgrade_banner") { VaultKdbx3UpgradeBanner(onUpgradeClick = onUpgradeKdbx3Click) }
                    }
                    item(key = "vault_filter_chips") {
                        VaultFilterChipsSection(
                            state = state, totalCount = sortedEntries.size,
                            walletFilterActive = walletFilterActive, walletSubFilter = walletSubFilter,
                            onWalletFilterChanged = { active -> walletFilterActive = active; if (!active) walletSubFilter = VaultWalletSubFilter.ALL_WALLET },
                            onWalletSubFilterChanged = { walletSubFilter = it },
                            onOpenSortSheet = { showSortSheet = true }, onEvent = onEvent,
                            quickFacetFilter = quickFacetFilter, onQuickFacetFilterChanged = { quickFacetFilter = it },
                        )
                    }
                    if (showEmptyBinButton) {
                        item(key = "empty_recycle_bin_action") {
                            OutlinedButton(enabled = !state.isBusy, onClick = { showEmptyBinDialog = true }) { Text(stringResource(R.string.vault_empty_recycle_bin)) }
                        }
                    }
                    state.statusMessage?.let { msg -> item(key = "vault_status_message") { Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) } }
                    state.errorMessage?.let { err -> item(key = "vault_error_message") { Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) } }
                },
                emptyStateContent = if (sortedEntries.isEmpty()) {
                    {
                        VaultThreeStateEmptyCard(
                            emptyKind = resolveVaultEmptyState(
                                isRecycleBinSelected = state.isRecycleBinSelected, searchQuery = state.searchQuery,
                                selectedKind = state.selectedKind ?: if (walletFilterActive) EntryKind.BankCard else null,
                                selectedTag = state.selectedTag, favoritesOnly = state.favoritesOnly || quickFacetFilter != VaultQuickFacetFilter.NONE,
                            ),
                            isReadOnly = state.isReadOnlyLegacyKdbx3, onCreateEntryClick = onCreateEntryClick,
                            onClearFiltersClick = {
                                isSearchExpanded = false; walletFilterActive = false; walletSubFilter = VaultWalletSubFilter.ALL_WALLET
                                quickFacetFilter = VaultQuickFacetFilter.NONE
                                onEvent(VaultListEvent.SearchQueryChanged("")); onEvent(VaultListEvent.SelectKind(null))
                                onEvent(VaultListEvent.SelectTag(null)); onEvent(VaultListEvent.ToggleFavoritesOnly(false))
                            },
                        )
                    }
                } else null,
                modifier = Modifier.fillMaxSize().monicaPullToSearch(pullToSearchState),
            )
        }

        MonicaPullSearchIndicator(
            state = pullToSearchState,
            pullPromptText = stringResource(R.string.vault_pull_search_prompt),
            releasePromptText = stringResource(R.string.vault_pull_search_release),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = measuredTopBarHeightDp + 8.dp),
        )

        if (sortedEntries.isNotEmpty()) {
            MonicaExpressiveLazyListScrollbar(
                listState = listState,
                sectionLabelForIndex = { idx ->
                    resolveVaultScrollbarSectionLabel(
                        lazyIndex = idx, sortOrder = sortOrder, groupMode = groupMode,
                        groupedSections = groupedSections, smartStackedSlots = smartStackedSlots,
                        leadingItemOffset = leadingItemCount, untitledFallback = untitledFallback,
                        kindLabelProvider = { kind -> context.getString(entryKindLabelRes(kind)) },
                    )
                },
                modifier = Modifier.align(Alignment.CenterEnd).padding(top = measuredTopBarHeightDp + 8.dp, bottom = effectiveBottomClearance + 16.dp),
            )
        }

        VetraSearchableGlassTopBar(
            glassState = glassState,
            title = activeGroupName ?: stringResource(if (state.isReadOnlyLegacyKdbx3) R.string.vault_title_readonly else R.string.vault_title),
            badgeCount = sortedEntries.size,
            searchQuery = state.searchQuery, isSearchExpanded = isSearchExpanded,
            onSearchExpandedChange = { isSearchExpanded = it },
            onSearchQueryChange = { onEvent(VaultListEvent.SearchQueryChanged(it)) },
            searchPlaceholder = stringResource(R.string.vault_search_hint),
            searchContentDescription = stringResource(R.string.vault_search_hint),
            clearSearchContentDescription = stringResource(R.string.vault_clear_search),
            moreContentDescription = stringResource(R.string.common_more),
            scrolled = listState.canScrollBackward,
            navigationIcon = {
                IconButton(onClick = { showGroupSheet = true }) {
                    Icon(VetraIcons.Folder, contentDescription = stringResource(R.string.vault_groups_button), modifier = Modifier.size(VetraIconSize.Action))
                }
            },
            actions = {
                IconButton(onClick = { showSortSheet = true }) {
                    Icon(VetraExtraIcons.Sort, contentDescription = stringResource(R.string.vault_sort_button), modifier = Modifier.size(VetraIconSize.Action))
                }
            },
            overflowMenuContent = { dismiss ->
                val resolvedRecycleAction: (() -> Unit)? = onOpenRecycleBinClick
                    ?: recycleBinGroup?.let { bin -> { onEvent(VaultListEvent.SelectGroup(bin.uuid)) } }
                VaultTopBarOverflowMenuItems(
                    onScanQrClick = onScanQrClick,
                    onRecycleBinClick = resolvedRecycleAction,
                    onOpenDisplayOptions = { showSortSheet = true },
                    onToggleQuickCopy = { haptics.segmentTick(); val nextValue = !showQuickCopyActions; showQuickCopyActions = nextValue; onShowQuickCopyActionsChanged(nextValue) },
                    onLockClick = onLockClick,
                    dismiss = dismiss,
                )
            },
            modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { measuredTopBarHeightPx = it.height },
        )

        VaultBackToTopFab(
            visible = listState.firstVisibleItemIndex > 4 && selectedUuids.isEmpty(),
            onClick = { coroutineScope.launch { listState.animateScrollToItem(0) } },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = effectiveBottomClearance + 84.dp),
        )

        AnimatedVisibility(
            visible = selectedUuids.isNotEmpty(),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = effectiveBottomClearance + 8.dp),
        ) {
            VaultMultiSelectActionBar(
                selectedCount = selectedUuids.size, totalCount = sortedEntries.size,
                onToggleSelectAll = {
                    val allIds = sortedEntries.map { it.uuid }.toSet()
                    selectedUuids = if (selectedUuids.size >= allIds.size) emptySet() else allIds
                },
                onFavoriteClick = {
                    haptics.confirm(); onEvent(VaultListEvent.BatchSetFavorite(selectedUuids.toList(), favorite = true)); selectedUuids = emptySet()
                },
                onMoveClick = { showBatchMoveDialog = true },
                onTagClick = { batchTagInput = ""; showBatchTagDialog = true },
                onDeleteClick = { haptics.reject(); onEvent(VaultListEvent.ClearBatchDeleteAuthError); showBatchDeleteDialog = true },
                onClearClick = { selectedUuids = emptySet() },
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = effectiveBottomClearance + if (selectedUuids.isNotEmpty()) 64.dp else 8.dp, start = 16.dp, end = 16.dp),
        )
    }

    BackHandler(enabled = selectedUuids.isNotEmpty()) { selectedUuids = emptySet() }

    VaultListModalOverlays(
        showSortSheet = showSortSheet, showGroupSheet = showGroupSheet,
        sortOrder = sortOrder, groupMode = groupMode, listDensity = listDensity,
        state = state, showBatchMoveDialog = showBatchMoveDialog, showBatchTagDialog = showBatchTagDialog,
        batchTagInput = batchTagInput, selectedUuids = selectedUuids,
        showEmptyBinDialog = showEmptyBinDialog, recycleBinItemCount = sortedEntries.size,
        pendingPermanentDeleteEntry = pendingPermanentDeleteEntry, showBatchDeleteDialog = showBatchDeleteDialog,
        isScreenRecordingActive = isScreenRecordingActive,
        onSelectSortOrder = { sortOrder = it; onSortOrderChanged(it) },
        onSelectGroupMode = { groupMode = it; onGroupModeChanged(it) },
        onSelectDensity = { listDensity = it; onListDensityChanged(it) },
        onDismissSortSheet = { showSortSheet = false }, onDismissGroupSheet = { showGroupSheet = false },
        onBatchTagInputChange = { batchTagInput = it },
        onMoveToGroup = { grpUuid -> onEvent(VaultListEvent.BatchMoveEntries(selectedUuids.toList(), grpUuid)); selectedUuids = emptySet(); showBatchMoveDialog = false },
        onAddTag = { tag -> onEvent(VaultListEvent.BatchAddTag(selectedUuids.toList(), tag)); selectedUuids = emptySet(); showBatchTagDialog = false },
        onDismissMove = { showBatchMoveDialog = false }, onDismissTag = { showBatchTagDialog = false },
        onEvent = onEvent, onDismissEmptyBin = { showEmptyBinDialog = false },
        onDismissPermanentDelete = { pendingPermanentDeleteEntry = null }, onDismissBatchDelete = { showBatchDeleteDialog = false },
        stackMode = stackMode, cardContentMode = cardContentMode,
        onSelectStackMode = { stackMode = it; onStackModeChanged(it) },
        onSelectCardContentMode = { cardContentMode = it; onCardContentModeChanged(it) },
    )
}
