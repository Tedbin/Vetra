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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.iconloader.KeePassBuiltinIcons
import dev.tedbin.vetra.core.model.CustomIconMeta
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.VaultTemplateContract
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Composable
internal fun BankCardEditorSection(
    cardNumberState: TextFieldState,
    cardCvvState: TextFieldState,
    cardPinState: TextFieldState,
    cardHolder: String,
    onCardHolderChange: (String) -> Unit,
    cardExpiry: String,
    onCardExpiryChange: (String) -> Unit,
    cardBrand: String,
    onCardBrandChange: (String) -> Unit,
    cardBank: String,
    onCardBankChange: (String) -> Unit,
    cardBilling: String,
    onCardBillingChange: (String) -> Unit,
    enabled: Boolean,
    isScreenRecordingActive: Boolean,
) {
    val focus = LocalFocusManager.current
    val nextOpts = KeyboardOptions(imeAction = ImeAction.Next)
    val nextActs = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
    val groupedPreview = VaultTemplateContract.formatCardNumberGrouped(cardNumberState.text)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        VetraSecurePasswordField(
            state = cardNumberState,
            label = stringResource(R.string.card_number),
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            imeAction = ImeAction.Next,
            onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
            revealLabel = stringResource(R.string.detail_reveal),
            hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.bringIntoViewOnFocus(),
        )
        if (groupedPreview.isNotEmpty()) {
            val masked = if (isScreenRecordingActive) {
                stringResource(R.string.card_number_preview_masked)
            } else {
                val tail = groupedPreview.takeLast(4)
                stringResource(R.string.card_number_grouped_hint, "•••• •••• •••• $tail")
            }
            Text(text = masked, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedTextField(
            value = cardHolder, onValueChange = onCardHolderChange, label = { Text(stringResource(R.string.card_holder)) },
            singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = cardExpiry, onValueChange = onCardExpiryChange, label = { Text(stringResource(R.string.card_expiry)) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
            OutlinedTextField(
                value = cardBrand, onValueChange = onCardBrandChange, label = { Text(stringResource(R.string.card_brand)) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
        VetraSecurePasswordField(
            state = cardCvvState, label = stringResource(R.string.card_cvv), enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive, imeAction = ImeAction.Next,
            onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
            revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.bringIntoViewOnFocus(),
        )
        VetraSecurePasswordField(
            state = cardPinState, label = stringResource(R.string.card_pin), enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive, imeAction = ImeAction.Next,
            onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
            revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.bringIntoViewOnFocus(),
        )
        OutlinedTextField(
            value = cardBank, onValueChange = onCardBankChange, label = { Text(stringResource(R.string.card_bank)) },
            singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        OutlinedTextField(
            value = cardBilling, onValueChange = onCardBillingChange, label = { Text(stringResource(R.string.card_billing)) },
            enabled = enabled, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
    }
}

@Composable
internal fun IdentityDocEditorSection(
    docType: String,
    onDocTypeChange: (String) -> Unit,
    fullName: String,
    onFullNameChange: (String) -> Unit,
    docNumberState: TextFieldState,
    country: String,
    onCountryChange: (String) -> Unit,
    authority: String,
    onAuthorityChange: (String) -> Unit,
    issueDate: String,
    onIssueDateChange: (String) -> Unit,
    expiryDate: String,
    onExpiryDateChange: (String) -> Unit,
    birthDate: String,
    onBirthDateChange: (String) -> Unit,
    enabled: Boolean,
    isScreenRecordingActive: Boolean,
    onAttachEncryptedPhoto: (() -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    val nextOpts = KeyboardOptions(imeAction = ImeAction.Next)
    val nextActs = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = docType, onValueChange = onDocTypeChange, label = { Text(stringResource(R.string.id_doc_type)) },
            singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        OutlinedTextField(
            value = fullName, onValueChange = onFullNameChange, label = { Text(stringResource(R.string.id_full_name)) },
            singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        VetraSecurePasswordField(
            state = docNumberState, label = stringResource(R.string.id_doc_number), enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive, imeAction = ImeAction.Next,
            onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
            revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.bringIntoViewOnFocus(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = country, onValueChange = onCountryChange, label = { Text(stringResource(R.string.id_country)) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
            OutlinedTextField(
                value = authority, onValueChange = onAuthorityChange, label = { Text(stringResource(R.string.id_authority)) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = issueDate, onValueChange = onIssueDateChange, label = { Text(stringResource(R.string.id_issue_date)) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
            OutlinedTextField(
                value = expiryDate, onValueChange = onExpiryDateChange, label = { Text(stringResource(R.string.id_expiry_date)) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
        OutlinedTextField(
            value = birthDate, onValueChange = onBirthDateChange, label = { Text(stringResource(R.string.id_birth_date)) },
            singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        if (onAttachEncryptedPhoto != null) {
            OutlinedButton(enabled = enabled, onClick = onAttachEncryptedPhoto, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.id_attach_encrypted_photo))
            }
        }
    }
}

@Composable
internal fun SshKeyEditorSection(
    username: String,
    onUsernameChange: (String) -> Unit,
    host: String,
    onHostChange: (String) -> Unit,
    port: String,
    onPortChange: (String) -> Unit,
    publicKey: String,
    onPublicKeyChange: (String) -> Unit,
    privateKeyState: TextFieldState,
    enabled: Boolean,
    isScreenRecordingActive: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = host, onValueChange = onHostChange, label = { Text(stringResource(R.string.ssh_host_label)) },
                singleLine = true, enabled = enabled, modifier = Modifier.weight(2f).bringIntoViewOnFocus(),
            )
            OutlinedTextField(
                value = port, onValueChange = { portStr -> onPortChange(portStr.filter { it.isDigit() }.take(5)) },
                label = { Text(stringResource(R.string.ssh_port_label)) }, singleLine = true, enabled = enabled,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
        OutlinedTextField(
            value = username, onValueChange = onUsernameChange, label = { Text(stringResource(R.string.detail_username)) },
            singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        OutlinedTextField(
            value = publicKey, onValueChange = onPublicKeyChange, label = { Text(stringResource(R.string.ssh_public_key_label)) },
            minLines = 2, enabled = enabled, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        VetraSecurePasswordField(
            state = privateKeyState, label = stringResource(R.string.ssh_private_key_label), enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.bringIntoViewOnFocus(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WifiEditorSection(
    ssid: String,
    onSsidChange: (String) -> Unit,
    security: String,
    onSecurityChange: (String) -> Unit,
    passwordState: TextFieldState,
    hidden: Boolean,
    onHiddenToggle: () -> Unit,
    enabled: Boolean,
    isScreenRecordingActive: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = ssid, onValueChange = onSsidChange, label = { Text(stringResource(R.string.wifi_ssid_label)) },
            singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        Text(stringResource(R.string.wifi_security_label), style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            VaultTemplateContract.WIFI_SECURITY_MODES.forEach { mode ->
                FilterChip(selected = security == mode, enabled = enabled, onClick = { onSecurityChange(mode) }, label = { Text(mode) })
            }
            FilterChip(
                selected = hidden, enabled = enabled, onClick = onHiddenToggle,
                label = { Text(stringResource(R.string.wifi_hidden_network)) },
            )
        }
        VetraSecurePasswordField(
            state = passwordState, label = stringResource(R.string.wifi_password_label), enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.bringIntoViewOnFocus(),
        )
    }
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
            TextButton(onClick = { showAllBuiltin = !showAllBuiltin }) {
                Text(
                    if (showAllBuiltin) stringResource(R.string.edit_icon_show_less)
                    else stringResource(R.string.edit_icon_show_all, allBuiltin.size),
                )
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
                        modifier = Modifier.weight(1f).clickable { onSelectIconKey(key) },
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
                        selected = selectedIconKey == key,
                        onClick = { onSelectIconKey(key) },
                        label = { Text(icon.name?.take(12) ?: icon.uuid.take(8)) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun CustomFieldsEditorSection(
    selectedKind: EntryKind,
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
    val focus = LocalFocusManager.current
    var showKeyError by remember { mutableStateOf(false) }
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

    customFields.forEachIndexed { idx, (k, v) ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("$k: $v", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { customFields.removeAt(idx) }) { Text(stringResource(R.string.detail_delete)) }
        }
    }
    pendingProtectedFields.forEachIndexed { idx, (k, _) ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("$k: ••••••••", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { pendingProtectedFields[idx].second.fill('\u0000'); pendingProtectedFields.removeAt(idx) }) { Text(stringResource(R.string.detail_delete)) }
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = newFieldKey, onValueChange = { onNewFieldKeyChange(it); if (showKeyError) showKeyError = false },
            label = { Text(stringResource(R.string.edit_field_key)) }, isError = keyErrorText != null,
            supportingText = keyErrorText?.let { msg -> { Text(msg) } }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Right) }),
            modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
        )
        if (newFieldProtected) {
            VetraSecurePasswordField(
                state = newProtectedFieldState, label = stringResource(R.string.edit_field_value),
                isScreenRecordingActive = isScreenRecordingActive,
                revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        } else {
            OutlinedTextField(
                value = newFieldValue, onValueChange = onNewFieldValueChange, label = { Text(stringResource(R.string.edit_field_value)) },
                singleLine = true, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = newFieldProtected, onClick = onNewFieldProtectedToggle, label = { Text(stringResource(R.string.edit_field_protected)) })
        OutlinedButton(
            onClick = {
                if (keyError != null) { showKeyError = true; return@OutlinedButton }
                val hasVal = if (newFieldProtected) newProtectedFieldState.text.isNotEmpty() else newFieldValue.isNotBlank()
                if (!hasVal) return@OutlinedButton
                if (newFieldProtected) {
                    val chars = newProtectedFieldState.text.toZeroizableCharArray()
                    newProtectedFieldState.clearText()
                    pendingProtectedFields.add(newFieldKey.trim() to chars)
                } else {
                    customFields.add(newFieldKey.trim() to newFieldValue.trim())
                    onNewFieldValueChange("")
                }
                onNewFieldKeyChange(""); showKeyError = false
            },
        ) { Text(stringResource(R.string.edit_add_custom_field)) }
    }
}
