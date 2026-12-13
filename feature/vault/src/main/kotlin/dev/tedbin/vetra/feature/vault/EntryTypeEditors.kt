package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.OutlinedButton
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.material3.Button
import dev.tedbin.vetra.core.designsystem.VetraIcons
import androidx.compose.ui.Alignment
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.iconloader.KeePassBuiltinIcons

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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        VetraSecurePasswordField(
            state = cardNumberState,
            label = stringResource(R.string.card_number),
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            revealLabel = stringResource(R.string.detail_reveal),
            hideLabel = stringResource(R.string.detail_hide),
        )
        OutlinedTextField(
            value = cardHolder,
            onValueChange = onCardHolderChange,
            label = { Text(stringResource(R.string.card_holder)) },
            singleLine = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = cardExpiry,
                onValueChange = onCardExpiryChange,
                label = { Text(stringResource(R.string.card_expiry)) },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = cardBrand,
                onValueChange = onCardBrandChange,
                label = { Text(stringResource(R.string.card_brand)) },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
        }
        VetraSecurePasswordField(
            state = cardCvvState,
            label = stringResource(R.string.card_cvv),
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            revealLabel = stringResource(R.string.detail_reveal),
            hideLabel = stringResource(R.string.detail_hide),
        )
        VetraSecurePasswordField(
            state = cardPinState,
            label = stringResource(R.string.card_pin),
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            revealLabel = stringResource(R.string.detail_reveal),
            hideLabel = stringResource(R.string.detail_hide),
        )
        OutlinedTextField(
            value = cardBank,
            onValueChange = onCardBankChange,
            label = { Text(stringResource(R.string.card_bank)) },
            singleLine = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = cardBilling,
            onValueChange = onCardBillingChange,
            label = { Text(stringResource(R.string.card_billing)) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = docType,
            onValueChange = onDocTypeChange,
            label = { Text(stringResource(R.string.id_doc_type)) },
            singleLine = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = fullName,
            onValueChange = onFullNameChange,
            label = { Text(stringResource(R.string.id_full_name)) },
            singleLine = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        VetraSecurePasswordField(
            state = docNumberState,
            label = stringResource(R.string.id_doc_number),
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            revealLabel = stringResource(R.string.detail_reveal),
            hideLabel = stringResource(R.string.detail_hide),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = country,
                onValueChange = onCountryChange,
                label = { Text(stringResource(R.string.id_country)) },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = authority,
                onValueChange = onAuthorityChange,
                label = { Text(stringResource(R.string.id_authority)) },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = issueDate,
                onValueChange = onIssueDateChange,
                label = { Text(stringResource(R.string.id_issue_date)) },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = birthDate,
                onValueChange = onBirthDateChange,
                label = { Text(stringResource(R.string.id_birth_date)) },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Horizontal selector for standard KeePass 0..68 built-in icons.
 */
@Composable
internal fun EntryIconPickerRow(
    selectedIconKey: String?,
    onSelectIconKey: (String) -> Unit,
) {
    val quickIds = listOf(0, 1, 9, 13, 19, 29, 37, 39, 44, 48, 52, 58, 61, 66)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.edit_icon_picker), style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            quickIds.forEach { id ->
                val meta = KeePassBuiltinIcons.findById(id) ?: return@forEach
                val key = id.toString()
                FilterChip(
                    selected = selectedIconKey == key,
                    onClick = { onSelectIconKey(key) },
                    label = { Text(meta.glyph) },
                )
            }
        }
    }
}

/**
 * Entry expiration quick selector (Never / 30d / 90d / 365d).
 */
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
    Text(stringResource(R.string.detail_custom_fields), style = MaterialTheme.typography.titleSmall)
    customFields.forEachIndexed { idx, (k, v) ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$k: $v", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { customFields.removeAt(idx) }) { Text(stringResource(R.string.detail_delete)) }
        }
    }
    pendingProtectedFields.forEachIndexed { idx, (k, _) ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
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
            onValueChange = onNewFieldKeyChange,
            label = { Text(stringResource(R.string.edit_field_key)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        if (newFieldProtected) {
            VetraSecurePasswordField(
                state = newProtectedFieldState,
                label = stringResource(R.string.edit_field_value),
                isScreenRecordingActive = isScreenRecordingActive,
                revealLabel = stringResource(R.string.detail_reveal),
                hideLabel = stringResource(R.string.detail_hide),
                modifier = Modifier.weight(1f),
            )
        } else {
            OutlinedTextField(
                value = newFieldValue,
                onValueChange = onNewFieldValueChange,
                label = { Text(stringResource(R.string.edit_field_value)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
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
            enabled = newFieldKey.isNotBlank() &&
                (if (newFieldProtected) newProtectedFieldState.text.isNotEmpty() else newFieldValue.isNotBlank()),
            onClick = {
                if (newFieldProtected) {
                    val chars = newProtectedFieldState.text.toZeroizableCharArray()
                    newProtectedFieldState.clearText()
                    pendingProtectedFields.add(newFieldKey.trim() to chars)
                } else {
                    customFields.add(newFieldKey.trim() to newFieldValue.trim())
                    onNewFieldValueChange("")
                }
                onNewFieldKeyChange("")
            },
        ) { Text(stringResource(R.string.edit_add_custom_field)) }
    }
}

@Composable
internal fun EntryTotpQrInputRow(
    totpState: TextFieldState,
    enabled: Boolean,
    isScreenRecordingActive: Boolean,
    onOpenScanner: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        VetraSecurePasswordField(
            state = totpState,
            label = stringResource(R.string.edit_totp_label),
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            revealLabel = stringResource(R.string.detail_reveal),
            hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.weight(1f),
        )
        FilledTonalIconButton(enabled = enabled, onClick = onOpenScanner) {
            Icon(
                imageVector = VetraIcons.QrCode,
                contentDescription = stringResource(R.string.edit_scan_qr),
            )
        }
    }
}

@Composable
internal fun EntryEditTopBar(
    isEditing: Boolean,
    isSaving: Boolean,
    isLoadingExisting: Boolean,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(enabled = !isSaving, onClick = onCancel) {
            Icon(VetraIcons.Close, contentDescription = stringResource(R.string.edit_cancel))
        }
        Text(
            text = stringResource(if (isEditing) R.string.edit_edit_entry else R.string.edit_new_entry),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Button(enabled = !isSaving && !isLoadingExisting, onClick = onSave) {
            Text(stringResource(R.string.edit_save))
        }
    }
}
