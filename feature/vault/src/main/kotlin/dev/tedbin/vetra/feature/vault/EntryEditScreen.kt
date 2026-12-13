package dev.tedbin.vetra.feature.vault

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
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
    onBeforeLaunchExternalPicker: () -> Unit = {},
    onExternalPickerLaunchFailed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    val isLoadingExisting = existingEntryUuid != null && existingDetail == null
    val formKey = "${existingEntryUuid.orEmpty()}:${existingDetail != null}"
    val initialKind = existingDetail?.summary?.kind ?: EntryKind.Login
    val initialGroupUuid = existingDetail?.summary?.groupUuid ?: defaultGroupUuid
    val initialFavorite = existingDetail?.summary?.isFavorite ?: false
    val initialIconKey = existingDetail?.summary?.iconKey
    val initialTagsCsv = existingDetail?.summary?.tags?.joinToString(", ") ?: ""
    val initialNoteMarkdown = existingDetail?.plainField("VETRA_NOTE_FORMAT").equals("markdown", ignoreCase = true)

    var selectedKind by remember(formKey) { mutableStateOf(initialKind) }
    var selectedGroupUuid by remember(formKey) { mutableStateOf(initialGroupUuid) }
    var isFavorite by remember(formKey) { mutableStateOf(initialFavorite) }
    var selectedIconKey by remember(formKey) { mutableStateOf(initialIconKey) }
    var expiryDaysOption by remember(formKey) { mutableIntStateOf(0) }
    var title by remember(formKey) { mutableStateOf(initialTitle) }
    var username by remember(formKey) { mutableStateOf(initialUsername) }
    var urlsMultiline by remember(formKey) { mutableStateOf(initialUrl) }
    var tagsCsv by remember(formKey) { mutableStateOf(initialTagsCsv) }
    var notes by remember(formKey) { mutableStateOf(initialNotes) }
    var noteMarkdown by remember(formKey) { mutableStateOf(initialNoteMarkdown) }
    var clearExistingTotp by remember(formKey) { mutableStateOf(false) }
    var showTotpQrSheet by remember { mutableStateOf(false) }
    var showGeneratorSheet by remember { mutableStateOf(false) }
    var showDiscardDialog by remember(formKey) { mutableStateOf(false) }

    var orgSectionExpanded by remember(formKey) {
        mutableStateOf(
            initialKind == EntryKind.SecureNote ||
                initialUrl.isNotBlank() ||
                initialNotes.isNotBlank() ||
                existingDetail?.summary?.tags?.isNotEmpty() == true,
        )
    }
    var advancedSectionExpanded by remember(formKey) {
        mutableStateOf(existingDetail?.customFields?.isNotEmpty() == true || existingDetail?.summary?.expires == true)
    }

    val initialCardHolder = existingDetail?.plainField("CardHolder").orEmpty()
    val initialCardExpiry = existingDetail?.plainField("CardExpiry").orEmpty()
    val initialCardBrand = existingDetail?.plainField("CardBrand").orEmpty()
    val initialCardBank = existingDetail?.plainField("CardBank").orEmpty()
    val initialCardBilling = existingDetail?.plainField("CardBillingAddress").orEmpty()
    val initialDocType = existingDetail?.plainField("DocType").orEmpty()
    val initialFullName = existingDetail?.plainField("DocFullName").orEmpty()
    val initialIssuingCountry = existingDetail?.plainField("DocIssuingCountry").orEmpty()
    val initialIssuingAuthority = existingDetail?.plainField("DocIssuingAuthority").orEmpty()
    val initialIssueDate = existingDetail?.plainField("DocIssueDate").orEmpty()
    val initialBirthDate = existingDetail?.plainField("DocBirthDate").orEmpty()

    var cardHolder by remember(formKey) { mutableStateOf(initialCardHolder) }
    var cardExpiry by remember(formKey) { mutableStateOf(initialCardExpiry) }
    var cardBrand by remember(formKey) { mutableStateOf(initialCardBrand) }
    var cardBank by remember(formKey) { mutableStateOf(initialCardBank) }
    var cardBilling by remember(formKey) { mutableStateOf(initialCardBilling) }
    var docType by remember(formKey) { mutableStateOf(initialDocType) }
    var fullName by remember(formKey) { mutableStateOf(initialFullName) }
    var issuingCountry by remember(formKey) { mutableStateOf(initialIssuingCountry) }
    var issuingAuthority by remember(formKey) { mutableStateOf(initialIssuingAuthority) }
    var issueDate by remember(formKey) { mutableStateOf(initialIssueDate) }
    var birthDate by remember(formKey) { mutableStateOf(initialBirthDate) }

    val initialCustomFields = remember(formKey) {
        val rawPlain = existingDetail?.customFields
            ?.filter { !it.isProtected && it.plainValue != null }
            ?.map { it.key to it.plainValue!! }
            .orEmpty()
        filterEditableCustomFields(rawPlain, initialKind)
    }
    val customFields = remember(formKey) {
        mutableStateListOf<Pair<String, String>>().apply { addAll(initialCustomFields) }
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

    val initialSnapshot = remember(formKey) {
        EntryEditFormSnapshot(
            kind = initialKind, groupUuid = initialGroupUuid, isFavorite = initialFavorite,
            iconKey = initialIconKey, expiryDaysOption = 0, title = initialTitle,
            username = initialUsername, urlsMultiline = initialUrl, tagsCsv = initialTagsCsv,
            notes = initialNotes, noteMarkdown = initialNoteMarkdown, clearExistingTotp = false,
            cardHolder = initialCardHolder, cardExpiry = initialCardExpiry, cardBrand = initialCardBrand,
            cardBank = initialCardBank, cardBilling = initialCardBilling, docType = initialDocType,
            fullName = initialFullName, issuingCountry = initialIssuingCountry,
            issuingAuthority = initialIssuingAuthority, issueDate = initialIssueDate,
            birthDate = initialBirthDate, customFields = initialCustomFields,
        )
    }
    val currentSnapshot = EntryEditFormSnapshot(
        kind = selectedKind, groupUuid = selectedGroupUuid, isFavorite = isFavorite,
        iconKey = selectedIconKey, expiryDaysOption = expiryDaysOption, title = title,
        username = username, urlsMultiline = urlsMultiline, tagsCsv = tagsCsv,
        notes = notes, noteMarkdown = noteMarkdown, clearExistingTotp = clearExistingTotp,
        cardHolder = cardHolder, cardExpiry = cardExpiry, cardBrand = cardBrand,
        cardBank = cardBank, cardBilling = cardBilling, docType = docType,
        fullName = fullName, issuingCountry = issuingCountry,
        issuingAuthority = issuingAuthority, issueDate = issueDate,
        birthDate = birthDate, customFields = customFields.toList(),
        newFieldKey = newFieldKey, newFieldValue = newFieldValue,
        hasPendingSecretInput = passwordState.text.isNotEmpty() || totpState.text.isNotEmpty() ||
            cardNumberState.text.isNotEmpty() || cardCvvState.text.isNotEmpty() ||
            cardPinState.text.isNotEmpty() || docNumberState.text.isNotEmpty() ||
            newProtectedFieldState.text.isNotEmpty() || pendingProtectedFields.isNotEmpty(),
    )
    val hasUnsavedChanges = !isLoadingExisting && hasUnsavedEntryChanges(initialSnapshot, currentSnapshot)

    fun clearAllSecretStates() {
        passwordState.clearText(); totpState.clearText(); cardNumberState.clearText()
        cardCvvState.clearText(); cardPinState.clearText(); docNumberState.clearText()
        newProtectedFieldState.clearText()
        pendingProtectedFields.forEach { it.second.fill('\u0000') }
        pendingProtectedFields.clear()
    }

    fun requestCancel() {
        if (hasUnsavedChanges && !state.isSaving) {
            showDiscardDialog = true
        } else {
            clearAllSecretStates()
            onCancelClick()
        }
    }

    BackHandler(enabled = hasUnsavedChanges && !state.isSaving) { showDiscardDialog = true }

    fun submitSave() {
        haptics.confirm()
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
        pendingProtectedFields.forEach { (k, chars) -> if (chars.isNotEmpty()) protectedMap[k] = chars.copyOf() }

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
            EntryKind.SecureNote -> plainMap["VETRA_NOTE_FORMAT"] = if (noteMarkdown) "markdown" else "plain"
            else -> Unit
        }
        val expirySec = if (expiryDaysOption > 0) {
            (System.currentTimeMillis() / 1000L) + expiryDaysOption * 86_400L
        } else {
            existingDetail?.summary?.expiryTimeEpochSec
        }
        onEvent(
            EntryEditEvent.Save(
                existingEntryUuid = existingEntryUuid, groupUuid = selectedGroupUuid,
                kind = selectedKind, title = title, username = username,
                passwordChars = pwChars, totpUriChars = totpChars,
                urls = urlsMultiline.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList(),
                tags = tagsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                notes = notes, isFavorite = isFavorite, iconKey = selectedIconKey,
                plainCustomFields = plainMap, protectedCustomFieldsChars = protectedMap,
                preserveUnlistedProtectedFields = true,
                expires = expiryDaysOption > 0 || (existingDetail?.summary?.expires == true && expiryDaysOption == 0),
                expiryTimeEpochSec = expirySec,
            ),
        )
    }

    DisposableEffect(formKey) { onDispose { clearAllSecretStates() } }

    Column(
        modifier = modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        EntryEditTopBar(
            isEditing = existingEntryUuid != null, isSaving = state.isSaving,
            isLoadingExisting = isLoadingExisting, onCancel = ::requestCancel, onSave = ::submitSave,
        )
        state.errorMessage?.let { err ->
            VaultBannerCard(
                text = err,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
        VaultSectionCard {
            EntryEditKindChipsRow(
                selectedKind = selectedKind, isFavorite = isFavorite,
                onSelectKind = { selectedKind = it },
                onToggleFavorite = { haptics.segmentTick(); isFavorite = !isFavorite },
            )
            EntryEditGroupSelectorRow(availableGroups, selectedGroupUuid) { selectedGroupUuid = it }
            OutlinedTextField(
                value = title, onValueChange = { title = it },
                label = { Text(stringResource(R.string.edit_title_label)) },
                singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
            )
        }
        VaultSectionCard {
            when (selectedKind) {
                EntryKind.BankCard -> BankCardEditorSection(
                    cardNumberState = cardNumberState, cardCvvState = cardCvvState, cardPinState = cardPinState,
                    cardHolder = cardHolder, onCardHolderChange = { cardHolder = it },
                    cardExpiry = cardExpiry, onCardExpiryChange = { cardExpiry = it },
                    cardBrand = cardBrand, onCardBrandChange = { cardBrand = it },
                    cardBank = cardBank, onCardBankChange = { cardBank = it },
                    cardBilling = cardBilling, onCardBillingChange = { cardBilling = it },
                    enabled = !state.isSaving, isScreenRecordingActive = isScreenRecordingActive,
                )
                EntryKind.IdentityDoc -> IdentityDocEditorSection(
                    docType = docType, onDocTypeChange = { docType = it },
                    fullName = fullName, onFullNameChange = { fullName = it },
                    docNumberState = docNumberState, country = issuingCountry, onCountryChange = { issuingCountry = it },
                    authority = issuingAuthority, onAuthorityChange = { issuingAuthority = it },
                    issueDate = issueDate, onIssueDateChange = { issueDate = it },
                    birthDate = birthDate, onBirthDateChange = { birthDate = it },
                    enabled = !state.isSaving, isScreenRecordingActive = isScreenRecordingActive,
                )
                EntryKind.SecureNote -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !noteMarkdown, onClick = { noteMarkdown = false }, label = { Text(stringResource(R.string.note_format_plain)) })
                        FilterChip(selected = noteMarkdown, onClick = { noteMarkdown = true }, label = { Text(stringResource(R.string.note_format_markdown)) })
                    }
                    OutlinedTextField(
                        value = notes, onValueChange = { notes = it },
                        label = { Text(stringResource(R.string.detail_notes)) },
                        minLines = 5, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
                    )
                }
                else -> EntryEditLoginCredentialsFields(
                    isEditing = existingEntryUuid != null, isSaving = state.isSaving,
                    isScreenRecordingActive = isScreenRecordingActive,
                    username = username, onUsernameChange = { username = it },
                    passwordState = passwordState, totpState = totpState,
                    hasExistingTotp = existingDetail?.summary?.hasTotp == true,
                    clearExistingTotp = clearExistingTotp,
                    onToggleClearTotp = { clearExistingTotp = !clearExistingTotp },
                    onOpenGenerator = { showGeneratorSheet = true },
                    onOpenScanner = { showTotpQrSheet = true },
                )
            }
        }
        EntryEditOrganizationSection(
            selectedKind = selectedKind, expanded = orgSectionExpanded,
            onToggle = { orgSectionExpanded = !orgSectionExpanded },
            urlsMultiline = urlsMultiline, onUrlsChange = { urlsMultiline = it },
            tagsCsv = tagsCsv, onTagsChange = { tagsCsv = it },
            notes = notes, onNotesChange = { notes = it },
        )
        EntryEditAdvancedSection(
            expanded = advancedSectionExpanded, onToggle = { advancedSectionExpanded = !advancedSectionExpanded },
            selectedIconKey = selectedIconKey, onSelectIconKey = { selectedIconKey = it },
            expiryDaysOption = expiryDaysOption, onSelectExpiryDays = { expiryDaysOption = it },
            customFields = customFields, pendingProtectedFields = pendingProtectedFields,
            newFieldKey = newFieldKey, onNewFieldKeyChange = { newFieldKey = it },
            newFieldValue = newFieldValue, onNewFieldValueChange = { newFieldValue = it },
            newFieldProtected = newFieldProtected, onNewFieldProtectedToggle = { newFieldProtected = !newFieldProtected },
            newProtectedFieldState = newProtectedFieldState, isScreenRecordingActive = isScreenRecordingActive,
        )
        Spacer(modifier = Modifier.navigationBarsPadding().height(24.dp))
    }

    EntryEditSheets(
        showGeneratorSheet = showGeneratorSheet, showTotpQrSheet = showTotpQrSheet,
        passwordState = passwordState, totpState = totpState,
        isScreenRecordingActive = isScreenRecordingActive,
        onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
        onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
        onTotpScanned = { clearExistingTotp = false },
        onDismissGenerator = { showGeneratorSheet = false },
        onDismissTotpQr = { showTotpQrSheet = false },
    )
    if (showDiscardDialog) {
        EntryEditDiscardChangesDialog(
            onConfirmDiscard = {
                showDiscardDialog = false
                clearAllSecretStates()
                onCancelClick()
            },
            onKeepEditing = { showDiscardDialog = false },
        )
    }
}
