package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import dev.tedbin.vetra.core.designsystem.VetraElevatedCardSurface
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.model.EntryDetail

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
                kind = if (isFilteredEmpty) {
                    VetraEmptyIllustrationKind.NO_SEARCH_RESULTS
                } else {
                    VetraEmptyIllustrationKind.EMPTY_NOTES
                },
                size = 88.dp,
            )
            Text(
                text = stringResource(R.string.secure_notes_empty_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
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

/**
 * Monica `NoteTileCard` / `ExpressiveNoteCard` port:
 * - [MonicaItemCard] (`8.dp`, frosted glass + `1.dp` specular border, `12.dp` padding).
 * - Fixed `220.dp` height in Tile mode (`isTileMode = true`); compact variable height in List mode.
 * - `34.dp` circular `primary@0.12f` `Description` icon badge, `secondaryContainer` `8.dp` tag chips,
 *   and footer date + encrypted `Shield` icon (`14.dp`, `primary@0.65f`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SecureNoteGridCard(
    detail: EntryDetail,
    onClick: () -> Unit,
    isTileMode: Boolean = true,
) {
    val taskProgress = remember(detail.notes) { countMarkdownTasks(detail.notes) }
    val snippet = remember(detail.notes) { buildRedactedNoteSnippet(detail.notes) }
    val tags = remember(detail.summary.tags, isTileMode) {
        detail.summary.tags.map { it.trim() }.filter { it.isNotEmpty() }.take(if (isTileMode) 2 else 3)
    }
    val updatedLabel = remember(detail.summary.updatedAtEpochSec) {
        if (detail.summary.updatedAtEpochSec > 0L) formatEpochTimestamp(detail.summary.updatedAtEpochSec) else ""
    }

    MonicaItemCard(
        shape = MonicaItemCardShape,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isTileMode) Modifier.height(NoteTileCardHeight) else Modifier),
    ) {
        Column(
            modifier = Modifier
                .then(if (isTileMode) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Text(
                    text = detail.summary.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (detail.summary.isFavorite) {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = snippet.ifBlank { stringResource(R.string.secure_notes_redacted_preview) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (isTileMode) 4 else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = if (isTileMode) Modifier.weight(1f, fill = true) else Modifier,
            )
            if (taskProgress.total > 0) {
                NoteTaskProgressRing(
                    completed = taskProgress.completed,
                    total = taskProgress.total,
                )
            }
            if (tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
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
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
internal fun NoteTaskProgressRing(
    completed: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    val ratio = (completed.toFloat() / total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val progressColor = if (completed >= total) {
        LocalVetraExtendedColors.current.strengthStrong
    } else {
        MaterialTheme.colorScheme.primary
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(modifier = Modifier.size(VetraIconSize.InlineStatus)) {
            val strokePx = 2.2.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            if (ratio > 0f) {
                drawArc(
                    color = progressColor,
                    startAngle = -90f,
                    sweepAngle = 360f * ratio,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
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
