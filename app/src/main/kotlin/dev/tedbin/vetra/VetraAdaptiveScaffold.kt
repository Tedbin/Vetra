package dev.tedbin.vetra

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
    banner: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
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
                    visible = showChrome && fabLabel != null && onFabClick != null,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 16.dp, bottom = 92.dp),
                ) {
                    if (fabLabel != null && onFabClick != null) {
                        VetraGlassFab(
                            glassState = glassState,
                            onClick = onFabClick,
                            expanded = true,
                            icon = { Icon(VetraIcons.Add, contentDescription = fabLabel) },
                            label = fabLabel,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showChrome,
                    enter = fadeIn() + slideInVertically { it },
                    exit = fadeOut() + slideOutVertically { it },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding(),
                ) {
                    VetraGlassBottomBar(glassState = glassState) {
                        VetraTopLevelTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            val label = tabLabel(tab)
                            val tint = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(
                                color = if (selected) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                                },
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { onSelectTab(tab) },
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
                            if (fabLabel != null && onFabClick != null) {
                                FloatingActionButton(onClick = onFabClick) {
                                    Icon(VetraIcons.Add, contentDescription = fabLabel)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        VetraTopLevelTab.entries.forEach { tab ->
                            val label = tabLabel(tab)
                            NavigationRailItem(
                                selected = activeTab == tab,
                                onClick = { onSelectTab(tab) },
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
