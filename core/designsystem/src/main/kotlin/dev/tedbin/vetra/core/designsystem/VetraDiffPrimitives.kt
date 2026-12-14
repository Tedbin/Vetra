package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Semantic change kind for Plan 2 "Obsidian Instrument" Git-style history and conflict diff rows.
 */
enum class VetraDiffKind(val symbol: String) {
    ADDED("+"),
    DELETED("-"),
    MODIFIED("~"),
}

@Immutable
private data class DiffPalette(
    val gutter: Color,
    val tint: Color,
    val border: Color,
    val badgeContainer: Color,
)

@Composable
private fun rememberDiffPalette(kind: VetraDiffKind): DiffPalette {
    val extended = LocalVetraExtendedColors.current
    val accent = when (kind) {
        VetraDiffKind.ADDED -> extended.diffAdd
        VetraDiffKind.DELETED -> extended.diffDelete
        VetraDiffKind.MODIFIED -> extended.diffModify
    }
    return remember(accent) {
        DiffPalette(
            gutter = accent,
            tint = accent.copy(alpha = 0.08f),
            border = accent.copy(alpha = 0.28f),
            badgeContainer = accent.copy(alpha = 0.16f),
        )
    }
}

/**
 * Plan 2 "Obsidian Instrument" Git-style diff row featuring a `3dp` semantic left gutter bar,
 * monospaced `Old -> New` comparison, default masking for sensitive fields with inline reveal
 * toggle, forced LTR for sensitive values, and automatic screen-recording lockout.
 */
@Composable
fun VetraDiffRow(
    fieldLabel: String,
    kind: VetraDiffKind,
    modifier: Modifier = Modifier,
    oldValue: String? = null,
    newValue: String? = null,
    isSensitive: Boolean = false,
    isScreenRecordingActive: Boolean = false,
    initiallyRevealed: Boolean = false,
    showInlineToggle: Boolean = true,
    revealLabel: String = "Show",
    hideLabel: String = "Hide",
    maskedPlaceholder: String = "••••••••",
    onRevealToggle: ((Boolean) -> Unit)? = null,
) {
    var revealed by remember(fieldLabel, initiallyRevealed) {
        mutableStateOf(initiallyRevealed && !isScreenRecordingActive)
    }
    LaunchedEffect(isScreenRecordingActive) {
        if (isScreenRecordingActive) revealed = false
    }
    val effectiveRevealed = revealed && !isScreenRecordingActive
    val palette = rememberDiffPalette(kind)
    val scheme = MaterialTheme.colorScheme
    val extended = LocalVetraExtendedColors.current
    val shape = RoundedCornerShape(12.dp)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = palette.tint,
        border = BorderStroke(0.5.dp, palette.border),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(palette.gutter),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DiffRowHeader(
                    fieldLabel = fieldLabel,
                    kind = kind,
                    palette = palette,
                    showToggle = showInlineToggle && isSensitive && !isScreenRecordingActive,
                    isRevealed = effectiveRevealed,
                    revealLabel = revealLabel,
                    hideLabel = hideLabel,
                    onToggle = {
                        val next = !revealed
                        revealed = next
                        onRevealToggle?.invoke(next)
                    },
                )

                when {
                    isSensitive && isScreenRecordingActive -> {
                        VetraMaskedSecretBox(maskText = maskedPlaceholder)
                    }
                    isSensitive && !effectiveRevealed -> {
                        VetraForceLtr {
                            DiffMaskedComparison(
                                kind = kind,
                                maskedPlaceholder = maskedPlaceholder,
                                accentColor = palette.gutter,
                            )
                        }
                    }
                    else -> {
                        val renderBody: @Composable () -> Unit = {
                            DiffValueComparison(
                                kind = kind,
                                oldValue = oldValue,
                                newValue = newValue,
                                addedColor = extended.diffAdd,
                                deletedColor = extended.diffDelete,
                                neutralColor = scheme.onSurfaceVariant,
                            )
                        }
                        if (isSensitive) {
                            VetraForceLtr(content = renderBody)
                        } else {
                            renderBody()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffRowHeader(
    fieldLabel: String,
    kind: VetraDiffKind,
    palette: DiffPalette,
    showToggle: Boolean,
    isRevealed: Boolean,
    revealLabel: String,
    hideLabel: String,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.badgeContainer)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = kind.symbol,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = palette.gutter,
                )
            }
            Text(
                text = fieldLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showToggle) {
            TextButton(
                onClick = onToggle,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(
                    text = if (isRevealed) hideLabel else revealLabel,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun DiffMaskedComparison(
    kind: VetraDiffKind,
    maskedPlaceholder: String,
    accentColor: Color,
) {
    val summary = when (kind) {
        VetraDiffKind.ADDED -> "+ $maskedPlaceholder"
        VetraDiffKind.DELETED -> "- $maskedPlaceholder"
        VetraDiffKind.MODIFIED -> "$maskedPlaceholder → $maskedPlaceholder"
    }
    Text(
        text = summary,
        style = VetraSecretTypography.passwordMono,
        color = accentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun DiffValueComparison(
    kind: VetraDiffKind,
    oldValue: String?,
    newValue: String?,
    addedColor: Color,
    deletedColor: Color,
    neutralColor: Color,
) {
    val monoStyle = VetraSecretTypography.passwordMono
    when (kind) {
        VetraDiffKind.ADDED -> {
            Text(
                text = "+ ${newValue.orEmpty()}",
                style = monoStyle,
                color = addedColor,
            )
        }
        VetraDiffKind.DELETED -> {
            Text(
                text = "- ${oldValue.orEmpty()}",
                style = monoStyle.copy(textDecoration = TextDecoration.LineThrough),
                color = deletedColor,
            )
        }
        VetraDiffKind.MODIFIED -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "- ${oldValue.orEmpty()}",
                    style = monoStyle.copy(textDecoration = TextDecoration.LineThrough),
                    color = deletedColor,
                )
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "→",
                        style = monoStyle,
                        color = neutralColor,
                    )
                    Text(
                        text = "+ ${newValue.orEmpty()}",
                        style = monoStyle,
                        color = addedColor,
                    )
                }
            }
        }
    }
}
