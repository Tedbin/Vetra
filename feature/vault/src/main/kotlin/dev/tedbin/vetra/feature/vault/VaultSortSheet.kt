package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraGlassCard
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics

enum class VaultSortOrder {
    TITLE_ASC,
    TITLE_DESC,
    MODIFIED_NEWEST,
    MODIFIED_OLDEST,
    DOMAIN,
}

enum class VaultGroupMode {
    NONE,
    BY_KIND,
}

enum class VaultListDensity {
    COMFORTABLE,
    COMPACT,
}

/**
 * ModalBottomSheet for Vault list sorting, grouping, tag filtering, and density display controls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VaultSortSheet(
    sortOrder: VaultSortOrder,
    groupMode: VaultGroupMode,
    density: VaultListDensity,
    onSelectSortOrder: (VaultSortOrder) -> Unit,
    onSelectGroupMode: (VaultGroupMode) -> Unit,
    onSelectDensity: (VaultListDensity) -> Unit,
    onDismiss: () -> Unit,
    availableTags: List<String> = emptyList(),
    selectedTag: String? = null,
    onSelectTag: (String?) -> Unit = {},
) {
    val haptics = rememberVetraHaptics()
    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.vault_sort_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )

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
                        onClick = {
                            haptics.segmentTick()
                            onSelectSortOrder(order)
                        },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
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
                        onClick = {
                            haptics.segmentTick()
                            onSelectTag(null)
                        },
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

            Text(
                text = stringResource(R.string.vault_group_by_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = groupMode == VaultGroupMode.NONE,
                    onClick = {
                        haptics.segmentTick()
                        onSelectGroupMode(VaultGroupMode.NONE)
                    },
                    label = { Text(stringResource(R.string.vault_group_none)) },
                )
                FilterChip(
                    selected = groupMode == VaultGroupMode.BY_KIND,
                    onClick = {
                        haptics.segmentTick()
                        onSelectGroupMode(VaultGroupMode.BY_KIND)
                    },
                    label = { Text(stringResource(R.string.vault_group_by_kind)) },
                )
            }

            Text(
                text = stringResource(R.string.vault_density_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = density == VaultListDensity.COMFORTABLE,
                    onClick = {
                        haptics.segmentTick()
                        onSelectDensity(VaultListDensity.COMFORTABLE)
                    },
                    label = { Text(stringResource(R.string.vault_density_comfortable)) },
                )
                FilterChip(
                    selected = density == VaultListDensity.COMPACT,
                    onClick = {
                        haptics.segmentTick()
                        onSelectDensity(VaultListDensity.COMPACT)
                    },
                    label = { Text(stringResource(R.string.vault_density_compact)) },
                )
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.group_done))
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/**
 * Floating glass multi-select bottom action bar for Vault batch operations.
 */
@Composable
internal fun VaultMultiSelectFloatingBar(
    glassState: VetraGlassState,
    selectedCount: Int,
    onFavoriteClick: () -> Unit,
    onMoveClick: () -> Unit,
    onTagClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onClearClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VetraGlassCard(
        glassState = glassState,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(26.dp),
        contentPadding = 10.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = onClearClick) {
                    Icon(
                        imageVector = VetraIcons.Close,
                        contentDescription = stringResource(R.string.vault_batch_clear),
                        modifier = Modifier.size(20.dp),
                    )
                }
                VetraStatusPill(
                    text = stringResource(R.string.vault_selected_count, selectedCount),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onFavoriteClick) {
                    Icon(
                        imageVector = VetraIcons.Star,
                        contentDescription = stringResource(R.string.vault_batch_favorite),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onMoveClick) {
                    Icon(
                        imageVector = VetraExtraIcons.MoveFolder,
                        contentDescription = stringResource(R.string.vault_batch_move),
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onTagClick) {
                    Icon(
                        imageVector = VetraExtraIcons.Tag,
                        contentDescription = stringResource(R.string.vault_batch_tag),
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onDeleteClick) {
                    Icon(
                        imageVector = VetraActionIcons.Delete,
                        contentDescription = stringResource(R.string.vault_batch_delete),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * Right-edge fast alphabet index rail shown when entries are sorted alphabetically.
 */
@Composable
internal fun VaultAlphabetScrollbar(
    letters: List<Char>,
    onLetterSelected: (Char) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (letters.size < 2) return
    val haptics = rememberVetraHaptics()
    var containerHeightPx by remember { mutableIntStateOf(1) }
    var lastSelectedIdx by remember { mutableIntStateOf(-1) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
        modifier = modifier
            .onSizeChanged { containerHeightPx = it.height.coerceAtLeast(1) }
            .pointerInput(letters) {
                detectVerticalDragGestures(
                    onDragEnd = { lastSelectedIdx = -1 },
                    onDragCancel = { lastSelectedIdx = -1 },
                ) { change, _ ->
                    val fraction = (change.position.y / containerHeightPx.toFloat()).coerceIn(0f, 0.999f)
                    val idx = (fraction * letters.size).toInt().coerceIn(0, letters.lastIndex)
                    if (idx != lastSelectedIdx) {
                        lastSelectedIdx = idx
                        haptics.segmentTick()
                        onLetterSelected(letters[idx])
                    }
                }
            },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            letters.forEach { letter ->
                Box(
                    modifier = Modifier
                        .clickable {
                            haptics.segmentTick()
                            onLetterSelected(letter)
                        }
                        .padding(horizontal = 3.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = letter.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
