package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.MonicaItemCard
import dev.tedbin.vetra.core.designsystem.MonicaItemCardShape
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraElevatedCardSurface
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.GroupSummary

private val NoteTileCardHeight = 220.dp

internal fun buildRedactedNoteSnippet(rawNotes: String, maxChars: Int = 110): String {
    val secretTokenRegex = Regex("""(?:sk_|pk_|ghp_|AKIA)[A-Za-z0-9_\-]{6,}|\b\d{6,}\b|[A-Fa-f0-9]{16,}""")
    val cleaned = rawNotes
        .lineSequence()
        .map { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("-----BEGIN") || trimmed.startsWith("-----END")) {
                "••••••••"
            } else {
                trimmed
                    .replace(Regex("""^#{1,6}\s+"""), "")
                    .replace(Regex("""^[-*]\s+\[[ xX]]\s+"""), "• ")
                    .replace(Regex("""^[-*>]\s+"""), "")
                    .replace(Regex("""[*_`~]"""), "")
                    .replace(secretTokenRegex, "••••")
            }
        }
        .filter { it.isNotBlank() }
        .take(4)
        .joinToString(" ")
    return if (cleaned.length > maxChars) "${cleaned.take(maxChars).trimEnd()}…" else cleaned
}

@Composable
internal fun SecureNotesEmptyState(
    isFilteredEmpty: Boolean,
    canCreate: Boolean,
    onCreateNote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VetraElevatedCardSurface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 32.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VetraEmptyIllustration(
                kind = if (isFilteredEmpty) VetraEmptyIllustrationKind.NO_SEARCH_RESULTS else VetraEmptyIllustrationKind.EMPTY_NOTES,
                size = 88.dp,
            )
            Text(stringResource(R.string.secure_notes_empty_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                text = stringResource(R.string.secure_notes_empty_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (canCreate) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(onClick = onCreateNote, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.edit_new_entry))
                }
            }
        }
    }
}

@Composable
internal fun SecureNoteGridCard(
    detail: EntryDetail,
    onClick: () -> Unit,
    isTileMode: Boolean = true,
    isSelected: Boolean = false,
    isScreenRecordingActive: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    if (isTileMode) {
        NoteTileCard(detail, isSelected, isScreenRecordingActive, onClick, onLongClick)
    } else {
        ExpressiveNoteCard(detail, isSelected, isScreenRecordingActive, onClick, onLongClick)
    }
}

@Composable
internal fun NoteTileCard(
    detail: EntryDetail,
    isSelected: Boolean,
    isScreenRecordingActive: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) = NoteCardShell(detail, isTileMode = true, isSelected, isScreenRecordingActive, onClick, onLongClick)

@Composable
internal fun ExpressiveNoteCard(
    detail: EntryDetail,
    isSelected: Boolean,
    isScreenRecordingActive: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) = NoteCardShell(detail, isTileMode = false, isSelected, isScreenRecordingActive, onClick, onLongClick)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun NoteCardShell(
    detail: EntryDetail,
    isTileMode: Boolean,
    isSelected: Boolean,
    isScreenRecordingActive: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val taskProgress = remember(detail.notes) { countMarkdownTasks(detail.notes) }
    val snippet = remember(detail.notes, isScreenRecordingActive, isTileMode) {
        if (isScreenRecordingActive) "" else buildRedactedNoteSnippet(detail.notes, maxChars = if (isTileMode) 110 else 160)
    }
    val tags = remember(detail.summary.tags, isTileMode) {
        detail.summary.tags.map { it.trim() }.filter { it.isNotEmpty() }.take(if (isTileMode) 2 else 3)
    }
    val updatedLabel = remember(detail.summary.updatedAtEpochSec) {
        if (detail.summary.updatedAtEpochSec > 0L) formatEpochTimestamp(detail.summary.updatedAtEpochSec) else ""
    }

    MonicaItemCard(
        isSelected = isSelected,
        shape = MonicaItemCardShape,
        onClick = null,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isTileMode) Modifier.height(NoteTileCardHeight) else Modifier)
            .clip(MonicaItemCardShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column(
            modifier = Modifier
                .then(if (isTileMode) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .padding(if (isTileMode) 12.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isTileMode) 34.dp else 36.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.Description,
                        contentDescription = if (isSelected) stringResource(R.string.notes_monica_card_selected_cd) else null,
                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(if (isTileMode) 19.dp else 20.dp),
                    )
                }
                Text(
                    text = detail.summary.title,
                    style = if (isTileMode) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (detail.summary.isFavorite) {
                    Icon(Icons.Default.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
            }
            Text(
                text = snippet.ifBlank { stringResource(R.string.secure_notes_redacted_preview) },
                style = if (isTileMode) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (isTileMode) 4 else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = if (isTileMode) Modifier.weight(1f, fill = true) else Modifier,
            )
            if (taskProgress.total > 0) NoteTaskProgressRing(taskProgress.completed, taskProgress.total)
            if (tags.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    tags.forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = updatedLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
internal fun SecureNotesSelectionBar(
    selectedCount: Int,
    canMoveGroup: Boolean,
    isBusy: Boolean,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onMoveToGroup: () -> Unit,
    onBatchDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = monicaFrostedCardColors(),
        border = monicaFrostedCardBorder(),
        shadowElevation = 4.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(enabled = !isBusy, onClick = onClearSelection, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.notes_monica_clear_selection))
            }
            Text(
                text = stringResource(R.string.notes_monica_selected_count, selectedCount),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            IconButton(enabled = !isBusy, onClick = onSelectAll, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(Icons.Default.SelectAll, contentDescription = stringResource(R.string.notes_monica_select_all))
            }
            if (canMoveGroup) {
                IconButton(enabled = !isBusy, onClick = onMoveToGroup, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(VetraExtraIcons.MoveFolder, contentDescription = stringResource(R.string.notes_monica_move_to_group))
                }
            }
            IconButton(enabled = !isBusy, onClick = onBatchDelete, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(VetraActionIcons.Delete, contentDescription = stringResource(R.string.notes_monica_batch_delete), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
internal fun SecureNotesBatchDeleteDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.notes_monica_batch_delete_title, count),
        icon = VetraActionIcons.Warning,
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.notes_monica_batch_delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.group_cancel)) }
        },
    ) {
        Text(stringResource(R.string.notes_monica_batch_delete_message), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun SecureNotesMoveGroupDialog(
    count: Int,
    groups: List<GroupSummary>,
    onSelectGroup: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.notes_monica_move_dialog_title, count),
        icon = Icons.Default.Folder,
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.group_cancel)) }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            groups.forEach { group ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectGroup(group.uuid) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(group.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun NoteTaskProgressRing(completed: Int, total: Int, modifier: Modifier = Modifier) {
    val ratio = (completed.toFloat() / total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val progressColor = if (completed >= total) LocalVetraExtendedColors.current.strengthStrong else MaterialTheme.colorScheme.primary

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(modifier = Modifier.size(VetraIconSize.InlineStatus)) {
            val strokePx = 2.2.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(trackColor, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
            if (ratio > 0f) {
                drawArc(progressColor, -90f, 360f * ratio, false, Offset(inset, inset), arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
            }
        }
        Text(
            text = "$completed/$total",
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum, zero",
            ),
            color = progressColor,
            maxLines = 1,
        )
    }
}
