package dev.tedbin.vetra.feature.settings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics

@Immutable
data class SettingsSearchEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val keywords: List<String>,
    val icon: ImageVector = VetraIcons.Settings,
    val section: String = "",
    val onClick: () -> Unit = {},
)

fun filterSettingsSearchEntries(entries: List<SettingsSearchEntry>, query: String): List<SettingsSearchEntry> {
    val needle = query.trim().lowercase()
    if (needle.isEmpty()) return entries
    return entries.filter { item ->
        item.title.lowercase().contains(needle) ||
            item.subtitle.lowercase().contains(needle) ||
            item.section.lowercase().contains(needle) ||
            item.keywords.any { it.lowercase().contains(needle) }
    }
}

fun buildHighlightedSettingsText(
    text: String,
    highlightQuery: String,
    highlightBackground: Color,
    highlightTextColor: Color,
): AnnotatedString {
    val needle = highlightQuery.trim()
    if (needle.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        var start = text.indexOf(needle, 0, ignoreCase = true)
        while (start >= 0) {
            addStyle(SpanStyle(background = highlightBackground, color = highlightTextColor, fontWeight = FontWeight.SemiBold), start, start + needle.length)
            start = text.indexOf(needle, start + needle.length, ignoreCase = true)
        }
    }
}

/**
 * Monica-aligned bottom-end floating search FAB (`56.dp`, `RoundedCornerShape(18.dp)`,
 * `primaryContainer`) that smoothly expands into a `RoundedCornerShape(28.dp)` floating bottom
 * search bar paired with a `56.dp` circular close button.
 */
@Composable
internal fun SettingsFloatingSearchDock(
    searchOpen: Boolean,
    query: String,
    onOpenSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberVetraHaptics()
    val reducedMotion = isVetraReducedMotionEnabled
    val isDark = colors.surface.luminance() < 0.5f
    val searchHint = stringResource(R.string.m5_t4_settings_search_hint)
    val closeSearchLabel = stringResource(R.string.settings_search_close)
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    val expandProgress by animateFloatAsState(
        targetValue = if (searchOpen) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = 0.86f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "settings_search_dock_expand",
    )
    val p = expandProgress.coerceIn(0f, 1f)
    val barSurfaceColor = if (isDark) colors.surfaceContainerHigh else colors.surfaceContainerHighest

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        val fabSize = 56.dp
        val closeButtonSize = 56.dp
        val dockGap = 10.dp
        val expandedBarWidth = (maxWidth - closeButtonSize - dockGap).coerceAtLeast(160.dp)

        if (!searchOpen && p <= 0.001f) {
            Surface(
                onClick = {
                    haptics.segmentTick()
                    onOpenSearch()
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(fabSize)
                    .testTag("settings_search_fab")
                    .semantics {
                        contentDescription = searchHint
                        role = Role.Button
                    },
                shape = RoundedCornerShape(18.dp),
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
                shadowElevation = 4.dp,
                tonalElevation = 0.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = VetraIcons.Search,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        } else {
            val currentBarWidth = lerp(fabSize, expandedBarWidth, p)
            val currentEndGap = lerp(0.dp, closeButtonSize + dockGap, p)
            val currentCorner = lerp(18.dp, 28.dp, p)
            val barShape = RoundedCornerShape(currentCorner)
            val inputAlpha = ((p - 0.2f) / 0.8f).coerceIn(0f, 1f)
            val closeAlpha = ((p - 0.12f) / 0.88f).coerceIn(0f, 1f)
            val closeScale = 0.78f + 0.22f * closeAlpha
            val searchIconTint = lerp(colors.onPrimaryContainer, colors.onSurfaceVariant, p)
            val fabCarryOverlayAlpha = (1f - p * 1.25f).coerceIn(0f, 1f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = fabSize),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Surface(
                    shape = barShape,
                    color = barSurfaceColor,
                    contentColor = colors.onSurface,
                    border = monicaFrostedCardBorder(),
                    shadowElevation = 3.dp,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = currentEndGap)
                        .width(currentBarWidth)
                        .heightIn(min = fabSize)
                        .then(if (searchOpen) Modifier.testTag("settings_search_bar") else Modifier),
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (fabCarryOverlayAlpha > 0.001f) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(colors.primaryContainer.copy(alpha = fabCarryOverlayAlpha)),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = fabSize)
                                .padding(start = 16.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = VetraIcons.Search,
                                contentDescription = null,
                                tint = searchIconTint,
                                modifier = Modifier.size(22.dp),
                            )
                            if (searchOpen || inputAlpha > 0.01f) {
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .graphicsLayer { alpha = inputAlpha },
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    BasicTextField(
                                        value = query,
                                        enabled = searchOpen,
                                        onValueChange = onQueryChange,
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                                        cursorBrush = SolidColor(colors.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequester)
                                            .then(if (searchOpen) Modifier.testTag("settings_search_input") else Modifier),
                                        decorationBox = { innerTextField ->
                                            Box(
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                                contentAlignment = Alignment.CenterStart,
                                            ) {
                                                if (query.isEmpty()) {
                                                    Text(
                                                        text = searchHint,
                                                        style = MaterialTheme.typography.bodyLarge,
                                                        color = colors.onSurfaceVariant.copy(alpha = 0.72f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                innerTextField()
                                            }
                                        },
                                    )
                                    LaunchedEffect(searchOpen) {
                                        if (searchOpen) {
                                            runCatching { focusRequester.requestFocus() }
                                            keyboard?.show()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (closeAlpha > 0.01f) {
                    Surface(
                        onClick = {
                            haptics.segmentTick()
                            keyboard?.hide()
                            onCloseSearch()
                        },
                        enabled = searchOpen,
                        shape = CircleShape,
                        color = barSurfaceColor,
                        contentColor = colors.onSurface,
                        border = monicaFrostedCardBorder(),
                        shadowElevation = 3.dp,
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(closeButtonSize)
                            .graphicsLayer {
                                alpha = closeAlpha
                                scaleX = closeScale
                                scaleY = closeScale
                            }
                            .then(if (searchOpen) Modifier.testTag("settings_search_close") else Modifier)
                            .semantics {
                                contentDescription = closeSearchLabel
                                role = Role.Button
                            },
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = VetraIcons.Close,
                                contentDescription = null,
                                tint = colors.onSurface,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer { rotationZ = (1f - closeAlpha) * -45f },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSearchResultsSection(results: List<SettingsSearchEntry>, highlightQuery: String) {
    val scheme = MaterialTheme.colorScheme
    val highlightBg = scheme.primaryContainer
    val highlightFg = scheme.onPrimaryContainer
    if (results.isEmpty()) {
        VetraSegmentedCard(index = 0, count = 1) {
            Text(
                text = stringResource(R.string.m5_t4_settings_search_empty, highlightQuery.trim()),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        return
    }
    val grouped = remember(results) { results.groupBy { it.section } }
    Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing)) {
        grouped.forEach { (sectionTitle, sectionItems) ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (sectionTitle.isNotBlank()) {
                    SettingsSectionHeader(sectionTitle)
                }
                Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                    sectionItems.forEachIndexed { idx, item ->
                        VetraSegmentedCard(index = idx, count = sectionItems.size, onClick = item.onClick) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(VetraIconSize.Standard),
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = buildHighlightedSettingsText(item.title, highlightQuery, highlightBg, highlightFg),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = scheme.onSurface,
                                    )
                                    Text(
                                        text = buildHighlightedSettingsText(item.subtitle, highlightQuery, highlightBg, highlightFg),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Icon(
                                    imageVector = VetraIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(VetraIconSize.Action),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
