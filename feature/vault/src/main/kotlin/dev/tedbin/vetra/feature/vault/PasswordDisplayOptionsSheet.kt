package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntrySummary

enum class VaultCardContentMode {
    SHOW_ALL,
    TITLE_USERNAME,
    TITLE_ONLY,
}

enum class VaultStackMode {
    AUTO,
    ALWAYS_EXPANDED,
}

internal enum class VaultQuickFacetFilter {
    NONE,
    TWO_FA,
    ATTACHMENTS,
    UNCATEGORIZED,
}

internal val LocalVaultCardContentMode = compositionLocalOf { VaultCardContentMode.SHOW_ALL }

internal fun filterEntriesByQuickFacet(
    entries: List<EntrySummary>,
    facet: VaultQuickFacetFilter,
): List<EntrySummary> = when (facet) {
    VaultQuickFacetFilter.NONE -> entries
    VaultQuickFacetFilter.TWO_FA -> entries.filter { it.hasTotp }
    VaultQuickFacetFilter.ATTACHMENTS -> entries.filter { it.hasAttachments }
    VaultQuickFacetFilter.UNCATEGORIZED -> entries.filter { it.tags.isEmpty() }
}

/**
 * Monica `PasswordDisplayOptionsSheet`: Stack Mode, Group Mode, Card Content Mode,
 * Sort Order, Density, and Tag filtering.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasswordDisplayOptionsSheet(
    sortOrder: VaultSortOrder,
    groupMode: VaultGroupMode,
    density: VaultListDensity,
    stackMode: VaultStackMode = VaultStackMode.AUTO,
    cardContentMode: VaultCardContentMode = VaultCardContentMode.SHOW_ALL,
    availableTags: List<String> = emptyList(),
    selectedTag: String? = null,
    onSelectSortOrder: (VaultSortOrder) -> Unit,
    onSelectGroupMode: (VaultGroupMode) -> Unit,
    onSelectDensity: (VaultListDensity) -> Unit,
    onSelectStackMode: (VaultStackMode) -> Unit = {},
    onSelectCardContentMode: (VaultCardContentMode) -> Unit = {},
    onSelectTag: (String?) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.vault_display_options_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )

            Text(
                text = stringResource(R.string.vault_stack_mode_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = stackMode == VaultStackMode.AUTO,
                    onClick = { haptics.segmentTick(); onSelectStackMode(VaultStackMode.AUTO) },
                    label = { Text(stringResource(R.string.vault_stack_mode_auto)) },
                )
                FilterChip(
                    selected = stackMode == VaultStackMode.ALWAYS_EXPANDED,
                    onClick = { haptics.segmentTick(); onSelectStackMode(VaultStackMode.ALWAYS_EXPANDED) },
                    label = { Text(stringResource(R.string.vault_stack_mode_expanded)) },
                )
            }

            Text(
                text = stringResource(R.string.vault_group_by_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = groupMode == VaultGroupMode.NONE,
                    onClick = { haptics.segmentTick(); onSelectGroupMode(VaultGroupMode.NONE) },
                    label = { Text(stringResource(R.string.vault_group_none)) },
                )
                FilterChip(
                    selected = groupMode == VaultGroupMode.BY_KIND,
                    onClick = { haptics.segmentTick(); onSelectGroupMode(VaultGroupMode.BY_KIND) },
                    label = { Text(stringResource(R.string.vault_group_by_kind)) },
                )
            }

            Text(
                text = stringResource(R.string.vault_card_content_mode_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    VaultCardContentMode.SHOW_ALL to R.string.vault_card_content_show_all,
                    VaultCardContentMode.TITLE_USERNAME to R.string.vault_card_content_title_username,
                    VaultCardContentMode.TITLE_ONLY to R.string.vault_card_content_title_only,
                ).forEach { (mode, labelRes) ->
                    FilterChip(
                        selected = cardContentMode == mode,
                        onClick = { haptics.segmentTick(); onSelectCardContentMode(mode) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }

            Text(
                text = stringResource(R.string.vault_sort_order_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    VaultSortOrder.TITLE_ASC to R.string.vault_sort_title_asc,
                    VaultSortOrder.TITLE_DESC to R.string.vault_sort_title_desc,
                    VaultSortOrder.MODIFIED_NEWEST to R.string.vault_sort_modified_newest,
                    VaultSortOrder.MODIFIED_OLDEST to R.string.vault_sort_modified_oldest,
                    VaultSortOrder.DOMAIN to R.string.vault_sort_domain,
                ).forEach { (order, labelRes) ->
                    FilterChip(
                        selected = sortOrder == order,
                        onClick = { haptics.segmentTick(); onSelectSortOrder(order) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }

            Text(
                text = stringResource(R.string.vault_density_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = density == VaultListDensity.COMFORTABLE,
                    onClick = { haptics.segmentTick(); onSelectDensity(VaultListDensity.COMFORTABLE) },
                    label = { Text(stringResource(R.string.vault_density_comfortable)) },
                )
                FilterChip(
                    selected = density == VaultListDensity.COMPACT,
                    onClick = { haptics.segmentTick(); onSelectDensity(VaultListDensity.COMPACT) },
                    label = { Text(stringResource(R.string.vault_density_compact)) },
                )
            }

            if (availableTags.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.vault_tag_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VetraFilterPill(
                        label = stringResource(R.string.vault_tag_all),
                        selected = selectedTag == null,
                        onClick = { haptics.segmentTick(); onSelectTag(null) },
                    )
                    availableTags.forEach { tag ->
                        VetraFilterPill(
                            label = "#$tag",
                            selected = selectedTag.equals(tag, ignoreCase = true),
                            onClick = {
                                haptics.segmentTick()
                                onSelectTag(if (selectedTag.equals(tag, ignoreCase = true)) null else tag)
                            },
                        )
                    }
                }
            }

            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.group_done))
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun VaultExtraUrlCountBadge(extraCount: Int) {
    if (extraCount <= 0) return
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            text = "+$extraCount",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

@Composable
internal fun VaultTopBarOverflowMenuItems(
    onScanQrClick: (() -> Unit)?,
    onRecycleBinClick: (() -> Unit)?,
    onOpenDisplayOptions: () -> Unit,
    onToggleQuickCopy: () -> Unit,
    onLockClick: () -> Unit,
    dismiss: () -> Unit,
) {
    if (onScanQrClick != null) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.vault_menu_scan_qr)) },
            leadingIcon = { Icon(VetraIcons.QrCode, contentDescription = null, modifier = Modifier.size(VetraIconSize.Action)) },
            onClick = { dismiss(); onScanQrClick() },
        )
    }
    if (onRecycleBinClick != null) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.vault_menu_recycle_bin)) },
            leadingIcon = { Icon(VetraActionIcons.Delete, contentDescription = null, modifier = Modifier.size(VetraIconSize.Action)) },
            onClick = { dismiss(); onRecycleBinClick() },
        )
    }
    DropdownMenuItem(
        text = { Text(stringResource(R.string.vault_menu_display_options)) },
        leadingIcon = { Icon(VetraActionIcons.Tune, contentDescription = null, modifier = Modifier.size(VetraIconSize.Action)) },
        onClick = { dismiss(); onOpenDisplayOptions() },
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.vault_menu_toggle_quick_copy)) },
        leadingIcon = { Icon(VetraIcons.Copy, contentDescription = null, modifier = Modifier.size(VetraIconSize.Action)) },
        onClick = { onToggleQuickCopy(); dismiss() },
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.vault_lock_button)) },
        leadingIcon = { Icon(VetraIcons.Vault, contentDescription = null, modifier = Modifier.size(VetraIconSize.Action)) },
        onClick = { dismiss(); onLockClick() },
    )
}

@Composable
internal fun VaultBackToTopFab(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = modifier,
    ) {
        SmallFloatingActionButton(
            onClick = onClick,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = stringResource(R.string.vault_back_to_top),
            )
        }
    }
}
