package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Floating Monica Pass LiquidGlass action button:
 * - Icon-only / compact (`label == null` or `!expanded`): `56.dp × 56.dp` `RoundedCornerShape(16.dp)`,
 *   neutral LiquidGlass fill (`surfaceContainerHigh@0.88f` + specular border), `primary` content, `0.dp` shadow.
 * - Extended (`label != null && expanded`): `RoundedCornerShape(16.dp)` neutral LiquidGlass pill with icon + label.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun VetraGlassFab(
    glassState: VetraGlassState,
    onClick: () -> Unit,
    expanded: Boolean = true,
    icon: @Composable () -> Unit,
    label: String? = null,
    modifier: Modifier = Modifier,
) {
    val policy = LocalVetraVisualPolicy.current
    val scheme = MaterialTheme.colorScheme
    val isSolidFallback = policy.isSolidSurfaceForced || policy.isPowerSaveMode
    val showLabel = !label.isNullOrBlank() && expanded
    val shape = RoundedCornerShape(16.dp)
    val containerColor = if (isSolidFallback) {
        scheme.primaryContainer
    } else {
        scheme.surfaceContainerHigh.copy(alpha = 0.88f)
    }
    val contentColor = if (isSolidFallback) scheme.onPrimaryContainer else scheme.primary
    val border = if (isSolidFallback) VetraM3eTokens.chromeBorderStroke() else monicaFrostedCardBorder()
    val shadowElevation = if (isSolidFallback) 6.dp else 0.dp

    Surface(
        onClick = onClick,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
        border = border,
        shadowElevation = shadowElevation,
        modifier = if (showLabel) modifier else modifier.size(56.dp),
    ) {
        if (showLabel) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                icon()
                AnimatedVisibility(visible = expanded) {
                    Text(text = label, style = MaterialTheme.typography.labelLarge)
                }
            }
        } else {
            Box(
                modifier = Modifier.size(56.dp),
                contentAlignment = Alignment.Center,
            ) {
                icon()
            }
        }
    }
}

/**
 * Standardized M3E ModalBottomSheet wrapper with rounded `28.dp` top corners,
 * elevated opaque modal surface token, and high-opacity pure black backdrop scrim.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VetraSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val policy = LocalVetraVisualPolicy.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val scrimAlpha = VetraGlassContrastPolicy.sheetScrimAlpha(
        isDark = isDark,
        isSolidHighContrast = policy.isSolidSurfaceForced,
    )
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = modifier.statusBarsPadding(),
        shape = RoundedCornerShape(
            topStart = VetraM3eTokens.ModalSheetTopRadius,
            topEnd = VetraM3eTokens.ModalSheetTopRadius,
        ),
        containerColor = VetraM3eTokens.modalSurfaceContainerColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = scrimAlpha),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
            content = content,
        )
    }
}
