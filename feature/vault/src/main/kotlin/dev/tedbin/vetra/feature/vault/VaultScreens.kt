package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary

@Composable
fun VaultListScreen(
    state: VaultListUiState,
    onEvent: (VaultListEvent) -> Unit,
    onEntryClick: (String) -> Unit,
    onCreateEntryClick: () -> Unit,
    onUpgradeKdbx3Click: () -> Unit,
    onLockClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCreateGroupDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (state.isReadOnlyLegacyKdbx3) "Vault (KDBX 3.1 Read-Only)" else "Vault",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenSettingsClick) { Text("Settings") }
                OutlinedButton(onClick = onLockClick) { Text("Lock") }
            }
        }

        if (state.isReadOnlyLegacyKdbx3) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Legacy KDBX 3.1 is read-only.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = onUpgradeKdbx3Click) {
                        Text("Upgrade to KDBX 4.1")
                    }
                }
            }
        }

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = { onEvent(VaultListEvent.SearchQueryChanged(it)) },
            label = { Text("Search (Title, URL, 中文 / Pinyin)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.selectedGroupUuid == null,
                onClick = { onEvent(VaultListEvent.SelectGroup(null)) },
                label = { Text("All Groups") },
            )
            state.groups.forEach { group ->
                FilterChip(
                    selected = state.selectedGroupUuid == group.uuid,
                    onClick = { onEvent(VaultListEvent.SelectGroup(group.uuid)) },
                    label = { Text("${group.name} (${group.entryCount})") },
                )
            }
            if (!state.isReadOnlyLegacyKdbx3) {
                OutlinedButton(
                    enabled = !state.isBusy,
                    onClick = { showCreateGroupDialog = true },
                ) {
                    Text("+ Group")
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.favoritesOnly,
                onClick = { onEvent(VaultListEvent.ToggleFavoritesOnly(!state.favoritesOnly)) },
                label = { Text("Favorites") },
            )
            listOf(
                null to "All Types",
                EntryKind.Login to "Login",
                EntryKind.Passkey to "Passkey",
                EntryKind.TotpOnly to "TOTP",
                EntryKind.BankCard to "Card",
                EntryKind.IdentityDoc to "Identity",
                EntryKind.SecureNote to "Note",
                EntryKind.SteamGuard to "Steam",
            ).forEach { (kind, label) ->
                FilterChip(
                    selected = state.selectedKind == kind,
                    onClick = { onEvent(VaultListEvent.SelectKind(kind)) },
                    label = { Text(label) },
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!state.isReadOnlyLegacyKdbx3 && !state.isRecycleBinSelected) {
                Button(enabled = !state.isBusy, onClick = onCreateEntryClick) {
                    Text("Add Entry")
                }
            }
            if (!state.isReadOnlyLegacyKdbx3 && state.isRecycleBinSelected && state.entries.isNotEmpty()) {
                OutlinedButton(
                    enabled = !state.isBusy,
                    onClick = { onEvent(VaultListEvent.EmptyRecycleBin) },
                ) {
                    Text("Empty Recycle Bin")
                }
            }
            val selectedGroup = state.groups.firstOrNull { it.uuid == state.selectedGroupUuid }
            if (!state.isReadOnlyLegacyKdbx3 &&
                selectedGroup != null &&
                !selectedGroup.isRecycleBin &&
                selectedGroup.parentUuid != null &&
                selectedGroup.entryCount == 0
            ) {
                OutlinedButton(
                    enabled = !state.isBusy,
                    onClick = { onEvent(VaultListEvent.DeleteGroup(selectedGroup.uuid)) },
                ) {
                    Text("Delete Group")
                }
            }
        }

        state.statusMessage?.let { msg ->
            Text(text = msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        state.errorMessage?.let { err ->
            Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        if (state.entries.isEmpty()) {
            Text(
                text = if (state.searchQuery.isNotBlank()) {
                    "No matching entries found."
                } else if (state.isRecycleBinSelected) {
                    "Recycle bin is empty."
                } else {
                    "No entries yet. Tap Add Entry to create your first credential."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.entries, key = { it.uuid }) { entry ->
                    VaultEntryRow(
                        entry = entry,
                        otpCode = state.otpByEntryUuid[entry.uuid]?.code,
                        isRecycleBin = state.isRecycleBinSelected,
                        isReadOnly = state.isReadOnlyLegacyKdbx3,
                        onClick = { onEntryClick(entry.uuid) },
                        onRestoreClick = { onEvent(VaultListEvent.RestoreEntry(entry.uuid)) },
                    )
                }
            }
        }
    }

    if (showCreateGroupDialog) {
        var newGroupName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateGroupDialog = false },
            title = { Text("New Group") },
            text = {
                OutlinedTextField(
                    value = newGroupName,
                    onValueChange = { newGroupName = it },
                    label = { Text("Group Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = newGroupName.isNotBlank(),
                    onClick = {
                        onEvent(VaultListEvent.CreateGroup(newGroupName.trim()))
                        showCreateGroupDialog = false
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateGroupDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun VaultEntryRow(
    entry: EntrySummary,
    otpCode: String?,
    isRecycleBin: Boolean,
    isReadOnly: Boolean,
    onClick: () -> Unit,
    onRestoreClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (entry.isFavorite) "★ ${entry.title}" else entry.title,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = entry.kind.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (entry.subtitle.isNotBlank()) {
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (otpCode != null) {
                    Text(
                        text = "OTP: $otpCode",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (entry.hasPasskey) {
                    Text("Passkey", style = MaterialTheme.typography.labelSmall)
                }
                if (entry.hasAttachments) {
                    Text("Attachment", style = MaterialTheme.typography.labelSmall)
                }
            }
            if (isRecycleBin && !isReadOnly) {
                OutlinedButton(onClick = onRestoreClick) { Text("Restore") }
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
