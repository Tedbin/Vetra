package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassCard
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.model.EntrySummary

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

@Composable
internal fun VaultListModalOverlays(
    showSortSheet: Boolean,
    showGroupSheet: Boolean,
    sortOrder: VaultSortOrder,
    groupMode: VaultGroupMode,
    listDensity: VaultListDensity,
    state: VaultListUiState,
    showBatchMoveDialog: Boolean,
    showBatchTagDialog: Boolean,
    batchTagInput: String,
    selectedUuids: Set<String>,
    showEmptyBinDialog: Boolean,
    recycleBinItemCount: Int,
    pendingPermanentDeleteEntry: EntrySummary?,
    showBatchDeleteDialog: Boolean,
    isScreenRecordingActive: Boolean,
    onSelectSortOrder: (VaultSortOrder) -> Unit,
    onSelectGroupMode: (VaultGroupMode) -> Unit,
    onSelectDensity: (VaultListDensity) -> Unit,
    onDismissSortSheet: () -> Unit,
    onDismissGroupSheet: () -> Unit,
    onBatchTagInputChange: (String) -> Unit,
    onMoveToGroup: (String) -> Unit,
    onAddTag: (String) -> Unit,
    onDismissMove: () -> Unit,
    onDismissTag: () -> Unit,
    onEvent: (VaultListEvent) -> Unit,
    onDismissEmptyBin: () -> Unit,
    onDismissPermanentDelete: () -> Unit,
    onDismissBatchDelete: () -> Unit,
    stackMode: VaultStackMode = VaultStackMode.AUTO,
    cardContentMode: VaultCardContentMode = VaultCardContentMode.SHOW_ALL,
    onSelectStackMode: (VaultStackMode) -> Unit = {},
    onSelectCardContentMode: (VaultCardContentMode) -> Unit = {},
) {
    if (showSortSheet) {
        PasswordDisplayOptionsSheet(
            sortOrder = sortOrder,
            groupMode = groupMode,
            density = listDensity,
            stackMode = stackMode,
            cardContentMode = cardContentMode,
            availableTags = state.availableTags,
            selectedTag = state.selectedTag,
            onSelectTag = { onEvent(VaultListEvent.SelectTag(it)) },
            onSelectSortOrder = onSelectSortOrder,
            onSelectGroupMode = onSelectGroupMode,
            onSelectDensity = onSelectDensity,
            onSelectStackMode = onSelectStackMode,
            onSelectCardContentMode = onSelectCardContentMode,
            onDismiss = onDismissSortSheet,
        )
    }

    if (showGroupSheet) {
        GroupTreeSheet(
            groups = state.groups,
            selectedGroupUuid = state.selectedGroupUuid,
            isReadOnly = state.isReadOnlyLegacyKdbx3,
            onSelectGroup = { onEvent(VaultListEvent.SelectGroup(it)) },
            onCreateGroup = { name, parent -> onEvent(VaultListEvent.CreateGroup(name, parent)) },
            onRenameGroup = { uuid, newName -> onEvent(VaultListEvent.RenameGroup(uuid, newName)) },
            onDeleteGroup = { uuid -> onEvent(VaultListEvent.DeleteGroup(uuid)) },
            onDismiss = onDismissGroupSheet,
        )
    }

    VaultBatchDialogs(
        showBatchMoveDialog = showBatchMoveDialog,
        showBatchTagDialog = showBatchTagDialog,
        batchTagInput = batchTagInput,
        onBatchTagInputChange = onBatchTagInputChange,
        groups = state.groups,
        selectedUuids = selectedUuids,
        onMoveToGroup = onMoveToGroup,
        onAddTag = onAddTag,
        onDismissMove = onDismissMove,
        onDismissTag = onDismissTag,
    )

    VaultListDeleteOverlays(
        showEmptyBinDialog = showEmptyBinDialog,
        recycleBinItemCount = recycleBinItemCount,
        pendingPermanentDeleteEntry = pendingPermanentDeleteEntry,
        showBatchDeleteDialog = showBatchDeleteDialog,
        selectedUuids = selectedUuids,
        state = state,
        isScreenRecordingActive = isScreenRecordingActive,
        onEvent = onEvent,
        onDismissEmptyBin = onDismissEmptyBin,
        onDismissPermanentDelete = onDismissPermanentDelete,
        onDismissBatchDelete = onDismissBatchDelete,
    )
}

/**
 * Backward-compatible alias delegating to [PasswordDisplayOptionsSheet].
 */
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
    stackMode: VaultStackMode = VaultStackMode.AUTO,
    cardContentMode: VaultCardContentMode = VaultCardContentMode.SHOW_ALL,
    onSelectStackMode: (VaultStackMode) -> Unit = {},
    onSelectCardContentMode: (VaultCardContentMode) -> Unit = {},
) {
    PasswordDisplayOptionsSheet(
        sortOrder = sortOrder,
        groupMode = groupMode,
        density = density,
        stackMode = stackMode,
        cardContentMode = cardContentMode,
        availableTags = availableTags,
        selectedTag = selectedTag,
        onSelectSortOrder = onSelectSortOrder,
        onSelectGroupMode = onSelectGroupMode,
        onSelectDensity = onSelectDensity,
        onSelectStackMode = onSelectStackMode,
        onSelectCardContentMode = onSelectCardContentMode,
        onSelectTag = onSelectTag,
        onDismiss = onDismiss,
    )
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
                    Icon(VetraIcons.Close, contentDescription = stringResource(R.string.vault_batch_clear), modifier = Modifier.size(20.dp))
                }
                VetraStatusPill(
                    text = stringResource(R.string.vault_selected_count, selectedCount),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onFavoriteClick) {
                    Icon(VetraIcons.Star, contentDescription = stringResource(R.string.vault_batch_favorite), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onMoveClick) {
                    Icon(VetraExtraIcons.MoveFolder, contentDescription = stringResource(R.string.vault_batch_move), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onTagClick) {
                    Icon(VetraExtraIcons.Tag, contentDescription = stringResource(R.string.vault_batch_tag), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onDeleteClick) {
                    Icon(VetraActionIcons.Delete, contentDescription = stringResource(R.string.vault_batch_delete), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
