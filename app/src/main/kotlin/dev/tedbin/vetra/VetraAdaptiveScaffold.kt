package dev.tedbin.vetra

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraGlassBottomBar
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.designsystem.vetraGlassBackground
import dev.tedbin.vetra.core.navigation.VetraTopLevelTab

/**
 * 3-tier adaptive edge-to-edge navigation scaffold (Blueprint Section 3.1):
 * - Always paints [MaterialTheme.colorScheme.background] edge-to-edge behind status bar,
 *   display cutout, and navigation bar (eliminating top black bars on Android 15–17).
 * - Keeps [content] in a single stable composition slot across chrome visibility changes so
 *   Navigation 3 backstack transitions from Settings to sub-screens never reset state.
 */
@Composable
fun VetraAdaptiveScaffold(
    showChrome: Boolean,
    isFullBleedScreen: Boolean,
    activeTab: VetraTopLevelTab?,
    glassState: VetraGlassState,
    fabLabel: String?,
    onSelectTab: (VetraTopLevelTab) -> Unit,
    onFabClick: (() -> Unit)?,
    onLockVault: () -> Unit,
    fabExpanded: Boolean = true,
    fabOverlayDismissible: Boolean = false,
    onDismissFabOverlay: () -> Unit = {},
    fabContent: (@Composable () -> Unit)? = null,
    banner: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    val reducedMotion = isVetraReducedMotionEnabled
    val microDur = if (reducedMotion) 0 else VetraMotionTokens.FAST_MICRO_MS

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val widthDp = maxWidth
        val isCompact = widthDp < 600.dp
        val isMedium = widthDp >= 600.dp && widthDp < 840.dp

        if (isCompact) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .vetraGlassBackground(glassState)
                        .then(
                            if (isFullBleedScreen) {
                                Modifier
                            } else {
                                Modifier
                                    .statusBarsPadding()
                                    .displayCutoutPadding()
                                    .then(if (!showChrome) Modifier.navigationBarsPadding() else Modifier)
                            },
                        ),
                ) {
                    banner()
                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        content()
                    }
                }

                AnimatedVisibility(
                    visible = showChrome && fabOverlayDismissible,
                    enter = fadeIn(tween(microDur)),
                    exit = fadeOut(tween(microDur)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.28f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismissFabOverlay,
                            ),
                    )
                }

                val hasFab = fabContent != null || (fabLabel != null && onFabClick != null)
                AnimatedVisibility(
                    visible = showChrome && hasFab,
                    enter = fadeIn(tween(microDur)) + slideInVertically(tween(microDur)) { it / 2 },
                    exit = fadeOut(tween(microDur)) + slideOutVertically(tween(microDur)) { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 16.dp, bottom = 92.dp),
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
                    enter = fadeIn(tween(microDur)) + slideInVertically(tween(microDur)) { it },
                    exit = fadeOut(tween(microDur)) + slideOutVertically(tween(microDur)) { it },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding(),
                ) {
                    VetraGlassBottomBar(glassState = glassState) {
                        val animDur = if (reducedMotion) 0 else VetraMotionTokens.TAB_CROSSFADE_MS
                        VetraTopLevelTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            val label = tabLabel(tab)
                            val tint by animateColorAsState(
                                targetValue = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                animationSpec = tween(animDur),
                                label = "tab_tint_${tab.name}",
                            )
                            val indicatorColor by animateColorAsState(
                                targetValue = if (selected) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f)
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                                },
                                animationSpec = tween(animDur),
                                label = "tab_indicator_${tab.name}",
                            )
                            val indicatorHorizontalPad by animateDpAsState(
                                targetValue = if (selected) 2.dp else 6.dp,
                                animationSpec = tween(animDur),
                                label = "tab_pad_${tab.name}",
                            )
                            Surface(
                                color = indicatorColor,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = indicatorHorizontalPad)
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable {
                                        if (!selected) haptics.tabSwitch()
                                        onSelectTab(tab)
                                    },
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Icon(
                                        imageVector = tabIcon(tab),
                                        contentDescription = label,
                                        tint = tint,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .vetraGlassBackground(glassState)
                        .then(
                            if (isFullBleedScreen) {
                                Modifier
                            } else {
                                Modifier
                                    .statusBarsPadding()
                                    .displayCutoutPadding()
                                    .navigationBarsPadding()
                            },
                        ),
                ) {
                    if (showChrome) {
                        NavigationRail(
                            header = {
                                if (fabContent == null && fabLabel != null && onFabClick != null) {
                                    FloatingActionButton(onClick = onFabClick) {
                                        Icon(VetraIcons.Add, contentDescription = fabLabel)
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxHeight(),
                        ) {
                            VetraTopLevelTab.entries.forEach { tab ->
                                val label = tabLabel(tab)
                                val selected = activeTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        if (!selected) haptics.tabSwitch()
                                        onSelectTab(tab)
                                    },
                                    icon = { Icon(tabIcon(tab), contentDescription = label) },
                                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            IconButton(onClick = onLockVault) {
                                Icon(
                                    imageVector = VetraIcons.Vault,
                                    contentDescription = stringResource(R.string.nav_action_lock),
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        banner()
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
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

                if (showChrome && fabContent != null) {
                    AnimatedVisibility(
                        visible = fabOverlayDismissible,
                        enter = fadeIn(tween(microDur)),
                        exit = fadeOut(tween(microDur)),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.28f))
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
private fun tabLabel(tab: VetraTopLevelTab): String = stringResource(
    when (tab) {
        VetraTopLevelTab.VAULT -> R.string.nav_tab_vault
        VetraTopLevelTab.AUTHENTICATOR -> R.string.nav_tab_authenticator
        VetraTopLevelTab.SECURITY -> R.string.nav_tab_security
        VetraTopLevelTab.SETTINGS -> R.string.nav_tab_settings
    },
)

private fun tabIcon(tab: VetraTopLevelTab): ImageVector = when (tab) {
    VetraTopLevelTab.VAULT -> VetraIcons.Vault
    VetraTopLevelTab.AUTHENTICATOR -> VetraIcons.Authenticator
    VetraTopLevelTab.SECURITY -> VetraIcons.Security
    VetraTopLevelTab.SETTINGS -> VetraIcons.Settings
}
