package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryDetailScreen(
    state: EntryDetailUiState,
    isScreenRecordingActive: Boolean,
    onEvent: (EntryDetailEvent) -> Unit,
    onEditClick: (String) -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
    onAddAttachment: (entryUuid: String) -> Unit,
    onPreviewAttachment: (entryUuid: String, attachmentName: String) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detail = state.detail
    var showMoveGroupDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedButton(onClick = onBackClick) { Text("Back") }
            if (detail != null && !state.isReadOnlyLegacyKdbx3) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = { onEvent(EntryDetailEvent.ToggleFavorite) },
                    ) {
                        Text(if (detail.summary.isFavorite) "★ Fav" else "☆ Fav")
                    }
                    OutlinedButton(onClick = { onEditClick(detail.summary.uuid) }) { Text("Edit") }
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = {
                            onEvent(EntryDetailEvent.DeleteEntry(permanent = state.isInRecycleBin))
                        },
                    ) {
                        Text(if (state.isInRecycleBin) "Delete Forever" else "Delete")
                    }
                }
            }
        }

        if (isScreenRecordingActive) {
            Text(
                text = "Screen recording detected — sensitive fields masked.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        state.statusMessage?.let { msg ->
            Text(text = msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
        state.errorMessage?.let { err ->
            Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        if (detail == null) {
            Text("Select an entry to view details.", style = MaterialTheme.typography.bodyLarge)
            return@Column
        }

        val groupName = state.groups.firstOrNull { it.uuid == detail.summary.groupUuid }?.name ?: "Root"
        Text(
            text = detail.summary.title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "${detail.summary.kind.name} · Group: $groupName",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (detail.summary.hasPasskey) {
                Text("· Passkey Bound", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }

        if (!state.isReadOnlyLegacyKdbx3) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.isInRecycleBin) {
                    Button(
                        enabled = !state.isBusy,
                        onClick = { onEvent(EntryDetailEvent.RestoreFromRecycleBin) },
                    ) { Text("Restore from Recycle Bin") }
                }
                if (state.groups.count { !it.isRecycleBin } > 1) {
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = { showMoveGroupDialog = true },
                    ) { Text("Move Group") }
                }
            }
        }

        if (detail.username.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Username: ${detail.username}",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = { onCopySensitive("Username", detail.username) }) {
                        Text("Copy")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val masked = isScreenRecordingActive || state.revealedPassword == null
                Text(
                    text = if (masked) "Password: ••••••••" else "Password: ${state.revealedPassword}",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !isScreenRecordingActive,
                        onClick = { onEvent(EntryDetailEvent.ToggleRevealPassword) },
                    ) {
                        Text(if (state.revealedPassword == null) "Reveal" else "Hide")
                    }
                    state.revealedPassword?.takeIf { !isScreenRecordingActive }?.let { pw ->
                        OutlinedButton(onClick = { onCopySensitive("Password", pw) }) {
                            Text("Copy")
                        }
                    }
                }
            }
        }

        state.otpSnapshot?.let { otp ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val otpText = if (isScreenRecordingActive) "••••••" else otp.code
                    Text(
                        text = "TOTP: $otpText (${otp.remainingSec}s / ${otp.periodSec}s)",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (!isScreenRecordingActive) {
                        OutlinedButton(onClick = { onCopySensitive("TOTP", otp.code) }) {
                            Text("Copy OTP")
                        }
                    }
                }
            }
        }

        if (detail.summary.urls.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("URLs", style = MaterialTheme.typography.titleSmall)
                    detail.summary.urls.forEach { u ->
                        Text(u, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        if (detail.summary.tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                detail.summary.tags.forEach { tag ->
                    Text("#$tag", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (detail.notes.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Notes", style = MaterialTheme.typography.titleSmall)
                    Text(detail.notes, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        val visibleFields = detail.customFields.filter { !it.isProtected && !it.plainValue.isNullOrBlank() }
        if (visibleFields.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Custom Fields", style = MaterialTheme.typography.titleSmall)
                    visibleFields.forEach { f ->
                        Text("${f.key}: ${f.plainValue}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Attachments (${detail.attachments.size})", style = MaterialTheme.typography.titleSmall)
                    if (!state.isReadOnlyLegacyKdbx3) {
                        OutlinedButton(
                            enabled = !state.isBusy,
                            onClick = { onAddAttachment(detail.summary.uuid) },
                        ) { Text("Add File") }
                    }
                }
                if (detail.attachments.isEmpty()) {
                    Text("No attachments.", style = MaterialTheme.typography.bodySmall)
                } else {
                    detail.attachments.forEach { att ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onPreviewAttachment(detail.summary.uuid, att.name) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("${att.name} (${att.sizeBytes} B)")
                            }
                            if (!state.isReadOnlyLegacyKdbx3) {
                                OutlinedButton(
                                    enabled = !state.isBusy,
                                    onClick = { onEvent(EntryDetailEvent.DeleteAttachment(att.name)) },
                                ) { Text("Remove") }
                            }
                        }
                    }
                }
            }
        }

        if (detail.historyTimestampsEpochSec.isNotEmpty()) {
            Text("History (${detail.historyTimestampsEpochSec.size})", style = MaterialTheme.typography.titleSmall)
            detail.historyTimestampsEpochSec.forEachIndexed { idx, ts ->
                OutlinedButton(
                    enabled = !state.isBusy && !state.isReadOnlyLegacyKdbx3,
                    onClick = { onEvent(EntryDetailEvent.RestoreHistory(ts)) },
                ) {
                    Text("Restore snapshot #$idx ($ts)")
                }
            }
        }
    }

    if (showMoveGroupDialog && detail != null) {
        AlertDialog(
            onDismissRequest = { showMoveGroupDialog = false },
            title = { Text("Move to Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.groups.filter { !it.isRecycleBin }.forEach { group ->
                        OutlinedButton(
                            onClick = {
                                onEvent(EntryDetailEvent.MoveToGroup(group.uuid))
                                showMoveGroupDialog = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(group.name)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoveGroupDialog = false }) { Text("Close") }
            },
        )
    }
}
