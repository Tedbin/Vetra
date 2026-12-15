package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Single-source-of-truth semantic icon & avatar size tokens (UI_DESIGN_SPEC §1.3).
 * [InlineStatus] enforces a 16.dp minimum legibility floor so status glyphs are never shrunken.
 */
@Immutable
object VetraIconSize {
    val InlineStatus: Dp = 16.dp
    val Action: Dp = 20.dp
    val Standard: Dp = 24.dp
    val RowAvatar: Dp = 40.dp
    val DetailAvatar: Dp = 54.dp
}

/**
 * Single-source-of-truth semantic spacing tokens for card breathing room and screen margins
 * (UI_DESIGN_SPEC §2.2).
 */
@Immutable
object VetraSpacing {
    val CardPaddingHorizontal: Dp = 16.dp
    val CardPaddingVertical: Dp = 14.dp
    val HeroCardPadding: Dp = 20.dp
    val CardGap: Dp = 12.dp
    val ScreenHorizontal: Dp = 20.dp
}

/**
 * Single-source-of-truth layout tokens for top-level large-title headers and floating action
 * capsules (UI_DESIGN_SPEC §2.1).
 */
@Immutable
object VetraTopBarTokens {
    val ContentHeight: Dp = 80.dp
    val HorizontalPadding: Dp = 20.dp
    val ActionCapsuleHeight: Dp = 48.dp
}

/**
 * M3E Expressive section title header aligned to the 8dp connected-list grid.
 */
@Composable
fun VetraSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .padding(start = VetraM3eTokens.ListHorizontalPadding, top = 6.dp, bottom = 2.dp)
            .semantics { heading() },
    )
}

/**
 * Tinted squircle icon container inspired by Pixel Android 16/17 & 1Password list rows.
 */
@Composable
fun VetraIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    size: Dp = VetraIconSize.RowAvatar,
    iconSize: Dp = VetraIconSize.Action,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Pixel Android 16/17 Expressive segmented list item container.
 * Delegates to [VetraConnectedCard] while keeping full backward compatibility.
 */
@Composable
fun VetraSegmentedCard(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    containerColor: Color = VetraM3eTokens.listCardContainerColor(),
    contentPadding: Dp = VetraM3eTokens.CardContentPadding,
    content: @Composable ColumnScope.() -> Unit,
) {
    VetraConnectedCard(
        index = index,
        count = count,
        modifier = modifier,
        onClick = onClick,
        enabled = enabled,
        containerColor = containerColor,
        contentPadding = PaddingValues(contentPadding),
        content = content,
    )
}

/**
 * Full-row clickable M3E settings action item with icon badge, title, subtitle, and trailing slot.
 */
@Composable
fun VetraSettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    iconContainerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VetraIconBadge(
            icon = icon,
            containerColor = iconContainerColor,
            contentColor = iconTint,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else {
            Icon(
                imageVector = VetraIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(VetraIconSize.Action),
            )
        }
    }
}

/**
 * Full-row toggleable setting item with icon badge and Material 3 Switch.
 */
@Composable
fun VetraSettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String = "",
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    iconContainerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VetraIconBadge(
            icon = icon,
            containerColor = iconContainerColor,
            contentColor = iconTint,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Compact tinted status pill badge (e.g. hardware tier, entry kind, Passkey, count).
 */
@Composable
fun VetraStatusPill(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * Centered M3E empty-state card with tinted icon medallion and optional CTA button.
 */
@Composable
fun VetraEmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String = "",
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(VetraM3eTokens.ConnectedCardOuterRadius),
        color = VetraM3eTokens.listCardContainerColor(),
        border = VetraM3eTokens.cardBorderStroke(),
        shadowElevation = VetraM3eTokens.listCardShadowElevation(),
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VetraIconBadge(
                icon = icon,
                size = 56.dp,
                iconSize = 28.dp,
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                contentColor = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onActionClick != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(onClick = onActionClick) {
                    Text(actionLabel)
                }
            }
        }
    }
}
