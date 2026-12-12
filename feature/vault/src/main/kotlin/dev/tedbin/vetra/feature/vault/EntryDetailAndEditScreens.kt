package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind

@Composable
fun EntryDetailScreen(
    state: EntryDetailUiState,
    isScreenRecordingActive: Boolean,
    onEvent: (EntryDetailEvent) -> Unit,
    onEditClick: (String) -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
    onPreviewAttachment: (entryUuid: String, attachmentName: String) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detail = state.detail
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
            if (detail != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onEditClick(detail.summary.uuid) }) { Text("Edit") }
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = { onEvent(EntryDetailEvent.DeleteEntry(permanent = false)) },
                    ) { Text("Delete") }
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

        if (state.errorMessage != null) {
            Text(
                text = state.errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (detail == null) {
            Text("Select an entry to view details.", style = MaterialTheme.typography.bodyLarge)
            return@Column
        }

        Text(
            text = detail.summary.title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        if (detail.username.isNotBlank()) {
            Text("Username: ${detail.username}", style = MaterialTheme.typography.bodyLarge)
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

        if (detail.attachments.isNotEmpty()) {
            Text("Attachments", style = MaterialTheme.typography.titleSmall)
            detail.attachments.forEach { att ->
                OutlinedButton(
                    onClick = { onPreviewAttachment(detail.summary.uuid, att.name) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Preview ${att.name} (${att.sizeBytes} B)")
                }
            }
        }

        if (detail.historyTimestampsEpochSec.isNotEmpty()) {
            Text("History (${detail.historyTimestampsEpochSec.size})", style = MaterialTheme.typography.titleSmall)
            detail.historyTimestampsEpochSec.forEachIndexed { idx, ts ->
                OutlinedButton(
                    enabled = !state.isBusy,
                    onClick = { onEvent(EntryDetailEvent.RestoreHistory(ts)) },
                ) {
                    Text("Restore snapshot #$idx ($ts)")
                }
            }
        }
    }
}

@Composable
fun EntryEditScreen(
    existingEntryUuid: String?,
    defaultGroupUuid: String,
    existingDetail: EntryDetail? = null,
    initialTitle: String = existingDetail?.summary?.title ?: "",
    initialUsername: String = existingDetail?.username ?: "",
    initialUrl: String = existingDetail?.summary?.urls?.firstOrNull() ?: "",
    initialNotes: String = existingDetail?.notes ?: "",
    state: EntryEditUiState,
    onEvent: (EntryEditEvent) -> Unit,
    onCancelClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLoadingExisting = existingEntryUuid != null && existingDetail == null
    val formKey = "${existingEntryUuid.orEmpty()}:${existingDetail != null}"
    var title by remember(formKey) { mutableStateOf(initialTitle) }
    var username by remember(formKey) { mutableStateOf(initialUsername) }
    var url by remember(formKey) { mutableStateOf(initialUrl) }
    var notes by remember(formKey) { mutableStateOf(initialNotes) }
    // Use plain remember (never rememberTextFieldState / rememberSaveable) so entry secrets
    // are NEVER serialized into Android SavedState Bundles.
    val passwordState = remember(formKey) { TextFieldState() }
    val totpState = remember(formKey) { TextFieldState() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (existingEntryUuid == null) "New Entry" else "Edit Entry",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        VetraSecurePasswordField(
            state = passwordState,
            label = "Password (leave blank to keep existing)",
            enabled = !state.isSaving,
        )
        VetraSecurePasswordField(
            state = totpState,
            label = "otpauth:// URI (optional)",
            enabled = !state.isSaving,
        )
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes") },
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.errorMessage != null) {
            Text(
                text = state.errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                enabled = !state.isSaving && !isLoadingExisting,
                onClick = {
                    val pwChars = passwordState.text.toString().takeIf { it.isNotEmpty() }?.toCharArray()
                    val totpChars = totpState.text.toString().takeIf { it.isNotEmpty() }?.toCharArray()
                    passwordState.clearText()
                    totpState.clearText()
                    val extraUrls = existingDetail?.summary?.urls?.drop(1).orEmpty()
                    val mergedUrls = (listOfNotNull(url.takeIf { it.isNotBlank() }) + extraUrls).distinct()
                    onEvent(
                        EntryEditEvent.Save(
                            existingEntryUuid = existingEntryUuid,
                            groupUuid = defaultGroupUuid,
                            kind = existingDetail?.summary?.kind ?: EntryKind.Login,
                            title = title,
                            username = username,
                            passwordChars = pwChars,
                            totpUriChars = totpChars,
                            urls = mergedUrls,
                            tags = existingDetail?.summary?.tags ?: emptyList(),
                            notes = notes,
                            isFavorite = existingDetail?.summary?.isFavorite ?: false,
                            plainCustomFields = existingDetail?.customFields
                                ?.filter { !it.isProtected && it.plainValue != null }
                                ?.associate { it.key to it.plainValue!! }
                                ?: emptyMap(),
                        ),
                    )
                },
            ) {
                Text(if (state.isSaving) "Saving..." else "Save")
            }
            OutlinedButton(enabled = !state.isSaving, onClick = onCancelClick) {
                Text("Cancel")
            }
        }
    }
}
