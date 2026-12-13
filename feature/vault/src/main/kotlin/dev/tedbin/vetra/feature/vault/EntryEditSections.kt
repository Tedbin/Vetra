package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import dev.tedbin.vetra.core.model.GroupSummary
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.EntryKind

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
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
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
internal fun EntryEditOrganizationSection(
    selectedKind: EntryKind,
    expanded: Boolean,
    onToggle: () -> Unit,
    urlsMultiline: String,
    onUrlsChange: (String) -> Unit,
    tagsCsv: String,
    onTagsChange: (String) -> Unit,
    notes: String,
    onNotesChange: (String) -> Unit,
) {
    CollapsibleEditSection(
        title = stringResource(R.string.edit_section_organization),
        expanded = expanded,
        onToggle = onToggle,
    ) {
        if (selectedKind != EntryKind.BankCard && selectedKind != EntryKind.IdentityDoc && selectedKind != EntryKind.SecureNote) {
            OutlinedTextField(
                value = urlsMultiline,
                onValueChange = onUrlsChange,
                label = { Text(stringResource(R.string.detail_urls)) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OutlinedTextField(
            value = tagsCsv,
            onValueChange = onTagsChange,
            label = { Text(stringResource(R.string.detail_tags)) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        if (selectedKind != EntryKind.SecureNote) {
            OutlinedTextField(
                value = notes,
                onValueChange = onNotesChange,
                label = { Text(stringResource(R.string.detail_notes)) },
                minLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun EntryEditAdvancedSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    selectedIconKey: String?,
    onSelectIconKey: (String?) -> Unit,
    expiryDaysOption: Int,
    onSelectExpiryDays: (Int) -> Unit,
    customFields: MutableList<Pair<String, String>>,
    pendingProtectedFields: MutableList<Pair<String, CharArray>>,
    newFieldKey: String,
    onNewFieldKeyChange: (String) -> Unit,
    newFieldValue: String,
    onNewFieldValueChange: (String) -> Unit,
    newFieldProtected: Boolean,
    onNewFieldProtectedToggle: () -> Unit,
    newProtectedFieldState: TextFieldState,
    isScreenRecordingActive: Boolean,
) {
    CollapsibleEditSection(
        title = stringResource(R.string.edit_section_advanced),
        expanded = expanded,
        onToggle = onToggle,
    ) {
        EntryIconPickerRow(selectedIconKey = selectedIconKey, onSelectIconKey = onSelectIconKey)
        EntryExpirySelectorRow(expiryDaysOption = expiryDaysOption, onSelectExpiryDays = onSelectExpiryDays)
        CustomFieldsEditorSection(
            customFields = customFields,
            pendingProtectedFields = pendingProtectedFields,
            newFieldKey = newFieldKey,
            onNewFieldKeyChange = onNewFieldKeyChange,
            newFieldValue = newFieldValue,
            onNewFieldValueChange = onNewFieldValueChange,
            newFieldProtected = newFieldProtected,
            onNewFieldProtectedToggle = onNewFieldProtectedToggle,
            newProtectedFieldState = newProtectedFieldState,
            isScreenRecordingActive = isScreenRecordingActive,
        )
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
