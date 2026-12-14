package dev.tedbin.vetra.core.designsystem

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Edge-to-Edge immersive top bar with title, optional count pill, right-anchored expandable search
 * pill, and trailing action icons.
 *
 * Layout contract:
 * - Left title region always takes `Modifier.weight(1f)` with `maxLines = 1, Ellipsis` so titles
 *   never collapse into narrow vertical strips on 360dp screens at 110% display scale.
 * - Keep visible trailing icons to at most 3 (including Search); place extra actions inside
 *   [overflowMenuContent] which automatically renders a 48dp `⋮` overflow button.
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
    var overflowExpanded by remember { mutableStateOf(false) }

    BackHandler(enabled = isSearchExpanded) {
        onSearchQueryChange("")
        onSearchExpandedChange(false)
    }

    VetraGlassTopBar(
        glassState = glassState,
        modifier = modifier,
        scrolled = scrolled || isSearchExpanded,
        consumeStatusBarInsets = consumeStatusBarInsets,
    ) {
        AnimatedContent(
            targetState = isSearchExpanded,
            transitionSpec = {
                val dur = if (reducedMotion) 0 else VetraMotionTokens.FAST_MICRO_MS
                fadeIn(tween(dur)) togetherWith fadeOut(tween(dur))
            },
            label = "glass_topbar_search",
            modifier = Modifier.fillMaxWidth(),
        ) { expanded ->
            if (expanded) {
                LaunchedEffect(Unit) {
                    runCatching { focusRequester.requestFocus() }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f),
                            shape = CircleShape,
                        )
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = {
                            onSearchQueryChange("")
                            onSearchExpandedChange(false)
                        },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = VetraIcons.Back,
                            contentDescription = clearSearchContentDescription,
                            modifier = Modifier.size(20.dp),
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
                                .focusRequester(focusRequester),
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = VetraIcons.Close,
                                contentDescription = clearSearchContentDescription,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    navigationIcon?.invoke()
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .semantics { heading() },
                        )
                        if (badgeCount != null && badgeCount > 0) {
                            VetraStatusPill(text = badgeCount.toString())
                        }
                    }
                    IconButton(
                        onClick = { onSearchExpandedChange(true) },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = VetraIcons.Search,
                            contentDescription = searchContentDescription,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    actions()
                    if (overflowMenuContent != null) {
                        Box {
                            IconButton(
                                onClick = { overflowExpanded = true },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = VetraActionIcons.MoreVert,
                                    contentDescription = moreContentDescription,
                                    modifier = Modifier.size(20.dp),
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

/**
 * Simple title-only immersive top bar for Security Center, Settings, and secondary pages.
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

    VetraGlassTopBar(
        glassState = glassState,
        modifier = modifier,
        scrolled = scrolled,
        consumeStatusBarInsets = consumeStatusBarInsets,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            navigationIcon?.invoke()
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            actions()
            if (overflowMenuContent != null) {
                Box {
                    IconButton(
                        onClick = { overflowExpanded = true },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = VetraActionIcons.MoreVert,
                            contentDescription = moreContentDescription,
                            modifier = Modifier.size(20.dp),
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
