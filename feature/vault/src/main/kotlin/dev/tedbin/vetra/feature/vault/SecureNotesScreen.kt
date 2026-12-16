package dev.tedbin.vetra.feature.vault

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassOverlayScaffold
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val NOTES_PREFS_NAME = "vetra_notes_prefs"
private const val KEY_IS_GRID_LAYOUT = "is_grid_layout"

data class MarkdownTaskProgress(val completed: Int, val total: Int)

fun countMarkdownTasks(markdown: String): MarkdownTaskProgress {
    var completed = 0
    var total = 0
    val taskRegex = Regex("""^\s*[-*]\s+\[([ xX])]\s+.*$""")
    markdown.lineSequence().forEach { line ->
        val match = taskRegex.matchEntire(line) ?: return@forEach
        total += 1
        if (match.groupValues[1].equals("x", ignoreCase = true)) completed += 1
    }
    return MarkdownTaskProgress(completed = completed, total = total)
}

fun filterSecureNotes(
    notes: List<EntryDetail>,
    query: String,
    selectedTag: String?,
    selectedGroupUuid: String? = null,
): List<EntryDetail> {
    val q = query.trim().lowercase(Locale.ROOT)
    return notes.filter { detail ->
        val matchesGroup = selectedGroupUuid == null || detail.summary.groupUuid == selectedGroupUuid
        val matchesTag = selectedTag == null || detail.summary.tags.any { it.equals(selectedTag, ignoreCase = true) }
        val matchesQuery = q.isEmpty() ||
            detail.summary.title.lowercase(Locale.ROOT).contains(q) ||
            detail.notes.lowercase(Locale.ROOT).contains(q) ||
            detail.summary.tags.any { it.lowercase(Locale.ROOT).contains(q) }
        matchesGroup && matchesTag && matchesQuery
    }
}

@Composable
fun SecureNotesScreen(
    handle: VaultHandle,
    onOpenNote: (String) -> Unit,
    onCreateNote: () -> Unit,
    onBackClick: () -> Unit,
    showBackButton: Boolean = true,
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
    onOpenNoteWithQuery: ((uuid: String, searchQuery: String) -> Unit)? = null,
    isScreenRecordingActive: Boolean = false,
    onPersistMutation: (suspend () -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptics = rememberVetraHaptics()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val prefs = remember(context) { context.getSharedPreferences(NOTES_PREFS_NAME, Context.MODE_PRIVATE) }
    val isReadOnly = remember(handle) { handle.isReadOnlyLegacyKdbx3() }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    var isGridLayout by remember(prefs) { mutableStateOf(prefs.getBoolean(KEY_IS_GRID_LAYOUT, true)) }
    var isLoading by remember { mutableStateOf(true) }
    var isMutating by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var notes by remember { mutableStateOf<List<EntryDetail>>(emptyList()) }
    var groups by remember { mutableStateOf<List<GroupSummary>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var selectedTag by remember { mutableStateOf<String?>(null) }
    var selectedGroupUuid by remember { mutableStateOf<String?>(null) }
    var selectedUuids by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showMoveGroupDialog by remember { mutableStateOf(false) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(handle, refreshTick) {
        isLoading = notes.isEmpty()
        val (loadedNotes, loadedGroups) = withContext(Dispatchers.IO) {
            if (handle.isLocked()) {
                emptyList<EntryDetail>() to emptyList<GroupSummary>()
            } else {
                val allGroups = runCatching { handle.listGroups() }.getOrDefault(emptyList()).filter { !it.isRecycleBin }
                val summaries = runCatching { handle.listEntries(kindFilter = EntryKind.SecureNote) }.getOrDefault(emptyList())
                val details = summaries
                    .sortedWith(
                        compareByDescending<dev.tedbin.vetra.core.model.EntrySummary> { it.isFavorite }
                            .thenByDescending { it.updatedAtEpochSec },
                    )
                    .mapNotNull { s -> runCatching { handle.getEntryDetail(s.uuid) }.getOrNull() }
                details to allGroups
            }
        }
        notes = loadedNotes
        groups = loadedGroups
        isLoading = false
    }

    val allTags = remember(notes) {
        notes.flatMap { it.summary.tags }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }
    val filteredNotes = remember(notes, searchQuery, selectedTag, selectedGroupUuid) {
        filterSecureNotes(notes, searchQuery, selectedTag, selectedGroupUuid)
    }
    val isSelectionMode = selectedUuids.isNotEmpty()
    BackHandler(enabled = isSelectionMode) { selectedUuids = emptySet() }

    fun openNote(uuid: String) {
        if (onOpenNoteWithQuery != null) onOpenNoteWithQuery(uuid, searchQuery.trim()) else onOpenNote(uuid)
    }

    fun toggleSelect(uuid: String) {
        if (isReadOnly) return
        haptics.segmentTick()
        selectedUuids = if (uuid in selectedUuids) selectedUuids - uuid else selectedUuids + uuid
    }

    fun runBatchMutation(feedbackRes: Int, op: (List<String>) -> Unit) {
        val targetIds = selectedUuids.toList()
        scope.launch {
            isMutating = true
            withContext(Dispatchers.IO) { op(targetIds) }
            runCatching { onPersistMutation?.invoke() }
            selectedUuids = emptySet()
            refreshTick += 1
            isMutating = false
            snackbarHostState.showSnackbar(context.getString(feedbackRes, targetIds.size))
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val effectiveBottomClearance = maxOf(LocalVetraBottomDockClearance.current, navBarBottom)
    val topContentPadding = statusBarTop + VetraTopBarTokens.ContentHeight + 8.dp
    val bottomContentPadding = effectiveBottomClearance + 88.dp
    val isScrolled = if (isGridLayout) gridState.canScrollBackward else listState.canScrollBackward

    VetraGlassOverlayScaffold(
        glassState = glassState,
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                VetraSearchableGlassTopBar(
                    glassState = glassState,
                    title = stringResource(R.string.secure_notes_title),
                    badgeCount = filteredNotes.size,
                    searchQuery = searchQuery,
                    isSearchExpanded = isSearchExpanded,
                    onSearchExpandedChange = { isSearchExpanded = it },
                    onSearchQueryChange = { searchQuery = it },
                    searchPlaceholder = stringResource(R.string.secure_notes_search_hint),
                    searchContentDescription = stringResource(R.string.secure_notes_search_hint),
                    clearSearchContentDescription = stringResource(R.string.vault_clear_search),
                    scrolled = isScrolled,
                    navigationIcon = if (showBackButton) {
                        {
                            IconButton(onClick = onBackClick, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                                Icon(VetraIcons.Back, contentDescription = stringResource(R.string.detail_back), modifier = Modifier.size(VetraIconSize.Action))
                            }
                        }
                    } else null,
                    actions = {
                        IconButton(
                            onClick = {
                                val next = !isGridLayout
                                isGridLayout = next
                                prefs.edit().putBoolean(KEY_IS_GRID_LAYOUT, next).apply()
                            },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = if (isGridLayout) Icons.Default.ViewAgenda else Icons.Default.GridView,
                                contentDescription = stringResource(if (isGridLayout) R.string.secure_notes_switch_to_list else R.string.secure_notes_switch_to_grid),
                                modifier = Modifier.size(VetraIconSize.Action),
                            )
                        }
                    },
                )
                VetraScreenRecordingBanner(visible = isScreenRecordingActive, message = stringResource(R.string.detail_screen_recording_warning))
            }
        },
        floatingActionButton = {
            if (!isReadOnly && !isSelectionMode) {
                VetraGlassFab(
                    glassState = glassState,
                    onClick = onCreateNote,
                    expanded = false,
                    icon = { Icon(VetraIcons.Add, contentDescription = stringResource(R.string.edit_new_entry)) },
                    modifier = Modifier.padding(bottom = effectiveBottomClearance),
                )
            }
        },
    ) {
        val showFilterRow = groups.size > 1 || allTags.isNotEmpty()
        val isFilteredEmpty = searchQuery.isNotBlank() || selectedTag != null || selectedGroupUuid != null
        val filterRow: @Composable () -> Unit = {
            SecureNotesFilterRow(groups, selectedGroupUuid, { selectedGroupUuid = it }, allTags, selectedTag, { selectedTag = it })
        }

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                isLoading -> Box(
                    modifier = Modifier.fillMaxSize().padding(top = topContentPadding, bottom = bottomContentPadding),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }

                isGridLayout -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = topContentPadding, bottom = bottomContentPadding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showFilterRow) item(key = "secure_notes_filters", span = { GridItemSpan(maxLineSpan) }) { filterRow() }
                    if (filteredNotes.isEmpty()) {
                        item(key = "secure_notes_empty", span = { GridItemSpan(maxLineSpan) }) {
                            SecureNotesEmptyState(isFilteredEmpty, !isReadOnly && !isFilteredEmpty, onCreateNote)
                        }
                    } else {
                        items(filteredNotes, key = { it.summary.uuid }) { detail ->
                            val uuid = detail.summary.uuid
                            SecureNoteGridCard(
                                detail = detail,
                                isTileMode = true,
                                isSelected = uuid in selectedUuids,
                                isScreenRecordingActive = isScreenRecordingActive,
                                onClick = { if (isSelectionMode) toggleSelect(uuid) else openNote(uuid) },
                                onLongClick = if (!isReadOnly) ({ toggleSelect(uuid) }) else null,
                            )
                        }
                    }
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = topContentPadding, bottom = bottomContentPadding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showFilterRow) item(key = "secure_notes_filters") { filterRow() }
                    if (filteredNotes.isEmpty()) {
                        item(key = "secure_notes_empty") {
                            SecureNotesEmptyState(isFilteredEmpty, !isReadOnly && !isFilteredEmpty, onCreateNote)
                        }
                    } else {
                        items(filteredNotes, key = { it.summary.uuid }) { detail ->
                            val uuid = detail.summary.uuid
                            SecureNoteGridCard(
                                detail = detail,
                                isTileMode = false,
                                isSelected = uuid in selectedUuids,
                                isScreenRecordingActive = isScreenRecordingActive,
                                onClick = { if (isSelectionMode) toggleSelect(uuid) else openNote(uuid) },
                                onLongClick = if (!isReadOnly) ({ toggleSelect(uuid) }) else null,
                            )
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = effectiveBottomClearance + 12.dp),
            )

            if (isSelectionMode && !isReadOnly) {
                SecureNotesSelectionBar(
                    selectedCount = selectedUuids.size,
                    canMoveGroup = groups.size > 1,
                    isBusy = isMutating,
                    onClearSelection = { selectedUuids = emptySet() },
                    onSelectAll = {
                        val allIds = filteredNotes.map { it.summary.uuid }.toSet()
                        selectedUuids = if (selectedUuids.containsAll(allIds)) emptySet() else allIds
                    },
                    onMoveToGroup = { showMoveGroupDialog = true },
                    onBatchDelete = { showBatchDeleteDialog = true },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 12.dp, end = 12.dp, bottom = effectiveBottomClearance + 12.dp),
                )
            }
        }
    }

    if (showMoveGroupDialog && selectedUuids.isNotEmpty() && !isReadOnly) {
        SecureNotesMoveGroupDialog(
            count = selectedUuids.size,
            groups = groups,
            onSelectGroup = { targetGroupUuid ->
                showMoveGroupDialog = false
                runBatchMutation(R.string.notes_monica_moved_feedback) { ids ->
                    val moved = runCatching { handle.batchMoveEntries(ids, targetGroupUuid) }.getOrDefault(0)
                    if (moved == 0) ids.forEach { uuid -> runCatching { handle.moveEntry(uuid, targetGroupUuid) } }
                }
            },
            onDismiss = { showMoveGroupDialog = false },
        )
    }

    if (showBatchDeleteDialog && selectedUuids.isNotEmpty() && !isReadOnly) {
        SecureNotesBatchDeleteDialog(
            count = selectedUuids.size,
            onConfirm = {
                showBatchDeleteDialog = false
                runBatchMutation(R.string.notes_monica_deleted_feedback) { ids ->
                    val deleted = runCatching { handle.batchDeleteEntries(ids, false) }.getOrDefault(0)
                    if (deleted == 0) ids.forEach { uuid -> runCatching { handle.deleteEntry(uuid, false) } }
                }
            },
            onDismiss = { showBatchDeleteDialog = false },
        )
    }
}

@Composable
private fun SecureNotesFilterRow(
    groups: List<GroupSummary>,
    selectedGroupUuid: String?,
    onSelectGroup: (String?) -> Unit,
    allTags: List<String>,
    selectedTag: String?,
    onSelectTag: (String?) -> Unit,
) {
    var groupMenuExpanded by remember { mutableStateOf(false) }
    val selectedGroupName = groups.firstOrNull { it.uuid == selectedGroupUuid }?.name ?: stringResource(R.string.notes_monica_group_all)
    val groupFilterCd = stringResource(R.string.notes_monica_group_filter_cd)

    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (groups.size > 1) {
            Box {
                FilterChip(
                    selected = selectedGroupUuid != null,
                    onClick = { groupMenuExpanded = true },
                    leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(selectedGroupName) },
                    modifier = Modifier.semantics { contentDescription = groupFilterCd },
                )
                DropdownMenu(expanded = groupMenuExpanded, onDismissRequest = { groupMenuExpanded = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.notes_monica_group_all)) }, onClick = { onSelectGroup(null); groupMenuExpanded = false })
                    groups.forEach { group ->
                        DropdownMenuItem(text = { Text(group.name) }, onClick = { onSelectGroup(group.uuid); groupMenuExpanded = false })
                    }
                }
            }
        }
        if (allTags.isNotEmpty()) {
            FilterChip(selected = selectedTag == null, onClick = { onSelectTag(null) }, label = { Text(stringResource(R.string.vault_tag_all)) })
            allTags.forEach { tag ->
                FilterChip(
                    selected = selectedTag.equals(tag, ignoreCase = true),
                    onClick = { onSelectTag(if (selectedTag == tag) null else tag) },
                    label = { Text("#$tag") },
                )
            }
        }
    }
}
