package dev.tedbin.vetra

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockHeight
import dev.tedbin.vetra.core.designsystem.LocalVetraStatusBarConsumedByBanner
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraGlassBottomBar
import dev.tedbin.vetra.core.designsystem.VetraGlassContrastPolicy
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.navigation.VetraRoute

private val DEFAULT_COMPACT_DOCK_HEIGHT = 68.dp
private val FAB_ABOVE_DOCK_GAP = 6.dp
private val FAB_CLEARANCE_ALLOWANCE = 68.dp
private val DOCK_LIST_GAP = 12.dp

/**
 * 3-tier adaptive edge-to-edge navigation scaffold driven dynamically by [dockDestinations]:
 * - Always paints [MaterialTheme.colorScheme.background] edge-to-edge behind status bar,
 *   display cutout, and navigation bar.
 * - Enforces strict Haze overlay layering (UI Design Spec §4.1): does NOT attach an ancestor
 *   `hazeSource` around [content] (preventing self-sampling of screen-level glass top bars);
 *   each scrollable screen attaches `vetraGlassScrollSource(glassState)` to its own scroll
 *   container while the floating bottom dock and FAB sit in sibling overlays above [content].
 * - Dynamically measures the compact bottom dock height via `onSizeChanged` +
 *   `WindowInsets.navigationBars` and supplies [LocalVetraBottomDockHeight] /
 *   [LocalVetraBottomDockClearance] for collision-free FAB placement and list clearance.
 * - Ensures landscape/tablet [NavigationRail] explicitly consumes `statusBarsPadding()` so top
 *   actions never intrude into the status bar.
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
            val measuredDockHeightDp = if (showChrome) {
                if (measuredDockHeightPx > 0) {
                    with(density) { measuredDockHeightPx.toDp() }
                } else {
                    DEFAULT_COMPACT_DOCK_HEIGHT
                }
            } else {
                0.dp
            }
            val fabBottomOffsetDp = measuredDockHeightDp + FAB_ABOVE_DOCK_GAP
            val bottomClearanceDp = if (showChrome) {
                navBarBottomDp + measuredDockHeightDp + if (hasFab) FAB_CLEARANCE_ALLOWANCE else DOCK_LIST_GAP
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
                        LocalVetraBottomDockHeight provides measuredDockHeightDp,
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
                        .navigationBarsPadding(),
                ) {
                    VetraGlassBottomBar(
                        glassState = glassState,
                        modifier = Modifier.onSizeChanged { size ->
                            if (size.height != measuredDockHeightPx) {
                                measuredDockHeightPx = size.height
                            }
                        },
                    ) {
                        dockDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = stringResource(dest.labelResId)
                            val tint by animateColorAsState(
                                targetValue = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                animationSpec = VetraMotionTokens.emphasizedDecelerate(reducedMotion = reducedMotion),
                                label = "tab_tint_${dest.id}",
                            )
                            val indicatorColor by animateColorAsState(
                                targetValue = if (selected) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                                },
                                animationSpec = VetraMotionTokens.emphasizedDecelerate(reducedMotion = reducedMotion),
                                label = "tab_indicator_${dest.id}",
                            )
                            val indicatorHorizontalPad by animateDpAsState(
                                targetValue = if (selected) 2.dp else 4.dp,
                                animationSpec = VetraMotionTokens.expressiveSpring(reducedMotion = reducedMotion),
                                label = "tab_pad_${dest.id}",
                            )
                            Surface(
                                color = indicatorColor,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .padding(horizontal = indicatorHorizontalPad)
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable {
                                        if (!selected) haptics.tabSwitch()
                                        onSelectRoute(dest.route)
                                    },
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    Icon(
                                        imageVector = dest.iconFor(selected),
                                        contentDescription = label,
                                        tint = tint,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tint,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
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
                            header = {
                                if (fabContent == null && fabLabel != null && onFabClick != null) {
                                    FloatingActionButton(onClick = onFabClick) {
                                        Icon(VetraIcons.Add, contentDescription = fabLabel)
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxHeight()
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
                                    label = {
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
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
