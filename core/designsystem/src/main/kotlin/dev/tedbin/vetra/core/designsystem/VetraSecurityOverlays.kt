package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Persistent slim protection banner anchored directly beneath the top bar whenever
 * Android 15+ screen recording is detected. Slides smoothly in/out while honoring
 * reduced-motion preferences.
 */
@Composable
fun VetraScreenRecordingBanner(
    visible: Boolean,
    modifier: Modifier = Modifier,
    message: String = "Screen recording detected; sensitive content hidden",
) {
    val reducedMotion = isVetraReducedMotionEnabled
    val scheme = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxWidth(),
        enter = if (reducedMotion) fadeIn() else expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = if (reducedMotion) fadeOut() else shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = message
                },
            color = scheme.errorContainer,
            contentColor = scheme.onErrorContainer,
            border = BorderStroke(0.5.dp, scheme.error.copy(alpha = 0.35f)),
            tonalElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = VetraIcons.Security,
                    contentDescription = null,
                    tint = scheme.error,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onErrorContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Solid diagonal-striped mask box used whenever screen recording is active or plaintext
 * reveal is locked out. Renders `••••••••` in forced LTR monospace with no reveal toggle.
 */
@Composable
fun VetraMaskedSecretBox(
    modifier: Modifier = Modifier,
    maskText: String = "••••••••",
    label: String? = null,
    accessibilityDescription: String = "Sensitive content hidden",
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val baseFill = scheme.surfaceContainerHighest
    val stripeColor = scheme.onSurfaceVariant.copy(alpha = 0.10f)
    val borderColor = scheme.outlineVariant.copy(alpha = 0.70f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(baseFill)
            .drawBehind {
                val step = 10.dp.toPx()
                val stroke = 2.dp.toPx()
                val span = size.width + size.height
                var x = -size.height
                while (x < span) {
                    drawLine(
                        color = stripeColor,
                        start = Offset(x, size.height),
                        end = Offset(x + size.height, 0f),
                        strokeWidth = stroke,
                    )
                    x += step
                }
            }
            .border(0.5.dp, borderColor, shape)
            .semantics(mergeDescendants = true) {
                contentDescription = accessibilityDescription
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (!label.isNullOrBlank()) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                VetraForceLtr {
                    Text(
                        text = maskText,
                        style = VetraSecretTypography.passwordMono,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = VetraIcons.Security,
                contentDescription = null,
                tint = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * Plan 2 "Obsidian Instrument" `01..N` character-index transcription grid for hand-copying
 * long secrets character by character. Forces LTR layout, `tnum, zero` slashed-zero monospace,
 * and 3-color syntax highlighting; automatically degrades to [VetraMaskedSecretBox] during
 * active screen recording.
 */
@Composable
fun VetraPasswordIndexGrid(
    password: String,
    modifier: Modifier = Modifier,
    columnsPerRow: Int = 6,
    isScreenRecordingActive: Boolean = false,
) {
    if (isScreenRecordingActive) {
        VetraMaskedSecretBox(modifier = modifier)
        return
    }
    if (password.isEmpty()) return

    val scheme = MaterialTheme.colorScheme
    val extended = LocalVetraExtendedColors.current
    val safeColumns = columnsPerRow.coerceIn(4, 8)
    val indexedChars = remember(password) {
        password.mapIndexed { idx, ch -> idx + 1 to ch }
    }
    val rows = remember(indexedChars, safeColumns) {
        indexedChars.chunked(safeColumns)
    }

    VetraForceLtr {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowItems.forEach { (index, ch) ->
                        PasswordIndexCell(
                            index = index,
                            character = ch,
                            charColor = when {
                                ch.isDigit() -> extended.passwordDigit
                                ch.isLetter() -> extended.passwordLetter
                                else -> extended.passwordSymbol
                            },
                            containerColor = scheme.surfaceContainer,
                            borderColor = scheme.outlineVariant.copy(alpha = 0.65f),
                            indexColor = scheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(safeColumns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PasswordIndexCell(
    index: Int,
    character: Char,
    charColor: Color,
    containerColor: Color,
    borderColor: Color,
    indexColor: Color,
    modifier: Modifier = Modifier,
) {
    val indexLabel = remember(index) { index.toString().padStart(2, '0') }
    val displayChar = if (character == ' ') "␣" else character.toString()
    val shape = RoundedCornerShape(8.dp)
    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        border = BorderStroke(0.5.dp, borderColor),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = indexLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontFeatureSettings = "tnum, zero",
                ),
                color = indexColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Text(
                text = displayChar,
                style = VetraSecretTypography.passwordMono.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.sp,
                ),
                color = charColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}
