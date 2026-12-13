package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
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
    modifier: Modifier = Modifier,
) {
    val isReadOnly = remember(handle) { handle.isReadOnlyLegacyKdbx3() }
    var isLoading by remember { mutableStateOf(true) }
    var notes by remember { mutableStateOf<List<EntryDetail>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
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
                    .sortedWith(compareByDescending<dev.tedbin.vetra.core.model.EntrySummary> { it.isFavorite }.thenByDescending { it.updatedAtEpochSec })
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = onBackClick) {
                        Icon(VetraIcons.Back, contentDescription = null)
                    }
                    Text(stringResource(R.string.secure_notes_title), style = MaterialTheme.typography.titleLarge)
                }
                if (!isReadOnly) {
                    IconButton(onClick = onCreateNote) {
                        Icon(VetraIcons.Add, contentDescription = stringResource(R.string.edit_new_entry))
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.secure_notes_search_hint)) },
                leadingIcon = { Icon(VetraIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(VetraIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
            )

            if (allTags.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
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
                isLoading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                filteredNotes.isEmpty() -> Box(modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                    VetraEmptyStateCard(
                        icon = VetraActionIcons.Description,
                        title = stringResource(R.string.secure_notes_empty_title),
                        subtitle = stringResource(R.string.secure_notes_empty_subtitle),
                        actionLabel = if (!isReadOnly) stringResource(R.string.edit_new_entry) else null,
                        onActionClick = if (!isReadOnly) onCreateNote else null,
                    )
                }
                else -> LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = VetraM3eTokens.ListHorizontalPadding,
                        vertical = 8.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalItemSpacing = 10.dp,
                ) {
                    items(filteredNotes, key = { it.summary.uuid }) { detail ->
                        SecureNoteGridCard(
                            detail = detail,
                            onClick = { onOpenNote(detail.summary.uuid) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SecureNoteGridCard(
    detail: EntryDetail,
    onClick: () -> Unit,
) {
    val isMarkdown = detail.plainField("VETRA_NOTE_FORMAT").equals("markdown", ignoreCase = true)
    val taskProgress = remember(detail.notes) { countMarkdownTasks(detail.notes) }
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        color = VetraM3eTokens.listCardContainerColor(),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isMarkdown) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = stringResource(if (isMarkdown) R.string.note_format_markdown else R.string.note_format_plain),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isMarkdown) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (detail.summary.isFavorite) {
                    Icon(
                        imageVector = VetraIcons.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Text(
                text = detail.summary.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.notes.isNotBlank()) {
                Text(
                    text = detail.notes.trim(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (taskProgress.total > 0) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f),
                ) {
                    Text(
                        text = stringResource(
                            R.string.secure_notes_tasks_progress,
                            taskProgress.completed,
                            taskProgress.total,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}
