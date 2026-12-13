package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.GroupSummary

@Composable
internal fun EntryEditKindChipsRow(
    selectedKind: EntryKind,
    isFavorite: Boolean,
    onSelectKind: (EntryKind) -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            EntryKind.Login to R.string.vault_kind_login,
            EntryKind.TotpOnly to R.string.vault_kind_totp,
            EntryKind.BankCard to R.string.vault_kind_card,
            EntryKind.IdentityDoc to R.string.vault_kind_identity,
            EntryKind.SecureNote to R.string.vault_kind_note,
        ).forEach { (kind, labelRes) ->
            FilterChip(
                selected = selectedKind == kind,
                onClick = { onSelectKind(kind) },
                label = { Text(stringResource(labelRes)) },
            )
        }
        val favLabel = stringResource(R.string.detail_toggle_favorite)
        FilterChip(
            selected = isFavorite,
            onClick = onToggleFavorite,
            label = {
                Icon(
                    imageVector = if (isFavorite) VetraIcons.Star else VetraExtraIcons.StarOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            modifier = Modifier.semantics { contentDescription = favLabel },
        )
    }
}

@Composable
internal fun EntryEditDiscardChangesDialog(
    onConfirmDiscard: () -> Unit,
    onKeepEditing: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = onKeepEditing,
        title = stringResource(R.string.edit_discard_title),
        icon = VetraActionIcons.Warning,
        confirmButton = {
            Button(
                onClick = onConfirmDiscard,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(stringResource(R.string.edit_discard_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepEditing) {
                Text(stringResource(R.string.edit_discard_keep))
            }
        },
    ) {
        Text(
            text = stringResource(R.string.edit_discard_message),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun EntryEditLoginCredentialsFields(
    isEditing: Boolean,
    isSaving: Boolean,
    isScreenRecordingActive: Boolean,
    username: String,
    onUsernameChange: (String) -> Unit,
    passwordState: TextFieldState,
    onOpenGenerator: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = username,
        onValueChange = onUsernameChange,
        label = { Text(stringResource(R.string.detail_username)) },
        singleLine = true,
        enabled = !isSaving,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
    )
    VetraSecurePasswordField(
        state = passwordState,
        label = if (!isEditing) {
            stringResource(R.string.detail_password)
        } else {
            "${stringResource(R.string.detail_password)} (${stringResource(R.string.edit_password_hint)})"
        },
        enabled = !isSaving,
        isScreenRecordingActive = isScreenRecordingActive,
        showStrengthMeter = true,
        imeAction = ImeAction.Next,
        onKeyboardAction = { focusManager.moveFocus(FocusDirection.Down) },
        revealLabel = stringResource(R.string.detail_reveal),
        hideLabel = stringResource(R.string.detail_hide),
        modifier = Modifier.bringIntoViewOnFocus(),
        trailingAction = {
            IconButton(enabled = !isSaving, onClick = onOpenGenerator) {
                Icon(
                    imageVector = VetraExtraIcons.AutoAwesome,
                    contentDescription = stringResource(R.string.gen_sheet_title),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
    )
}

@Composable
internal fun EntryEditTotpBlockFields(
    isSaving: Boolean,
    isScreenRecordingActive: Boolean,
    totpState: TextFieldState,
    totpErrorText: String?,
    hasExistingTotp: Boolean,
    clearExistingTotp: Boolean,
    onToggleClearTotp: () -> Unit,
    onOpenScanner: () -> Unit,
) {
    EntryTotpQrInputRow(
        totpState = totpState,
        errorText = totpErrorText,
        enabled = !isSaving && !clearExistingTotp,
        isScreenRecordingActive = isScreenRecordingActive,
        onOpenScanner = onOpenScanner,
    )
    if (hasExistingTotp) {
        FilterChip(
            selected = clearExistingTotp,
            onClick = onToggleClearTotp,
            label = { Text(stringResource(R.string.edit_clear_totp)) },
        )
    }
}

@Composable
internal fun EntryEditUrlsBlockFields(
    urlsMultiline: String,
    onUrlsChange: (String) -> Unit,
    enabled: Boolean,
) {
    OutlinedTextField(
        value = urlsMultiline,
        onValueChange = onUrlsChange,
        label = { Text(stringResource(R.string.detail_urls)) },
        enabled = enabled,
        minLines = 2,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
    )
}

@Composable
internal fun EntryEditNotesBlockFields(
    isSecureNote: Boolean,
    noteMarkdown: Boolean,
    onNoteMarkdownChange: (Boolean) -> Unit,
    notes: String,
    onNotesChange: (String) -> Unit,
    enabled: Boolean,
) {
    if (isSecureNote) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !noteMarkdown,
                onClick = { onNoteMarkdownChange(false) },
                label = { Text(stringResource(R.string.note_format_plain)) },
            )
            FilterChip(
                selected = noteMarkdown,
                onClick = { onNoteMarkdownChange(true) },
                label = { Text(stringResource(R.string.note_format_markdown)) },
            )
        }
    }
    OutlinedTextField(
        value = notes,
        onValueChange = onNotesChange,
        label = { Text(stringResource(R.string.detail_notes)) },
        enabled = enabled,
        minLines = if (isSecureNote) 5 else 3,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
    )
}

@Composable
internal fun CollapsibleEditSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reducedMotion = isVetraReducedMotionEnabled
    val dur = if (reducedMotion) 0 else VetraMotionTokens.SHARED_AXIS_DURATION_MS
    VaultSectionCard(verticalSpacing = 10) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Icon(
                imageVector = if (expanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(dur)) + fadeIn(tween(dur)),
            exit = shrinkVertically(tween(dur)) + fadeOut(tween(dur)),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun EntryEditMetadataSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    tagsCsv: String,
    onTagsChange: (String) -> Unit,
    selectedIconKey: String?,
    onSelectIconKey: (String?) -> Unit,
    expiryDaysOption: Int,
    onSelectExpiryDays: (Int) -> Unit,
    enabled: Boolean,
) {
    val focusManager = LocalFocusManager.current
    CollapsibleEditSection(
        title = stringResource(R.string.edit_section_advanced),
        expanded = expanded,
        onToggle = onToggle,
    ) {
        OutlinedTextField(
            value = tagsCsv,
            onValueChange = onTagsChange,
            label = { Text(stringResource(R.string.detail_tags)) },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        EntryIconPickerRow(selectedIconKey = selectedIconKey, onSelectIconKey = onSelectIconKey)
        EntryExpirySelectorRow(expiryDaysOption = expiryDaysOption, onSelectExpiryDays = onSelectExpiryDays)
    }
}

@Composable
internal fun EntryEditSheets(
    showGeneratorSheet: Boolean,
    showTotpQrSheet: Boolean,
    passwordState: TextFieldState,
    totpState: TextFieldState,
    isScreenRecordingActive: Boolean,
    onBeforeLaunchExternalPicker: () -> Unit,
    onExternalPickerLaunchFailed: () -> Unit,
    onTotpScanned: () -> Unit,
    onDismissGenerator: () -> Unit,
    onDismissTotpQr: () -> Unit,
) {
    if (showGeneratorSheet) {
        GeneratorSheet(
            targetState = passwordState,
            isScreenRecordingActive = isScreenRecordingActive,
            onDismiss = onDismissGenerator,
        )
    }

    if (showTotpQrSheet) {
        QrScannerSheet(
            isScreenRecordingActive = isScreenRecordingActive,
            statusMessage = null,
            errorMessage = null,
            onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
            onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            onSubmitUri = { chars ->
                val text = String(chars).trim()
                chars.fill('\u0000')
                if (text.isNotEmpty()) {
                    totpState.setTextAndPlaceCursorAtEnd(text)
                    onTotpScanned()
                }
                onDismissTotpQr()
            },
            onDismiss = onDismissTotpQr,
        )
    }
}

@Composable
internal fun EntryEditGroupSelectorRow(
    availableGroups: List<GroupSummary>,
    selectedGroupUuid: String,
    onSelectGroup: (String) -> Unit,
) {
    val selectableGroups = availableGroups.filter { !it.isRecycleBin }
    if (selectableGroups.size > 1) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            selectableGroups.forEach { group ->
                FilterChip(
                    selected = selectedGroupUuid == group.uuid,
                    onClick = { onSelectGroup(group.uuid) },
                    label = { Text(group.name) },
                )
            }
        }
    }
}
