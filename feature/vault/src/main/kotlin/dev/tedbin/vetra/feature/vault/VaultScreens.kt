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
import androidx.compose.material3.DropdownMenuItem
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
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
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
    val untitledFallback = stringResource(R.string.vault_entry_untitled)
    val activeGroupName = state.groups.firstOrNull { it.uuid == state.selectedGroupUuid }?.name

    val measuredTopBarHeightDp = with(density) {
        if (measuredTopBarHeightPx > 0) measuredTopBarHeightPx.toDp() else VetraTopBarTokens.ContentHeight
    }
    val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dynamicBottomClearance = LocalVetraBottomDockClearance.current
    val effectiveBottomClearance = maxOf(dynamicBottomClearance, navBarBottomPadding)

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
    val sortedEntries = remember(walletFilteredEntries, sortOrder, untitledFallback) {
        when (sortOrder) {
            VaultSortOrder.TITLE_ASC -> walletFilteredEntries.sortedWith(
                compareByDescending<EntrySummary> { it.isFavorite }.thenBy { resolveEntryDisplayTitle(it, untitledFallback).lowercase() },
            )
            VaultSortOrder.TITLE_DESC -> walletFilteredEntries.sortedWith(
                compareByDescending<EntrySummary> { it.isFavorite }.thenByDescending { resolveEntryDisplayTitle(it, untitledFallback).lowercase() },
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

    val showKdbx3Banner = state.isLegacyKdbx3 || state.isReadOnlyLegacyKdbx3
    val showEmptyBinButton = !state.isReadOnlyLegacyKdbx3 && state.isRecycleBinSelected && sortedEntries.isNotEmpty()
    val leadingItemCount = remember(
        isScreenRecordingActive,
        showKdbx3Banner,
        showEmptyBinButton,
        state.statusMessage,
        state.errorMessage,
    ) {
        var count = 1 // VaultFilterChipsSection scrollable item
        if (isScreenRecordingActive) count += 1
        if (showKdbx3Banner) count += 1
        if (showEmptyBinButton) count += 1
        if (state.statusMessage != null) count += 1
        if (state.errorMessage != null) count += 1
        count
    }

    val fastScrollSections = remember(
        sortOrder,
        groupMode,
        groupedSections,
        smartStackedSlots,
        leadingItemCount,
        untitledFallback,
    ) {
        buildVaultFastScrollSections(
            sortOrder = sortOrder,
            groupMode = groupMode,
            groupedSections = groupedSections,
            smartStackedSlots = smartStackedSlots,
            leadingItemOffset = leadingItemCount,
            untitledFallback = untitledFallback,
            kindLabelProvider = { kind -> context.getString(entryKindLabelRes(kind)) },
        )
    }
    val showFastScrollOverlay = sortedEntries.isNotEmpty() && fastScrollSections.size >= 2

    var prevIndex by remember { mutableIntStateOf(0) }
    var prevOffset by remember { mutableIntStateOf(0) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                val isAtTop = index == 0 && offset < 24
                val scrollingUp = index < prevIndex || (index == prevIndex && offset < prevOffset - 12)
                val scrollingDown = index > prevIndex || (index == prevIndex && offset > prevOffset + 12)
                if (isAtTop || scrollingUp) onFabExpandedChange(true) else if (scrollingDown) onFabExpandedChange(false)
                prevIndex = index
                prevOffset = offset
            }
    }

    val quickCopyConfig = VaultQuickCopyConfig(
        enabled = showQuickCopyActions,
        onCopyUsername = { entry ->
            if (entry.subtitle.isNotBlank()) {
                onCopySensitive("Username", entry.subtitle)
                coroutineScope.launch { snackbarHostState.showSnackbar(copiedMsg) }
            }
        },
    )

    // Strict Haze Overlay Architecture (UI_DESIGN_SPEC §4.1):
    // VaultPullToSearchContainer wraps LazyColumn (with vetraGlassScrollSource) beneath the floating VetraSearchableGlassTopBar.
    Box(modifier = modifier.fillMaxSize()) {
        VaultPullToSearchContainer(
            listState = listState,
            enabled = !isSearchExpanded,
            onTriggerSearch = { isSearchExpanded = true },
            onThresholdCrossed = { haptics.segmentTick() },
            indicatorTopPadding = measuredTopBarHeightDp + 4.dp,
            modifier = Modifier.fillMaxSize(),
        ) {
            CompositionLocalProvider(
                LocalVaultEntryCardModifier provides entryCardModifier,
                LocalVaultQuickCopyConfig provides quickCopyConfig,
            ) {
                VaultEntriesListBody(
                    listState = listState,
                    glassState = glassState,
                    contentPadding = PaddingValues(
                        start = VetraM3eTokens.ListHorizontalPadding,
                        end = VetraM3eTokens.ListHorizontalPadding,
                        top = measuredTopBarHeightDp + 8.dp,
                        bottom = effectiveBottomClearance + 24.dp,
                    ),
                    groupMode = groupMode,
                    groupedSections = groupedSections,
                    smartStackedSlots = smartStackedSlots,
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
                    leadingItems = {
                        if (isScreenRecordingActive) {
                            item(key = "screen_recording_banner") {
                                Box(modifier = Modifier.padding(bottom = 10.dp)) {
                                    VetraScreenRecordingBanner(
                                        visible = true,
                                        message = stringResource(R.string.detail_screen_recording_warning),
                                    )
                                }
                            }
                        }
                        if (showKdbx3Banner) {
                            item(key = "kdbx3_upgrade_banner") {
                                Box(modifier = Modifier.padding(bottom = 10.dp)) {
                                    VaultKdbx3UpgradeBanner(
                                        onUpgradeClick = onUpgradeKdbx3Click,
                                    )
                                }
                            }
                        }
                        // Single crisp horizontal control row inside LazyColumn so it scrolls away cleanly.
                        item(key = "vault_filter_chips") {
                            Box(modifier = Modifier.padding(bottom = 10.dp)) {
                                VaultFilterChipsSection(
                                    state = state,
                                    totalCount = sortedEntries.size,
                                    walletFilterActive = walletFilterActive,
                                    walletSubFilter = walletSubFilter,
                                    onWalletFilterChanged = { active ->
                                        walletFilterActive = active
                                        if (!active) walletSubFilter = VaultWalletSubFilter.ALL_WALLET
                                    },
                                    onWalletSubFilterChanged = { walletSubFilter = it },
                                    onOpenSortSheet = { showSortSheet = true },
                                    onEvent = onEvent,
                                )
                            }
                        }
                        if (showEmptyBinButton) {
                            item(key = "empty_recycle_bin_action") {
                                Box(modifier = Modifier.padding(bottom = 10.dp)) {
                                    OutlinedButton(
                                        enabled = !state.isBusy,
                                        onClick = { showEmptyBinDialog = true },
                                    ) {
                                        Text(stringResource(R.string.vault_empty_recycle_bin))
                                    }
                                }
                            }
                        }
                        state.statusMessage?.let { msg ->
                            item(key = "vault_status_message") {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                            }
                        }
                        state.errorMessage?.let { err ->
                            item(key = "vault_error_message") {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                            }
                        }
                    },
                    emptyStateContent = if (sortedEntries.isEmpty()) {
                        {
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
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Sleek floating A–Z rail visible ONLY while actively scrolling or dragging (0f alpha at rest).
        if (showFastScrollOverlay) {
            VaultFloatingSectionIndexOverlay(
                sections = fastScrollSections,
                isScrolling = listState.isScrollInProgress,
                onSectionSelected = { section ->
                    coroutineScope.launch {
                        listState.scrollToItem(section.targetLazyIndex)
                    }
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 2.dp, top = measuredTopBarHeightDp + 8.dp, bottom = effectiveBottomClearance + 16.dp),
            )
        }

        // Translucent overlay large-title top bar ABOVE the scrollable list
        VetraSearchableGlassTopBar(
            glassState = glassState,
            title = activeGroupName ?: stringResource(if (state.isReadOnlyLegacyKdbx3) R.string.vault_title_readonly else R.string.vault_title),
            badgeCount = sortedEntries.size,
            searchQuery = state.searchQuery,
            isSearchExpanded = isSearchExpanded,
            onSearchExpandedChange = { isSearchExpanded = it },
            onSearchQueryChange = { onEvent(VaultListEvent.SearchQueryChanged(it)) },
            searchPlaceholder = stringResource(R.string.vault_search_hint),
            searchContentDescription = stringResource(R.string.vault_search_hint),
            clearSearchContentDescription = stringResource(R.string.vault_clear_search),
            moreContentDescription = stringResource(R.string.common_more),
            scrolled = listState.canScrollBackward,
            navigationIcon = {
                IconButton(onClick = { showGroupSheet = true }) {
                    Icon(
                        imageVector = VetraIcons.Folder,
                        contentDescription = stringResource(R.string.vault_groups_button),
                        modifier = Modifier.size(VetraIconSize.Action),
                    )
                }
            },
            actions = {
                IconButton(onClick = { showSortSheet = true }) {
                    Icon(
                        imageVector = VetraExtraIcons.Sort,
                        contentDescription = stringResource(R.string.vault_sort_button),
                        modifier = Modifier.size(VetraIconSize.Action),
                    )
                }
            },
            overflowMenuContent = { dismiss ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vault_copy_password)) },
                    leadingIcon = { Icon(VetraIcons.Copy, contentDescription = null, modifier = Modifier.size(VetraIconSize.Action)) },
                    onClick = { haptics.segmentTick(); showQuickCopyActions = !showQuickCopyActions; dismiss() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vault_lock_button)) },
                    leadingIcon = { Icon(VetraIcons.Vault, contentDescription = null, modifier = Modifier.size(VetraIconSize.Action)) },
                    onClick = { dismiss(); onLockClick() },
                )
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { measuredTopBarHeightPx = it.height },
        )

        AnimatedVisibility(
            visible = selectedUuids.isNotEmpty(),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = effectiveBottomClearance + 8.dp),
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
                onTagClick = { batchTagInput = ""; showBatchTagDialog = true },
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
                .padding(
                    bottom = effectiveBottomClearance + if (selectedUuids.isNotEmpty()) 64.dp else 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                ),
        )
    }

    // Registered after VetraSearchableGlassTopBar so multi-select takes LIFO priority over search.
    BackHandler(enabled = selectedUuids.isNotEmpty()) { selectedUuids = emptySet() }

    if (showSortSheet) {
        VaultSortSheet(
            sortOrder = sortOrder,
            groupMode = groupMode,
            density = listDensity,
            availableTags = state.availableTags,
            selectedTag = state.selectedTag,
            onSelectTag = { onEvent(VaultListEvent.SelectTag(it)) },
            onSelectSortOrder = { sortOrder = it; onSortOrderChanged(it) },
            onSelectGroupMode = { groupMode = it; onGroupModeChanged(it) },
            onSelectDensity = { listDensity = it; onListDensityChanged(it) },
            onDismiss = { showSortSheet = false },
        )
    }

    if (showGroupSheet) {
        GroupTreeSheet(
            groups = state.groups,
            selectedGroupUuid = state.selectedGroupUuid,
            isReadOnly = state.isReadOnlyLegacyKdbx3,
            onSelectGroup = { onEvent(VaultListEvent.SelectGroup(it)) },
            onCreateGroup = { name, parent -> onEvent(VaultListEvent.CreateGroup(name, parent)) },
            onRenameGroup = { uuid, newName -> onEvent(VaultListEvent.RenameGroup(uuid, newName)) },
            onDeleteGroup = { uuid -> onEvent(VaultListEvent.DeleteGroup(uuid)) },
            onDismiss = { showGroupSheet = false },
        )
    }

    VaultBatchDialogs(
        showBatchMoveDialog = showBatchMoveDialog,
        showBatchTagDialog = showBatchTagDialog,
        batchTagInput = batchTagInput,
        onBatchTagInputChange = { batchTagInput = it },
        groups = state.groups,
        selectedUuids = selectedUuids,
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
