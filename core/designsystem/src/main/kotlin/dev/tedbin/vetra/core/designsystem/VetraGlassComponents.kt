package dev.tedbin.vetra.core.designsystem

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Single source of truth for Liquid Glass tint alpha tokens (UI Design Spec §4).
 *
 * - Light mode tint alpha is strictly bounded to `0.68f..0.76f`.
 * - Dark / OLED mode tint alpha is strictly bounded to `0.62f..0.72f`.
 * - Tinting is applied ONCE inside Haze's [GlassStyle] while outer containers remain
 *   [Color.Transparent], preventing opaque dead-white/dead-gray double-tinting.
 */
object VetraLiquidGlassTokens {
    const val LIGHT_TINT_ALPHA = 0.72f
    const val DARK_TINT_ALPHA = 0.68f
    const val OLED_DARK_TINT_ALPHA = 0.66f

    val LIGHT_TINT_ALPHA_RANGE: ClosedFloatingPointRange<Float> = 0.68f..0.76f
    val DARK_TINT_ALPHA_RANGE: ClosedFloatingPointRange<Float> = 0.62f..0.72f

    fun resolveTintAlpha(
        isDark: Boolean,
        isOledPureBlack: Boolean = false,
        isSolidFallback: Boolean = false,
    ): Float = when {
        isSolidFallback -> 1.0f
        isDark -> (if (isOledPureBlack) OLED_DARK_TINT_ALPHA else DARK_TINT_ALPHA)
            .coerceIn(DARK_TINT_ALPHA_RANGE.start, DARK_TINT_ALPHA_RANGE.endInclusive)
        else -> LIGHT_TINT_ALPHA
            .coerceIn(LIGHT_TINT_ALPHA_RANGE.start, LIGHT_TINT_ALPHA_RANGE.endInclusive)
    }
}

/**
 * Evaluates in-app Haze Liquid Glass eligibility based ONLY on:
 * 1. Surface role ([VetraGlassSurfaceRole.LOCK_AMBIENT] or [VetraGlassSurfaceRole.FLOATING_CHROME]).
 * 2. Android RenderEffect API support (API 31+) and hardware acceleration.
 * 3. User preferences (`isUserGlassEnabled` / reduce-transparency and `isSolidHighContrastMode` / high-contrast).
 *
 * Deliberately does NOT gate on `WindowManager.isCrossWindowBlurEnabled` (UI Design Spec §4.2).
 */
fun isVetraInAppGlassAllowed(
    policy: VetraVisualPolicy,
    role: VetraGlassSurfaceRole = VetraGlassSurfaceRole.FLOATING_CHROME,
    isHardwareAccelerated: Boolean = true,
    solidHighContrastOverride: Boolean = false,
    sdkInt: Int = Build.VERSION.SDK_INT,
): Boolean {
    if (role == VetraGlassSurfaceRole.BODY_CONTENT) return false
    if (sdkInt < Build.VERSION_CODES.S) return false
    if (!isHardwareAccelerated) return false
    if (!policy.isUserGlassEnabled) return false
    if (policy.isSolidHighContrastMode || policy.isHighContrastEnabled || solidHighContrastOverride) {
        return false
    }
    return true
}

@Composable
private fun rememberIsHardwareAccelerated(): Boolean {
    val view = LocalView.current
    return !view.isAttachedToWindow || view.isHardwareAccelerated
}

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

/**
 * Marks the underlying scrollable content layer as the sole sampling source for [glassState].
 *
 * Layering contract (UI Design Spec §4.1):
 * - Attach ONLY to the scrollable content container beneath glass overlays.
 * - NEVER wrap a [VetraGlassTopBar], [VetraGlassBottomBar], or [vetraGlassOverlaySurface] inside this modifier.
 */
fun Modifier.vetraGlassBackground(glassState: VetraGlassState): Modifier =
    this.hazeSource(glassState.hazeState)

/**
 * Semantic alias for [vetraGlassBackground] emphasizing that `hazeSource` belongs strictly
 * on the scrolling content layer underneath overlay glass chrome.
 */
fun Modifier.vetraGlassScrollSource(glassState: VetraGlassState): Modifier =
    this.hazeSource(glassState.hazeState)

/**
 * Overlay-safe modifier applying single-pass Liquid Glass ([hazeGlass]) with a [Color.Transparent]
 * outer backing when in-app blur is allowed, or an opaque solid fallback surface when disabled.
 *
 * Place elements using this modifier as siblings ABOVE the [vetraGlassScrollSource] content
 * inside a [Box] (or use [VetraGlassOverlayScaffold]).
 */
@Composable
fun Modifier.vetraGlassOverlaySurface(
    glassState: VetraGlassState,
    shape: Shape = RectangleShape,
    enabled: Boolean = true,
    role: VetraGlassSurfaceRole = VetraGlassSurfaceRole.FLOATING_CHROME,
): Modifier {
    val policy = LocalVetraVisualPolicy.current
    val isHardwareAccelerated = rememberIsHardwareAccelerated()
    val effectiveGlass = enabled && isVetraInAppGlassAllowed(
        policy = policy,
        role = role,
        isHardwareAccelerated = isHardwareAccelerated,
        solidHighContrastOverride = LocalVetraSolidHighContrast.current,
    )
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack

    return if (effectiveGlass) {
        val tintAlpha = VetraLiquidGlassTokens.resolveTintAlpha(
            isDark = isDark,
            isOledPureBlack = oledPureBlack,
            isSolidFallback = false,
        )
        val tintColor = if (isDark) {
            scheme.surfaceContainerHigh.copy(alpha = tintAlpha)
        } else {
            Color.White.copy(alpha = tintAlpha)
        }
        this
            .clip(shape)
            .background(Color.Transparent, shape)
            .hazeGlass(
                input = HazeInput.Sources(glassState.hazeState),
                style = GlassStyle.regular.then {
                    tint(tintColor)
                    shape(shape as? RoundedCornerShape ?: RoundedCornerShape(0.dp))
                },
            )
    } else {
        val solidColor = if (!isDark && role == VetraGlassSurfaceRole.FLOATING_CHROME && !policy.isSolidSurfaceForced) {
            Color.White
        } else {
            scheme.surfaceContainerHigh
        }
        this
            .clip(shape)
            .background(solidColor, shape)
    }
}

/**
 * Overlay-safe container enforcing the Section 4.1 Haze Liquid Glass layering architecture:
 * - [content] is wrapped in a full-bleed bottom layer carrying [vetraGlassScrollSource].
 * - [topBar], [bottomBar], and [floatingActionButton] render as sibling overlays ABOVE [content],
 *   never inside the `hazeSource` subtree.
 * - Scrollable content inside [content] should reserve header/footer clearance via `contentPadding`
 *   (combined with system bar insets) so items scroll smoothly underneath the translucent chrome.
 */
@Composable
fun VetraGlassOverlayScaffold(
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
    topBar: (@Composable BoxScope.() -> Unit)? = null,
    bottomBar: (@Composable BoxScope.() -> Unit)? = null,
    floatingActionButton: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.(glassState: VetraGlassState) -> Unit,
) {
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .vetraGlassScrollSource(glassState),
        ) {
            content(glassState)
        }

        if (topBar != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                content = topBar,
            )
        }

        if (bottomBar != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                content = bottomBar,
            )
        }

        if (floatingActionButton != null) {
            Box(
                modifier = Modifier.align(Alignment.BottomEnd),
                content = floatingActionButton,
            )
        }
    }
}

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
 * Applies single-pass Haze tinting via [VetraLiquidGlassTokens] (light `0.72f` / dark `0.68f`)
 * over a [Color.Transparent] outer container and falls back cleanly to solid opaque surfaces
 * when in-app glass is disabled.
 */
@Composable
fun VetraGlassCard(
    glassState: VetraGlassState,
    glassEnabled: Boolean = isVetraInAppGlassAllowed(
        policy = LocalVetraVisualPolicy.current,
        role = VetraGlassSurfaceRole.LOCK_AMBIENT,
        isHardwareAccelerated = rememberIsHardwareAccelerated(),
        solidHighContrastOverride = LocalVetraSolidHighContrast.current,
    ),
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
    val isHardwareAccelerated = rememberIsHardwareAccelerated()
    val effectiveGlass = glassEnabled && isVetraInAppGlassAllowed(
        policy = policy,
        role = role,
        isHardwareAccelerated = isHardwareAccelerated,
        solidHighContrastOverride = LocalVetraSolidHighContrast.current,
    )
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val oledChromeBorder = LocalVetraExtendedColors.current.oledChromeBorder

    if (effectiveGlass) {
        val tintAlpha = VetraLiquidGlassTokens.resolveTintAlpha(
            isDark = isDark,
            isOledPureBlack = oledPureBlack,
            isSolidFallback = false,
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
                .background(Color.Transparent, shape)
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
 * `WindowInsets.statusBars` exactly once inside.
 *
 * When in-app Liquid Glass is active, the outer [Surface] remains strictly [Color.Transparent]
 * so tinting occurs ONCE inside Haze's [GlassStyle] when scrolled (eliminating double-tinting).
 * Place this bar in a [Box] overlay above scrollable content tagged with [vetraGlassScrollSource].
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
    val isHardwareAccelerated = rememberIsHardwareAccelerated()
    val effectiveGlass = isVetraInAppGlassAllowed(
        policy = policy,
        role = VetraGlassSurfaceRole.FLOATING_CHROME,
        isHardwareAccelerated = isHardwareAccelerated,
        solidHighContrastOverride = LocalVetraSolidHighContrast.current,
    )
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val reducedMotion = isVetraReducedMotionEnabled

    val glassTintAlpha = VetraLiquidGlassTokens.resolveTintAlpha(
        isDark = isDark,
        isOledPureBlack = oledPureBlack,
        isSolidFallback = false,
    )
    val glassTintColor = if (isDark) {
        scheme.surfaceContainerHigh.copy(alpha = glassTintAlpha)
    } else {
        Color.White.copy(alpha = glassTintAlpha)
    }
    val solidScrolledColor = when {
        policy.isSolidSurfaceForced -> scheme.surfaceContainerHigh
        isDark -> scheme.surfaceContainerHigh
        else -> Color.White.copy(alpha = 0.96f)
    }
    val outerTargetColor = when {
        effectiveGlass -> Color.Transparent
        scrolled -> solidScrolledColor
        else -> scheme.background
    }
    val containerColor by animateColorAsState(
        targetValue = outerTargetColor,
        animationSpec = VetraMotionTokens.emphasizedDecelerate(reducedMotion = reducedMotion),
        label = "vetra_topbar_bg",
    )
    val dividerColor by animateColorAsState(
        targetValue = when {
            !scrolled -> Color.Transparent
            policy.isSolidSurfaceForced -> scheme.outline
            oledPureBlack -> LocalVetraExtendedColors.current.oledChromeBorder
            else -> scheme.outlineVariant.copy(alpha = 0.65f)
        },
        animationSpec = VetraMotionTokens.emphasizedDecelerate(reducedMotion = reducedMotion),
        label = "vetra_topbar_divider",
    )
    val elevation by animateDpAsState(
        targetValue = if (scrolled && !effectiveGlass && !oledPureBlack && !policy.isSolidSurfaceForced) {
            2.dp
        } else {
            0.dp
        },
        animationSpec = VetraMotionTokens.emphasizedDecelerate(reducedMotion = reducedMotion),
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
                            style = GlassStyle.regular.then { tint(glassTintColor) },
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
 * with single-pass Haze tinting ([VetraLiquidGlassTokens]: light `0.72f` / dark `0.68f`),
 * `1.dp` outlineVariant border + soft shadow in light mode, and `0.5dp` top-biased hairline
 * border on OLED black.
 */
@Composable
fun VetraGlassBottomBar(
    glassState: VetraGlassState,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val policy = LocalVetraVisualPolicy.current
    val isHardwareAccelerated = rememberIsHardwareAccelerated()
    VetraGlassCardInternal(
        glassState = glassState,
        glassEnabled = isVetraInAppGlassAllowed(
            policy = policy,
            role = VetraGlassSurfaceRole.FLOATING_CHROME,
            isHardwareAccelerated = isHardwareAccelerated,
            solidHighContrastOverride = LocalVetraSolidHighContrast.current,
        ),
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
