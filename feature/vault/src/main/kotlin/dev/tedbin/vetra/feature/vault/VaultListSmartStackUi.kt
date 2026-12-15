package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraElevatedCardSurface
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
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

    VetraElevatedCardSurface(
        modifier = modifier,
        shape = RoundedCornerShape(VetraM3eTokens.ConnectedCardOuterRadius),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 32.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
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

/**
 * Monica-style stacked password group header card:
 * - Collapsed: 2 `Card` back-deck layers (`RoundedCornerShape(14.dp)`, `surfaceVariant`,
 *   `(i * 1.5).dp` light / `0.dp` dark elevation) behind front header (`14.dp -> 16.dp`).
 * - Front header: Leading tonal `Layers` pill (`primaryContainer`, `18.dp` radius,
 *   `Icons.Default.Layers` + bold count) + title + trailing favorite heart & expand chevron.
 */
@Composable
internal fun VaultDomainStackHeaderCard(
    domain: String,
    entries: List<EntrySummary>,
    isExpanded: Boolean,
    @Suppress("UNUSED_PARAMETER") position: ConnectedCardPosition,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = isVetraReducedMotionEnabled
    val visualPolicy = LocalVetraVisualPolicy.current
    val colorScheme = MaterialTheme.colorScheme
    val isLightTheme = colorScheme.surface.luminance() >= 0.5f
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val deckFadeAlpha by animateFloatAsState(
        targetValue = if (isExpanded) 0f else 1f,
        animationSpec = if (reducedMotion) snap() else VetraMotionTokens.bouncySpring(),
        label = "domain_stack_deck_alpha",
    )
    val overhangPadding by animateDpAsState(
        targetValue = if (isExpanded) 0.dp else 4.dp,
        animationSpec = if (reducedMotion) snap() else VetraMotionTokens.bouncySpring(),
        label = "domain_stack_overhang",
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (isExpanded) 16.dp else 14.dp,
        animationSpec = if (reducedMotion) snap() else VetraMotionTokens.bouncySpring(),
        label = "domain_stack_corner",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = if (reducedMotion) snap() else VetraMotionTokens.bouncySpring(),
        label = "domain_stack_chevron",
    )
    val baseShadow = if (!isLightTheme || visualPolicy.isOledPureBlack || visualPolicy.isSolidSurfaceForced) {
        0.dp
    } else if (isPressed) {
        2.dp
    } else {
        1.dp
    }
    val shape = RoundedCornerShape(if (reducedMotion) (if (isExpanded) 16.dp else 14.dp) else cornerRadius)
    val representative = entries.first()
    val hasFavorite = entries.any { it.isFavorite }
    val untitledFallback = stringResource(R.string.vault_entry_untitled)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = if (reducedMotion) (if (isExpanded) 0.dp else 4.dp) else overhangPadding),
    ) {
        if (!isExpanded || (!reducedMotion && deckFadeAlpha > 0.01f)) {
            for (i in 2 downTo 1) {
                val scaleFactor = 1f - (i * 0.02f)
                val baseLayerAlpha = 0.7f - (i * 0.2f)
                val layerElevation = if (isLightTheme && !visualPolicy.isOledPureBlack && !visualPolicy.isSolidSurfaceForced) {
                    (i * 1.5).dp
                } else {
                    0.dp
                }
                Card(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            scaleX = scaleFactor
                            alpha = baseLayerAlpha * (if (reducedMotion) 1f else deckFadeAlpha)
                            translationY = (i * 2).dp.toPx()
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        },
                    elevation = CardDefaults.cardElevation(defaultElevation = layerElevation),
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(14.dp),
                ) {}
            }
        }

        Surface(
            onClick = onToggleExpand,
            interactionSource = interactionSource,
            shape = shape,
            color = monicaFrostedCardColors(),
            contentColor = colorScheme.onSurface,
            border = monicaFrostedCardBorder(),
            tonalElevation = 0.dp,
            shadowElevation = baseShadow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colorScheme.primaryContainer,
                    contentColor = colorScheme.onPrimaryContainer,
                    shadowElevation = if (isLightTheme) 2.dp else 0.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = entries.size.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    VetraForceLtr {
                        Text(
                            text = domain,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    VetraForceLtr {
                        Text(
                            text = if (isExpanded) {
                                stringResource(R.string.vault_domain_stack_count, entries.size)
                            } else {
                                representative.subtitle.ifBlank {
                                    resolveEntryDisplayTitle(representative, untitledFallback)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = if (hasFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = null,
                    tint = if (hasFavorite) colorScheme.primary else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Icon(
                    imageVector = VetraExtraIcons.ExpandMore,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier
                        .size(VetraIconSize.Action)
                        .rotate(if (reducedMotion) (if (isExpanded) 180f else 0f) else chevronRotation),
                )
            }
        }
    }
}

@Composable
internal fun VaultExpandedStackChildrenContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = scheme.surfaceVariant.copy(alpha = 0.52f),
        border = BorderStroke(1.dp, scheme.outline.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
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
                    imageVector = Icons.Default.Favorite,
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
