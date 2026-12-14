package dev.tedbin.vetra.feature.vault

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.model.GroupSummary

/**
 * Per-group KeePass 2.x policy toggles (`enableSearching`, `enableAutoType`,
 * and `VETRA_EXCLUDE_SECURITY_AUDIT`).
 */
data class GroupPolicyFlags(
    val excludeFromSearch: Boolean = false,
    val excludeFromAutofill: Boolean = false,
    val excludeFromSecurityAudit: Boolean = false,
)

data class GroupTreeActions(
    val onUpdateGroupPolicy: ((groupUuid: String, policy: GroupPolicyFlags) -> Unit)? = null,
    val onOpenRecycleBin: (() -> Unit)? = null,
)

val LocalGroupTreeActions = staticCompositionLocalOf { GroupTreeActions() }

fun GroupSummary.toGroupPolicyFlags(): GroupPolicyFlags = GroupPolicyFlags(
    excludeFromSearch = !enableSearching,
    excludeFromAutofill = !enableAutoType,
    excludeFromSecurityAudit = excludeFromSecurityAudit,
)

data class GroupTreeNode(
    val group: GroupSummary,
    val depth: Int,
    val hasChildren: Boolean,
    val isExpanded: Boolean,
)

/** Returns active entry total across non-recycle-bin groups (excludes trashed entries). */
fun computeActiveEntryTotal(groups: List<GroupSummary>): Int =
    groups.filter { !it.isRecycleBin }.sumOf { it.entryCount }

fun findRecycleBinGroup(groups: List<GroupSummary>): GroupSummary? =
    groups.firstOrNull { it.isRecycleBin }

/** Builds visible multi-level group tree excluding Recycle Bin, honoring collapsed parents. */
fun buildVisibleGroupTreeNodes(
    groups: List<GroupSummary>,
    collapsedGroupUuids: Set<String> = emptySet(),
): List<GroupTreeNode> {
    val active = groups.filter { !it.isRecycleBin }
    val childrenByParent = active.groupBy { it.parentUuid }
    val result = mutableListOf<GroupTreeNode>()
    val visited = HashSet<String>()

    fun dfs(parentId: String?, depth: Int) {
        childrenByParent[parentId].orEmpty().sortedBy { it.name.lowercase() }.forEach { grp ->
            if (visited.add(grp.uuid)) {
                val hasChildren = childrenByParent[grp.uuid].orEmpty().isNotEmpty()
                val isExpanded = grp.uuid !in collapsedGroupUuids
                result += GroupTreeNode(grp, depth, hasChildren, isExpanded)
                if (hasChildren && isExpanded) dfs(grp.uuid, (depth + 1).coerceAtMost(4))
            }
        }
    }
    val activeIds = active.map { it.uuid }.toSet()
    dfs(null, 0)
    active.forEach { grp ->
        if (grp.parentUuid != null && grp.parentUuid !in activeIds && visited.add(grp.uuid)) {
            val hasChildren = childrenByParent[grp.uuid].orEmpty().isNotEmpty()
            val isExpanded = grp.uuid !in collapsedGroupUuids
            result += GroupTreeNode(grp, 0, hasChildren, isExpanded)
            if (hasChildren && isExpanded) dfs(grp.uuid, 1)
        }
    }
    return result
}

private val MoreVertIcon: ImageVector by lazy {
    ImageVector.Builder("MoreVert", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 8f); curveTo(13.1f, 8f, 14f, 7.1f, 14f, 6f); reflectiveCurveTo(13.1f, 4f, 12f, 4f)
            reflectiveCurveTo(10f, 4.9f, 10f, 6f); reflectiveCurveTo(10.9f, 8f, 12f, 8f); close()
            moveTo(12f, 10f); curveTo(10.9f, 10f, 10f, 10.9f, 10f, 12f); reflectiveCurveTo(10.9f, 14f, 12f, 14f)
            reflectiveCurveTo(14f, 13.1f, 14f, 12f); reflectiveCurveTo(13.1f, 10f, 12f, 10f); close()
            moveTo(12f, 16f); curveTo(10.9f, 16f, 10f, 16.9f, 10f, 18f); reflectiveCurveTo(10.9f, 20f, 12f, 20f)
            reflectiveCurveTo(14f, 19.1f, 14f, 18f); reflectiveCurveTo(13.1f, 16f, 12f, 16f); close()
        }
    }.build()
}

/**
 * Multi-level collapsible group tree sheet with a single overflow menu per row,
 * group policy toggles (search/autofill/security audit), and a pinned Recycle Bin footer.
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
    groupPolicies: Map<String, GroupPolicyFlags> = emptyMap(),
    onUpdateGroupPolicy: ((groupUuid: String, policy: GroupPolicyFlags) -> Unit)? = null,
    onOpenRecycleBin: (() -> Unit)? = null,
) {
    var createParentUuid by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingGroup by remember { mutableStateOf<GroupSummary?>(null) }
    val localActions = LocalGroupTreeActions.current
    val effectiveUpdatePolicy = onUpdateGroupPolicy ?: localActions.onUpdateGroupPolicy
    val effectiveOpenRecycleBin = onOpenRecycleBin ?: localActions.onOpenRecycleBin
    var policyEditingGroup by remember { mutableStateOf<GroupSummary?>(null) }
    var localPolicies by remember(groups, groupPolicies) {
        mutableStateOf(groups.associate { it.uuid to (groupPolicies[it.uuid] ?: it.toGroupPolicyFlags()) })
    }
    var nameInput by remember { mutableStateOf("") }
    var collapsedGroupUuids by remember { mutableStateOf(emptySet<String>()) }

    val activeTotal = remember(groups) { computeActiveEntryTotal(groups) }
    val recycleBinGroup = remember(groups) { findRecycleBinGroup(groups) }
    val visibleNodes = remember(groups, collapsedGroupUuids) {
        buildVisibleGroupTreeNodes(groups, collapsedGroupUuids)
    }

    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.group_sheet_title), style = MaterialTheme.typography.titleLarge)
                if (!isReadOnly) {
                    OutlinedButton(onClick = { createParentUuid = selectedGroupUuid; nameInput = ""; showCreateDialog = true }) {
                        Text(stringResource(R.string.group_new_group))
                    }
                }
            }

            Surface(
                color = if (selectedGroupUuid == null) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().clickable { onSelectGroup(null); onDismiss() },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(VetraIcons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.group_all_items), style = MaterialTheme.typography.titleSmall)
                    }
                    Text(activeTotal.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            visibleNodes.forEach { node ->
                GroupTreeRow(
                    node = node,
                    isSelected = selectedGroupUuid == node.group.uuid,
                    isReadOnly = isReadOnly,
                    policy = localPolicies[node.group.uuid] ?: GroupPolicyFlags(),
                    onToggleExpand = {
                        collapsedGroupUuids = if (node.group.uuid in collapsedGroupUuids) {
                            collapsedGroupUuids - node.group.uuid
                        } else {
                            collapsedGroupUuids + node.group.uuid
                        }
                    },
                    onSelect = { onSelectGroup(node.group.uuid); onDismiss() },
                    onCreateSubgroup = { createParentUuid = node.group.uuid; nameInput = ""; showCreateDialog = true },
                    onRename = { nameInput = node.group.name; renamingGroup = node.group },
                    onEditPolicies = { policyEditingGroup = node.group },
                    onDelete = { onDeleteGroup(node.group.uuid) },
                )
            }

            recycleBinGroup?.let { bin ->
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Surface(
                    color = if (selectedGroupUuid == bin.uuid) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (effectiveOpenRecycleBin != null) { onDismiss(); effectiveOpenRecycleBin() } else { onSelectGroup(bin.uuid); onDismiss() }
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(VetraActionIcons.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                            Text(bin.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(bin.entryCount.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showCreateDialog) {
        GroupNameInputDialog(
            title = stringResource(R.string.group_new_group),
            confirmLabel = stringResource(R.string.group_create),
            value = nameInput,
            onValueChange = { nameInput = it },
            onConfirm = { onCreateGroup(nameInput.trim(), createParentUuid); showCreateDialog = false },
            onDismiss = { showCreateDialog = false },
        )
    }
    renamingGroup?.let { target ->
        GroupNameInputDialog(
            title = stringResource(R.string.group_rename),
            confirmLabel = stringResource(R.string.group_save),
            value = nameInput,
            onValueChange = { nameInput = it },
            onConfirm = { onRenameGroup(target.uuid, nameInput.trim()); renamingGroup = null },
            onDismiss = { renamingGroup = null },
        )
    }
    policyEditingGroup?.let { target ->
        var draft by remember(target.uuid) { mutableStateOf(localPolicies[target.uuid] ?: GroupPolicyFlags()) }
        VetraDialog(
            onDismissRequest = { policyEditingGroup = null },
            title = target.name,
            icon = VetraActionIcons.Tune,
            confirmButton = {
                Button(onClick = {
                    localPolicies = localPolicies + (target.uuid to draft)
                    effectiveUpdatePolicy?.invoke(target.uuid, draft)
                    policyEditingGroup = null
                }) { Text(stringResource(R.string.group_save)) }
            },
            dismissButton = { TextButton(onClick = { policyEditingGroup = null }) { Text(stringResource(R.string.group_cancel)) } },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PolicyToggleRow(stringResource(R.string.group_policy_exclude_search), draft.excludeFromSearch) { draft = draft.copy(excludeFromSearch = it) }
                PolicyToggleRow(stringResource(R.string.group_policy_exclude_autofill), draft.excludeFromAutofill) { draft = draft.copy(excludeFromAutofill = it) }
                PolicyToggleRow(stringResource(R.string.group_policy_exclude_security_audit), draft.excludeFromSecurityAudit) { draft = draft.copy(excludeFromSecurityAudit = it) }
            }
        }
    }
}

@Composable
private fun GroupNameInputDialog(
    title: String,
    confirmLabel: String,
    value: String,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = onDismiss,
        title = title,
        icon = VetraIcons.Folder,
        confirmButton = { Button(enabled = value.isNotBlank(), onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.group_cancel)) } },
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(stringResource(R.string.group_name_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun GroupTreeRow(
    node: GroupTreeNode,
    isSelected: Boolean,
    isReadOnly: Boolean,
    policy: GroupPolicyFlags,
    onToggleExpand: () -> Unit,
    onSelect: () -> Unit,
    onCreateSubgroup: () -> Unit,
    onRename: () -> Unit,
    onEditPolicies: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val group = node.group
    val hasPolicyBadge = policy.excludeFromSearch || policy.excludeFromAutofill || policy.excludeFromSecurityAudit

    Surface(
        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(start = (node.depth * 14).dp).clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (node.hasChildren) {
                IconButton(onClick = onToggleExpand, modifier = Modifier.size(32.dp)) {
                    Icon(if (node.isExpanded) VetraExtraIcons.ExpandMore else VetraIcons.ChevronRight, null, modifier = Modifier.size(18.dp))
                }
            } else {
                Spacer(modifier = Modifier.size(32.dp))
            }
            Icon(VetraIcons.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(
                text = group.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            if (hasPolicyBadge) {
                Icon(VetraActionIcons.Tune, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(14.dp))
            }
            Text("(${group.entryCount})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            if (!isReadOnly) {
                Box {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
                        Icon(MoreVertIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.group_new_group)) }, onClick = { menuExpanded = false; onCreateSubgroup() })
                        if (group.parentUuid != null) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.group_rename)) }, onClick = { menuExpanded = false; onRename() })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.group_policies)) }, onClick = { menuExpanded = false; onEditPolicies() })
                        if (group.parentUuid != null) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.group_delete)) }, onClick = { menuExpanded = false; onDelete() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PolicyToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
