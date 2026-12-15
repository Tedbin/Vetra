package dev.tedbin.vetra.core.designsystem

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val PILL_MORPH_MILLIS = 300
private const val SWIPE_DRAG_THRESHOLD_PX = 40f

@Composable
private fun monicaTitleStyle(title: String, isTopLevel: Boolean): TextStyle = when {
    !isTopLevel -> MaterialTheme.typography.titleLarge
    title.length > 18 -> MaterialTheme.typography.bodyLarge
    title.length > 10 -> MaterialTheme.typography.titleMedium
    else -> MaterialTheme.typography.headlineLarge
}

@Composable
private fun topBarInsetModifier(consumeStatusBarInsets: Boolean): Modifier =
    if (consumeStatusBarInsets && !LocalVetraStatusBarConsumedByBanner.current) {
        Modifier.windowInsetsPadding(
            WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top)),
        )
    } else {
        Modifier
    }

@Composable
private fun TopBarOverflowMenu(
    moreContentDescription: String,
    overflowMenuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 48.dp),
        ) {
            Icon(VetraActionIcons.MoreVert, moreContentDescription, Modifier.size(VetraIconSize.Action))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            overflowMenuContent { expanded = false }
        }
    }
}

/**
 * Monica Pass Expressive TopBar with dynamic title typography scaling (`headlineLarge` Bold
 * <= 10 chars -> `titleMedium` 11..18 -> `bodyLarge` > 18), right-anchored `56.dp` capsule
 * (`surfaceContainerHigh`, `tonalElevation = 2.dp`), horizontal swipe-to-search, animated pill
 * morph, and two-stage Back handling (1st Back hides IME, 2nd Back exits search).
 */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("UNUSED_PARAMETER")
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
    val imeVisible = WindowInsets.isImeVisible
    val layoutDirection = LocalLayoutDirection.current
    val latestOnSearchExpandedChange by rememberUpdatedState(onSearchExpandedChange)
    val latestOnSearchQueryChange by rememberUpdatedState(onSearchQueryChange)

    var closeRequested by remember(isSearchExpanded) { mutableStateOf(false) }
    val searchInteractionSource = remember { MutableInteractionSource() }
    var fieldValueState by remember {
        mutableStateOf(TextFieldValue(searchQuery, TextRange(searchQuery.length)))
    }
    val resolvedFieldValue = if (fieldValueState.text == searchQuery) {
        fieldValueState
    } else {
        TextFieldValue(searchQuery, TextRange(searchQuery.length))
    }

    SideEffect {
        if (fieldValueState != resolvedFieldValue) fieldValueState = resolvedFieldValue
    }

    fun closeSearch() {
        if (!isSearchExpanded || closeRequested) return
        closeRequested = true
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
        latestOnSearchQueryChange("")
        latestOnSearchExpandedChange(false)
    }

    LaunchedEffect(searchInteractionSource, isSearchExpanded) {
        searchInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Press) {
                runCatching { focusRequester.requestFocus() }
                keyboardController?.show()
            }
        }
    }

    BackHandler(enabled = isSearchExpanded) {
        if (imeVisible) keyboardController?.hide() else closeSearch()
    }

    val titleAlpha by animateFloatAsState(
        targetValue = if (isSearchExpanded) 0f else 1f,
        animationSpec = if (reducedMotion) snap() else tween(200),
        label = "monica_topbar_title_alpha",
    )
    val isLongTitle = title.length > 10

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(topBarInsetModifier(consumeStatusBarInsets))
            .heightIn(min = 88.dp)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .graphicsLayer { alpha = titleAlpha }
                .padding(end = if (isSearchExpanded) 0.dp else 156.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            navigationIcon?.invoke()
            val titleStyle = monicaTitleStyle(title, isTopLevel = true)
            Text(
                text = title,
                style = titleStyle,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = if (titleStyle.fontSize < 14.sp) titleStyle.fontSize else 14.sp,
                    maxFontSize = titleStyle.fontSize,
                    stepSize = 1.sp,
                ),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = if (isLongTitle) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .semantics { heading() },
            )
            if (badgeCount != null && badgeCount > 0) VetraStatusPill(text = badgeCount.toString())
        }

        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Surface(
                modifier = Modifier
                    .height(56.dp)
                    .pointerInput(isSearchExpanded, layoutDirection) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onDragEnd = { totalDrag = 0f },
                            onDragCancel = { totalDrag = 0f },
                        ) { change, dragAmount ->
                            totalDrag += dragAmount
                            val isRtl = layoutDirection == LayoutDirection.Rtl
                            val expand = if (isRtl) totalDrag > SWIPE_DRAG_THRESHOLD_PX else totalDrag < -SWIPE_DRAG_THRESHOLD_PX
                            val collapse = if (isRtl) totalDrag < -SWIPE_DRAG_THRESHOLD_PX else totalDrag > SWIPE_DRAG_THRESHOLD_PX
                            if (!isSearchExpanded && expand) {
                                change.consume()
                                latestOnSearchExpandedChange(true)
                                totalDrag = 0f
                            } else if (isSearchExpanded && collapse) {
                                change.consume()
                                closeSearch()
                                totalDrag = 0f
                            }
                        }
                    },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 2.dp,
                shadowElevation = 0.dp,
                border = VetraM3eTokens.chromeBorderStroke(),
            ) {
                AnimatedContent(
                    targetState = isSearchExpanded,
                    contentAlignment = Alignment.CenterEnd,
                    transitionSpec = {
                        if (reducedMotion) {
                            (fadeIn(snap()) togetherWith fadeOut(snap()))
                                .using(SizeTransform(clip = false) { _, _ -> snap() })
                        } else {
                            (fadeIn(tween(PILL_MORPH_MILLIS)) togetherWith fadeOut(tween(PILL_MORPH_MILLIS)))
                                .using(SizeTransform(clip = false) { _, _ -> tween(PILL_MORPH_MILLIS, easing = FastOutSlowInEasing) })
                        }
                    },
                    label = "monica_topbar_pill_content",
                ) { expanded ->
                    if (expanded) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.weight(1f).padding(start = 16.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = searchPlaceholder,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = resolvedFieldValue,
                                    enabled = isSearchExpanded,
                                    onValueChange = { newValue ->
                                        fieldValueState = newValue
                                        if (newValue.text != searchQuery) onSearchQueryChange(newValue.text)
                                    },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onDone = { keyboardController?.hide() },
                                        onSearch = { keyboardController?.hide() },
                                    ),
                                    interactionSource = searchInteractionSource,
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onSearchQueryChange("") },
                                        modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 48.dp),
                                    ) {
                                        Icon(
                                            imageVector = VetraIcons.Close,
                                            contentDescription = clearSearchContentDescription,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(VetraIconSize.Action),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { closeSearch() },
                                    modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 48.dp),
                                ) {
                                    Icon(
                                        imageVector = VetraIcons.ChevronRight,
                                        contentDescription = clearSearchContentDescription,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(VetraIconSize.Action),
                                    )
                                }
                            }
                        }
                        LaunchedEffect(isSearchExpanded) {
                            if (isSearchExpanded) {
                                runCatching { focusRequester.requestFocus() }
                                keyboardController?.show()
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = { onSearchExpandedChange(true) },
                                modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 48.dp),
                            ) {
                                Icon(VetraIcons.Search, searchContentDescription, Modifier.size(VetraIconSize.Action))
                            }
                            actions()
                            if (overflowMenuContent != null) {
                                TopBarOverflowMenu(moreContentDescription, overflowMenuContent)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Simple title-only Monica Expressive top bar for Security Center, Settings, and secondary pages. */
@Suppress("UNUSED_PARAMETER")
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
    val isTopLevel = navigationIcon == null
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(topBarInsetModifier(consumeStatusBarInsets))
            .heightIn(min = if (isTopLevel) 88.dp else 64.dp)
            .padding(
                horizontal = if (isTopLevel) 24.dp else 16.dp,
                vertical = if (isTopLevel) 16.dp else 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        navigationIcon?.invoke()
        Text(
            text = title,
            style = monicaTitleStyle(title, isTopLevel = isTopLevel),
            fontWeight = if (isTopLevel) FontWeight.Bold else FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = if (isTopLevel && title.length > 10) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        actions()
        if (overflowMenuContent != null) {
            TopBarOverflowMenu(moreContentDescription, overflowMenuContent)
        }
    }
}

/** Compact 4-tier visual password strength pill badge (Weak / Fair / Good / Strong). */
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
    Surface(shape = RoundedCornerShape(8.dp), color = tint.copy(alpha = 0.14f), modifier = modifier) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(modifier = Modifier.size(6.dp).background(tint, CircleShape))
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
        }
    }
}
