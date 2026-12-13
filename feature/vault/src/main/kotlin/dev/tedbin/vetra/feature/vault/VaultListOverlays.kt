package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import java.net.URI

@Composable
internal fun VaultBatchDialogs(
    showBatchMoveDialog: Boolean,
    showBatchTagDialog: Boolean,
    batchTagInput: String,
    onBatchTagInputChange: (String) -> Unit,
    groups: List<GroupSummary>,
    selectedUuids: Set<String>,
    onMoveToGroup: (groupUuid: String) -> Unit,
    onAddTag: (tag: String) -> Unit,
    onDismissMove: () -> Unit,
    onDismissTag: () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    if (showBatchMoveDialog) {
        VetraDialog(
            onDismissRequest = onDismissMove,
            title = stringResource(R.string.vault_batch_move),
            icon = VetraExtraIcons.MoveFolder,
            confirmButton = {
                TextButton(onClick = onDismissMove) { Text(stringResource(R.string.group_cancel)) }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.filter { !it.isRecycleBin }.forEach { grp ->
                    OutlinedButton(
                        onClick = {
                            haptics.confirm()
                            onMoveToGroup(grp.uuid)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(grp.name) }
                }
            }
        }
    }

    if (showBatchTagDialog) {
        VetraDialog(
            onDismissRequest = onDismissTag,
            title = stringResource(R.string.vault_batch_tag),
            icon = VetraExtraIcons.Tag,
            confirmButton = {
                Button(
                    enabled = batchTagInput.isNotBlank() && selectedUuids.isNotEmpty(),
                    onClick = {
                        haptics.confirm()
                        onAddTag(batchTagInput.trim())
                    },
                ) { Text(stringResource(R.string.group_save)) }
            },
            dismissButton = {
                TextButton(onClick = onDismissTag) { Text(stringResource(R.string.group_cancel)) }
            },
        ) {
            OutlinedTextField(
                value = batchTagInput,
                onValueChange = onBatchTagInputChange,
                label = { Text(stringResource(R.string.group_tag_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun VaultEntryRowItem(
    entry: EntrySummary,
    index: Int,
    totalCount: Int,
    state: VaultListUiState,
    density: VaultListDensity,
    isScreenRecordingActive: Boolean,
    selectedUuids: Set<String>,
    onToggleSelection: (String) -> Unit,
    onEntryClick: (String) -> Unit,
    onEvent: (VaultListEvent) -> Unit,
    onRequestPermanentDelete: (EntrySummary) -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
    onCopiedSnackbar: () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    val isSelected = entry.uuid in selectedUuids
    VaultEntryRow(
        entry = entry,
        index = index,
        totalCount = totalCount,
        otpSnapshot = state.otpByEntryUuid[entry.uuid],
        nextOtpCode = state.nextOtpByEntryUuid[entry.uuid]?.code,
        density = density,
        isScreenRecordingActive = isScreenRecordingActive,
        isSelected = isSelected,
        isMultiSelectActive = selectedUuids.isNotEmpty(),
        isRecycleBin = state.isRecycleBinSelected,
        isReadOnly = state.isReadOnlyLegacyKdbx3,
        onClick = {
            if (selectedUuids.isNotEmpty()) {
                onToggleSelection(entry.uuid)
            } else {
                onEntryClick(entry.uuid)
            }
        },
        onLongClick = {
            if (!state.isReadOnlyLegacyKdbx3) {
                haptics.longPress()
                onToggleSelection(entry.uuid)
            }
        },
        onQuickCopy = {
            onEvent(
                VaultListEvent.QuickCopyPassword(
                    entryUuid = entry.uuid,
                    entryTitle = entry.title,
                    onSecretReady = { label, secret ->
                        haptics.confirm()
                        onCopySensitive(label, secret)
                        onCopiedSnackbar()
                    },
                ),
            )
        },
        onToggleFavorite = { onEvent(VaultListEvent.ToggleFavorite(entry.uuid)) },
        onSwipeDelete = {
            if (state.isRecycleBinSelected) {
                onRequestPermanentDelete(entry)
            } else {
                onEvent(VaultListEvent.SwipeTrashEntry(entry.uuid, entry.title))
            }
        },
        onRestoreClick = { onEvent(VaultListEvent.RestoreEntry(entry.uuid)) },
    )
}

internal fun extractEntryDomain(entry: EntrySummary): String {
    val firstUrl = entry.urls.firstOrNull { it.isNotBlank() } ?: return entry.title
    val normalized = if ("://" in firstUrl) firstUrl else "https://$firstUrl"
    return runCatching { URI(normalized).host?.removePrefix("www.") }.getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: entry.title
}

@Composable
internal fun VaultFilterChipsSection(
    state: VaultListUiState,
    onEvent: (VaultListEvent) -> Unit,
) {
    val haptics = rememberVetraHaptics()
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = state.favoritesOnly,
            onClick = {
                haptics.segmentTick()
                onEvent(VaultListEvent.ToggleFavoritesOnly(!state.favoritesOnly))
            },
            label = { Text(stringResource(R.string.vault_filter_favorites)) },
        )
        listOf(
            null to R.string.vault_filter_all,
            EntryKind.Login to R.string.vault_kind_login,
            EntryKind.BankCard to R.string.vault_kind_card,
            EntryKind.IdentityDoc to R.string.vault_kind_identity,
            EntryKind.SecureNote to R.string.vault_kind_note,
            EntryKind.TotpOnly to R.string.vault_kind_totp,
            EntryKind.SteamGuard to R.string.vault_kind_steam,
        ).forEach { (kind, resId) ->
            FilterChip(
                selected = state.selectedKind == kind,
                onClick = {
                    haptics.segmentTick()
                    onEvent(VaultListEvent.SelectKind(kind))
                },
                label = { Text(stringResource(resId)) },
            )
        }
    }

    if (state.availableTags.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.selectedTag == null,
                onClick = {
                    haptics.segmentTick()
                    onEvent(VaultListEvent.SelectTag(null))
                },
                leadingIcon = { Icon(VetraExtraIcons.Tag, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text(stringResource(R.string.vault_tag_all)) },
            )
            state.availableTags.forEach { tag ->
                FilterChip(
                    selected = state.selectedTag.equals(tag, ignoreCase = true),
                    onClick = {
                        haptics.segmentTick()
                        onEvent(VaultListEvent.SelectTag(if (state.selectedTag == tag) null else tag))
                    },
                    label = { Text("#$tag") },
                )
            }
        }
    }
}
