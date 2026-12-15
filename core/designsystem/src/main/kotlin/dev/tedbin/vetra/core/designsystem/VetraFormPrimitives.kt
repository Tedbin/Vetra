package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Lightweight grouped field row for detail and edit cards:
 * - Optional `20.dp` leading semantic icon.
 * - Optional full-row tap-to-copy with tactile confirm haptic feedback.
 * - Unfilled lightweight trailing [IconButton] with `>= 48.dp` touch target.
 * - Subtle `0.5.dp` bottom divider aligned to content start.
 */
@Composable
fun VetraGroupedFieldRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    showBottomDivider: Boolean = true,
    forceLtrValue: Boolean = false,
    isMonospaceValue: Boolean = false,
    onRowClick: (() -> Unit)? = null,
    hapticOnRowClick: Boolean = true,
    trailingActionIcon: ImageVector? = null,
    trailingActionContentDescription: String? = null,
    onTrailingActionClick: (() -> Unit)? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
    valueContent: (@Composable () -> Unit)? = null,
) {
    val haptics = rememberVetraHaptics()
    val scheme = MaterialTheme.colorScheme
    val rowModifier = if (onRowClick != null) {
        modifier
            .fillMaxWidth()
            .clickable {
                if (hapticOnRowClick) haptics.confirm()
                onRowClick()
            }
    } else {
        modifier.fillMaxWidth()
    }

    Column(modifier = rowModifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = leadingIconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (valueContent != null) {
                    valueContent()
                } else {
                    val valueStyle = if (isMonospaceValue) {
                        VetraSecretTypography.passwordMono.copy(color = scheme.onSurface)
                    } else {
                        MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface)
                    }
                    if (forceLtrValue) {
                        VetraForceLtr {
                            Text(
                                text = value,
                                style = valueStyle,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Text(
                            text = value,
                            style = valueStyle,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (trailingContent != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    content = trailingContent,
                )
            }
            if (trailingActionIcon != null && onTrailingActionClick != null) {
                IconButton(
                    onClick = onTrailingActionClick,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = trailingActionIcon,
                        contentDescription = trailingActionContentDescription,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        if (showBottomDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = if (leadingIcon != null) 48.dp else 16.dp),
                thickness = 0.5.dp,
                color = scheme.outlineVariant.copy(alpha = 0.45f),
            )
        }
    }
}

/**
 * Monica Pass Material 3 Expressive FilterChip (`VetraFilterPill`):
 * - Spring-morphing corner radius: `20.dp` unselected -> `12.dp` selected or pressed.
 * - Unselected: `surfaceContainerLow` fill with `1.dp` `outlineVariant` border.
 * - Selected: `secondaryContainer` fill with `0.dp` border.
 */
@Composable
fun VetraFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    selectedLeadingIcon: ImageVector? = leadingIcon,
    statusDotColor: Color? = null,
    animated: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val reducedMotion = isVetraReducedMotionEnabled || !animated
    val resolvedInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val isPressed by resolvedInteractionSource.collectIsPressedAsState()

    val targetCornerRadius = if (selected || isPressed) 12.dp else 20.dp
    val targetContainerColor = if (selected) colorScheme.secondaryContainer else colorScheme.surfaceContainerLow
    val targetContentColor = if (selected) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant
    val targetBorderColor = if (selected) Color.Transparent else colorScheme.outlineVariant.copy(alpha = 0.88f)
    val targetBorderWidth = if (selected) 0.dp else 1.dp

    val cornerRadius by animateDpAsState(
        targetValue = targetCornerRadius,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "monica_filter_chip_corner_radius",
    )
    val containerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "monica_filter_chip_container",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContentColor,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "monica_filter_chip_content",
    )
    val borderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "monica_filter_chip_border",
    )
    val borderWidth by animateDpAsState(
        targetValue = targetBorderWidth,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "monica_filter_chip_border_width",
    )

    val resolvedIcon = if (selected) (selectedLeadingIcon ?: leadingIcon) else leadingIcon

    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(cornerRadius),
        label = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (statusDotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(statusDotColor, CircleShape),
                    )
                }
                Text(
                    text = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        leadingIcon = resolvedIcon?.let { icon ->
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        interactionSource = resolvedInteractionSource,
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = borderColor,
            selectedBorderColor = borderColor,
            borderWidth = borderWidth,
            selectedBorderWidth = borderWidth,
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = containerColor,
            labelColor = contentColor,
            iconColor = contentColor,
            selectedContainerColor = containerColor,
            selectedLabelColor = contentColor,
            selectedLeadingIconColor = contentColor,
        ),
        modifier = modifier,
    )
}
