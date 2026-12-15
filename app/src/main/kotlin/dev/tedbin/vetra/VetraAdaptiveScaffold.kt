package dev.tedbin.vetra

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockHeight
import dev.tedbin.vetra.core.designsystem.LocalVetraStatusBarConsumedByBanner
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraGlassContrastPolicy
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.navigation.VetraRoute

private val DEFAULT_COMPACT_DOCK_HEIGHT = 80.dp
private val WIDE_NAVIGATION_RAIL_WIDTH = 80.dp
private val FAB_ABOVE_DOCK_GAP = 12.dp
private val FAB_CLEARANCE_ALLOWANCE = 68.dp
private val DOCK_LIST_GAP = 12.dp
private val COMPACT_DOCK_LABEL_LANGUAGES = setOf("pt", "id", "in", "tr", "ar")

/**
 * 3-tier adaptive edge-to-edge navigation scaffold modeled on Monica Pass:
 * - Compact (< 600dp): full-width M3 [NavigationBar] (`tonalElevation = 0.dp`,
 *   `containerColor = MaterialTheme.colorScheme.surface`) with locale-aware [DockLabel].
 * - Medium / Expanded (>= 600dp): `80.dp` [NavigationRail] consuming `statusBarsPadding()`
 *   so top actions never collide with the status bar.
 * - Dynamically measures the bottom [NavigationBar] via `onSizeChanged` and publishes
 *   [LocalVetraBottomDockHeight] / [LocalVetraBottomDockClearance] for collision-free FAB
 *   placement and list bottom clearance without double-counting `WindowInsets.navigationBars`.
 */
@Composable
internal fun VetraAdaptiveScaffold(
    showChrome: Boolean,
    isFullBleedScreen: Boolean,
    currentRoute: VetraRoute?,
    dockDestinations: List<VetraDockDestination>,
    glassState: VetraGlassState,
    fabLabel: String?,
    onSelectRoute: (VetraRoute) -> Unit,
    onFabClick: (() -> Unit)?,
    onLockVault: () -> Unit,
    fabExpanded: Boolean = true,
    fabOverlayDismissible: Boolean = false,
    onDismissFabOverlay: () -> Unit = {},
    fabContent: (@Composable () -> Unit)? = null,
    hasTopBanner: Boolean = false,
    banner: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    val reducedMotion = isVetraReducedMotionEnabled
    val fadeSpec = VetraMotionTokens.emphasizedDecelerate<Float>(reducedMotion = reducedMotion)
    val slideSpec = VetraMotionTokens.expressiveSpring<IntOffset>(reducedMotion = reducedMotion)
    val visualPolicy = LocalVetraVisualPolicy.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val overlayScrimColor = Color.Black.copy(
        alpha = VetraGlassContrastPolicy.sheetScrimAlpha(
            isDark = isDark,
            isSolidHighContrast = visualPolicy.isSolidSurfaceForced,
        ) * 0.65f,
    )
    val density = LocalDensity.current
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    var measuredDockHeightPx by remember { mutableIntStateOf(0) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val widthDp = maxWidth
        val isCompact = widthDp < 600.dp
        val isMedium = widthDp >= 600.dp && widthDp < 840.dp

        if (isCompact) {
            val hasFab = fabContent != null || (fabLabel != null && onFabClick != null)
            // M3 NavigationBar consumes WindowInsets.navigationBars internally, so its measured
            // height already includes navBarBottomDp.
            val measuredBarTotalHeightDp = if (showChrome) {
                if (measuredDockHeightPx > 0) {
                    with(density) { measuredDockHeightPx.toDp() }
                } else {
                    DEFAULT_COMPACT_DOCK_HEIGHT + navBarBottomDp
                }
            } else {
                0.dp
            }
            val measuredDockContentHeightDp = if (showChrome) {
                (measuredBarTotalHeightDp - navBarBottomDp).coerceAtLeast(0.dp)
            } else {
                0.dp
            }
            val fabBottomOffsetDp = measuredDockContentHeightDp + FAB_ABOVE_DOCK_GAP
            val bottomClearanceDp = if (showChrome) {
                measuredBarTotalHeightDp + if (hasFab) FAB_CLEARANCE_ALLOWANCE else DOCK_LIST_GAP
            } else {
                0.dp
            }

            Box(modifier = Modifier.fillMaxSize()) {
                // No ancestor hazeSource here so screen-level glass top bars never self-sample;
                // each scrollable screen owns vetraGlassScrollSource(glassState) on its list.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (isFullBleedScreen) {
                                Modifier
                            } else {
                                Modifier
                                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                                    .then(if (!showChrome) Modifier.navigationBarsPadding() else Modifier)
                            },
                        ),
                ) {
                    banner()
                    CompositionLocalProvider(
                        LocalVetraStatusBarConsumedByBanner provides hasTopBanner,
                        LocalVetraBottomDockHeight provides measuredDockContentHeightDp,
                        LocalVetraBottomDockClearance provides bottomClearanceDp,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .then(
                                    if (hasTopBanner) {
                                        Modifier.consumeWindowInsets(
                                            WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top)),
                                        )
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            content()
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showChrome && fabOverlayDismissible,
                    enter = fadeIn(fadeSpec),
                    exit = fadeOut(fadeSpec),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(overlayScrimColor)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismissFabOverlay,
                            ),
                    )
                }

                AnimatedVisibility(
                    visible = showChrome && hasFab,
                    enter = fadeIn(fadeSpec) + slideInVertically(slideSpec) { it / 2 },
                    exit = fadeOut(fadeSpec) + slideOutVertically(slideSpec) { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 16.dp, bottom = fabBottomOffsetDp),
                ) {
                    if (fabContent != null) {
                        fabContent()
                    } else if (fabLabel != null && onFabClick != null) {
                        VetraGlassFab(
                            glassState = glassState,
                            onClick = onFabClick,
                            expanded = fabExpanded,
                            icon = { Icon(VetraIcons.Add, contentDescription = fabLabel) },
                            label = fabLabel,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showChrome,
                    enter = fadeIn(fadeSpec) + slideInVertically(slideSpec) { it },
                    exit = fadeOut(fadeSpec) + slideOutVertically(slideSpec) { it },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                ) {
                    NavigationBar(
                        tonalElevation = 0.dp,
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.onSizeChanged { size ->
                            if (size.height != measuredDockHeightPx) {
                                measuredDockHeightPx = size.height
                            }
                        },
                    ) {
                        dockDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = stringResource(dest.labelResId)
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) haptics.tabSwitch()
                                    onSelectRoute(dest.route)
                                },
                                icon = {
                                    Icon(
                                        imageVector = dest.iconFor(selected),
                                        contentDescription = label,
                                    )
                                },
                                label = { DockLabel(label) },
                            )
                        }
                    }
                }
            }
        } else {
            val railBottomClearanceDp = if (showChrome && fabContent != null) 88.dp else 0.dp
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (isFullBleedScreen) {
                                Modifier
                            } else {
                                Modifier
                                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                                    .navigationBarsPadding()
                            },
                        ),
                ) {
                    if (showChrome) {
                        NavigationRail(
                            windowInsets = WindowInsets(0, 0, 0, 0),
                            containerColor = MaterialTheme.colorScheme.surface,
                            header = {
                                if (fabContent == null && fabLabel != null && onFabClick != null) {
                                    FloatingActionButton(onClick = onFabClick) {
                                        Icon(VetraIcons.Add, contentDescription = fabLabel)
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(WIDE_NAVIGATION_RAIL_WIDTH)
                                .background(MaterialTheme.colorScheme.surface)
                                .statusBarsPadding(),
                        ) {
                            dockDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                val label = stringResource(dest.labelResId)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        if (!selected) haptics.tabSwitch()
                                        onSelectRoute(dest.route)
                                    },
                                    icon = { Icon(dest.iconFor(selected), contentDescription = label) },
                                    label = { DockLabel(label) },
                                    alwaysShowLabel = true,
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            IconButton(onClick = onLockVault) {
                                Icon(
                                    imageVector = VetraIcons.LockClosed,
                                    contentDescription = stringResource(R.string.nav_action_lock),
                                )
                            }
                        }
                    }

                    // No ancestor hazeSource here so screen-level glass top bars never self-sample.
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        banner()
                        CompositionLocalProvider(
                            LocalVetraStatusBarConsumedByBanner provides hasTopBanner,
                            LocalVetraBottomDockHeight provides 0.dp,
                            LocalVetraBottomDockClearance provides railBottomClearanceDp,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .then(
                                        if (hasTopBanner) {
                                            Modifier.consumeWindowInsets(
                                                WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top)),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    ),
                                contentAlignment = if (isMedium && showChrome) Alignment.TopCenter else Alignment.TopStart,
                            ) {
                                Box(
                                    modifier = if (isMedium && showChrome) {
                                        Modifier.widthIn(max = 720.dp).fillMaxSize()
                                    } else {
                                        Modifier.fillMaxSize()
                                    },
                                ) {
                                    content()
                                }
                            }
                        }
                    }
                }

                if (showChrome && fabContent != null) {
                    AnimatedVisibility(
                        visible = fabOverlayDismissible,
                        enter = fadeIn(fadeSpec),
                        exit = fadeOut(fadeSpec),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(overlayScrimColor)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onDismissFabOverlay,
                                ),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 24.dp, bottom = 24.dp),
                    ) {
                        fabContent()
                    }
                }
            }
        }
    }
}

/**
 * Monica Pass locale-aware dock label keeping localized short labels crisp on a single line
 * inside narrow navigation bar / rail items without clipping or splitting words.
 */
@Composable
private fun DockLabel(text: String) {
    val locales = LocalConfiguration.current.locales
    val language = if (locales.isEmpty) "" else locales[0].language
    val isCompactLocale = language in COMPACT_DOCK_LABEL_LANGUAGES
    val style = LocalTextStyle.current.copy(color = LocalContentColor.current)
    BasicText(
        text = text,
        style = style,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(
            minFontSize = if (isCompactLocale) 10.sp else 10.sp,
            maxFontSize = 12.sp,
        ),
    )
}
