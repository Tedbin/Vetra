package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Opaque wrapper hiding Haze implementation details from downstream modules so
 * :core:designsystem can always fall back cleanly to pure M3E surfaces.
 */
@Stable
class VetraGlassState internal constructor(
    internal val hazeState: HazeState,
)

@Composable
fun rememberVetraGlassState(): VetraGlassState {
    val hazeState = rememberHazeState()
    return remember(hazeState) { VetraGlassState(hazeState) }
}

fun Modifier.vetraGlassBackground(glassState: VetraGlassState): Modifier =
    this.hazeSource(glassState.hazeState)

/**
 * Subtle radial ambient backdrop paired with lock-screen ambient LiquidGlass containers
 * (e.g. Unlock hero card and Appearance preview). Adapts glow intensity down on OLED
 * pure-black themes and falls back to flat opaque background in solid high-contrast mode.
 */
@Composable
fun VetraAmbientBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val policy = LocalVetraVisualPolicy.current
    if (policy.isSolidSurfaceForced) {
        Box(
            modifier = modifier.background(scheme.background),
            content = content,
        )
        return
    }
    val isDark = scheme.background.luminance() < 0.5f
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val primaryAlpha = when {
        oledPureBlack -> 0.06f
        isDark -> 0.14f
        else -> 0.12f
    }
    val tertiaryAlpha = when {
        oledPureBlack -> 0.04f
        isDark -> 0.10f
        else -> 0.08f
    }
    val glowPrimary = scheme.primary.copy(alpha = primaryAlpha)
    val glowTertiary = scheme.tertiary.copy(alpha = tertiaryAlpha)
    Box(
        modifier = modifier
            .background(scheme.background)
            .background(
                Brush.radialGradient(
                    colors = listOf(glowPrimary, Color.Transparent),
                    center = Offset(260f, 180f),
                    radius = 900f,
                ),
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(glowTertiary, Color.Transparent),
                    center = Offset(900f, 1600f),
                    radius = 1000f,
                ),
            ),
        content = content,
    )
}

/**
 * LiquidGlass focus card converged to lock-screen ambient and floating-chrome roles.
 * Raises dark glass tint opacity via [VetraGlassContrastPolicy] for >= 3:1 icon contrast
 * and falls back cleanly to solid opaque high-contrast surfaces when disabled.
 */
@Composable
fun VetraGlassCard(
    glassState: VetraGlassState,
    glassEnabled: Boolean = LocalVetraVisualPolicy.current.isGlassAllowed,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(20.dp),
    contentPadding: Dp = 16.dp,
    role: VetraGlassSurfaceRole = VetraGlassSurfaceRole.LOCK_AMBIENT,
    content: @Composable BoxScope.() -> Unit,
) {
    val policy = LocalVetraVisualPolicy.current
    val effectiveGlass = glassEnabled && policy.isGlassAllowedFor(role)
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    if (effectiveGlass) {
        val tintAlpha = VetraGlassContrastPolicy.glassTintAlpha(
            isDark = isDark,
            isSolidHighContrast = false,
        )
        val tintColor = if (isDark) {
            scheme.surfaceContainerHigh.copy(alpha = tintAlpha)
        } else {
            Color.White.copy(alpha = tintAlpha)
        }
        val highlightBorder = if (isDark) {
            Color.White.copy(alpha = 0.22f)
        } else {
            Color.White.copy(alpha = 0.62f)
        }
        Box(
            modifier = modifier
                .clip(shape)
                .hazeGlass(
                    input = HazeInput.Sources(glassState.hazeState),
                    style = GlassStyle.regular.then {
                        tint(tintColor)
                        shape(shape)
                    },
                )
                .border(0.75.dp, highlightBorder, shape)
                .padding(contentPadding),
            content = content,
        )
    } else if (role == VetraGlassSurfaceRole.BODY_CONTENT) {
        Surface(
            modifier = modifier,
            shape = shape,
            color = VetraM3eTokens.listCardContainerColor(),
            border = if (policy.isSolidSurfaceForced) {
                BorderStroke(1.dp, scheme.outline)
            } else {
                VetraM3eTokens.cardBorderStroke()
            },
            tonalElevation = 0.dp,
        ) {
            Box(modifier = Modifier.padding(contentPadding), content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = scheme.surfaceContainerHigh,
            border = BorderStroke(
                width = 1.dp,
                color = if (policy.isSolidSurfaceForced) scheme.outline else scheme.outlineVariant,
            ),
            tonalElevation = if (policy.isSolidSurfaceForced) 0.dp else 2.dp,
        ) {
            Box(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

/**
 * Floating LiquidGlass top bar container for scrolled chrome.
 */
@Composable
fun VetraGlassTopBar(
    glassState: VetraGlassState,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    VetraGlassCard(
        glassState = glassState,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
        contentPadding = 10.dp,
        role = VetraGlassSurfaceRole.FLOATING_CHROME,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/**
 * Floating capsule LiquidGlass bottom navigation bar for Compact (< 600dp) layouts.
 */
@Composable
fun VetraGlassBottomBar(
    glassState: VetraGlassState,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    VetraGlassCard(
        glassState = glassState,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(28.dp),
        contentPadding = 8.dp,
        role = VetraGlassSurfaceRole.FLOATING_CHROME,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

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
    val effectiveGlass = policy.isGlassAllowedFor(VetraGlassSurfaceRole.FLOATING_CHROME)
    val scheme = MaterialTheme.colorScheme
    val shape = CircleShape
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (effectiveGlass) scheme.primaryContainer.copy(alpha = 0.92f) else scheme.primaryContainer,
        contentColor = scheme.onPrimaryContainer,
        border = BorderStroke(
            width = if (effectiveGlass) 0.75.dp else 1.dp,
            color = when {
                effectiveGlass -> Color.White.copy(alpha = 0.32f)
                policy.isSolidSurfaceForced -> scheme.outline
                else -> scheme.outlineVariant
            },
        ),
        shadowElevation = 6.dp,
        modifier = modifier.then(
            if (effectiveGlass) {
                Modifier.clip(shape).hazeGlass(
                    input = HazeInput.Sources(glassState.hazeState),
                    style = GlassStyle.regular.then {
                        tint(scheme.primaryContainer.copy(alpha = 0.80f))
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
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
            content = content,
        )
    }
}
