package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Shared corner treatment for compact Monica Pass vault item cards.
 */
val MonicaItemCardShape: RoundedCornerShape = RoundedCornerShape(8.dp)

/**
 * Monica Pass `GlassTints.frostedCard()` container color:
 * - Unselected: Light `surfaceContainerLowest@0.93f`, Dark `surfaceContainer@0.84f`.
 * - Selected: Light `primaryContainer@0.94f`, Dark `primaryContainer@0.88f`.
 * - Solid high-contrast / power-save fallback: opaque `primaryContainer` or `surfaceContainer`/`surfaceContainerLowest`.
 */
@Composable
fun monicaFrostedCardColors(isSelected: Boolean = false): Color {
    val scheme = MaterialTheme.colorScheme
    val policy = LocalVetraVisualPolicy.current
    val isDark = scheme.surface.luminance() < 0.5f
    if (policy.isSolidSurfaceForced || policy.isPowerSaveMode) {
        return when {
            isSelected -> scheme.primaryContainer
            isDark -> scheme.surfaceContainer
            else -> scheme.surfaceContainerLowest
        }
    }
    return when {
        isSelected -> scheme.primaryContainer.copy(alpha = if (isDark) 0.88f else 0.94f)
        isDark -> scheme.surfaceContainer.copy(alpha = 0.84f)
        else -> scheme.surfaceContainerLowest.copy(alpha = 0.93f)
    }
}

/**
 * Monica Pass `GlassTints.frostedCard()` 1.dp specular vertical gradient rim border:
 * - Unselected Light: `White@0.78f -> White@0.273f -> Black@0.07f`.
 * - Unselected Dark: `White@0.26f -> White@0.091f -> Black@0.16f`.
 * - Selected: `primary@0.80f -> primary@0.30f`.
 */
@Composable
fun monicaFrostedCardBorder(isSelected: Boolean = false): BorderStroke {
    val scheme = MaterialTheme.colorScheme
    val policy = LocalVetraVisualPolicy.current
    if (policy.isSolidSurfaceForced) {
        return BorderStroke(1.dp, if (isSelected) scheme.primary else scheme.outline)
    }
    val isDark = scheme.surface.luminance() < 0.5f
    val brush = if (isSelected) {
        Brush.verticalGradient(
            listOf(
                scheme.primary.copy(alpha = 0.80f),
                scheme.primary.copy(alpha = 0.30f),
            ),
        )
    } else {
        val topGlint = if (isDark) Color.White.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.78f)
        val bottomFade = if (isDark) Color.Black.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.07f)
        Brush.verticalGradient(
            0.0f to topGlint,
            0.45f to topGlint.copy(alpha = topGlint.alpha * 0.35f),
            1.0f to bottomFade,
        )
    }
    return BorderStroke(width = 1.dp, brush = brush)
}

/**
 * Shared Monica Pass compact vault item card (`8.dp` corners by default, frosted card tint,
 * 1.dp specular vertical gradient border, `0.5.dp` light / `0.dp` dark & OLED elevation).
 */
@Composable
fun MonicaItemCard(
    isSelected: Boolean = false,
    modifier: Modifier = Modifier,
    transparentContainer: Boolean = false,
    shape: Shape = MonicaItemCardShape,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val policy = LocalVetraVisualPolicy.current
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val isDark = scheme.surface.luminance() < 0.5f
    val containerColor = if (transparentContainer) Color.Transparent else monicaFrostedCardColors(isSelected)
    val border = if (transparentContainer) null else monicaFrostedCardBorder(isSelected)
    val shadowElevation = if (!isDark && !oledPureBlack) 0.5.dp else 0.dp
    val colors = CardDefaults.cardColors(containerColor = containerColor)
    val elevation = CardDefaults.cardElevation(defaultElevation = shadowElevation)

    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            colors = colors,
            elevation = elevation,
            border = border,
            content = content,
        )
    } else {
        Card(
            modifier = modifier,
            shape = shape,
            colors = colors,
            elevation = elevation,
            border = border,
            content = content,
        )
    }
}
