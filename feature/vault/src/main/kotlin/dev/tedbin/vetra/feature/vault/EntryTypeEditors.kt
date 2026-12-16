package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.model.VaultTemplateContract

private val FIELD_SHAPE = RoundedCornerShape(14.dp)

@Composable
internal fun BankCardEditorSection(
    cardNumberState: TextFieldState,
    cardCvvState: TextFieldState,
    cardPinState: TextFieldState,
    cardHolder: String, onCardHolderChange: (String) -> Unit,
    cardExpiry: String, onCardExpiryChange: (String) -> Unit,
    cardBrand: String, onCardBrandChange: (String) -> Unit,
    cardBank: String, onCardBankChange: (String) -> Unit,
    cardBilling: String, onCardBillingChange: (String) -> Unit,
    enabled: Boolean, isScreenRecordingActive: Boolean,
    cardType: String = "", onCardTypeChange: ((String) -> Unit)? = null,
    cardPhotoBytes: ByteArray? = null,
    cardBackPhotoBytes: ByteArray? = null,
    onCustomizeCardFace: (() -> Unit)? = null,
    onPickFrontPhoto: (() -> Unit)? = null,
    onPickBackPhoto: (() -> Unit)? = null,
    onRemoveFrontPhoto: (() -> Unit)? = null,
    onRemoveBackPhoto: (() -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    val nextOpts = KeyboardOptions(imeAction = ImeAction.Next)
    val nextActs = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
    val groupedPreview = VaultTemplateContract.formatCardNumberGrouped(cardNumberState.text)
    var localCardType by remember(cardType) { mutableStateOf(cardType) }
    val activeCardType = if (onCardTypeChange != null) cardType else localCardType

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BankCardEditorFacePreview(
            bank = cardBank,
            brand = cardBrand,
            holder = cardHolder,
            expiry = cardExpiry,
            groupedDigits = groupedPreview,
            cardPhotoBytes = cardPhotoBytes,
            isScreenRecordingActive = isScreenRecordingActive,
            enabled = enabled,
            onCustomizeCardFace = onCustomizeCardFace ?: onPickFrontPhoto,
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            VetraSecurePasswordField(
                state = cardNumberState, label = stringResource(R.string.card_number), enabled = enabled,
                isScreenRecordingActive = isScreenRecordingActive, imeAction = ImeAction.Next,
                onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
                revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
                modifier = Modifier.bringIntoViewOnFocus(),
            )
            if (groupedPreview.isNotEmpty()) {
                val masked = if (isScreenRecordingActive) {
                    stringResource(R.string.card_number_preview_masked)
                } else {
                    stringResource(R.string.card_number_grouped_hint, "•••• •••• •••• ${groupedPreview.takeLast(4)}")
                }
                Text(
                    text = masked,
                    style = VetraSecretTypography.passwordMono.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        BankCardTypeDropdown(
            selectedType = activeCardType,
            onSelectType = { next ->
                localCardType = next
                onCardTypeChange?.invoke(next)
            },
            enabled = enabled,
        )
        OutlinedTextField(
            value = cardHolder, onValueChange = onCardHolderChange, label = { Text(stringResource(R.string.card_holder)) },
            singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
            shape = FIELD_SHAPE, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = cardExpiry,
                onValueChange = { onCardExpiryChange(formatMonthYearExpiryInput(it)) },
                label = { Text(stringResource(R.string.card_expiry)) },
                placeholder = { Text(stringResource(R.string.wallet_expiry_placeholder)) },
                singleLine = true, enabled = enabled,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                keyboardActions = nextActs,
                shape = FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
            OutlinedTextField(
                value = cardBrand, onValueChange = onCardBrandChange, label = { Text(stringResource(R.string.card_brand)) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                shape = FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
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
        }
        OutlinedTextField(
            value = cardBank, onValueChange = onCardBankChange, label = { Text(stringResource(R.string.card_bank)) },
            singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
            shape = FIELD_SHAPE, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        BankCardCollapsibleBillingAddress(
            cardBilling = cardBilling,
            onCardBillingChange = onCardBillingChange,
            enabled = enabled,
        )
        WalletDualPhotoPickerSection(
            sectionTitle = stringResource(R.string.wallet_section_card_photos),
            frontPhotoBytes = cardPhotoBytes,
            backPhotoBytes = cardBackPhotoBytes,
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            onPickFrontPhoto = onPickFrontPhoto ?: onCustomizeCardFace,
            onPickBackPhoto = onPickBackPhoto,
            onRemoveFrontPhoto = onRemoveFrontPhoto,
            onRemoveBackPhoto = onRemoveBackPhoto,
        )
    }
}

@Composable
internal fun IdentityDocEditorSection(
    docType: String, onDocTypeChange: (String) -> Unit,
    fullName: String, onFullNameChange: (String) -> Unit,
    docNumberState: TextFieldState,
    country: String, onCountryChange: (String) -> Unit,
    authority: String, onAuthorityChange: (String) -> Unit,
    issueDate: String, onIssueDateChange: (String) -> Unit,
    expiryDate: String, onExpiryDateChange: (String) -> Unit,
    birthDate: String, onBirthDateChange: (String) -> Unit,
    enabled: Boolean, isScreenRecordingActive: Boolean,
    onAttachEncryptedPhoto: (() -> Unit)? = null,
    nationality: String = "", onNationalityChange: ((String) -> Unit)? = null,
    frontPhotoBytes: ByteArray? = null,
    backPhotoBytes: ByteArray? = null,
    onPickFrontPhoto: (() -> Unit)? = null,
    onPickBackPhoto: (() -> Unit)? = null,
    onRemoveFrontPhoto: (() -> Unit)? = null,
    onRemoveBackPhoto: (() -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    val nextOpts = KeyboardOptions(imeAction = ImeAction.Next)
    val nextActs = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
    val datePlaceholder = stringResource(R.string.wallet_doc_date_placeholder)
    val docNumberHintRes = remember(docType) { resolveDocNumberHintRes(docType) }
    var localNationality by remember(nationality) { mutableStateOf(nationality) }
    val activeNationality = if (onNationalityChange != null) nationality else localNationality

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        IdentityDocTypeDropdown(
            docType = docType,
            onDocTypeChange = onDocTypeChange,
            enabled = enabled,
        )
        OutlinedTextField(
            value = fullName, onValueChange = onFullNameChange, label = { Text(stringResource(R.string.id_full_name)) },
            singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
            shape = FIELD_SHAPE, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            VetraSecurePasswordField(
                state = docNumberState, label = stringResource(R.string.id_doc_number), enabled = enabled,
                isScreenRecordingActive = isScreenRecordingActive, imeAction = ImeAction.Next,
                onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
                revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
                modifier = Modifier.bringIntoViewOnFocus(),
            )
            Text(
                text = stringResource(docNumberHintRes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = country, onValueChange = onCountryChange, label = { Text(stringResource(R.string.id_country)) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                shape = FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
            OutlinedTextField(
                value = authority, onValueChange = onAuthorityChange, label = { Text(stringResource(R.string.id_authority)) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                shape = FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
        OutlinedTextField(
            value = activeNationality,
            onValueChange = { next ->
                localNationality = next
                onNationalityChange?.invoke(next)
            },
            label = { Text(stringResource(R.string.wallet_doc_nationality)) },
            singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
            shape = FIELD_SHAPE, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = issueDate, onValueChange = onIssueDateChange, label = { Text(stringResource(R.string.id_issue_date)) },
                placeholder = { Text(datePlaceholder) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                shape = FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
            OutlinedTextField(
                value = expiryDate, onValueChange = onExpiryDateChange, label = { Text(stringResource(R.string.id_expiry_date)) },
                placeholder = { Text(datePlaceholder) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                shape = FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
        OutlinedTextField(
            value = birthDate, onValueChange = onBirthDateChange, label = { Text(stringResource(R.string.id_birth_date)) },
            placeholder = { Text(datePlaceholder) },
            singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
            shape = FIELD_SHAPE, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        WalletDualPhotoPickerSection(
            sectionTitle = stringResource(R.string.wallet_photo_section_doc),
            frontPhotoBytes = frontPhotoBytes,
            backPhotoBytes = backPhotoBytes,
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            onPickFrontPhoto = onPickFrontPhoto ?: onAttachEncryptedPhoto,
            onPickBackPhoto = onPickBackPhoto ?: onAttachEncryptedPhoto,
            onRemoveFrontPhoto = onRemoveFrontPhoto,
            onRemoveBackPhoto = onRemoveBackPhoto,
        )
    }
}

@Composable
internal fun SshKeyEditorSection(
    username: String, onUsernameChange: (String) -> Unit,
    host: String, onHostChange: (String) -> Unit,
    port: String, onPortChange: (String) -> Unit,
    publicKey: String, onPublicKeyChange: (String) -> Unit,
    privateKeyState: TextFieldState,
    enabled: Boolean, isScreenRecordingActive: Boolean,
) {
    val focus = LocalFocusManager.current
    val nextOpts = KeyboardOptions(imeAction = ImeAction.Next)
    val nextActs = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = host, onValueChange = onHostChange, label = { Text(stringResource(R.string.ssh_host_label)) },
                    singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                    shape = FIELD_SHAPE, modifier = Modifier.weight(2f).bringIntoViewOnFocus(),
                )
                OutlinedTextField(
                    value = port, onValueChange = { portStr -> onPortChange(portStr.filter { it.isDigit() }.take(5)) },
                    label = { Text(stringResource(R.string.ssh_port_label)) }, singleLine = true, enabled = enabled,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    keyboardActions = nextActs, shape = FIELD_SHAPE, modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
                )
            }
            OutlinedTextField(
                value = username, onValueChange = onUsernameChange, label = { Text(stringResource(R.string.detail_username)) },
                singleLine = true, enabled = enabled, keyboardOptions = nextOpts, keyboardActions = nextActs,
                shape = FIELD_SHAPE, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
            )
            OutlinedTextField(
                value = publicKey, onValueChange = onPublicKeyChange, label = { Text(stringResource(R.string.ssh_public_key_label)) },
                minLines = 2, enabled = enabled, shape = FIELD_SHAPE, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
            )
            VetraSecurePasswordField(
                state = privateKeyState, label = stringResource(R.string.ssh_private_key_label), enabled = enabled,
                isScreenRecordingActive = isScreenRecordingActive, singleLine = false,
                revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
                modifier = Modifier.bringIntoViewOnFocus(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WifiEditorSection(
    ssid: String, onSsidChange: (String) -> Unit,
    security: String, onSecurityChange: (String) -> Unit,
    passwordState: TextFieldState,
    hidden: Boolean, onHiddenToggle: () -> Unit,
    enabled: Boolean, isScreenRecordingActive: Boolean,
) {
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = ssid, onValueChange = onSsidChange, label = { Text(stringResource(R.string.wifi_ssid_label)) },
            singleLine = true, enabled = enabled, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
            shape = FIELD_SHAPE, modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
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
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            VetraSecurePasswordField(
                state = passwordState, label = stringResource(R.string.wifi_password_label), enabled = enabled,
                isScreenRecordingActive = isScreenRecordingActive, imeAction = ImeAction.Next,
                onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
                revealLabel = stringResource(R.string.detail_reveal), hideLabel = stringResource(R.string.detail_hide),
                modifier = Modifier.bringIntoViewOnFocus(),
            )
        }
    }
}
