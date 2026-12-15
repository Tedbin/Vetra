package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.LocalVetraFaviconEnabled
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraAvatarTokens
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.OtpCodeSnapshot

@Composable
internal fun VaultKdbx3UpgradeBanner(
    onUpgradeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visualPolicy = LocalVetraVisualPolicy.current
    Surface(
        shape = RoundedCornerShape(VetraM3eTokens.CardCornerRadius),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        border = visualPolicy.cardBorderStroke(MaterialTheme.colorScheme),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = VetraSpacing.CardPaddingHorizontal,
                    vertical = VetraSpacing.CardPaddingVertical,
                ),
            horizontalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = VetraActionIcons.Warning,
                contentDescription = null,
                modifier = Modifier.size(VetraIconSize.Action),
            )
            Text(
                text = stringResource(R.string.vault_upgrade_kdbx3_hint),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = onUpgradeClick) {
                Text(stringResource(R.string.vault_upgrade_kdbx3_action))
            }
        }
    }
}

/**
 * Floating pull-to-search status indicator (§2.3).
 * Renders purely in the draw/overlay layer with spring-driven alpha & scale (`graphicsLayer`)
 * so pulling down never inserts mid-scroll layout height or shifts list items abruptly.
 */
@Composable
internal fun VaultPullToSearchIndicator(
    progress: Float,
    modifier: Modifier = Modifier,
    displacementPx: Float = 0f,
) {
    val clamped = progress.coerceIn(0f, 1f)
    val isVisible = clamped > 0.04f
    if (!isVisible) return

    val reducedMotion = isVetraReducedMotionEnabled
    val isReady = clamped >= 0.98f
    val visualPolicy = LocalVetraVisualPolicy.current
    val animatedScale by animateFloatAsState(
        targetValue = if (isReady) 1.0f else (0.90f + 0.10f * clamped),
        animationSpec = if (reducedMotion) snap() else VetraMotionTokens.bouncySpring(),
        label = "pull_search_scale",
    )
    val animatedAlpha by animateFloatAsState(
        targetValue = clamped.coerceIn(0.25f, 1f),
        animationSpec = if (reducedMotion) snap() else VetraMotionTokens.containerMorphSpring(),
        label = "pull_search_alpha",
    )

    val containerColor = if (isReady) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isReady) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = animatedAlpha
                scaleX = animatedScale
                scaleY = animatedScale
                translationY = displacementPx * 0.25f
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = containerColor,
            contentColor = contentColor,
            border = visualPolicy.cardBorderStroke(MaterialTheme.colorScheme),
            shadowElevation = if (isReady) 4.dp else 2.dp,
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 180.dp, max = 280.dp)
                    .padding(horizontal = VetraSpacing.CardPaddingHorizontal, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = VetraIcons.Search,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(VetraIconSize.InlineStatus),
                    )
                    Text(
                        text = stringResource(
                            if (isReady) R.string.vault_pull_search_release
                            else R.string.vault_pull_search_prompt,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                LinearProgressIndicator(
                    progress = { clamped },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp)),
                )
            }
        }
    }
}

/**
 * Physical pull-to-search container (§2.3):
 * - Displaces the scrollable list content smoothly via `graphicsLayer { translationY = ... }`
 *   using [PullToSearchPhysics.visualDisplacementPx].
 * - Draws [VaultPullToSearchIndicator] as a top floating overlay (zero layout jump).
 * - Commits search ONLY on pointer release (`onPreFling`) when past threshold, never popping
 *   the soft keyboard mid-drag.
 */
@Composable
internal fun VaultPullToSearchContainer(
    listState: LazyListState,
    enabled: Boolean,
    onTriggerSearch: () -> Unit,
    modifier: Modifier = Modifier,
    onThresholdCrossed: () -> Unit = {},
    thresholdDp: Dp = 64.dp,
    indicatorTopPadding: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val reducedMotion = isVetraReducedMotionEnabled
    val thresholdPx = with(LocalDensity.current) { thresholdDp.toPx() }
    var rawPullPx by remember { mutableFloatStateOf(0f) }

    val targetDisplacementPx = PullToSearchPhysics.visualDisplacementPx(rawPullPx, thresholdPx)
    val animatedDisplacementPx by animateFloatAsState(
        targetValue = targetDisplacementPx,
        animationSpec = if (reducedMotion) snap() else VetraMotionTokens.containerMorphSpring(),
        label = "pull_search_list_displacement",
    )
    val pullProgress = PullToSearchPhysics.progress(rawPullPx, thresholdPx)

    val connection = remember(listState, enabled, thresholdPx, onTriggerSearch, onThresholdCrossed) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!enabled) {
                    rawPullPx = 0f
                    return Offset.Zero
                }
                // Consume upward drag to smoothly retract an active pull before scrolling the list
                if (rawPullPx > 0f && available.y < 0f && source == NestedScrollSource.UserInput) {
                    val previous = rawPullPx
                    rawPullPx = PullToSearchPhysics.applyDamping(previous, available.y, thresholdPx)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!enabled || source != NestedScrollSource.UserInput) return Offset.Zero
                val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                if (atTop && available.y > 0f) {
                    val previous = rawPullPx
                    val next = PullToSearchPhysics.applyDamping(previous, available.y, thresholdPx)
                    if (PullToSearchPhysics.crossedThreshold(previous, next, thresholdPx)) {
                        onThresholdCrossed()
                    }
                    rawPullPx = next
                    return Offset(0f, available.y)
                } else if (available.y < 0f && rawPullPx > 0f) {
                    rawPullPx = 0f
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (enabled && rawPullPx > 0f) {
                    val shouldCommit = PullToSearchPhysics.shouldCommitOnRelease(rawPullPx, thresholdPx)
                    rawPullPx = 0f
                    if (shouldCommit) {
                        onTriggerSearch()
                    }
                }
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(connection),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = if (reducedMotion) 0f else animatedDisplacementPx
                },
            content = content,
        )
        VaultPullToSearchIndicator(
            progress = pullProgress,
            displacementPx = if (reducedMotion) 0f else animatedDisplacementPx,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = indicatorTopPadding),
        )
    }
}

@Composable
internal fun VaultEntryOtpBadge(
    otpSnapshot: OtpCodeSnapshot,
    @Suppress("UNUSED_PARAMETER") nextOtpCode: String?,
    isScreenRecordingActive: Boolean,
    isMultiSelectActive: Boolean,
    onCopyOtp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canCopy = !isScreenRecordingActive && !isMultiSelectActive
    val isWarning = otpSnapshot.remainingSec <= 5
    val extended = LocalVetraExtendedColors.current
    val containerColor = if (isWarning) {
        extended.otpWarning.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isWarning) extended.otpWarning else MaterialTheme.colorScheme.onSurface
    val formattedOtp = remember(otpSnapshot.code, isScreenRecordingActive) {
        if (isScreenRecordingActive) "••••••" else formatOtpCode(otpSnapshot.code)
    }
    val compactOtpStyle = VetraSecretTypography.otpInline.copy(
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    )
    VetraForceLtr {
        Box(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = canCopy, role = Role.Button) { onCopyOtp(otpSnapshot.code) },
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = containerColor,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VetraOtpCountdownRing(
                        remainingSeconds = otpSnapshot.remainingSec,
                        periodSeconds = otpSnapshot.periodSec,
                        size = VetraIconSize.InlineStatus,
                        strokeWidth = 2.dp,
                        showSecondsText = false,
                    )
                    Text(
                        text = formattedOtp,
                        style = compactOtpStyle,
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible,
                    )
                }
            }
        }
    }
}

@Composable
internal fun VaultHomeQuickShortcutsRow(
    onOpenWalletCards: () -> Unit,
    onOpenSecureNotes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AssistChip(
            onClick = onOpenWalletCards,
            leadingIcon = {
                Icon(
                    imageVector = VetraActionIcons.CreditCard,
                    contentDescription = null,
                    modifier = Modifier.size(VetraIconSize.InlineStatus),
                )
            },
            label = { Text(stringResource(R.string.vault_shortcut_wallet)) },
        )
        AssistChip(
            onClick = onOpenSecureNotes,
            leadingIcon = {
                Icon(
                    imageVector = VetraActionIcons.Description,
                    contentDescription = null,
                    modifier = Modifier.size(VetraIconSize.InlineStatus),
                )
            },
            label = { Text(stringResource(R.string.vault_shortcut_notes)) },
        )
    }
}

/**
 * Unified vault row avatar delegating synchronously to [VetraEntryAvatar] so curated offline
 * brand vector icons resolve on frame 1 (strictly enforcing the 5-tier fallback chain and
 * banning 2-letter text squares per §1.2, §1.3).
 */
@Composable
internal fun VaultThreeTierEntryAvatar(
    title: String,
    urls: List<String> = emptyList(),
    iconKey: String? = null,
    fallbackIcon: ImageVector? = null,
    faviconEnabled: Boolean = LocalVetraFaviconEnabled.current,
    size: Dp = VetraIconSize.RowAvatar,
    cornerRadius: Dp = VetraAvatarTokens.ListRowCornerRadius,
    modifier: Modifier = Modifier,
    primaryUrl: String? = urls.firstOrNull(),
) {
    val effectiveUrls = remember(urls, primaryUrl) {
        when {
            primaryUrl.isNullOrBlank() -> urls
            primaryUrl in urls -> urls
            else -> listOf(primaryUrl) + urls
        }
    }
    VetraEntryAvatar(
        title = title,
        modifier = modifier,
        urls = effectiveUrls,
        iconKey = iconKey,
        fallbackIcon = fallbackIcon,
        faviconEnabled = faviconEnabled,
        size = size,
        cornerRadius = cornerRadius,
    )
}
