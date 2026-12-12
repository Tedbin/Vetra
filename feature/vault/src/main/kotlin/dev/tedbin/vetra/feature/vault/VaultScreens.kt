package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.iconloader.KeePassBuiltinIcons
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import kotlinx.coroutines.launch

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

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (selectedUuids.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.vault_selected_count, selectedUuids.size),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            TextButton(onClick = { selectedUuids = emptySet() }) {
                                Text(stringResource(R.string.group_cancel))
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (state.isReadOnlyLegacyKdbx3) R.string.vault_title_readonly else R.string.vault_title,
                        ),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showGroupSheet = true }) {
                            val activeGrp = state.groups.firstOrNull { it.uuid == state.selectedGroupUuid }?.name
                            Text(activeGrp ?: stringResource(R.string.vault_groups_button))
                        }
                        OutlinedButton(onClick = onLockClick) {
                            Text(stringResource(R.string.vault_lock_button))
                        }
                    }
                }
            }

            if (state.isReadOnlyLegacyKdbx3) {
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
                leadingIcon = { Icon(VetraIcons.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.favoritesOnly,
                    onClick = { onEvent(VaultListEvent.ToggleFavoritesOnly(!state.favoritesOnly)) },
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
                Text(
                    text = stringResource(R.string.vault_empty_entries),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.entries, key = { it.uuid }) { entry ->
                        val isSelected = entry.uuid in selectedUuids
                        VaultEntryRow(
                            entry = entry,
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
                    item { Spacer(modifier = Modifier.height(84.dp)) }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp),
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultEntryRow(
    entry: EntrySummary,
    otpCode: String?,
    isScreenRecordingActive: Boolean,
    isSelected: Boolean,
    isRecycleBin: Boolean,
    isReadOnly: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onQuickCopy: () -> Unit,
    onRestoreClick: () -> Unit,
) {
    val iconGlyph = remember(entry.iconKey) {
        entry.iconKey?.toIntOrNull()?.let { KeePassBuiltinIcons.findById(it)?.glyph }
            ?: entry.title.firstOrNull()?.uppercaseChar()?.toString()
            ?: "🔑"
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(text = iconGlyph, style = MaterialTheme.typography.titleMedium)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (entry.isFavorite) "★ ${entry.title}" else entry.title,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (entry.subtitle.isNotBlank()) {
                    Text(
                        text = entry.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (otpCode != null) {
                        Text(
                            text = if (isScreenRecordingActive) "••••••" else otpCode,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (entry.hasPasskey) Text("Passkey", style = MaterialTheme.typography.labelSmall)
                    if (entry.hasAttachments) Text("📎", style = MaterialTheme.typography.labelSmall)
                }
            }
            if (isRecycleBin && !isReadOnly) {
                OutlinedButton(onClick = onRestoreClick) { Text(stringResource(R.string.vault_restore)) }
            } else if (entry.kind == EntryKind.Login) {
                OutlinedButton(onClick = onQuickCopy) { Text(stringResource(R.string.vault_copy_password)) }
            }
        }
    }
}

/**
 * Adaptive single-pane / two-pane layout for phones vs. foldables & tablets (>= 840dp).
 */
@Composable
fun VaultAdaptivePaneLayout(
    hasDetail: Boolean,
    listPane: @Composable (isTwoPane: Boolean) -> Unit,
    detailPane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTwoPane = maxWidth >= 840.dp
        if (isTwoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(0.42f).fillMaxHeight()) { listPane(true) }
                VerticalDivider(modifier = Modifier.fillMaxHeight().padding(vertical = 8.dp))
                Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) { detailPane() }
            }
        } else if (hasDetail) {
            detailPane()
        } else {
            listPane(false)
        }
    }
}
