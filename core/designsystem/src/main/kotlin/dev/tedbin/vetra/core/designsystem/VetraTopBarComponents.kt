package dev.tedbin.vetra.core.designsystem

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass

private const val SEARCH_SPRING_DAMPING = 0.82f
private const val SEARCH_SPRING_STIFFNESS = 360f
private val SEARCH_SWIPE_THRESHOLD = 28.dp
private val MINIMALIST_ACTION_SHAPE = RoundedCornerShape(12.dp)

/**
 * Edge-to-Edge large-title minimalist top bar (1Password 8 aesthetic) with tight-tracked adaptive
 * auto-sizing title (`headlineLarge`, `28.sp` Bold, `-0.5.sp` tracking), calm neutral count badge,
 * and a flat, understated right-side action capsule (`RoundedCornerShape(12.dp)`,
 * `surfaceContainerHigh`, `0.dp` shadow).
 *
 * Interaction contract (UI_DESIGN_SPEC §2.1):
 * - Content area height is at least [VetraTopBarTokens.ContentHeight] (`80.dp`, excluding status bar
 *   insets) with [VetraTopBarTokens.HorizontalPadding] (`20.dp`) horizontal margins.
 * - Supports both tapping Search and swiping left (or toward start in RTL) on the action capsule
 *   to expand search in-place with a smooth spring [SizeTransform].
 * - Implements 2-stage [BackHandler] when search is expanded:
 *   1st back hides the soft keyboard while keeping query & filtered results visible;
 *   2nd back clears the query and exits search.
 */
@Composable
fun VetraSearchableGlassTopBar(
    glassState: VetraGlassState,
    title: String,
    searchQuery: String,
    isSearchExpanded: Boolean,
    onSearchExpandedChange: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    searchPlaceholder: String,
    searchContentDescription: String,
    clearSearchContentDescription: String,
    modifier: Modifier = Modifier,
    badgeCount: Int? = null,
    scrolled: Boolean = false,
    consumeStatusBarInsets: Boolean = true,
    navigationIcon: (@Composable () -> Unit)? = null,
    moreContentDescription: String = "More",
    overflowMenuContent: (@Composable ColumnScope.(dismiss: () -> Unit) -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val reducedMotion = isVetraReducedMotionEnabled
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val latestOnSearchExpandedChange by rememberUpdatedState(onSearchExpandedChange)

    var overflowExpanded by remember { mutableStateOf(false) }
    var isInputActive by remember { mutableStateOf(false) }

    LaunchedEffect(isSearchExpanded) {
        if (isSearchExpanded) {
            isInputActive = true
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            isInputActive = false
        }
    }

    BackHandler(enabled = isSearchExpanded) {
        if (isInputActive) {
            // Stage 1: dismiss soft keyboard while keeping query & filtered results visible
            isInputActive = false
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        } else {
            // Stage 2: clear search query and collapse back to large-title header
            keyboardController?.hide()
            onSearchQueryChange("")
            onSearchExpandedChange(false)
        }
    }

    VetraLargeTitleHeaderContainer(
        glassState = glassState,
        modifier = modifier,
        scrolled = scrolled || isSearchExpanded,
        consumeStatusBarInsets = consumeStatusBarInsets,
        minContentHeight = VetraTopBarTokens.ContentHeight,
    ) {
        AnimatedContent(
            targetState = isSearchExpanded,
            contentAlignment = Alignment.CenterEnd,
            transitionSpec = {
                if (reducedMotion) {
                    (fadeIn(tween(0)) togetherWith fadeOut(tween(0)))
                        .using(SizeTransform(clip = false) { _, _ -> snap() })
                } else {
                    val enterSpring = spring<Float>(
                        dampingRatio = SEARCH_SPRING_DAMPING,
                        stiffness = SEARCH_SPRING_STIFFNESS,
                    )
                    val sizeSpring = spring<IntSize>(
                        dampingRatio = SEARCH_SPRING_DAMPING,
                        stiffness = SEARCH_SPRING_STIFFNESS,
                    )
                    (fadeIn(enterSpring) togetherWith fadeOut(tween(VetraMotionTokens.FAST_MICRO_MS)))
                        .using(SizeTransform(clip = false) { _, _ -> sizeSpring })
                }
            },
            label = "glass_topbar_search",
            modifier = Modifier.fillMaxWidth(),
        ) { expanded ->
            if (expanded) {
                Surface(
                    shape = MINIMALIST_ACTION_SHAPE,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = VetraM3eTokens.chromeBorderStroke(),
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = VetraTopBarTokens.ActionCapsuleHeight),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = {
                                isInputActive = false
                                keyboardController?.hide()
                                focusManager.clearFocus(force = true)
                                onSearchQueryChange("")
                                onSearchExpandedChange(false)
                            },
                            modifier = Modifier.sizeIn(
                                minWidth = 44.dp,
                                minHeight = VetraTopBarTokens.ActionCapsuleHeight,
                            ),
                        ) {
                            Icon(
                                imageVector = VetraIcons.Back,
                                contentDescription = clearSearchContentDescription,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(VetraIconSize.Action),
                            )
                        }
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = searchPlaceholder,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                                    .onFocusChanged { focusState ->
                                        if (focusState.isFocused) {
                                            isInputActive = true
                                        }
                                    },
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchQueryChange("") },
                                modifier = Modifier.sizeIn(
                                    minWidth = 44.dp,
                                    minHeight = VetraTopBarTokens.ActionCapsuleHeight,
                                ),
                            ) {
                                Icon(
                                    imageVector = VetraIcons.Close,
                                    contentDescription = clearSearchContentDescription,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(VetraIconSize.Action),
                                )
                            }
                        }
                    }
                }
            } else {
                val swipeThresholdPx = with(density) { SEARCH_SWIPE_THRESHOLD.toPx() }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (navigationIcon != null) {
                        navigationIcon()
                    }
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AdaptiveLargeHeaderTitle(
                            title = title,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (badgeCount != null && badgeCount > 0) {
                            VetraStatusPill(
                                text = badgeCount.toString(),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Surface(
                        shape = MINIMALIST_ACTION_SHAPE,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = VetraM3eTokens.chromeBorderStroke(),
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .heightIn(min = VetraTopBarTokens.ActionCapsuleHeight)
                            .pointerInput(layoutDirection, swipeThresholdPx) {
                                var accumulatedDragX = 0f
                                var triggered = false
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        accumulatedDragX = 0f
                                        triggered = false
                                    },
                                    onDragEnd = {
                                        accumulatedDragX = 0f
                                        triggered = false
                                    },
                                    onDragCancel = {
                                        accumulatedDragX = 0f
                                        triggered = false
                                    },
                                    onHorizontalDrag = { _, dragAmount ->
                                        accumulatedDragX += dragAmount
                                        val isExpandSwipe = if (layoutDirection == LayoutDirection.Rtl) {
                                            accumulatedDragX >= swipeThresholdPx
                                        } else {
                                            accumulatedDragX <= -swipeThresholdPx
                                        }
                                        if (!triggered && isExpandSwipe) {
                                            triggered = true
                                            latestOnSearchExpandedChange(true)
                                        }
                                    },
                                )
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            IconButton(
                                onClick = { onSearchExpandedChange(true) },
                                modifier = Modifier.sizeIn(
                                    minWidth = 44.dp,
                                    minHeight = VetraTopBarTokens.ActionCapsuleHeight,
                                ),
                            ) {
                                Icon(
                                    imageVector = VetraIcons.Search,
                                    contentDescription = searchContentDescription,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(VetraIconSize.Action),
                                )
                            }
                            actions()
                            if (overflowMenuContent != null) {
                                Box {
                                    IconButton(
                                        onClick = { overflowExpanded = true },
                                        modifier = Modifier.sizeIn(
                                            minWidth = 44.dp,
                                            minHeight = VetraTopBarTokens.ActionCapsuleHeight,
                                        ),
                                    ) {
                                        Icon(
                                            imageVector = VetraActionIcons.MoreVert,
                                            contentDescription = moreContentDescription,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(VetraIconSize.Action),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = overflowExpanded,
                                        onDismissRequest = { overflowExpanded = false },
                                    ) {
                                        overflowMenuContent { overflowExpanded = false }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Simple title-only minimalist top bar for Security Center, Settings, and secondary pages.
 * Top-level pages (`navigationIcon == null`) use the generous [VetraTopBarTokens.ContentHeight]
 * (`80.dp`) large-title header with adaptive tight-tracked font sizing.
 */
@Composable
fun VetraSimpleGlassTopBar(
    glassState: VetraGlassState,
    title: String,
    modifier: Modifier = Modifier,
    scrolled: Boolean = false,
    consumeStatusBarInsets: Boolean = true,
    navigationIcon: (@Composable () -> Unit)? = null,
    moreContentDescription: String = "More",
    overflowMenuContent: (@Composable ColumnScope.(dismiss: () -> Unit) -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    var overflowExpanded by remember { mutableStateOf(false) }
    val isTopLevel = navigationIcon == null

    VetraLargeTitleHeaderContainer(
        glassState = glassState,
        modifier = modifier,
        scrolled = scrolled,
        consumeStatusBarInsets = consumeStatusBarInsets,
        minContentHeight = if (isTopLevel) VetraTopBarTokens.ContentHeight else 64.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            navigationIcon?.invoke()
            if (isTopLevel) {
                AdaptiveLargeHeaderTitle(
                    title = title,
                    modifier = Modifier.weight(1f),
                )
            } else {
                BasicText(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.25).sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 16.sp,
                        maxFontSize = 20.sp,
                        stepSize = 1.sp,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
            }
            actions()
            if (overflowMenuContent != null) {
                Box {
                    IconButton(
                        onClick = { overflowExpanded = true },
                        modifier = Modifier.sizeIn(
                            minWidth = 44.dp,
                            minHeight = VetraTopBarTokens.ActionCapsuleHeight,
                        ),
                    ) {
                        Icon(
                            imageVector = VetraActionIcons.MoreVert,
                            contentDescription = moreContentDescription,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                    DropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false },
                    ) {
                        overflowMenuContent { overflowExpanded = false }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdaptiveLargeHeaderTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    val baseStyle = MaterialTheme.typography.headlineLarge.copy(
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
        color = MaterialTheme.colorScheme.onSurface,
    )
    BasicText(
        text = title,
        style = baseStyle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(
            minFontSize = 18.sp,
            maxFontSize = 28.sp,
            stepSize = 1.sp,
        ),
        modifier = modifier.semantics { heading() },
    )
}

@Composable
private fun VetraLargeTitleHeaderContainer(
    glassState: VetraGlassState,
    modifier: Modifier,
    scrolled: Boolean,
    consumeStatusBarInsets: Boolean,
    minContentHeight: Dp,
    content: @Composable RowScope.() -> Unit,
) {
    val policy = LocalVetraVisualPolicy.current
    val view = LocalView.current
    val isHardwareAccelerated = !view.isAttachedToWindow || view.isHardwareAccelerated
    val effectiveGlass = isVetraInAppGlassAllowed(
        policy = policy,
        role = VetraGlassSurfaceRole.FLOATING_CHROME,
        isHardwareAccelerated = isHardwareAccelerated,
    )
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val reducedMotion = isVetraReducedMotionEnabled
    val glassTintAlpha = VetraLiquidGlassTokens.resolveTintAlpha(
        isDark = isDark,
        isOledPureBlack = oledPureBlack,
        isSolidFallback = !effectiveGlass,
    )

    val scrolledTintColor = when {
        policy.isSolidSurfaceForced -> scheme.surfaceContainerHigh
        effectiveGlass && isDark -> scheme.surfaceContainerHigh.copy(alpha = glassTintAlpha)
        effectiveGlass -> Color.White.copy(alpha = glassTintAlpha)
        isDark -> scheme.surfaceContainerHigh
        else -> Color.White.copy(alpha = 0.96f)
    }
    // Single-tint rule (UI_DESIGN_SPEC §4.1): keep outer Surface transparent when hazeGlass applies tint
    val targetSurfaceColor = when {
        scrolled && effectiveGlass -> Color.Transparent
        scrolled -> scrolledTintColor
        policy.isSolidSurfaceForced -> scheme.background
        else -> Color.Transparent
    }
    val surfaceColor by animateColorAsState(
        targetValue = targetSurfaceColor,
        animationSpec = VetraMotionTokens.emphasizedDecelerate(reducedMotion = reducedMotion),
        label = "vetra_large_topbar_bg",
    )
    val dividerColor by animateColorAsState(
        targetValue = when {
            !scrolled -> Color.Transparent
            policy.isSolidSurfaceForced -> scheme.outline
            oledPureBlack -> LocalVetraExtendedColors.current.oledChromeBorder
            else -> scheme.outlineVariant.copy(alpha = 0.45f)
        },
        animationSpec = VetraMotionTokens.emphasizedDecelerate(reducedMotion = reducedMotion),
        label = "vetra_large_topbar_divider",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = surfaceColor,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (scrolled && effectiveGlass) {
                        Modifier.hazeGlass(
                            input = HazeInput.Sources(glassState.hazeState),
                            style = GlassStyle.regular.then { tint(scrolledTintColor) },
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
                                WindowInsets.statusBars.union(
                                    WindowInsets.displayCutout.only(WindowInsetsSides.Top),
                                ),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .heightIn(min = minContentHeight)
                    .padding(horizontal = VetraTopBarTokens.HorizontalPadding, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
            HorizontalDivider(
                thickness = 0.5.dp,
                color = dividerColor,
            )
        }
    }
}

/**
 * Compact 4-tier visual password strength pill badge (Weak / Fair / Good / Strong)
 * rendered without exposing plaintext.
 */
@Composable
fun VetraPasswordStrengthBadge(
    tier: Int,
    label: String,
    modifier: Modifier = Modifier,
) {
    val extended = LocalVetraExtendedColors.current
    val tint = when (tier) {
        0 -> extended.strengthWeak
        1 -> extended.strengthFair
        2 -> extended.strengthGood
        else -> extended.strengthStrong
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = tint.copy(alpha = 0.14f),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(tint, CircleShape),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                maxLines = 1,
            )
        }
    }
}
