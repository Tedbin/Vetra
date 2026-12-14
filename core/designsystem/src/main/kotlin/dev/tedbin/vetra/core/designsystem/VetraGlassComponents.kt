package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.draw.drawBehind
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
 * Plan 1 "Crystalline Vault" top low-saturation cool-cyan dual-glow ambient backdrop.
 * Glows are anchored strictly to the top hero region and fade smoothly into the base
 * background (or `#000000` in OLED pure-black mode) across the mid-lower viewport.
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
        oledPureBlack -> 0.09f
        isDark -> 0.14f
        else -> 0.11f
    }
    val secondaryAlpha = when {
        oledPureBlack -> 0.06f
        isDark -> 0.09f
        else -> 0.07f
    }
    val glowPrimary = scheme.primary.copy(alpha = primaryAlpha)
    val glowSecondary = scheme.tertiary.copy(alpha = secondaryAlpha)
    val baseBackground = scheme.background
    Box(
        modifier = modifier
            .background(baseBackground)
            .drawBehind {
                val width = size.width.coerceAtLeast(1f)
                val height = size.height.coerceAtLeast(1f)
                val primaryRadius = (width * 0.78f).coerceAtLeast(1f)
                val secondaryRadius = (width * 0.68f).coerceAtLeast(1f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowPrimary, Color.Transparent),
                        center = Offset(width * 0.24f, height * 0.08f),
                        radius = primaryRadius,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowSecondary, Color.Transparent),
                        center = Offset(width * 0.80f, height * 0.14f),
                        radius = secondaryRadius,
                    ),
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.36f to Color.Transparent,
                            0.62f to baseBackground,
                            1.0f to baseBackground,
                        ),
                    ),
                )
            },
        content = content,
    )
}

/**
 * Edge accent bias for OLED pure-black `0.5dp` fine stroke on floating chrome bars.
 */
private enum class OledEdgeBias {
    UNIFORM,
    TOP_EDGE,
    BOTTOM_EDGE,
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
    VetraGlassCardInternal(
        glassState = glassState,
        glassEnabled = glassEnabled,
        modifier = modifier,
        shape = shape,
        contentPadding = contentPadding,
        role = role,
        oledEdgeBias = OledEdgeBias.UNIFORM,
        content = content,
    )
}

@Composable
private fun VetraGlassCardInternal(
    glassState: VetraGlassState,
    glassEnabled: Boolean,
    modifier: Modifier,
    shape: RoundedCornerShape,
    contentPadding: Dp,
    role: VetraGlassSurfaceRole,
    oledEdgeBias: OledEdgeBias,
    content: @Composable BoxScope.() -> Unit,
) {
    val policy = LocalVetraVisualPolicy.current
    val effectiveGlass = glassEnabled && policy.isGlassAllowedFor(role)
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val oledChromeBorder = LocalVetraExtendedColors.current.oledChromeBorder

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
        val borderWidth = if (oledPureBlack) 0.5.dp else 0.75.dp
        val borderBrush = resolveGlassBorderBrush(
            isDark = isDark,
            oledPureBlack = oledPureBlack,
            oledBorderColor = oledChromeBorder,
            oledEdgeBias = oledEdgeBias,
        )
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
                .border(borderWidth, borderBrush, shape)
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
        val solidBorder = when {
            policy.isSolidSurfaceForced -> BorderStroke(1.dp, scheme.outline)
            oledPureBlack -> BorderStroke(
                width = 0.5.dp,
                brush = resolveGlassBorderBrush(
                    isDark = true,
                    oledPureBlack = true,
                    oledBorderColor = oledChromeBorder,
                    oledEdgeBias = oledEdgeBias,
                ),
            )
            else -> BorderStroke(1.dp, scheme.outlineVariant)
        }
        Surface(
            modifier = modifier,
            shape = shape,
            color = scheme.surfaceContainerHigh,
            border = solidBorder,
            tonalElevation = if (policy.isSolidSurfaceForced || oledPureBlack) 0.dp else 2.dp,
        ) {
            Box(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

private fun resolveGlassBorderBrush(
    isDark: Boolean,
    oledPureBlack: Boolean,
    oledBorderColor: Color,
    oledEdgeBias: OledEdgeBias,
): Brush {
    if (!oledPureBlack) {
        val solidColor = if (isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.62f)
        return Brush.verticalGradient(listOf(solidColor, solidColor))
    }
    val edgeStrong = oledBorderColor.copy(alpha = 0.92f)
    val edgeSoft = oledBorderColor.copy(alpha = 0.42f)
    return when (oledEdgeBias) {
        OledEdgeBias.TOP_EDGE -> Brush.verticalGradient(listOf(edgeStrong, edgeSoft))
        OledEdgeBias.BOTTOM_EDGE -> Brush.verticalGradient(listOf(edgeSoft, edgeStrong))
        OledEdgeBias.UNIFORM -> Brush.verticalGradient(listOf(edgeStrong, edgeStrong))
    }
}

/**
 * Floating LiquidGlass top bar container for scrolled chrome with `0.5dp` bottom-biased
 * fine hairline border in OLED pure-black mode.
 */
@Composable
fun VetraGlassTopBar(
    glassState: VetraGlassState,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    VetraGlassCardInternal(
        glassState = glassState,
        glassEnabled = LocalVetraVisualPolicy.current.isGlassAllowed,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
        contentPadding = 10.dp,
        role = VetraGlassSurfaceRole.FLOATING_CHROME,
        oledEdgeBias = OledEdgeBias.BOTTOM_EDGE,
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
 * Floating capsule LiquidGlass bottom navigation bar for Compact (< 600dp) layouts
 * with `0.5dp` top-biased fine hairline border in OLED pure-black mode.
 */
@Composable
fun VetraGlassBottomBar(
    glassState: VetraGlassState,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    VetraGlassCardInternal(
        glassState = glassState,
        glassEnabled = LocalVetraVisualPolicy.current.isGlassAllowed,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(28.dp),
        contentPadding = 8.dp,
        role = VetraGlassSurfaceRole.FLOATING_CHROME,
        oledEdgeBias = OledEdgeBias.TOP_EDGE,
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
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val oledChromeBorder = LocalVetraExtendedColors.current.oledChromeBorder
    val scheme = MaterialTheme.colorScheme
    val shape = CircleShape
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (effectiveGlass) scheme.primaryContainer.copy(alpha = 0.92f) else scheme.primaryContainer,
        contentColor = scheme.onPrimaryContainer,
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
            content = content,
        )
    }
}
