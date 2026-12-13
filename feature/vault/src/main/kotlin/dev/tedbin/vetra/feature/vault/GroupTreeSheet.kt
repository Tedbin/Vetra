package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.model.GroupSummary

/**
 * Nested group tree management sheet supporting selection, creation, renaming, and deletion
 * alongside an explicit Recycle Bin entry.
 */
@Composable
fun GroupTreeSheet(
    groups: List<GroupSummary>,
    selectedGroupUuid: String?,
    isReadOnly: Boolean,
    onSelectGroup: (String?) -> Unit,
    onCreateGroup: (name: String, parentUuid: String?) -> Unit,
    onRenameGroup: (groupUuid: String, newName: String) -> Unit,
    onDeleteGroup: (groupUuid: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingGroup by remember { mutableStateOf<GroupSummary?>(null) }
    var nameInput by remember { mutableStateOf("") }

    val childrenByParent = remember(groups) {
        groups.groupBy { it.parentUuid }
    }
    val orderedTree = remember(groups) {
        val result = mutableListOf<Pair<GroupSummary, Int>>()
        val visited = HashSet<String>()
        fun dfs(parentId: String?, depth: Int) {
            childrenByParent[parentId].orEmpty()
                .sortedWith(compareBy<GroupSummary> { it.isRecycleBin }.thenBy { it.name.lowercase() })
                .forEach { grp ->
                    if (visited.add(grp.uuid)) {
                        result += grp to depth
                        dfs(grp.uuid, (depth + 1).coerceAtMost(4))
                    }
                }
        }
        dfs(null, 0)
        groups.forEach { grp ->
            if (visited.add(grp.uuid)) result += grp to 0
        }
        result
    }

    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.group_sheet_title), style = MaterialTheme.typography.titleLarge)
                if (!isReadOnly) {
                    OutlinedButton(
                        onClick = {
                            nameInput = ""
                            showCreateDialog = true
                        },
                    ) {
                        Text(stringResource(R.string.group_new_group))
                    }
                }
            }

            Surface(
                color = if (selectedGroupUuid == null) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onSelectGroup(null)
                        onDismiss()
                    },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(VetraIcons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.group_all_items), style = MaterialTheme.typography.titleSmall)
                }
            }

            orderedTree.forEach { (group, depth) ->
                val isSelected = selectedGroupUuid == group.uuid
                Surface(
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = (depth * 14).dp)
                        .clickable {
                            onSelectGroup(group.uuid)
                            onDismiss()
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (group.isRecycleBin) VetraActionIcons.Delete else VetraIcons.Folder,
                                contentDescription = null,
                                tint = if (group.isRecycleBin) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "${group.name} (${group.entryCount})",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        if (!isReadOnly && !group.isRecycleBin && group.parentUuid != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        nameInput = group.name
                                        renamingGroup = group
                                    },
                                ) {
                                    Text(stringResource(R.string.group_rename))
                                }
                                TextButton(onClick = { onDeleteGroup(group.uuid) }) {
                                    Text(stringResource(R.string.group_delete))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showCreateDialog) {
        VetraDialog(
            onDismissRequest = { showCreateDialog = false },
            title = stringResource(R.string.group_new_group),
            icon = VetraIcons.Folder,
            confirmButton = {
                Button(
                    enabled = nameInput.isNotBlank(),
                    onClick = {
                        onCreateGroup(nameInput.trim(), selectedGroupUuid)
                        showCreateDialog = false
                    },
                ) {
                    Text(stringResource(R.string.group_create))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text(stringResource(R.string.group_cancel))
                }
            },
        ) {
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                label = { Text(stringResource(R.string.group_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    renamingGroup?.let { target ->
        VetraDialog(
            onDismissRequest = { renamingGroup = null },
            title = stringResource(R.string.group_rename),
            icon = VetraIcons.Folder,
            confirmButton = {
                Button(
                    enabled = nameInput.isNotBlank(),
                    onClick = {
                        onRenameGroup(target.uuid, nameInput.trim())
                        renamingGroup = null
                    },
                ) {
                    Text(stringResource(R.string.group_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingGroup = null }) {
                    Text(stringResource(R.string.group_cancel))
                }
            },
        ) {
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                label = { Text(stringResource(R.string.group_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
