package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import dev.tedbin.vetra.core.model.GroupSummary

@Composable
fun EntryEditScreen(
    existingEntryUuid: String?,
    defaultGroupUuid: String,
    availableGroups: List<GroupSummary> = emptyList(),
    existingDetail: EntryDetail? = null,
    initialTitle: String = existingDetail?.summary?.title ?: "",
    initialUsername: String = existingDetail?.username ?: "",
    initialUrl: String = existingDetail?.summary?.urls?.joinToString("\n") ?: "",
    initialNotes: String = existingDetail?.notes ?: "",
    state: EntryEditUiState,
    onEvent: (EntryEditEvent) -> Unit,
    onCancelClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLoadingExisting = existingEntryUuid != null && existingDetail == null
    val formKey = "${existingEntryUuid.orEmpty()}:${existingDetail != null}"
    var selectedKind by remember(formKey) { mutableStateOf(existingDetail?.summary?.kind ?: EntryKind.Login) }
    var selectedGroupUuid by remember(formKey) {
        mutableStateOf(existingDetail?.summary?.groupUuid ?: defaultGroupUuid)
    }
    var isFavorite by remember(formKey) { mutableStateOf(existingDetail?.summary?.isFavorite ?: false) }
    var title by remember(formKey) { mutableStateOf(initialTitle) }
    var username by remember(formKey) { mutableStateOf(initialUsername) }
    var urlsMultiline by remember(formKey) { mutableStateOf(initialUrl) }
    var tagsCsv by remember(formKey) {
        mutableStateOf(existingDetail?.summary?.tags?.joinToString(", ") ?: "")
    }
    var notes by remember(formKey) { mutableStateOf(initialNotes) }
    val customFields = remember(formKey) {
        mutableStateListOf<Pair<String, String>>().apply {
            existingDetail?.customFields
                ?.filter { !it.isProtected && it.plainValue != null }
                ?.forEach { add(it.key to it.plainValue!!) }
        }
    }
    var newFieldKey by remember(formKey) { mutableStateOf("") }
    var newFieldValue by remember(formKey) { mutableStateOf("") }

    // Plain remember (never rememberSaveable) so secrets never enter Android SavedState Bundles.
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

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                EntryKind.Login to "Login",
                EntryKind.TotpOnly to "TOTP",
                EntryKind.BankCard to "Card",
                EntryKind.IdentityDoc to "Identity",
                EntryKind.SecureNote to "Note",
            ).forEach { (kind, label) ->
                FilterChip(
                    selected = selectedKind == kind,
                    onClick = { selectedKind = kind },
                    label = { Text(label) },
                )
            }
            FilterChip(
                selected = isFavorite,
                onClick = { isFavorite = !isFavorite },
                label = { Text(if (isFavorite) "★ Favorite" else "☆ Favorite") },
            )
        }

        val selectableGroups = availableGroups.filter { !it.isRecycleBin }
        if (selectableGroups.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                selectableGroups.forEach { group ->
                    FilterChip(
                        selected = selectedGroupUuid == group.uuid,
                        onClick = { selectedGroupUuid = group.uuid },
                        label = { Text(group.name) },
                    )
                }
            }
        }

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
            label = { Text("Username / Identifier") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        VetraSecurePasswordField(
            state = passwordState,
            label = if (existingEntryUuid == null) "Password" else "Password (leave blank to keep existing)",
            enabled = !state.isSaving,
        )
        PasswordGeneratorPanel(
            targetState = passwordState,
            enabled = !state.isSaving,
        )
        VetraSecurePasswordField(
            state = totpState,
            label = "otpauth:// URI (optional)",
            enabled = !state.isSaving,
        )
        OutlinedTextField(
            value = urlsMultiline,
            onValueChange = { urlsMultiline = it },
            label = { Text("URLs (one per line)") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = tagsCsv,
            onValueChange = { tagsCsv = it },
            label = { Text("Tags (comma separated)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes") },
            modifier = Modifier.fillMaxWidth(),
        )

        Text("Custom Fields", style = MaterialTheme.typography.titleSmall)
        customFields.forEachIndexed { idx, (k, v) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("$k: $v", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { customFields.removeAt(idx) }) { Text("Remove") }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = newFieldKey,
                onValueChange = { newFieldKey = it },
                label = { Text("Key") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = newFieldValue,
                onValueChange = { newFieldValue = it },
                label = { Text("Value") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                enabled = newFieldKey.isNotBlank() && newFieldValue.isNotBlank(),
                onClick = {
                    customFields.add(newFieldKey.trim() to newFieldValue.trim())
                    newFieldKey = ""
                    newFieldValue = ""
                },
            ) { Text("Add") }
        }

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
                    val pwChars = if (passwordState.text.isNotEmpty()) passwordState.text.toZeroizableCharArray() else null
                    val totpChars = if (totpState.text.isNotEmpty()) totpState.text.toZeroizableCharArray() else null
                    passwordState.clearText()
                    totpState.clearText()
                    val parsedUrls = urlsMultiline.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .toList()
                    val parsedTags = tagsCsv.split(',')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                    val plainMap = linkedMapOf<String, String>()
                    customFields.forEach { (k, v) -> plainMap[k] = v }
                    onEvent(
                        EntryEditEvent.Save(
                            existingEntryUuid = existingEntryUuid,
                            groupUuid = selectedGroupUuid,
                            kind = selectedKind,
                            title = title,
                            username = username,
                            passwordChars = pwChars,
                            totpUriChars = totpChars,
                            urls = parsedUrls,
                            tags = parsedTags,
                            notes = notes,
                            isFavorite = isFavorite,
                            plainCustomFields = plainMap,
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
