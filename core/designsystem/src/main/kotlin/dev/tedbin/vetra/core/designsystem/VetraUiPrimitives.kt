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
import androidx.compose.foundation.layout.width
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
 * Tinted squircle icon container kept for backward compatibility with downstream modules.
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
 * Monica Pass Expressive segmented list item container.
 * Delegates to [VetraConnectedCard] with `16.dp` padding and frosted glass surface.
 */
@Composable
fun VetraSegmentedCard(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    containerColor: Color = monicaFrostedCardColors(),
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
 * Monica Pass `SettingsItem` anatomy: bare `24.dp` icon tinted `primary`, `16.dp` spacer,
 * `bodyLarge` title + `bodyMedium` subtitle, and trailing slot / chevron.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun VetraSettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    iconContainerColor: Color = Color.Transparent,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(VetraIconSize.Standard),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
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
 * Monica Pass `SettingsItem` toggle row: bare `24.dp` icon tinted `primary`, `16.dp` spacer,
 * `bodyLarge` title + `bodyMedium` subtitle, and Material 3 Switch.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun VetraSettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String = "",
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    iconContainerColor: Color = Color.Transparent,
    iconTint: Color = MaterialTheme.colorScheme.primary,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(VetraIconSize.Standard),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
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
 * Monica Pass frameless centered EmptyState: bare `72.dp` icon tinted `onSurfaceVariant@0.5f`,
 * `24.dp` spacer, `titleLarge` (`onSurfaceVariant`), `8.dp` spacer, `bodyMedium`
 * (`onSurfaceVariant@0.7f`), and optional CTA button below.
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
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onActionClick != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onActionClick) {
                Text(actionLabel)
            }
        }
    }
}
