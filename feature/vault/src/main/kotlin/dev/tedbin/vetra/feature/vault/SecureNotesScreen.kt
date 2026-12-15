package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassOverlayScaffold
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class MarkdownTaskProgress(
    val completed: Int,
    val total: Int,
)

fun countMarkdownTasks(markdown: String): MarkdownTaskProgress {
    var completed = 0
    var total = 0
    val taskRegex = Regex("""^\s*[-*]\s+\[([ xX])]\s+.*$""")
    markdown.lineSequence().forEach { line ->
        val match = taskRegex.matchEntire(line) ?: return@forEach
        total += 1
        if (match.groupValues[1].equals("x", ignoreCase = true)) {
            completed += 1
        }
    }
    return MarkdownTaskProgress(completed = completed, total = total)
}

fun filterSecureNotes(
    notes: List<EntryDetail>,
    query: String,
    selectedTag: String?,
): List<EntryDetail> {
    val q = query.trim().lowercase(Locale.ROOT)
    return notes.filter { detail ->
        val matchesTag = selectedTag == null ||
            detail.summary.tags.any { it.equals(selectedTag, ignoreCase = true) }
        val matchesQuery = q.isEmpty() ||
            detail.summary.title.lowercase(Locale.ROOT).contains(q) ||
            detail.notes.lowercase(Locale.ROOT).contains(q) ||
            detail.summary.tags.any { it.lowercase(Locale.ROOT).contains(q) }
        matchesTag && matchesQuery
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
) {
    val isReadOnly = remember(handle) { handle.isReadOnlyLegacyKdbx3() }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    var isGridLayout by remember { mutableStateOf(true) }
    var isLoading by remember { mutableStateOf(true) }
    var notes by remember { mutableStateOf<List<EntryDetail>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var selectedTag by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(handle) {
        isLoading = true
        notes = withContext(Dispatchers.IO) {
            if (handle.isLocked()) {
                emptyList()
            } else {
                val summaries = runCatching {
                    handle.listEntries(kindFilter = EntryKind.SecureNote)
                }.getOrDefault(emptyList())
                summaries
                    .sortedWith(
                        compareByDescending<dev.tedbin.vetra.core.model.EntrySummary> { it.isFavorite }
                            .thenByDescending { it.updatedAtEpochSec },
                    )
                    .mapNotNull { s -> runCatching { handle.getEntryDetail(s.uuid) }.getOrNull() }
            }
        }
        isLoading = false
    }

    val allTags = remember(notes) {
        notes.flatMap { it.summary.tags }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }
    val filteredNotes = remember(notes, searchQuery, selectedTag) {
        filterSecureNotes(notes = notes, query = searchQuery, selectedTag = selectedTag)
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockClearance = LocalVetraBottomDockClearance.current
    val topContentPadding = statusBarTop + VetraTopBarTokens.ContentHeight + 8.dp
    val effectiveBottomClearance = maxOf(dockClearance, navBarBottom)
    val bottomContentPadding = effectiveBottomClearance + 80.dp
    val isScrolled = if (isGridLayout) gridState.canScrollBackward else listState.canScrollBackward

    VetraGlassOverlayScaffold(
        glassState = glassState,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        topBar = {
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
                        IconButton(
                            onClick = onBackClick,
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(VetraIcons.Back, contentDescription = stringResource(R.string.detail_back), modifier = Modifier.size(VetraIconSize.Action))
                        }
                    }
                } else null,
                actions = {
                    IconButton(
                        onClick = { isGridLayout = !isGridLayout },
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
        },
        floatingActionButton = {
            if (!isReadOnly) {
                VetraGlassFab(
                    glassState = glassState,
                    onClick = onCreateNote,
                    expanded = false,
                    icon = {
                        Icon(
                            imageVector = VetraIcons.Add,
                            contentDescription = stringResource(R.string.edit_new_entry),
                        )
                    },
                    modifier = Modifier.padding(bottom = effectiveBottomClearance),
                )
            }
        },
    ) {
        val tagRow: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedTag == null,
                    onClick = { selectedTag = null },
                    label = { Text(stringResource(R.string.vault_tag_all)) },
                )
                allTags.forEach { tag ->
                    FilterChip(
                        selected = selectedTag.equals(tag, ignoreCase = true),
                        onClick = { selectedTag = if (selectedTag == tag) null else tag },
                        label = { Text("#$tag") },
                    )
                }
            }
        }
        when {
            isLoading -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topContentPadding, bottom = bottomContentPadding),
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
                if (allTags.isNotEmpty()) {
                    item(key = "secure_notes_tags", span = { GridItemSpan(maxLineSpan) }) { tagRow() }
                }
                if (filteredNotes.isEmpty()) {
                    item(key = "secure_notes_empty", span = { GridItemSpan(maxLineSpan) }) {
                        val isFilteredEmpty = searchQuery.isNotBlank() || selectedTag != null
                        SecureNotesEmptyState(isFilteredEmpty, !isReadOnly && !isFilteredEmpty, onCreateNote)
                    }
                } else {
                    items(filteredNotes, key = { it.summary.uuid }) { detail ->
                        SecureNoteGridCard(
                            detail = detail,
                            isTileMode = true,
                            onClick = { onOpenNote(detail.summary.uuid) },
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
                if (allTags.isNotEmpty()) {
                    item(key = "secure_notes_tags") { tagRow() }
                }
                if (filteredNotes.isEmpty()) {
                    item(key = "secure_notes_empty") {
                        val isFilteredEmpty = searchQuery.isNotBlank() || selectedTag != null
                        SecureNotesEmptyState(isFilteredEmpty, !isReadOnly && !isFilteredEmpty, onCreateNote)
                    }
                } else {
                    items(filteredNotes, key = { it.summary.uuid }) { detail ->
                        SecureNoteGridCard(
                            detail = detail,
                            isTileMode = false,
                            onClick = { onOpenNote(detail.summary.uuid) },
                        )
                    }
                }
            }
        }
    }
}
