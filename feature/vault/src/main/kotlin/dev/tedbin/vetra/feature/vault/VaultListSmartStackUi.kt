package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraAvatarTokens
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraGroupedSection
import dev.tedbin.vetra.core.designsystem.VetraHairlineDivider
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.EntrySummary

@Composable
internal fun VaultThreeStateEmptyCard(
    emptyKind: VaultEmptyStateKind,
    isReadOnly: Boolean,
    onCreateEntryClick: () -> Unit,
    onClearFiltersClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val illustrationKind: VetraEmptyIllustrationKind
    val title: String
    val subtitle: String
    val actionLabel: String?
    val onActionClick: (() -> Unit)?
    when (emptyKind) {
        VaultEmptyStateKind.EMPTY_RECYCLE_BIN -> {
            illustrationKind = VetraEmptyIllustrationKind.EMPTY_RECYCLE_BIN
            title = stringResource(R.string.vault_empty_recycle_bin_title)
            subtitle = stringResource(R.string.vault_empty_recycle_bin_subtitle)
            actionLabel = null
            onActionClick = null
        }
        VaultEmptyStateKind.NO_SEARCH_OR_FILTER_MATCH -> {
            illustrationKind = VetraEmptyIllustrationKind.NO_SEARCH_RESULTS
            title = stringResource(R.string.vault_empty_search_title)
            subtitle = stringResource(R.string.vault_empty_search_subtitle)
            actionLabel = stringResource(R.string.vault_empty_clear_filters)
            onActionClick = onClearFiltersClick
        }
        VaultEmptyStateKind.EMPTY_VAULT -> {
            illustrationKind = VetraEmptyIllustrationKind.EMPTY_VAULT
            title = stringResource(R.string.vault_empty_vault_title)
            subtitle = stringResource(R.string.vault_empty_vault_subtitle)
            actionLabel = if (!isReadOnly) stringResource(R.string.edit_new_entry) else null
            onActionClick = if (!isReadOnly) onCreateEntryClick else null
        }
    }

    VetraGroupedSection(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VetraEmptyIllustration(kind = illustrationKind, size = 88.dp)
            Text(text = title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onActionClick != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(onClick = onActionClick) { Text(actionLabel) }
            }
        }
    }
}

@Composable
internal fun VaultDomainStackHeaderCard(
    domain: String,
    entries: List<EntrySummary>,
    isExpanded: Boolean,
    position: ConnectedCardPosition,
    onToggleExpand: () -> Unit,
    showBottomDivider: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = isVetraReducedMotionEnabled
    val visualPolicy = LocalVetraVisualPolicy.current
    val colorScheme = MaterialTheme.colorScheme

    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = if (reducedMotion) snap() else VetraMotionTokens.bouncySpring(),
        label = "domain_stack_chevron",
    )
    val shape = groupedRowShape(position)
    val containerColor = visualPolicy.cardContainerColor(colorScheme)
    val representative = entries.first()
    val untitledFallback = stringResource(R.string.vault_entry_untitled)

    Surface(
        onClick = onToggleExpand,
        shape = shape,
        color = containerColor,
        contentColor = colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = visualPolicy.cardBorderStroke(colorScheme),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 62.dp)
                    .padding(
                        horizontal = VetraSpacing.CardPaddingHorizontal,
                        vertical = 10.dp,
                    ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VaultThreeTierEntryAvatar(
                    title = domain,
                    urls = representative.urls,
                    iconKey = representative.iconKey,
                    size = VetraIconSize.RowAvatar,
                    cornerRadius = VetraAvatarTokens.ListRowCornerRadius,
                    primaryUrl = representative.urls.firstOrNull(),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    VetraForceLtr {
                        Text(
                            text = domain,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    VetraForceLtr {
                        Text(
                            text = representative.subtitle.ifBlank {
                                resolveEntryDisplayTitle(representative, untitledFallback)
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                VetraStatusPill(
                    text = stringResource(R.string.vault_domain_stack_count, entries.size),
                    containerColor = colorScheme.surfaceContainerHigh,
                    contentColor = colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = VetraExtraIcons.ExpandMore,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(VetraIconSize.Action)
                        .rotate(if (reducedMotion) (if (isExpanded) 180f else 0f) else chevronRotation),
                )
            }
            if (showBottomDivider) {
                VetraHairlineDivider(startIndent = 72.dp)
            }
        }
    }
}

@Composable
internal fun VaultMultiSelectActionBar(
    selectedCount: Int,
    totalCount: Int,
    onToggleSelectAll: () -> Unit,
    onFavoriteClick: () -> Unit,
    onMoveClick: () -> Unit,
    onTagClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onClearClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val allSelected = totalCount > 0 && selectedCount >= totalCount
    val visualPolicy = LocalVetraVisualPolicy.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 0.dp,
        shadowElevation = 6.dp,
        border = visualPolicy.cardBorderStroke(MaterialTheme.colorScheme),
        modifier = modifier.padding(horizontal = VetraSpacing.CardGap),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$selectedCount",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            TextButton(onClick = onToggleSelectAll) {
                Text(
                    text = stringResource(
                        if (allSelected) R.string.vault_batch_deselect_all else R.string.vault_batch_select_all,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            IconButton(onClick = onFavoriteClick) {
                Icon(
                    imageVector = VetraIcons.Star,
                    contentDescription = stringResource(R.string.vault_swipe_favorite),
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
            IconButton(onClick = onMoveClick) {
                Icon(
                    imageVector = VetraExtraIcons.MoveFolder,
                    contentDescription = stringResource(R.string.vault_batch_move),
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
            IconButton(onClick = onTagClick) {
                Icon(
                    imageVector = VetraExtraIcons.Tag,
                    contentDescription = stringResource(R.string.vault_batch_tag),
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = VetraActionIcons.Delete,
                    contentDescription = stringResource(R.string.vault_swipe_trash),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
            IconButton(onClick = onClearClick) {
                Icon(
                    imageVector = VetraIcons.Close,
                    contentDescription = stringResource(R.string.group_cancel),
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
        }
    }
}
