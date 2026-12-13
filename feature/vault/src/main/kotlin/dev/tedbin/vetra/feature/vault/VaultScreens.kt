package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryKind
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VaultListScreen(
    state: VaultListUiState,
    onEvent: (VaultListEvent) -> Unit,
    onEntryClick: (String) -> Unit,
    onCreateEntryClick: () -> Unit,
    onUpgradeKdbx3Click: () -> Unit,
    onLockClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    isScreenRecordingActive: Boolean = false,
    onCopySensitive: (label: String, secret: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var showGroupSheet by remember { mutableStateOf(false) }
    var selectedUuids by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchMoveDialog by remember { mutableStateOf(false) }
    var showBatchTagDialog by remember { mutableStateOf(false) }
    var batchTagInput by remember { mutableStateOf("") }
    val copiedMsg = stringResource(R.string.vault_copied_snackbar)
    val activeGroupName = state.groups.firstOrNull { it.uuid == state.selectedGroupUuid }?.name

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (selectedUuids.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.vault_selected_count, selectedUuids.size),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            IconButton(onClick = { selectedUuids = emptySet() }) {
                                Icon(VetraIcons.Close, contentDescription = stringResource(R.string.group_cancel))
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { showBatchMoveDialog = true }) {
                                Text(stringResource(R.string.vault_batch_move))
                            }
                            TextButton(onClick = {
                                batchTagInput = ""
                                showBatchTagDialog = true
                            }) { Text(stringResource(R.string.vault_batch_tag)) }
                            TextButton(onClick = {
                                onEvent(VaultListEvent.BatchDeleteEntries(selectedUuids.toList(), state.isRecycleBinSelected))
                                selectedUuids = emptySet()
                            }) { Text(stringResource(R.string.vault_batch_delete)) }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = activeGroupName ?: stringResource(
                                if (state.isReadOnlyLegacyKdbx3) R.string.vault_title_readonly else R.string.vault_title,
                            ),
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                        VetraStatusPill(text = "${state.entries.size}")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(onClick = { showGroupSheet = true }) {
                            Icon(
                                imageVector = VetraIcons.Folder,
                                contentDescription = stringResource(R.string.vault_groups_button),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        FilledTonalIconButton(onClick = onLockClick) {
                            Icon(
                                imageVector = VetraIcons.Vault,
                                contentDescription = stringResource(R.string.vault_lock_button),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            if (state.isLegacyKdbx3 || state.isReadOnlyLegacyKdbx3) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.vault_upgrade_kdbx3_hint),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        Button(onClick = onUpgradeKdbx3Click) {
                            Text(stringResource(R.string.vault_upgrade_kdbx3_action))
                        }
                    }
                }
            }

            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { onEvent(VaultListEvent.SearchQueryChanged(it)) },
                placeholder = { Text(stringResource(R.string.vault_search_hint)) },
                leadingIcon = { Icon(VetraIcons.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                trailingIcon = if (state.searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { onEvent(VaultListEvent.SearchQueryChanged("")) }) {
                            Icon(VetraIcons.Close, contentDescription = stringResource(R.string.vault_clear_search), modifier = Modifier.size(18.dp))
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedBorderColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.favoritesOnly,
                    onClick = { onEvent(VaultListEvent.ToggleFavoritesOnly(!state.favoritesOnly)) },
                    leadingIcon = { Icon(VetraIcons.Star, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(stringResource(R.string.vault_filter_favorites)) },
                )
                listOf(
                    null to R.string.vault_filter_all,
                    EntryKind.Login to R.string.vault_kind_login,
                    EntryKind.Passkey to R.string.vault_kind_passkey,
                    EntryKind.TotpOnly to R.string.vault_kind_totp,
                    EntryKind.BankCard to R.string.vault_kind_card,
                    EntryKind.IdentityDoc to R.string.vault_kind_identity,
                    EntryKind.SecureNote to R.string.vault_kind_note,
                    EntryKind.SteamGuard to R.string.vault_kind_steam,
                ).forEach { (kind, resId) ->
                    FilterChip(
                        selected = state.selectedKind == kind,
                        onClick = { onEvent(VaultListEvent.SelectKind(kind)) },
                        label = { Text(stringResource(resId)) },
                    )
                }
            }

            if (!state.isReadOnlyLegacyKdbx3 && state.isRecycleBinSelected && state.entries.isNotEmpty()) {
                OutlinedButton(
                    enabled = !state.isBusy,
                    onClick = { onEvent(VaultListEvent.EmptyRecycleBin) },
                ) { Text(stringResource(R.string.vault_empty_recycle_bin)) }
            }

            state.statusMessage?.let { msg ->
                Text(text = msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            state.errorMessage?.let { err ->
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            if (state.entries.isEmpty()) {
                VetraEmptyStateCard(
                    icon = VetraIcons.Vault,
                    title = stringResource(R.string.vault_title),
                    subtitle = stringResource(R.string.vault_empty_entries),
                    actionLabel = if (!state.isReadOnlyLegacyKdbx3) stringResource(R.string.edit_new_entry) else null,
                    onActionClick = if (!state.isReadOnlyLegacyKdbx3) onCreateEntryClick else null,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(state.entries, key = { _, item -> item.uuid }) { idx, entry ->
                        val isSelected = entry.uuid in selectedUuids
                        VaultEntryRow(
                            entry = entry,
                            index = idx,
                            totalCount = state.entries.size,
                            otpCode = state.otpByEntryUuid[entry.uuid]?.code,
                            isScreenRecordingActive = isScreenRecordingActive,
                            isSelected = isSelected,
                            isRecycleBin = state.isRecycleBinSelected,
                            isReadOnly = state.isReadOnlyLegacyKdbx3,
                            onClick = {
                                if (selectedUuids.isNotEmpty()) {
                                    selectedUuids = if (isSelected) selectedUuids - entry.uuid else selectedUuids + entry.uuid
                                } else {
                                    onEntryClick(entry.uuid)
                                }
                            },
                            onLongClick = {
                                if (!state.isReadOnlyLegacyKdbx3) {
                                    haptics.longPress()
                                    selectedUuids = if (isSelected) selectedUuids - entry.uuid else selectedUuids + entry.uuid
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
                                            coroutineScope.launch { snackbarHostState.showSnackbar(copiedMsg) }
                                        },
                                    ),
                                )
                            },
                            onRestoreClick = { onEvent(VaultListEvent.RestoreEntry(entry.uuid)) },
                        )
                    }
                    item { Spacer(modifier = Modifier.navigationBarsPadding().height(104.dp)) }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 96.dp, start = 16.dp, end = 16.dp),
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
            onDismiss = { showGroupSheet = false },
        )
    }

    if (showBatchMoveDialog) {
        AlertDialog(
            onDismissRequest = { showBatchMoveDialog = false },
            title = { Text(stringResource(R.string.vault_batch_move)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.groups.filter { !it.isRecycleBin }.forEach { grp ->
                        OutlinedButton(
                            onClick = {
                                onEvent(VaultListEvent.BatchMoveEntries(selectedUuids.toList(), grp.uuid))
                                selectedUuids = emptySet()
                                showBatchMoveDialog = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(grp.name) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBatchMoveDialog = false }) { Text(stringResource(R.string.group_cancel)) }
            },
        )
    }

    if (showBatchTagDialog) {
        AlertDialog(
            onDismissRequest = { showBatchTagDialog = false },
            title = { Text(stringResource(R.string.vault_batch_tag)) },
            text = {
                OutlinedTextField(
                    value = batchTagInput,
                    onValueChange = { batchTagInput = it },
                    label = { Text(stringResource(R.string.group_tag_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = batchTagInput.isNotBlank(),
                    onClick = {
                        onEvent(VaultListEvent.BatchAddTag(selectedUuids.toList(), batchTagInput.trim()))
                        selectedUuids = emptySet()
                        showBatchTagDialog = false
                    },
                ) { Text(stringResource(R.string.group_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchTagDialog = false }) { Text(stringResource(R.string.group_cancel)) }
            },
        )
    }
}
