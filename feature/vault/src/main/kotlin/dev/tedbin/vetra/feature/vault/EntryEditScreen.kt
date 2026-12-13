package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.session.toZeroizableCharArray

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
    isScreenRecordingActive: Boolean = false,
    state: EntryEditUiState,
    onEvent: (EntryEditEvent) -> Unit,
    onCancelClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLoadingExisting = existingEntryUuid != null && existingDetail == null
    val formKey = "${existingEntryUuid.orEmpty()}:${existingDetail != null}"
    var selectedKind by remember(formKey) { mutableStateOf(existingDetail?.summary?.kind ?: EntryKind.Login) }
    var selectedGroupUuid by remember(formKey) { mutableStateOf(existingDetail?.summary?.groupUuid ?: defaultGroupUuid) }
    var isFavorite by remember(formKey) { mutableStateOf(existingDetail?.summary?.isFavorite ?: false) }
    var selectedIconKey by remember(formKey) { mutableStateOf(existingDetail?.summary?.iconKey) }
    var expiryDaysOption by remember(formKey) { mutableIntStateOf(0) }
    var title by remember(formKey) { mutableStateOf(initialTitle) }
    var username by remember(formKey) { mutableStateOf(initialUsername) }
    var urlsMultiline by remember(formKey) { mutableStateOf(initialUrl) }
    var tagsCsv by remember(formKey) { mutableStateOf(existingDetail?.summary?.tags?.joinToString(", ") ?: "") }
    var notes by remember(formKey) { mutableStateOf(initialNotes) }
    var noteMarkdown by remember(formKey) {
        mutableStateOf(existingDetail?.plainField("VETRA_NOTE_FORMAT").equals("markdown", ignoreCase = true))
    }
    var clearExistingTotp by remember(formKey) { mutableStateOf(false) }
    var showTotpQrSheet by remember { mutableStateOf(false) }
    var showCustomFieldsEditor by remember(formKey) { mutableStateOf(existingDetail?.customFields?.isNotEmpty() == true) }

    var cardHolder by remember(formKey) { mutableStateOf(existingDetail?.plainField("CardHolder").orEmpty()) }
    var cardExpiry by remember(formKey) { mutableStateOf(existingDetail?.plainField("CardExpiry").orEmpty()) }
    var cardBrand by remember(formKey) { mutableStateOf(existingDetail?.plainField("CardBrand").orEmpty()) }
    var cardBank by remember(formKey) { mutableStateOf(existingDetail?.plainField("CardBank").orEmpty()) }
    var cardBilling by remember(formKey) { mutableStateOf(existingDetail?.plainField("CardBillingAddress").orEmpty()) }

    var docType by remember(formKey) { mutableStateOf(existingDetail?.plainField("DocType").orEmpty()) }
    var fullName by remember(formKey) { mutableStateOf(existingDetail?.plainField("DocFullName").orEmpty()) }
    var issuingCountry by remember(formKey) { mutableStateOf(existingDetail?.plainField("DocIssuingCountry").orEmpty()) }
    var issuingAuthority by remember(formKey) { mutableStateOf(existingDetail?.plainField("DocIssuingAuthority").orEmpty()) }
    var issueDate by remember(formKey) { mutableStateOf(existingDetail?.plainField("DocIssueDate").orEmpty()) }
    var birthDate by remember(formKey) { mutableStateOf(existingDetail?.plainField("DocBirthDate").orEmpty()) }

    val reservedKeys = remember {
        setOf(
            "CardNumber", "CardHolder", "CardExpiry", "CardCvv", "CardPin", "CardBrand", "CardBank",
            "CardBillingAddress", "DocType", "DocFullName", "DocNumber", "DocIssuingCountry",
            "DocIssuingAuthority", "DocIssueDate", "DocBirthDate", "VETRA_NOTE_FORMAT",
        )
    }
    val customFields = remember(formKey) {
        mutableStateListOf<Pair<String, String>>().apply {
            existingDetail?.customFields
                ?.filter { !it.isProtected && it.plainValue != null && it.key !in reservedKeys }
                ?.forEach { add(it.key to it.plainValue!!) }
        }
    }
    var newFieldKey by remember(formKey) { mutableStateOf("") }
    var newFieldValue by remember(formKey) { mutableStateOf("") }
    var newFieldProtected by remember(formKey) { mutableStateOf(false) }
    val newProtectedFieldState = remember(formKey) { TextFieldState() }
    val pendingProtectedFields = remember(formKey) { mutableStateListOf<Pair<String, CharArray>>() }

    val passwordState = remember(formKey) { TextFieldState() }
    val totpState = remember(formKey) { TextFieldState() }
    val cardNumberState = remember(formKey) { TextFieldState() }
    val cardCvvState = remember(formKey) { TextFieldState() }
    val cardPinState = remember(formKey) { TextFieldState() }
    val docNumberState = remember(formKey) { TextFieldState() }

    fun clearAllSecretStates() {
        passwordState.clearText(); totpState.clearText(); cardNumberState.clearText()
        cardCvvState.clearText(); cardPinState.clearText(); docNumberState.clearText()
        newProtectedFieldState.clearText()
        pendingProtectedFields.forEach { it.second.fill('\u0000') }
        pendingProtectedFields.clear()
    }

    fun submitSave() {
        val pwChars = if (passwordState.text.isNotEmpty()) passwordState.text.toZeroizableCharArray() else null
        val totpChars = when {
            clearExistingTotp -> CharArray(0)
            totpState.text.isNotEmpty() -> totpState.text.toZeroizableCharArray()
            else -> null
        }
        val protectedMap = LinkedHashMap<String, CharArray>()
        if (selectedKind == EntryKind.BankCard) {
            if (cardNumberState.text.isNotEmpty()) protectedMap["CardNumber"] = cardNumberState.text.toZeroizableCharArray()
            if (cardCvvState.text.isNotEmpty()) protectedMap["CardCvv"] = cardCvvState.text.toZeroizableCharArray()
            if (cardPinState.text.isNotEmpty()) protectedMap["CardPin"] = cardPinState.text.toZeroizableCharArray()
        } else if (selectedKind == EntryKind.IdentityDoc && docNumberState.text.isNotEmpty()) {
            protectedMap["DocNumber"] = docNumberState.text.toZeroizableCharArray()
        }
        pendingProtectedFields.forEach { (k, chars) ->
            if (chars.isNotEmpty()) protectedMap[k] = chars.copyOf()
        }

        val plainMap = LinkedHashMap<String, String>()
        customFields.forEach { (k, v) -> plainMap[k] = v }
        when (selectedKind) {
            EntryKind.BankCard -> {
                if (cardHolder.isNotBlank()) plainMap["CardHolder"] = cardHolder.trim()
                if (cardExpiry.isNotBlank()) plainMap["CardExpiry"] = cardExpiry.trim()
                if (cardBrand.isNotBlank()) plainMap["CardBrand"] = cardBrand.trim()
                if (cardBank.isNotBlank()) plainMap["CardBank"] = cardBank.trim()
                if (cardBilling.isNotBlank()) plainMap["CardBillingAddress"] = cardBilling.trim()
            }
            EntryKind.IdentityDoc -> {
                if (docType.isNotBlank()) plainMap["DocType"] = docType.trim()
                if (fullName.isNotBlank()) plainMap["DocFullName"] = fullName.trim()
                if (issuingCountry.isNotBlank()) plainMap["DocIssuingCountry"] = issuingCountry.trim()
                if (issuingAuthority.isNotBlank()) plainMap["DocIssuingAuthority"] = issuingAuthority.trim()
                if (issueDate.isNotBlank()) plainMap["DocIssueDate"] = issueDate.trim()
                if (birthDate.isNotBlank()) plainMap["DocBirthDate"] = birthDate.trim()
            }
            EntryKind.SecureNote -> if (noteMarkdown) plainMap["VETRA_NOTE_FORMAT"] = "markdown"
            else -> Unit
        }

        val expirySec = if (expiryDaysOption > 0) {
            (System.currentTimeMillis() / 1000L) + expiryDaysOption * 86_400L
        } else {
            existingDetail?.summary?.expiryTimeEpochSec
        }
        onEvent(
            EntryEditEvent.Save(
                existingEntryUuid = existingEntryUuid,
                groupUuid = selectedGroupUuid,
                kind = selectedKind,
                title = title,
                username = username,
                passwordChars = pwChars,
                totpUriChars = totpChars,
                urls = urlsMultiline.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList(),
                tags = tagsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                notes = notes,
                isFavorite = isFavorite,
                iconKey = selectedIconKey,
                plainCustomFields = plainMap,
                protectedCustomFieldsChars = protectedMap,
                preserveUnlistedProtectedFields = true,
                expires = expiryDaysOption > 0 || (existingDetail?.summary?.expires == true && expiryDaysOption == 0),
                expiryTimeEpochSec = expirySec,
            ),
        )
    }

    DisposableEffect(formKey) { onDispose { clearAllSecretStates() } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                enabled = !state.isSaving,
                onClick = { clearAllSecretStates(); onCancelClick() },
            ) {
                Icon(VetraIcons.Close, contentDescription = stringResource(R.string.edit_cancel))
            }
            Text(
                text = stringResource(if (existingEntryUuid == null) R.string.edit_new_entry else R.string.edit_edit_entry),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Button(enabled = !state.isSaving && !isLoadingExisting, onClick = ::submitSave) {
                Text(stringResource(R.string.edit_save))
            }
        }

        state.errorMessage?.let { err ->
            VaultBannerCard(
                text = err,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
        }

        VaultSectionCard {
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
                        onClick = { selectedKind = kind },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
                val favLabel = stringResource(R.string.detail_toggle_favorite)
                FilterChip(
                    selected = isFavorite,
                    onClick = { isFavorite = !isFavorite },
                    label = { Text(if (isFavorite) "★" else "☆") },
                    modifier = Modifier.semantics { contentDescription = favLabel },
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
                label = { Text(stringResource(R.string.edit_title_label)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        VaultSectionCard {
            when (selectedKind) {
                EntryKind.BankCard -> BankCardEditorSection(
                    cardNumberState = cardNumberState,
                    cardCvvState = cardCvvState,
                    cardPinState = cardPinState,
                    cardHolder = cardHolder,
                    onCardHolderChange = { cardHolder = it },
                    cardExpiry = cardExpiry,
                    onCardExpiryChange = { cardExpiry = it },
                    cardBrand = cardBrand,
                    onCardBrandChange = { cardBrand = it },
                    cardBank = cardBank,
                    onCardBankChange = { cardBank = it },
                    cardBilling = cardBilling,
                    onCardBillingChange = { cardBilling = it },
                    enabled = !state.isSaving,
                    isScreenRecordingActive = isScreenRecordingActive,
                )
                EntryKind.IdentityDoc -> IdentityDocEditorSection(
                    docType = docType,
                    onDocTypeChange = { docType = it },
                    fullName = fullName,
                    onFullNameChange = { fullName = it },
                    docNumberState = docNumberState,
                    country = issuingCountry,
                    onCountryChange = { issuingCountry = it },
                    authority = issuingAuthority,
                    onAuthorityChange = { issuingAuthority = it },
                    issueDate = issueDate,
                    onIssueDateChange = { issueDate = it },
                    birthDate = birthDate,
                    onBirthDateChange = { birthDate = it },
                    enabled = !state.isSaving,
                    isScreenRecordingActive = isScreenRecordingActive,
                )
                EntryKind.SecureNote -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !noteMarkdown, onClick = { noteMarkdown = false }, label = { Text(stringResource(R.string.note_format_plain)) })
                    FilterChip(selected = noteMarkdown, onClick = { noteMarkdown = true }, label = { Text(stringResource(R.string.note_format_markdown)) })
                }
                else -> {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(stringResource(R.string.detail_username)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    VetraSecurePasswordField(
                        state = passwordState,
                        label = if (existingEntryUuid == null) {
                            stringResource(R.string.detail_password)
                        } else {
                            "${stringResource(R.string.detail_password)} (${stringResource(R.string.edit_password_hint)})"
                        },
                        enabled = !state.isSaving,
                        isScreenRecordingActive = isScreenRecordingActive,
                        revealLabel = stringResource(R.string.detail_reveal),
                        hideLabel = stringResource(R.string.detail_hide),
                    )
                    PasswordGeneratorPanel(
                        targetState = passwordState,
                        enabled = !state.isSaving,
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                    EntryTotpQrInputRow(
                        totpState = totpState,
                        enabled = !state.isSaving && !clearExistingTotp,
                        isScreenRecordingActive = isScreenRecordingActive,
                        onOpenScanner = { showTotpQrSheet = true },
                    )
                    if (existingDetail?.summary?.hasTotp == true) {
                        FilterChip(
                            selected = clearExistingTotp,
                            onClick = { clearExistingTotp = !clearExistingTotp },
                            label = { Text(stringResource(R.string.edit_clear_totp)) },
                        )
                    }
                    OutlinedTextField(
                        value = urlsMultiline,
                        onValueChange = { urlsMultiline = it },
                        label = { Text(stringResource(R.string.detail_urls)) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        VaultSectionCard {
            OutlinedTextField(
                value = tagsCsv,
                onValueChange = { tagsCsv = it },
                label = { Text(stringResource(R.string.detail_tags)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.detail_notes)) },
                minLines = if (selectedKind == EntryKind.SecureNote) 5 else 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            EntryIconPickerRow(selectedIconKey = selectedIconKey, onSelectIconKey = { selectedIconKey = it })
            EntryExpirySelectorRow(expiryDaysOption = expiryDaysOption, onSelectExpiryDays = { expiryDaysOption = it })
        }

        if (showCustomFieldsEditor || customFields.isNotEmpty() || pendingProtectedFields.isNotEmpty()) {
            VaultSectionCard {
                CustomFieldsEditorSection(
                    customFields = customFields,
                    pendingProtectedFields = pendingProtectedFields,
                    newFieldKey = newFieldKey,
                    onNewFieldKeyChange = { newFieldKey = it },
                    newFieldValue = newFieldValue,
                    onNewFieldValueChange = { newFieldValue = it },
                    newFieldProtected = newFieldProtected,
                    onNewFieldProtectedToggle = { newFieldProtected = !newFieldProtected },
                    newProtectedFieldState = newProtectedFieldState,
                    isScreenRecordingActive = isScreenRecordingActive,
                )
            }
        } else {
            OutlinedButton(
                onClick = { showCustomFieldsEditor = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.edit_add_custom_field_toggle))
            }
        }

        Spacer(modifier = Modifier.navigationBarsPadding().height(24.dp))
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
                    clearExistingTotp = false
                }
                showTotpQrSheet = false
            },
            onDismiss = { showTotpQrSheet = false },
        )
    }
}
