package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.connectedCardShape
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

    Surface(
        shape = RoundedCornerShape(VetraM3eTokens.ConnectedCardOuterRadius),
        color = VetraM3eTokens.listCardContainerColor(),
        border = VetraM3eTokens.cardBorderStroke(),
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
    modifier: Modifier = Modifier,
) {
    val reducedMotion = isVetraReducedMotionEnabled
    val peekHeight by animateDpAsState(
        targetValue = if (isExpanded) 0.dp else 4.dp,
        animationSpec = VetraMotionTokens.bouncySpring(),
        label = "domain_stack_peek",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = VetraMotionTokens.bouncySpring(),
        label = "domain_stack_chevron",
    )
    val shape = connectedCardShape(
        position = position,
        outerRadius = VetraM3eTokens.ConnectedCardOuterRadius,
        innerRadius = VetraM3eTokens.ConnectedCardInnerRadius,
    )
    val representative = entries.first()
    val untitledFallback = stringResource(R.string.vault_entry_untitled)

    Box(modifier = modifier.fillMaxWidth()) {
        if (peekHeight > 0.dp) {
            Surface(
                shape = RoundedCornerShape(
                    bottomStart = VetraM3eTokens.ConnectedCardOuterRadius - 4.dp,
                    bottomEnd = VetraM3eTokens.ConnectedCardOuterRadius - 4.dp,
                ),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                border = VetraM3eTokens.cardBorderStroke(),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .height(16.dp),
            ) {}
        }

        Surface(
            shape = shape,
            color = if (isExpanded) MaterialTheme.colorScheme.surfaceContainerHigh else VetraM3eTokens.listCardContainerColor(),
            border = VetraM3eTokens.cardBorderStroke(),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (reducedMotion) (if (isExpanded) 0.dp else 4.dp) else peekHeight)
                .clip(shape)
                .clickable(role = Role.Button, onClick = onToggleExpand),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VaultThreeTierEntryAvatar(
                    title = domain,
                    urls = representative.urls,
                    iconKey = representative.iconKey,
                    size = 40.dp,
                    cornerRadius = 12.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    VetraForceLtr {
                        Text(
                            text = domain,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    VetraForceLtr {
                        Text(
                            text = representative.subtitle.ifBlank { resolveEntryDisplayTitle(representative, untitledFallback) },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                VetraStatusPill(
                    text = stringResource(R.string.vault_domain_stack_count, entries.size),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Icon(
                    imageVector = VetraExtraIcons.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(if (reducedMotion) (if (isExpanded) 180f else 0f) else chevronRotation),
                )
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
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 0.dp,
        shadowElevation = 6.dp,
        border = VetraM3eTokens.chromeBorderStroke(),
        modifier = modifier.padding(horizontal = 12.dp),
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
                Icon(VetraIcons.Star, contentDescription = stringResource(R.string.vault_swipe_favorite), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onMoveClick) {
                Icon(VetraExtraIcons.MoveFolder, contentDescription = stringResource(R.string.vault_batch_move), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onTagClick) {
                Icon(VetraExtraIcons.Tag, contentDescription = stringResource(R.string.vault_batch_tag), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDeleteClick) {
                Icon(
                    VetraActionIcons.Delete,
                    contentDescription = stringResource(R.string.vault_swipe_trash),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onClearClick) {
                Icon(VetraIcons.Close, contentDescription = stringResource(R.string.group_cancel), modifier = Modifier.size(18.dp))
            }
        }
    }
}
