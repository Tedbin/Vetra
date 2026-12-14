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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.iconloader.KeePassBuiltinIcons
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.session.toZeroizableCharArray

/**
 * Kind-specific form inputs for BankCard entries mapped to standard KDBX `<String>` fields.
 */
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
        OutlinedTextField(
            value = cardHolder,
            onValueChange = onCardHolderChange,
            label = { Text(stringResource(R.string.card_holder)) },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = nextOpts,
            keyboardActions = nextActs,
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = cardExpiry,
                onValueChange = onCardExpiryChange,
                label = { Text(stringResource(R.string.card_expiry)) },
                singleLine = true,
                enabled = enabled,
                keyboardOptions = nextOpts,
                keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
            OutlinedTextField(
                value = cardBrand,
                onValueChange = onCardBrandChange,
                label = { Text(stringResource(R.string.card_brand)) },
                singleLine = true,
                enabled = enabled,
                keyboardOptions = nextOpts,
                keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
        VetraSecurePasswordField(
            state = cardCvvState,
            label = stringResource(R.string.card_cvv),
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            imeAction = ImeAction.Next,
            onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
            revealLabel = stringResource(R.string.detail_reveal),
            hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.bringIntoViewOnFocus(),
        )
        VetraSecurePasswordField(
            state = cardPinState,
            label = stringResource(R.string.card_pin),
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            imeAction = ImeAction.Next,
            onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
            revealLabel = stringResource(R.string.detail_reveal),
            hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.bringIntoViewOnFocus(),
        )
        OutlinedTextField(
            value = cardBank,
            onValueChange = onCardBankChange,
            label = { Text(stringResource(R.string.card_bank)) },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = nextOpts,
            keyboardActions = nextActs,
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        OutlinedTextField(
            value = cardBilling,
            onValueChange = onCardBillingChange,
            label = { Text(stringResource(R.string.card_billing)) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
    }
}

/**
 * Kind-specific form inputs for IdentityDoc entries mapped to standard KDBX `<String>` fields.
 */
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
    birthDate: String,
    onBirthDateChange: (String) -> Unit,
    enabled: Boolean,
    isScreenRecordingActive: Boolean,
) {
    val focus = LocalFocusManager.current
    val nextOpts = KeyboardOptions(imeAction = ImeAction.Next)
    val nextActs = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = docType,
            onValueChange = onDocTypeChange,
            label = { Text(stringResource(R.string.id_doc_type)) },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = nextOpts,
            keyboardActions = nextActs,
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        OutlinedTextField(
            value = fullName,
            onValueChange = onFullNameChange,
            label = { Text(stringResource(R.string.id_full_name)) },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = nextOpts,
            keyboardActions = nextActs,
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        VetraSecurePasswordField(
            state = docNumberState,
            label = stringResource(R.string.id_doc_number),
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            imeAction = ImeAction.Next,
            onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
            revealLabel = stringResource(R.string.detail_reveal),
            hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.bringIntoViewOnFocus(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = country,
                onValueChange = onCountryChange,
                label = { Text(stringResource(R.string.id_country)) },
                singleLine = true,
                enabled = enabled,
                keyboardOptions = nextOpts,
                keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
            OutlinedTextField(
                value = authority,
                onValueChange = onAuthorityChange,
                label = { Text(stringResource(R.string.id_authority)) },
                singleLine = true,
                enabled = enabled,
                keyboardOptions = nextOpts,
                keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = issueDate,
                onValueChange = onIssueDateChange,
                label = { Text(stringResource(R.string.id_issue_date)) },
                singleLine = true,
                enabled = enabled,
                keyboardOptions = nextOpts,
                keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
            OutlinedTextField(
                value = birthDate,
                onValueChange = onBirthDateChange,
                label = { Text(stringResource(R.string.id_birth_date)) },
                singleLine = true,
                enabled = enabled,
                keyboardOptions = nextOpts,
                keyboardActions = nextActs,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
    }
}

@Composable
internal fun EntryIconPickerRow(
    selectedIconKey: String?,
    onSelectIconKey: (String) -> Unit,
) {
    val quickIds = listOf(0, 1, 9, 13, 19, 29, 37, 39, 44, 48, 52, 58)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.edit_icon_picker), style = MaterialTheme.typography.labelMedium)
        quickIds.chunked(4).forEach { rowIds ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowIds.forEach { id ->
                    val meta = KeePassBuiltinIcons.findById(id) ?: return@forEach
                    val key = id.toString()
                    val selected = selectedIconKey == key
                    val shortLabel = meta.label.substringBefore(' ').take(8)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier.weight(1f).clickable { onSelectIconKey(key) },
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(text = meta.glyph, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                repeat(4 - rowIds.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryExpirySelectorRow(
    expiryDaysOption: Int,
    onSelectExpiryDays: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.edit_expiry_label), style = MaterialTheme.typography.labelMedium)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(
                0 to R.string.edit_expiry_never,
                30 to R.string.edit_expiry_30d,
                90 to R.string.edit_expiry_90d,
                365 to R.string.edit_expiry_365d,
            ).forEach { (days, resId) ->
                FilterChip(
                    selected = expiryDaysOption == days,
                    onClick = { onSelectExpiryDays(days) },
                    label = { Text(stringResource(resId)) },
                )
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
    val keyError = validateCustomFieldKey(
        rawKey = newFieldKey,
        kind = selectedKind,
        existingPlainKeys = customFields.map { it.first },
        existingProtectedKeys = pendingProtectedFields.map { it.first },
    )
    val keyErrorText = if (showKeyError && keyError != null) {
        stringResource(
            when (keyError) {
                CustomFieldKeyError.EMPTY -> R.string.edit_error_custom_key_empty
                CustomFieldKeyError.DUPLICATE -> R.string.edit_error_custom_key_duplicate
                CustomFieldKeyError.RESERVED -> R.string.edit_error_custom_key_reserved
            },
        )
    } else {
        null
    }

    customFields.forEachIndexed { idx, (k, v) ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("$k: $v", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { customFields.removeAt(idx) }) { Text(stringResource(R.string.detail_delete)) }
        }
    }
    pendingProtectedFields.forEachIndexed { idx, (k, _) ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("$k: ••••••••", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = {
                pendingProtectedFields[idx].second.fill('\u0000')
                pendingProtectedFields.removeAt(idx)
            }) { Text(stringResource(R.string.detail_delete)) }
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = newFieldKey,
            onValueChange = { onNewFieldKeyChange(it); if (showKeyError) showKeyError = false },
            label = { Text(stringResource(R.string.edit_field_key)) },
            isError = keyErrorText != null,
            supportingText = keyErrorText?.let { msg -> { Text(msg) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Right) }),
            modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
        )
        if (newFieldProtected) {
            VetraSecurePasswordField(
                state = newProtectedFieldState,
                label = stringResource(R.string.edit_field_value),
                isScreenRecordingActive = isScreenRecordingActive,
                revealLabel = stringResource(R.string.detail_reveal),
                hideLabel = stringResource(R.string.detail_hide),
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        } else {
            OutlinedTextField(
                value = newFieldValue,
                onValueChange = onNewFieldValueChange,
                label = { Text(stringResource(R.string.edit_field_value)) },
                singleLine = true,
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = newFieldProtected,
            onClick = onNewFieldProtectedToggle,
            label = { Text(stringResource(R.string.edit_field_protected)) },
        )
        OutlinedButton(
            onClick = {
                if (keyError != null) {
                    showKeyError = true
                    return@OutlinedButton
                }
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
                onNewFieldKeyChange("")
                showKeyError = false
            },
        ) { Text(stringResource(R.string.edit_add_custom_field)) }
    }
}
