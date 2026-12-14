package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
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
 * Signals that a root-level banner above the main content (such as the sync conflict banner)
 * has already consumed top status-bar / cutout insets so [VetraGlassTopBar] avoids double padding.
 */
val LocalVetraStatusBarConsumedByBanner = compositionLocalOf { false }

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

private enum class OledEdgeBias {
    UNIFORM,
    TOP_EDGE,
    BOTTOM_EDGE,
}

/**
 * LiquidGlass focus card converged to lock-screen ambient and floating-chrome roles.
 * Raises glass tint opacity via [VetraGlassContrastPolicy] (dark `0.82f` / light `0.92f`)
 * for crisp legibility and falls back cleanly to solid opaque high-contrast surfaces when disabled.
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
        shadowElevation = 0.dp,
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
    shadowElevation: Dp,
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
        val borderWidth = when {
            oledPureBlack -> 0.5.dp
            !isDark && role == VetraGlassSurfaceRole.FLOATING_CHROME -> 1.dp
            else -> 0.75.dp
        }
        val borderBrush = resolveGlassBorderBrush(
            isDark = isDark,
            oledPureBlack = oledPureBlack,
            oledBorderColor = oledChromeBorder,
            lightOutlineColor = scheme.outlineVariant,
            oledEdgeBias = oledEdgeBias,
        )
        Box(
            modifier = modifier
                .then(
                    if (shadowElevation > 0.dp && !oledPureBlack) {
                        Modifier.shadow(elevation = shadowElevation, shape = shape, clip = false)
                    } else {
                        Modifier
                    },
                )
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
                    lightOutlineColor = scheme.outlineVariant,
                    oledEdgeBias = oledEdgeBias,
                ),
            )
            else -> BorderStroke(1.dp, scheme.outlineVariant)
        }
        val solidColor = if (!isDark && role == VetraGlassSurfaceRole.FLOATING_CHROME) {
            Color.White.copy(alpha = 0.96f)
        } else {
            scheme.surfaceContainerHigh
        }
        Surface(
            modifier = modifier,
            shape = shape,
            color = solidColor,
            border = solidBorder,
            shadowElevation = if (oledPureBlack || policy.isSolidSurfaceForced) 0.dp else shadowElevation,
            tonalElevation = 0.dp,
        ) {
            Box(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

private fun resolveGlassBorderBrush(
    isDark: Boolean,
    oledPureBlack: Boolean,
    oledBorderColor: Color,
    lightOutlineColor: Color,
    oledEdgeBias: OledEdgeBias,
): Brush {
    if (!oledPureBlack) {
        val solidColor = if (isDark) Color.White.copy(alpha = 0.22f) else lightOutlineColor.copy(alpha = 0.85f)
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
 * Edge-to-Edge immersive top bar extending from `y = 0` behind the status bar and consuming
 * `WindowInsets.statusBars` exactly once inside. Blends seamlessly into the canvas at rest
 * (`scrolled = false`) and smoothly transitions to an elevated translucent/solid bar on scroll.
 */
@Composable
fun VetraGlassTopBar(
    glassState: VetraGlassState,
    modifier: Modifier = Modifier,
    scrolled: Boolean = false,
    consumeStatusBarInsets: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val policy = LocalVetraVisualPolicy.current
    val effectiveGlass = policy.isGlassAllowedFor(VetraGlassSurfaceRole.FLOATING_CHROME)
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val reducedMotion = isVetraReducedMotionEnabled
    val animDur = if (reducedMotion) 0 else VetraMotionTokens.FAST_MICRO_MS

    val scrolledContainerColor = when {
        policy.isSolidSurfaceForced -> scheme.surfaceContainerHigh
        effectiveGlass && isDark -> scheme.surfaceContainerHigh.copy(alpha = VetraGlassContrastPolicy.DARK_GLASS_TINT_ALPHA)
        effectiveGlass -> Color.White.copy(alpha = VetraGlassContrastPolicy.LIGHT_GLASS_TINT_ALPHA)
        isDark -> scheme.surfaceContainerHigh
        else -> Color.White.copy(alpha = 0.96f)
    }
    val containerColor by animateColorAsState(
        targetValue = if (scrolled) scrolledContainerColor else scheme.background,
        animationSpec = tween(animDur),
        label = "vetra_topbar_bg",
    )
    val dividerColor by animateColorAsState(
        targetValue = when {
            !scrolled -> Color.Transparent
            policy.isSolidSurfaceForced -> scheme.outline
            oledPureBlack -> LocalVetraExtendedColors.current.oledChromeBorder
            else -> scheme.outlineVariant.copy(alpha = 0.65f)
        },
        animationSpec = tween(animDur),
        label = "vetra_topbar_divider",
    )
    val elevation by animateDpAsState(
        targetValue = if (scrolled && !oledPureBlack && !policy.isSolidSurfaceForced) 2.dp else 0.dp,
        animationSpec = tween(animDur),
        label = "vetra_topbar_elevation",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        shadowElevation = elevation,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (scrolled && effectiveGlass) {
                        Modifier.hazeGlass(
                            input = HazeInput.Sources(glassState.hazeState),
                            style = GlassStyle.regular.then { tint(scrolledContainerColor) },
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (consumeStatusBarInsets && !LocalVetraStatusBarConsumedByBanner.current) {
                            Modifier.windowInsetsPadding(
                                WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top)),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .heightIn(min = 56.dp, max = 64.dp)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
            HorizontalDivider(
                thickness = if (oledPureBlack) 0.5.dp else 0.75.dp,
                color = dividerColor,
            )
        }
    }
}

/**
 * Floating capsule LiquidGlass bottom navigation bar for Compact (< 600dp) layouts
 * with high-opacity (`0.92f`) light backing, `1.dp` outlineVariant border + soft shadow
 * to prevent list text bleed-through, and `0.5dp` top-biased hairline border on OLED black.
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
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
