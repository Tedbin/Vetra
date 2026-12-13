package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.HistoryEntryDetail

@Composable
internal fun EntryDetailCustomFieldsCard(
    detail: EntryDetail,
    revealedProtectedFields: Map<String, String>,
    isScreenRecordingActive: Boolean,
    onEvent: (EntryDetailEvent) -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
) {
    val reservedKeys = reservedCustomFieldKeysFor(detail.summary.kind)
    val extraFields = detail.customFields.filter { it.key !in reservedKeys }
    if (extraFields.isEmpty()) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.detail_custom_fields), style = MaterialTheme.typography.titleSmall)
            extraFields.forEach { f ->
                if (f.isProtected) {
                    val revealed = if (isScreenRecordingActive) null else revealedProtectedFields[f.key]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${f.key} (${stringResource(R.string.detail_protected_badge)})",
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Text(revealed ?: "••••••••", style = VetraSecretTypography.passwordMono)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                enabled = !isScreenRecordingActive,
                                onClick = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(f.key)) },
                            ) {
                                Text(stringResource(if (revealed == null) R.string.detail_reveal else R.string.detail_hide))
                            }
                            OutlinedButton(
                                onClick = {
                                    onEvent(EntryDetailEvent.QuickCopyProtectedField(f.key, onCopySensitive))
                                },
                            ) { Text(stringResource(R.string.detail_copy)) }
                        }
                    }
                } else if (!f.plainValue.isNullOrBlank()) {
                    Text("${f.key}: ${f.plainValue}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
internal fun EntryDetailAttachmentsCard(
    detail: EntryDetail,
    isBusy: Boolean,
    isReadOnly: Boolean,
    onAddAttachment: (entryUuid: String) -> Unit,
    onPreviewAttachment: (entryUuid: String, attachmentName: String) -> Unit,
    onDeleteAttachment: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${stringResource(R.string.detail_attachments)} (${detail.attachments.size})",
                    style = MaterialTheme.typography.titleSmall,
                )
                if (!isReadOnly) {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = { onAddAttachment(detail.summary.uuid) },
                    ) { Text(stringResource(R.string.detail_add_attachment)) }
                }
            }
            detail.attachments.forEach { att ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onPreviewAttachment(detail.summary.uuid, att.name) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("${att.name} (${formatByteSize(att.sizeBytes)})")
                    }
                    if (!isReadOnly) {
                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = { onDeleteAttachment(att.name) },
                        ) { Text(stringResource(R.string.detail_delete)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EntryDetailHistorySection(
    detail: EntryDetail,
    isBusy: Boolean,
    isReadOnly: Boolean,
    onPreviewHistory: (Long) -> Unit,
    onRestoreHistory: (Long) -> Unit,
) {
    if (detail.historyTimestampsEpochSec.isEmpty()) return
    Text(
        text = "${stringResource(R.string.detail_history)} (${detail.historyTimestampsEpochSec.size})",
        style = MaterialTheme.typography.titleSmall,
    )
    detail.historyTimestampsEpochSec.forEach { ts ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(formatEpochTimestamp(ts), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    enabled = !isBusy,
                    onClick = { onPreviewHistory(ts) },
                ) { Text(stringResource(R.string.detail_preview_diff)) }
                if (!isReadOnly) {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = { onRestoreHistory(ts) },
                    ) { Text(stringResource(R.string.detail_restore_version)) }
                }
            }
        }
    }
}

@Composable
internal fun EntryDetailDialogs(
    previewingHistory: HistoryEntryDetail?,
    showMoveGroupDialog: Boolean,
    showPermanentDeleteDialog: Boolean,
    entryTitle: String,
    pendingDeleteAttachmentName: String?,
    groups: List<GroupSummary>,
    isReadOnly: Boolean,
    onDismissHistory: () -> Unit,
    onRestoreHistory: (Long) -> Unit,
    onMoveToGroup: (String) -> Unit,
    onDismissMoveGroup: () -> Unit,
    onConfirmPermanentDelete: () -> Unit,
    onDismissPermanentDelete: () -> Unit,
    onConfirmDeleteAttachment: (String) -> Unit,
    onDismissDeleteAttachment: () -> Unit,
) {
    previewingHistory?.let { hist ->
        VetraDialog(
            onDismissRequest = onDismissHistory,
            title = formatEpochTimestamp(hist.timestampEpochSec),
            icon = VetraExtraIcons.History,
            confirmButton = {
                if (!isReadOnly) {
                    Button(
                        onClick = {
                            onRestoreHistory(hist.timestampEpochSec)
                            onDismissHistory()
                        },
                    ) { Text(stringResource(R.string.detail_restore_version)) }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissHistory) { Text(stringResource(R.string.edit_cancel)) }
            },
        ) {
            Text(stringResource(R.string.history_title_field, hist.title), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.history_username_field, hist.username), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.history_urls_field, hist.urls.joinToString()), style = MaterialTheme.typography.bodySmall)
            if (hist.notes.isNotBlank()) {
                Text(stringResource(R.string.history_notes_field, hist.notes.take(180)), style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.history_has_password_field, hist.hasPassword.toString()), style = MaterialTheme.typography.labelSmall)
        }
    }

    if (showMoveGroupDialog) {
        VetraDialog(
            onDismissRequest = onDismissMoveGroup,
            title = stringResource(R.string.detail_move_group),
            icon = VetraExtraIcons.MoveFolder,
            confirmButton = {
                TextButton(onClick = onDismissMoveGroup) { Text(stringResource(R.string.edit_cancel)) }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.filter { !it.isRecycleBin }.forEach { group ->
                    OutlinedButton(
                        onClick = {
                            onMoveToGroup(group.uuid)
                            onDismissMoveGroup()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(group.name) }
                }
            }
        }
    }

    if (showPermanentDeleteDialog) {
        PermanentDeleteEntryDialog(
            entryTitle = entryTitle,
            onConfirm = {
                onDismissPermanentDelete()
                onConfirmPermanentDelete()
            },
            onDismiss = onDismissPermanentDelete,
        )
    }

    pendingDeleteAttachmentName?.let { attName ->
        DeleteAttachmentDialog(
            attachmentName = attName,
            onConfirm = {
                onDismissDeleteAttachment()
                onConfirmDeleteAttachment(attName)
            },
            onDismiss = onDismissDeleteAttachment,
        )
    }
}
