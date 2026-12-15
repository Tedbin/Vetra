package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
            VetraHairlineDivider(
                startIndent = if (leadingIcon != null) 48.dp else 16.dp,
            )
        }
    }
}

/**
 * Unified flat tonal filter chip:
 * - Unselected: calm neutral `surfaceContainerHigh` fill with `onSurfaceVariant` label.
 * - Selected: crisp `primary` fill with `onPrimary` label (zero fluorescent container flood).
 * - Borderless in Light & standard Dark; subtle `1.dp` border ONLY in OLED or high-contrast mode.
 * - Wrapped in a `>= 48.dp` height touch target.
 */
@Composable
fun VetraFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val visualPolicy = LocalVetraVisualPolicy.current
    val containerColor = if (selected) scheme.primary else scheme.surfaceContainerHigh
    val contentColor = if (selected) scheme.onPrimary else scheme.onSurfaceVariant
    val border = when {
        visualPolicy.isSolidSurfaceForced -> visualPolicy.cardBorderStroke(scheme)
        !selected && visualPolicy.isOledPureBlack -> visualPolicy.cardBorderStroke(scheme)
        else -> null
    }

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { this.selected = selected }
            .clickable(enabled = enabled, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            border = border,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
