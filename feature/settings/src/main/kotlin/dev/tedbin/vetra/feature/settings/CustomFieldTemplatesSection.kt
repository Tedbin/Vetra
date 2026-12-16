package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PresetCustomFieldTemplatesSection() {
    val context = LocalContext.current
    var templates by remember(context) { mutableStateOf(SettingsSubpagePreferences.loadCustomFieldTemplates(context)) }
    var showEditorDialog by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<PresetCustomFieldTemplate?>(null) }

    fun persist(next: List<PresetCustomFieldTemplate>) {
        templates = next
        SettingsSubpagePreferences.saveCustomFieldTemplates(context, next)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(stringResource(R.string.settings_custom_fields_section_title))
        Text(
            text = stringResource(R.string.settings_custom_fields_section_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (templates.isEmpty()) {
            Text(
                text = stringResource(R.string.settings_custom_fields_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                templates.forEachIndexed { idx, item ->
                    VetraSegmentedCard(index = idx, count = templates.size) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    VetraStatusPill(
                                        text = stringResource(item.type.labelRes),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (item.defaultMasked) {
                                        VetraStatusPill(
                                            text = stringResource(R.string.settings_custom_fields_masked_badge),
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = {
                                    editingTemplate = item
                                    showEditorDialog = true
                                },
                            ) {
                                Icon(
                                    imageVector = VetraActionIcons.Edit,
                                    contentDescription = stringResource(R.string.settings_custom_fields_edit_cd, item.name),
                                    modifier = Modifier.size(VetraIconSize.InlineStatus),
                                )
                            }
                            IconButton(
                                onClick = { persist(templates.filterNot { it.id == item.id }) },
                            ) {
                                Icon(
                                    imageVector = VetraActionIcons.Delete,
                                    contentDescription = stringResource(R.string.settings_custom_fields_delete_cd, item.name),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(VetraIconSize.InlineStatus),
                                )
                            }
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = {
                editingTemplate = null
                showEditorDialog = true
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Icon(VetraIcons.Add, contentDescription = null, modifier = Modifier.size(VetraIconSize.InlineStatus))
            Text(stringResource(R.string.settings_custom_fields_add_btn))
        }
    }

    if (showEditorDialog) {
        CustomFieldTemplateEditorDialog(
            initial = editingTemplate,
            onDismiss = { showEditorDialog = false },
            onSave = { saved ->
                val updated = if (editingTemplate != null) {
                    templates.map { if (it.id == saved.id) saved else it }
                } else {
                    templates + saved
                }
                persist(updated)
                showEditorDialog = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomFieldTemplateEditorDialog(
    initial: PresetCustomFieldTemplate?,
    onDismiss: () -> Unit,
    onSave: (PresetCustomFieldTemplate) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var selectedType by remember(initial) { mutableStateOf(initial?.type ?: PresetCustomFieldType.TEXT) }
    var defaultMasked by remember(initial) { mutableStateOf(initial?.defaultMasked ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial == null) R.string.settings_custom_fields_dialog_add_title
                    else R.string.settings_custom_fields_dialog_edit_title,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.settings_custom_fields_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.settings_custom_fields_type_label), style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PresetCustomFieldType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = {
                                selectedType = type
                                if (type == PresetCustomFieldType.HIDDEN) {
                                    defaultMasked = true
                                }
                            },
                            label = { Text(stringResource(type.labelRes)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_custom_fields_masked_title), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.settings_custom_fields_masked_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = defaultMasked, onCheckedChange = { defaultMasked = it })
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.trim().isNotEmpty(),
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty()) {
                        onSave(
                            PresetCustomFieldTemplate(
                                id = initial?.id ?: UUID.randomUUID().toString(),
                                name = trimmed,
                                type = selectedType,
                                defaultMasked = defaultMasked,
                            ),
                        )
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.settings_custom_fields_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.settings_custom_fields_cancel))
            }
        },
    )
}
