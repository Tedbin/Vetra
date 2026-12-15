package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.iconloader.KeePassBuiltinIcons
import dev.tedbin.vetra.core.model.CustomIconMeta
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.VaultTemplateContract
import dev.tedbin.vetra.core.session.toZeroizableCharArray

private val AUX_FIELD_SHAPE = RoundedCornerShape(14.dp)

private enum class CustomFieldPreset(val labelRes: Int, val defaultKey: String?, val protected: Boolean) {
    TEXT(R.string.edit_custom_preset_text, null, false),
    HIDDEN(R.string.edit_custom_preset_hidden, null, true),
    EMAIL(R.string.edit_custom_preset_email, "Email", false),
    PHONE(R.string.edit_custom_preset_phone, "Phone", false),
    DATE(R.string.edit_custom_preset_date, "Date", false),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryIconPickerRow(
    selectedIconKey: String?,
    onSelectIconKey: (String) -> Unit,
    availableCustomIcons: List<CustomIconMeta> = emptyList(),
) {
    var showAllBuiltin by remember { mutableStateOf(false) }
    val allBuiltin = remember { KeePassBuiltinIcons.all() }
    val quickIds = listOf(0, 1, 9, 13, 19, 29, 37, 39, 44, 48, 52, 66)
    val visibleIcons = if (showAllBuiltin) allBuiltin else quickIds.mapNotNull { KeePassBuiltinIcons.findById(it) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.edit_icon_picker), style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = { showAllBuiltin = !showAllBuiltin }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (showAllBuiltin) stringResource(R.string.edit_icon_show_less) else stringResource(R.string.edit_icon_show_all, allBuiltin.size))
            }
        }
        visibleIcons.chunked(4).forEach { rowMetas ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowMetas.forEach { meta ->
                    val key = meta.id.toString()
                    val selected = selectedIconKey == key
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).clickable { onSelectIconKey(key) },
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(text = meta.glyph, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = meta.label.substringBefore(' ').take(8), style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                repeat(4 - rowMetas.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
        if (availableCustomIcons.isNotEmpty()) {
            Text(stringResource(R.string.edit_icon_custom_section), style = MaterialTheme.typography.labelSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                availableCustomIcons.forEach { icon ->
                    val key = "custom:${icon.uuid}"
                    FilterChip(
                        selected = selectedIconKey == key, onClick = { onSelectIconKey(key) },
                        label = { Text(icon.name?.take(12) ?: icon.uuid.take(8)) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomFieldsEditorSection(
    selectedKind: EntryKind,
    customFields: MutableList<Pair<String, String>>,
    pendingProtectedFields: MutableList<Pair<String, CharArray>>,
    newFieldKey: String, onNewFieldKeyChange: (String) -> Unit,
    newFieldValue: String, onNewFieldValueChange: (String) -> Unit,
    newFieldProtected: Boolean, onNewFieldProtectedToggle: () -> Unit,
    newProtectedFieldState: TextFieldState, isScreenRecordingActive: Boolean,
) {
    val focus = LocalFocusManager.current
    var showKeyError by remember { mutableStateOf(false) }
    var showValueError by remember { mutableStateOf(false) }
    var selectedPreset by remember { mutableStateOf(CustomFieldPreset.TEXT) }
    val keyError = validateCustomFieldKey(newFieldKey, selectedKind, customFields.map { it.first }, pendingProtectedFields.map { it.first })
    val keyErrorText = if (showKeyError && keyError != null) {
        stringResource(
            when (keyError) {
                CustomFieldKeyError.EMPTY -> R.string.edit_error_custom_key_empty
                CustomFieldKeyError.DUPLICATE -> R.string.edit_error_custom_key_duplicate
                CustomFieldKeyError.RESERVED -> R.string.edit_error_custom_key_reserved
            },
        )
    } else null
    val hasValue = if (newFieldProtected) newProtectedFieldState.text.isNotEmpty() else newFieldValue.isNotBlank()
    val valueErrorText = if (showValueError && !hasValue) stringResource(R.string.edit_error_custom_key_empty) else null

    customFields.forEachIndexed { idx, (k, v) ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("$k: $v", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { customFields.removeAt(idx) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.detail_delete))
            }
        }
    }
    pendingProtectedFields.forEachIndexed { idx, (k, _) ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("$k: ••••••••", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = { pendingProtectedFields[idx].second.fill('\u0000'); pendingProtectedFields.removeAt(idx) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.detail_delete)) }
        }
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CustomFieldPreset.entries.forEach { preset ->
            VetraFilterPill(
                label = stringResource(preset.labelRes),
                selected = selectedPreset == preset,
                onClick = {
                    selectedPreset = preset
                    if (preset.protected != newFieldProtected) onNewFieldProtectedToggle()
                    preset.defaultKey?.let { suggestedKey ->
                        if (newFieldKey.isBlank() || CustomFieldPreset.entries.any { it.defaultKey == newFieldKey }) {
                            onNewFieldKeyChange(suggestedKey)
                        }
                    }
                },
            )
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = newFieldKey, onValueChange = { onNewFieldKeyChange(it); if (showKeyError) showKeyError = false },
            label = { Text(stringResource(R.string.edit_field_key)) }, isError = keyErrorText != null,
            supportingText = keyErrorText?.let { msg -> { Text(msg) } }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Right) }),
            shape = AUX_FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
        )
        if (newFieldProtected) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                VetraSecurePasswordField(
                    state = newProtectedFieldState, label = stringResource(R.string.edit_field_value),
                    errorText = valueErrorText, isScreenRecordingActive = isScreenRecordingActive,
                    imeAction = ImeAction.Next, onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
                    revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
                    modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
                )
            }
        } else {
            OutlinedTextField(
                value = newFieldValue, onValueChange = { onNewFieldValueChange(it); if (showValueError) showValueError = false },
                label = { Text(stringResource(R.string.edit_field_value)) }, isError = valueErrorText != null,
                supportingText = valueErrorText?.let { msg -> { Text(msg) } }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                shape = AUX_FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected = newFieldProtected, onClick = onNewFieldProtectedToggle, label = { Text(stringResource(R.string.edit_field_protected)) })
        OutlinedButton(
            modifier = Modifier.heightIn(min = 48.dp),
            onClick = {
                if (keyError != null) { showKeyError = true; return@OutlinedButton }
                if (!hasValue) { showValueError = true; return@OutlinedButton }
                if (newFieldProtected) {
                    val chars = newProtectedFieldState.text.toZeroizableCharArray()
                    newProtectedFieldState.clearText()
                    pendingProtectedFields.add(newFieldKey.trim() to chars)
                } else {
                    customFields.add(newFieldKey.trim() to newFieldValue.trim())
                    onNewFieldValueChange("")
                }
                onNewFieldKeyChange(""); showKeyError = false; showValueError = false
            },
        ) { Text(stringResource(R.string.edit_add_custom_field)) }
    }
}

internal fun collectTemplatePlainFields(
    selectedKind: EntryKind,
    templateSubtype: String?,
    noteMarkdown: Boolean,
    cardHolder: String, cardExpiry: String, cardBrand: String, cardBank: String, cardBilling: String,
    docType: String, fullName: String, issuingCountry: String, issuingAuthority: String,
    issueDate: String, docExpiryDate: String, birthDate: String,
    sshHost: String, sshPort: String, sshPublicKey: String,
    wifiSsid: String, wifiSecurity: String, wifiHidden: Boolean,
    target: MutableMap<String, String>,
) {
    when {
        selectedKind == EntryKind.BankCard -> {
            if (cardHolder.isNotBlank()) target[VaultTemplateContract.CARD_HOLDER] = cardHolder.trim()
            if (cardExpiry.isNotBlank()) target[VaultTemplateContract.CARD_EXPIRY] = cardExpiry.trim()
            if (cardBrand.isNotBlank()) target[VaultTemplateContract.CARD_BRAND] = cardBrand.trim()
            if (cardBank.isNotBlank()) target[VaultTemplateContract.CARD_BANK] = cardBank.trim()
            if (cardBilling.isNotBlank()) target[VaultTemplateContract.CARD_BILLING_ADDRESS] = cardBilling.trim()
        }
        selectedKind == EntryKind.IdentityDoc -> {
            if (docType.isNotBlank()) target[VaultTemplateContract.DOC_TYPE] = docType.trim()
            if (fullName.isNotBlank()) target[VaultTemplateContract.DOC_FULL_NAME] = fullName.trim()
            if (issuingCountry.isNotBlank()) target[VaultTemplateContract.DOC_ISSUING_COUNTRY] = issuingCountry.trim()
            if (issuingAuthority.isNotBlank()) target[VaultTemplateContract.DOC_ISSUING_AUTHORITY] = issuingAuthority.trim()
            if (issueDate.isNotBlank()) target[VaultTemplateContract.DOC_ISSUE_DATE] = issueDate.trim()
            if (docExpiryDate.isNotBlank()) target[VaultTemplateContract.DOC_EXPIRY_DATE] = docExpiryDate.trim()
            if (birthDate.isNotBlank()) target[VaultTemplateContract.DOC_BIRTH_DATE] = birthDate.trim()
        }
        selectedKind == EntryKind.SecureNote ->
            target[VaultTemplateContract.NOTE_FORMAT_KEY] = if (noteMarkdown) VaultTemplateContract.NOTE_FORMAT_MARKDOWN else VaultTemplateContract.NOTE_FORMAT_PLAIN
        templateSubtype == VaultTemplateContract.TEMPLATE_SSH -> {
            target[VaultTemplateContract.TEMPLATE_TYPE_KEY] = VaultTemplateContract.TEMPLATE_SSH
            if (sshHost.isNotBlank()) target[VaultTemplateContract.SSH_HOST] = sshHost.trim()
            if (sshPort.isNotBlank()) target[VaultTemplateContract.SSH_PORT] = sshPort.trim()
            if (sshPublicKey.isNotBlank()) target[VaultTemplateContract.SSH_PUBLIC_KEY] = sshPublicKey.trim()
        }
        templateSubtype == VaultTemplateContract.TEMPLATE_WIFI -> {
            target[VaultTemplateContract.TEMPLATE_TYPE_KEY] = VaultTemplateContract.TEMPLATE_WIFI
            if (wifiSsid.isNotBlank()) target[VaultTemplateContract.WIFI_SSID] = wifiSsid.trim()
            if (wifiSecurity.isNotBlank()) target[VaultTemplateContract.WIFI_SECURITY] = wifiSecurity.trim()
            target[VaultTemplateContract.WIFI_HIDDEN] = wifiHidden.toString()
        }
    }
}
