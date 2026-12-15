package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * Single action descriptor rendered inside [MonicaActionStrip].
 */
@Immutable
data class MonicaActionStripItem(
    val icon: ImageVector,
    val contentDescription: String,
    val onClick: () -> Unit,
    val tint: Color? = null,
    val enabled: Boolean = true,
)

/**
 * Monica Pass neutral LiquidGlass floating action strip (`56.dp` tall, [CircleShape],
 * `surfaceContainerHigh@0.88f` + specular glass border, `onSurface` content, `0.dp` shadow;
 * falls back to solid `surfaceContainerHigh` + `6.dp` shadow in high-contrast / power-save mode).
 */
@Composable
fun MonicaActionStrip(
    actions: List<MonicaActionStripItem>,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    if (actions.isEmpty()) return
    val haptics = rememberVetraHaptics()
    val policy = LocalVetraVisualPolicy.current
    val isSolidFallback = policy.isSolidSurfaceForced || policy.isPowerSaveMode
    Surface(
        modifier = modifier.height(56.dp),
        shape = CircleShape,
        color = if (isSolidFallback) MaterialTheme.colorScheme.surfaceContainerHigh else containerColor,
        contentColor = contentColor,
        shadowElevation = if (isSolidFallback) 6.dp else 0.dp,
        tonalElevation = 0.dp,
        border = if (isSolidFallback) VetraM3eTokens.chromeBorderStroke() else monicaFrostedCardBorder(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            actions.forEach { action ->
                IconButton(
                    enabled = action.enabled,
                    onClick = {
                        haptics.segmentTick()
                        action.onClick()
                    },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = action.contentDescription,
                        tint = action.tint ?: LocalContentColor.current,
                    )
                }
            }
        }
    }
}
