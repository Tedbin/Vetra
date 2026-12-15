package dev.tedbin.vetra

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.navigation.VetraRoute

private val DEFAULT_COMPACT_DOCK_HEIGHT = 80.dp
private val WIDE_NAVIGATION_RAIL_WIDTH = 80.dp
private val FLOATING_DOCK_VERTICAL_INSETS = 16.dp
private val FAB_ABOVE_DOCK_GAP = 28.dp
private val FAB_CLEARANCE_ALLOWANCE = 68.dp
private val DOCK_LIST_GAP = 12.dp
private val COMPACT_DOCK_LABEL_LANGUAGES = setOf("pt", "id", "in", "tr", "ar")

/**
 * 3-tier adaptive edge-to-edge navigation scaffold modeled on Monica Pass (`AdaptiveMainScaffold`):
 * - Compact (< 600dp): floating [CircleShape] LiquidGlass capsule centered above system nav bar
 *   (`padding(start = 20.dp, end = 20.dp, bottom = 12.dp, top = 4.dp)`), single filled icon per tab,
 *   `primary` selected tint + `primary@0.14f` pill indicator, and locale-aware [DockLabel].
 * - Medium / Expanded (>= 600dp): `80.dp` [NavigationRail] consuming `statusBarsPadding()`.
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
    @Suppress("UNUSED_PARAMETER") fabExpanded: Boolean = true,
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
            val measuredDockContentHeightDp = if (showChrome) {
                if (measuredDockHeightPx > 0) with(density) { measuredDockHeightPx.toDp() } else DEFAULT_COMPACT_DOCK_HEIGHT
            } else {
                0.dp
            }
            val fabBottomOffsetDp = measuredDockContentHeightDp + FAB_ABOVE_DOCK_GAP
            val bottomClearanceDp = if (showChrome) {
                measuredDockContentHeightDp + navBarBottomDp + FLOATING_DOCK_VERTICAL_INSETS +
                    if (hasFab) FAB_CLEARANCE_ALLOWANCE else DOCK_LIST_GAP
            } else {
                0.dp
            }

            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (isFullBleedScreen) Modifier
                            else Modifier
                                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                                .then(if (!showChrome) Modifier.navigationBarsPadding() else Modifier),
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

                if (showChrome && fabOverlayDismissible) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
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
                            expanded = false,
                            icon = { Icon(VetraIcons.Add, contentDescription = fabLabel) },
                            label = null,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showChrome,
                    enter = fadeIn(fadeSpec) + slideInVertically(slideSpec) { it },
                    exit = fadeOut(fadeSpec) + slideOutVertically(slideSpec) { it },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, bottom = 12.dp, top = 4.dp),
                ) {
                    val isSolidFallback = visualPolicy.isSolidSurfaceForced || visualPolicy.isPowerSaveMode
                    val capsuleColor = if (isSolidFallback) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f)
                    }
                    val capsuleBorder = if (isSolidFallback) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    } else {
                        monicaFrostedCardBorder()
                    }
                    Surface(
                        shape = CircleShape,
                        color = capsuleColor,
                        border = capsuleBorder,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { size ->
                                if (size.height != measuredDockHeightPx) measuredDockHeightPx = size.height
                            },
                    ) {
                        NavigationBar(
                            containerColor = Color.Transparent,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets(0, 0, 0, 0),
                        ) {
                            val navItemColors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            dockDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                val label = stringResource(dest.labelResId)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        if (!selected) haptics.tabSwitch()
                                        onSelectRoute(dest.route)
                                    },
                                    icon = { Icon(imageVector = dest.icon, contentDescription = label) },
                                    label = { DockLabel(label) },
                                    colors = navItemColors,
                                )
                            }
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
                            if (isFullBleedScreen) Modifier
                            else Modifier
                                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                                .navigationBarsPadding(),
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
                                    icon = { Icon(dest.icon, contentDescription = label) },
                                    label = { DockLabel(label) },
                                    alwaysShowLabel = true,
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            IconButton(onClick = onLockVault) {
                                Icon(VetraIcons.LockClosed, contentDescription = stringResource(R.string.nav_action_lock))
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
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
                                    modifier = if (isMedium && showChrome) Modifier.widthIn(max = 720.dp).fillMaxSize() else Modifier.fillMaxSize(),
                                ) {
                                    content()
                                }
                            }
                        }
                    }
                }

                if (showChrome && fabContent != null) {
                    if (fabOverlayDismissible) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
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

@Composable
private fun DockLabel(text: String) {
    val locales = LocalConfiguration.current.locales
    val language = if (locales.isEmpty) "" else locales[0].language
    if (language in COMPACT_DOCK_LABEL_LANGUAGES) {
        val style = LocalTextStyle.current.copy(color = LocalContentColor.current)
        BasicText(
            text = text,
            style = style,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 12.sp),
        )
    } else {
        Text(text = text, maxLines = 2, overflow = TextOverflow.Clip)
    }
}
