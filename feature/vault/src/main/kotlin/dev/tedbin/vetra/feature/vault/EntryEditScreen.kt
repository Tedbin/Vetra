package dev.tedbin.vetra.feature.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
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
    defaultKind: EntryKind = EntryKind.Login,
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
    val focusManager = LocalFocusManager.current
    val isLoadingExisting = existingEntryUuid != null && existingDetail == null
    val formKey = "${existingEntryUuid.orEmpty()}:${existingDetail != null}:${defaultKind.name}"
    val initialKind = existingDetail?.summary?.kind ?: defaultKind
    val initialGroupUuid = existingDetail?.summary?.groupUuid ?: defaultGroupUuid
    val initialFavorite = existingDetail?.summary?.isFavorite ?: false
    val initialIconKey = existingDetail?.summary?.iconKey
    val initialTagsCsv = existingDetail?.summary?.tags?.joinToString(", ") ?: ""
    val initialNoteMarkdown = existingDetail?.plainField("VETRA_NOTE_FORMAT").equals("markdown", ignoreCase = true)
    val initialBlockOrder = remember(formKey) {
        parseEntryBlockOrder(existingDetail?.plainField(VETRA_BLOCK_ORDER_KEY), initialKind)
    }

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
    var blockOrder by remember(formKey) { mutableStateOf(initialBlockOrder) }
    var explicitlyShownBlocks by remember(formKey) { mutableStateOf<Set<EntryContentBlock>>(emptySet()) }
    var showValidationErrors by remember(formKey) { mutableStateOf(false) }
    var showAddContentSheet by remember { mutableStateOf(false) }
    var showTotpQrSheet by remember { mutableStateOf(false) }
    var showGeneratorSheet by remember { mutableStateOf(false) }
    var showDiscardDialog by remember(formKey) { mutableStateOf(false) }
    var metadataExpanded by remember(formKey) {
        mutableStateOf(
            existingDetail?.summary?.tags?.isNotEmpty() == true ||
                existingDetail?.summary?.expires == true ||
                initialIconKey != null,
        )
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

    val validation = validateEntryEditForm(
        title = title,
        totpInput = totpState.text,
        clearExistingTotp = clearExistingTotp,
    )
    val titleErrorText = if (showValidationErrors && validation.titleError != null) stringResource(R.string.edit_error_title_required) else null
    val totpErrorText = if (showValidationErrors && validation.totpError != null) stringResource(R.string.edit_error_totp_invalid) else null

    val supportedBlocks = remember(selectedKind) { supportedEntryBlocksFor(selectedKind) }
    val visibleBlocks = resolveVisibleEntryBlocks(
        blockOrder = blockOrder, kind = selectedKind,
        hasExistingTotp = existingDetail?.summary?.hasTotp == true,
        hasTotpInput = totpState.text.isNotEmpty(), hasUrls = urlsMultiline.isNotBlank(),
        hasNotes = notes.isNotBlank(),
        hasCustomFields = customFields.isNotEmpty() || pendingProtectedFields.isNotEmpty() || newFieldKey.isNotBlank(),
        explicitlyShown = explicitlyShownBlocks,
    )
    val addableBlocks = blockOrder.filter { it in supportedBlocks && it !in visibleBlocks }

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
            blockOrder = initialBlockOrder,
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
        blockOrder = blockOrder,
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
        if (!validation.isValid) {
            showValidationErrors = true
            haptics.reject()
            return
        }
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
        serializeEntryBlockOrder(blockOrder, selectedKind)?.let { plainMap[VETRA_BLOCK_ORDER_KEY] = it }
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            EntryEditTopBar(
                isEditing = existingEntryUuid != null, isSaving = state.isSaving,
                isLoadingExisting = isLoadingExisting, onCancel = ::requestCancel, onSave = ::submitSave,
            )
        },
    ) { innerPadding ->
        if (isLoadingExisting) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.edit_loading_existing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.errorMessage?.let { err ->
                VaultBannerCard(err, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
            }
            VaultSectionCard {
                EntryEditKindChipsRow(
                    selectedKind = selectedKind, isFavorite = isFavorite,
                    onSelectKind = { nextKind ->
                        selectedKind = nextKind
                        if (existingDetail == null) blockOrder = defaultEntryBlockOrder(nextKind)
                    },
                    onToggleFavorite = { haptics.segmentTick(); isFavorite = !isFavorite },
                )
                EntryEditGroupSelectorRow(availableGroups, selectedGroupUuid) { selectedGroupUuid = it }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.edit_title_label)) },
                    isError = titleErrorText != null,
                    supportingText = titleErrorText?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    enabled = !state.isSaving,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                )
            }

            EntryEditReorderableBlocksList(
                visibleBlocks = visibleBlocks,
                enabled = !state.isSaving,
                onReorderVisible = { fromIdx, toIdx ->
                    blockOrder = reorderVisibleBlocksInFullOrder(blockOrder, visibleBlocks, fromIdx, toIdx)
                },
                onMoveUp = { block ->
                    val visIdx = visibleBlocks.indexOf(block)
                    if (visIdx > 0) blockOrder = reorderVisibleBlocksInFullOrder(blockOrder, visibleBlocks, visIdx, visIdx - 1)
                },
                onMoveDown = { block ->
                    val visIdx = visibleBlocks.indexOf(block)
                    if (visIdx in 0 until visibleBlocks.lastIndex) blockOrder = reorderVisibleBlocksInFullOrder(blockOrder, visibleBlocks, visIdx, visIdx + 1)
                },
            ) { block ->
                when (block) {
                    EntryContentBlock.CREDENTIALS -> when (selectedKind) {
                        EntryKind.BankCard -> BankCardEditorSection(
                            cardNumberState, cardCvvState, cardPinState,
                            cardHolder, { cardHolder = it }, cardExpiry, { cardExpiry = it },
                            cardBrand, { cardBrand = it }, cardBank, { cardBank = it },
                            cardBilling, { cardBilling = it }, !state.isSaving, isScreenRecordingActive,
                        )
                        EntryKind.IdentityDoc -> IdentityDocEditorSection(
                            docType, { docType = it }, fullName, { fullName = it }, docNumberState,
                            issuingCountry, { issuingCountry = it }, issuingAuthority, { issuingAuthority = it },
                            issueDate, { issueDate = it }, birthDate, { birthDate = it }, !state.isSaving, isScreenRecordingActive,
                        )
                        else -> EntryEditLoginCredentialsFields(
                            existingEntryUuid != null, state.isSaving, isScreenRecordingActive,
                            username, { username = it }, passwordState, { showGeneratorSheet = true },
                        )
                    }
                    EntryContentBlock.TOTP -> EntryEditTotpBlockFields(
                        state.isSaving, isScreenRecordingActive, totpState, totpErrorText,
                        existingDetail?.summary?.hasTotp == true, clearExistingTotp,
                        { clearExistingTotp = !clearExistingTotp }, { showTotpQrSheet = true },
                    )
                    EntryContentBlock.URLS -> EntryEditUrlsBlockFields(urlsMultiline, { urlsMultiline = it }, !state.isSaving)
                    EntryContentBlock.NOTES -> EntryEditNotesBlockFields(
                        selectedKind == EntryKind.SecureNote, noteMarkdown, { noteMarkdown = it },
                        notes, { notes = it }, !state.isSaving,
                    )
                    EntryContentBlock.CUSTOM_FIELDS -> CustomFieldsEditorSection(
                        selectedKind, customFields, pendingProtectedFields,
                        newFieldKey, { newFieldKey = it }, newFieldValue, { newFieldValue = it },
                        newFieldProtected, { newFieldProtected = !newFieldProtected },
                        newProtectedFieldState, isScreenRecordingActive,
                    )
                }
            }

            if (addableBlocks.isNotEmpty()) {
                OutlinedButton(
                    enabled = !state.isSaving,
                    onClick = { showAddContentSheet = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.edit_add_content_action)) }
            }

            EntryEditMetadataSection(
                expanded = metadataExpanded, onToggle = { metadataExpanded = !metadataExpanded },
                tagsCsv = tagsCsv, onTagsChange = { tagsCsv = it },
                selectedIconKey = selectedIconKey, onSelectIconKey = { selectedIconKey = it },
                expiryDaysOption = expiryDaysOption, onSelectExpiryDays = { expiryDaysOption = it },
                enabled = !state.isSaving,
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showAddContentSheet) {
        EntryEditAddContentSheet(
            addableBlocks = addableBlocks,
            onSelectBlock = { block -> explicitlyShownBlocks = explicitlyShownBlocks + block },
            onDismiss = { showAddContentSheet = false },
        )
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
            onConfirmDiscard = { showDiscardDialog = false; clearAllSecretStates(); onCancelClick() },
            onKeepEditing = { showDiscardDialog = false },
        )
    }
}
