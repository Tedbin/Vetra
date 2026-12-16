package dev.tedbin.vetra.feature.vault

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.VaultTemplateContract
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import org.json.JSONArray

private val AUX_FIELD_SHAPE = RoundedCornerShape(14.dp)
private const val SETTINGS_SUBPAGE_PREFS_NAME = "vetra_settings_subpage_prefs"
private const val KEY_PRESET_TEMPLATES_PRIMARY = "preset_custom_field_templates_json"
private const val KEY_PRESET_TEMPLATES_FALLBACK = "custom_field_templates_json"

private enum class CustomFieldPreset(val labelRes: Int, val defaultKey: String?, val protected: Boolean) {
    TEXT(R.string.edit_custom_preset_text, null, false),
    HIDDEN(R.string.edit_custom_preset_hidden, null, true),
    EMAIL(R.string.edit_custom_preset_email, "Email", false),
    PHONE(R.string.edit_custom_preset_phone, "Phone", false),
    DATE(R.string.edit_custom_preset_date, "Date", false),
}

private data class SavedCustomFieldTemplate(val id: String, val name: String, val defaultMasked: Boolean)

private fun loadSavedCustomFieldTemplates(context: Context): List<SavedCustomFieldTemplate> {
    val prefs = context.applicationContext.getSharedPreferences(SETTINGS_SUBPAGE_PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getString(KEY_PRESET_TEMPLATES_PRIMARY, null)?.takeIf { it.isNotBlank() }
        ?: prefs.getString(KEY_PRESET_TEMPLATES_FALLBACK, null)
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val array = JSONArray(raw)
        buildList(array.length()) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isEmpty()) continue
                val id = obj.optString("id").trim().ifEmpty { "$i:$name" }
                val type = obj.optString("type").trim()
                val masked = obj.optBoolean("defaultMasked", type.equals("HIDDEN", ignoreCase = true))
                add(SavedCustomFieldTemplate(id = id, name = name, defaultMasked = masked))
            }
        }
    }.getOrDefault(emptyList())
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
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val fieldColors = entryEditBorderlessFieldColors()
    val savedTemplates = remember(context) { loadSavedCustomFieldTemplates(context) }
    val revealedProtected = remember { mutableStateMapOf<Int, Boolean>() }
    var showKeyError by remember { mutableStateOf(false) }
    var showValueError by remember { mutableStateOf(false) }
    var selectedPreset by remember { mutableStateOf(CustomFieldPreset.TEXT) }
    var selectedTemplateId by remember { mutableStateOf<String?>(null) }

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
        InPlaceCustomFieldRow(
            name = k, value = v, isProtected = false, isRevealed = true,
            isScreenRecordingActive = isScreenRecordingActive, enabled = enabled,
            onNameChange = { customFields[idx] = it to v },
            onValueChange = { customFields[idx] = k to it },
            onToggleReveal = {},
            onToggleSensitive = { customFields.removeAt(idx); pendingProtectedFields.add(k to v.toCharArray()) },
            onDelete = { customFields.removeAt(idx) },
        )
    }

    pendingProtectedFields.forEachIndexed { idx, (k, chars) ->
        val isRevealed = revealedProtected[idx] == true && !isScreenRecordingActive
        InPlaceCustomFieldRow(
            name = k, value = String(chars), isProtected = true, isRevealed = isRevealed,
            isScreenRecordingActive = isScreenRecordingActive, enabled = enabled,
            onNameChange = { pendingProtectedFields[idx] = it to chars },
            onValueChange = { updated -> chars.fill('\u0000'); pendingProtectedFields[idx] = k to updated.toCharArray() },
            onToggleReveal = { revealedProtected[idx] = !isRevealed },
            onToggleSensitive = {
                val plain = String(chars)
                chars.fill('\u0000')
                pendingProtectedFields.removeAt(idx)
                revealedProtected.remove(idx)
                customFields.add(k to plain)
            },
            onDelete = {
                chars.fill('\u0000')
                pendingProtectedFields.removeAt(idx)
                revealedProtected.remove(idx)
            },
        )
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CustomFieldPreset.entries.forEach { preset ->
            VetraFilterPill(
                label = stringResource(preset.labelRes),
                selected = selectedTemplateId == null && selectedPreset == preset,
                enabled = enabled,
                onClick = {
                    selectedTemplateId = null
                    selectedPreset = preset
                    if (preset.protected != newFieldProtected) onNewFieldProtectedToggle()
                    preset.defaultKey?.let { suggestedKey ->
                        if (newFieldKey.isBlank() || CustomFieldPreset.entries.any { it.defaultKey == newFieldKey } || savedTemplates.any { it.name == newFieldKey }) {
                            onNewFieldKeyChange(suggestedKey)
                        }
                    }
                },
            )
        }
        savedTemplates.forEach { tpl ->
            VetraFilterPill(
                label = tpl.name,
                selected = selectedTemplateId == tpl.id,
                enabled = enabled,
                onClick = {
                    selectedTemplateId = tpl.id
                    onNewFieldKeyChange(tpl.name)
                    if (tpl.defaultMasked != newFieldProtected) onNewFieldProtectedToggle()
                    if (showKeyError) showKeyError = false
                },
            )
        }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = newFieldKey, onValueChange = { onNewFieldKeyChange(it); if (showKeyError) showKeyError = false },
            label = { Text(stringResource(R.string.edit_field_key)) }, isError = keyErrorText != null,
            supportingText = keyErrorText?.let { msg -> { Text(msg) } }, singleLine = true, enabled = enabled,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Right) }),
            shape = AUX_FIELD_SHAPE, colors = fieldColors, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
        )
        if (newFieldProtected) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                VetraSecurePasswordField(
                    state = newProtectedFieldState, label = stringResource(R.string.edit_field_value),
                    errorText = valueErrorText, enabled = enabled, isScreenRecordingActive = isScreenRecordingActive,
                    imeAction = ImeAction.Next, onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
                    revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
                    modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
                )
            }
        } else {
            OutlinedTextField(
                value = newFieldValue, onValueChange = { onNewFieldValueChange(it); if (showValueError) showValueError = false },
                label = { Text(stringResource(R.string.edit_field_value)) }, isError = valueErrorText != null,
                supportingText = valueErrorText?.let { msg -> { Text(msg) } }, singleLine = true, enabled = enabled,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                shape = AUX_FIELD_SHAPE, colors = fieldColors, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(
            selected = newFieldProtected, enabled = enabled, onClick = onNewFieldProtectedToggle,
            label = { Text(stringResource(R.string.edit_field_protected)) },
        )
        OutlinedButton(
            enabled = enabled,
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
                onNewFieldKeyChange(""); selectedTemplateId = null; showKeyError = false; showValueError = false
            },
        ) { Text(stringResource(R.string.edit_add_custom_field)) }
    }
}

@Composable
private fun InPlaceCustomFieldRow(
    name: String,
    value: String,
    isProtected: Boolean,
    isRevealed: Boolean,
    isScreenRecordingActive: Boolean,
    enabled: Boolean,
    onNameChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
    onToggleReveal: () -> Unit,
    onToggleSensitive: () -> Unit,
    onDelete: () -> Unit,
) {
    val fieldColors = entryEditBorderlessFieldColors()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = onNameChange, label = { Text(stringResource(R.string.edit_field_key)) },
                    singleLine = true, enabled = enabled, shape = AUX_FIELD_SHAPE, colors = fieldColors,
                    modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
                )
                OutlinedTextField(
                    value = value, onValueChange = onValueChange, label = { Text(stringResource(R.string.edit_field_value)) },
                    singleLine = true, enabled = enabled,
                    visualTransformation = if (isProtected && !isRevealed) PasswordVisualTransformation() else VisualTransformation.None,
                    shape = AUX_FIELD_SHAPE, colors = fieldColors, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
                )
            }
            Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                if (isProtected) {
                    IconButton(enabled = enabled && !isScreenRecordingActive, onClick = onToggleReveal, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                        Icon(
                            imageVector = if (isRevealed) VetraActionIcons.VisibilityOff else VetraActionIcons.Visibility,
                            contentDescription = stringResource(if (isRevealed) R.string.detail_hide else R.string.detail_reveal),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp),
                        )
                    }
                }
                IconButton(enabled = enabled, onClick = onToggleSensitive, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(
                        imageVector = if (isProtected) VetraIcons.LockClosed else VetraIcons.LockOpen,
                        contentDescription = stringResource(if (isProtected) R.string.edit_custom_field_mark_plain else R.string.edit_custom_field_mark_sensitive),
                        tint = if (isProtected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(enabled = enabled, onClick = onDelete, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(VetraActionIcons.Delete, contentDescription = stringResource(R.string.edit_custom_field_delete_desc), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                }
            }
        }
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
