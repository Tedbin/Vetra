package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass

/**
 * Floating LiquidGlass action button with smooth scroll-driven label collapse.
 */
@Composable
fun VetraGlassFab(
    glassState: VetraGlassState,
    onClick: () -> Unit,
    expanded: Boolean = true,
    icon: @Composable () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    val policy = LocalVetraVisualPolicy.current
    val view = LocalView.current
    val isHardwareAccelerated = !view.isAttachedToWindow || view.isHardwareAccelerated
    val effectiveGlass = isVetraInAppGlassAllowed(
        policy = policy,
        role = VetraGlassSurfaceRole.FLOATING_CHROME,
        isHardwareAccelerated = isHardwareAccelerated,
    )
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val oledChromeBorder = LocalVetraExtendedColors.current.oledChromeBorder
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val tintAlpha = VetraLiquidGlassTokens.resolveTintAlpha(
        isDark = isDark,
        isOledPureBlack = oledPureBlack,
        isSolidFallback = !effectiveGlass,
    )
    val shape = CircleShape
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (effectiveGlass) Color.Transparent else scheme.primaryContainer,
        contentColor = scheme.onPrimaryContainer,
        tonalElevation = 0.dp,
        border = BorderStroke(
            width = when {
                oledPureBlack && !policy.isSolidSurfaceForced -> 0.5.dp
                effectiveGlass -> 0.75.dp
                else -> 1.dp
            },
            color = when {
                policy.isSolidSurfaceForced -> scheme.outline
                oledPureBlack -> oledChromeBorder
                effectiveGlass -> Color.White.copy(alpha = 0.32f)
                else -> scheme.outlineVariant
            },
        ),
        shadowElevation = if (oledPureBlack) 0.dp else 6.dp,
        modifier = modifier.then(
            if (effectiveGlass) {
                Modifier.clip(shape).hazeGlass(
                    input = HazeInput.Sources(glassState.hazeState),
                    style = GlassStyle.regular.then {
                        tint(scheme.primaryContainer.copy(alpha = tintAlpha))
                        shape(shape)
                    },
                )
            } else {
                Modifier
            },
        ),
    ) {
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
