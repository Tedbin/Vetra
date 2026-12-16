package dev.tedbin.vetra.feature.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.CustomIconMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.VaultTemplateContract
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import kotlinx.coroutines.delay

private const val LOAD_EXISTING_TIMEOUT_MS = 6000L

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
    availableCustomIcons: List<CustomIconMeta> = emptyList(),
    onAttachDocumentPhoto: (() -> Unit)? = null,
    onAddAttachment: (() -> Unit)? = null,
    onRemoveAttachment: ((String) -> Unit)? = null,
    onRetryLoadExisting: (() -> Unit)? = null,
    customIconBytesProvider: ((String) -> ByteArray?)? = null,
    onImportCustomIcon: ((uuid: String, pngBytes: ByteArray) -> Unit)? = null,
) {
    val haptics = rememberVetraHaptics()
    val isLoadingExisting = existingEntryUuid != null && existingDetail == null
    var loadRetryNonce by remember(existingEntryUuid) { mutableIntStateOf(0) }
    var loadExistingTimedOut by remember(existingEntryUuid, loadRetryNonce) { mutableStateOf(false) }
    LaunchedEffect(existingEntryUuid, existingDetail, loadRetryNonce) {
        if (existingEntryUuid != null && existingDetail == null) {
            delay(LOAD_EXISTING_TIMEOUT_MS)
            loadExistingTimedOut = true
        } else loadExistingTimedOut = false
    }

    val formKey = "${existingEntryUuid.orEmpty()}:${existingDetail != null}:${defaultKind.name}"
    val initialKind = existingDetail?.summary?.kind ?: defaultKind
    val initialSubtype = existingDetail?.plainField(VaultTemplateContract.TEMPLATE_TYPE_KEY)
        ?.lowercase()?.takeIf { it == VaultTemplateContract.TEMPLATE_SSH || it == VaultTemplateContract.TEMPLATE_WIFI }
    val initialGroupUuid = existingDetail?.summary?.groupUuid ?: defaultGroupUuid
    val initialFavorite = existingDetail?.summary?.isFavorite ?: false
    val initialIconKey = existingDetail?.summary?.iconKey
    val initialTagsCsv = existingDetail?.summary?.tags?.joinToString(", ") ?: ""
    val initialNoteMarkdown = existingDetail?.plainField(VaultTemplateContract.NOTE_FORMAT_KEY)
        .equals(VaultTemplateContract.NOTE_FORMAT_MARKDOWN, ignoreCase = true)
    val initialBlockOrder = remember(formKey) { parseEntryBlockOrder(existingDetail?.plainField(VETRA_BLOCK_ORDER_KEY), initialKind) }

    val (initialExtraUrls, initialAndroidApps) = remember(formKey) { extractAndroidAppsAndExtraUrls(existingDetail?.customFields.orEmpty()) }
    val mergedInitialUrls = remember(formKey) {
        (initialUrl.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList() + initialExtraUrls).distinct().joinToString("\n")
    }
    val initialAndroidAppsStr = remember(formKey) { initialAndroidApps.joinToString("\n") }
    val initialCustomExpiry = existingDetail?.summary?.takeIf { it.expires }?.expiryTimeEpochSec
    val initialExpiryOption = if (initialCustomExpiry != null) EXPIRY_OPTION_CUSTOM_DATE else EXPIRY_OPTION_NEVER

    var selectedKind by remember(formKey) { mutableStateOf(initialKind) }
    var templateSubtype by remember(formKey) { mutableStateOf(initialSubtype) }
    var selectedGroupUuid by remember(formKey) { mutableStateOf(initialGroupUuid) }
    var isFavorite by remember(formKey) { mutableStateOf(initialFavorite) }
    var selectedIconKey by remember(formKey) { mutableStateOf(initialIconKey) }
    val importedCustomIcons = remember(formKey) { mutableStateMapOf<String, ByteArray>() }
    var expiryDaysOption by remember(formKey) { mutableIntStateOf(initialExpiryOption) }
    var customExpiryEpochSec by remember(formKey) { mutableStateOf(initialCustomExpiry) }
    var title by remember(formKey) { mutableStateOf(initialTitle) }
    var username by remember(formKey) { mutableStateOf(initialUsername) }
    var urlsMultiline by remember(formKey) { mutableStateOf(mergedInitialUrls) }
    var androidAppsMultiline by remember(formKey) { mutableStateOf(initialAndroidAppsStr) }
    var tagsCsv by remember(formKey) { mutableStateOf(initialTagsCsv) }
    var notes by remember(formKey) { mutableStateOf(initialNotes) }
    var noteMarkdown by remember(formKey) { mutableStateOf(initialNoteMarkdown) }
    var clearExistingTotp by remember(formKey) { mutableStateOf(false) }
    var blockOrder by remember(formKey) { mutableStateOf(initialBlockOrder) }
    var explicitlyShownBlocks by remember(formKey) {
        mutableStateOf(if (existingEntryUuid == null && initialKind == EntryKind.Login) setOf(EntryContentBlock.URLS, EntryContentBlock.TOTP) else emptySet())
    }
    var hiddenOptionalBlocks by remember(formKey) { mutableStateOf<Set<EntryContentBlock>>(emptySet()) }
    var showValidationErrors by remember(formKey) { mutableStateOf(false) }
    var showAddContentSheet by remember { mutableStateOf(false) }
    var showTotpQrSheet by remember { mutableStateOf(false) }
    var showGeneratorSheet by remember { mutableStateOf(false) }
    var showExpiryPicker by remember { mutableStateOf(false) }
    var showIconPickerDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember(formKey) { mutableStateOf(false) }
    var metadataExpanded by remember(formKey) { mutableStateOf(existingDetail?.summary?.tags?.isNotEmpty() == true || existingDetail?.summary?.expires == true) }

    val initCardHolder = existingDetail?.plainField(VaultTemplateContract.CARD_HOLDER).orEmpty()
    val initCardExpiry = existingDetail?.plainField(VaultTemplateContract.CARD_EXPIRY).orEmpty()
    val initCardBrand = existingDetail?.plainField(VaultTemplateContract.CARD_BRAND).orEmpty()
    val initCardBank = existingDetail?.plainField(VaultTemplateContract.CARD_BANK).orEmpty()
    val initCardBilling = existingDetail?.plainField(VaultTemplateContract.CARD_BILLING_ADDRESS).orEmpty()
    val initDocType = existingDetail?.plainField(VaultTemplateContract.DOC_TYPE).orEmpty()
    val initFullName = existingDetail?.plainField(VaultTemplateContract.DOC_FULL_NAME).orEmpty()
    val initCountry = existingDetail?.plainField(VaultTemplateContract.DOC_ISSUING_COUNTRY).orEmpty()
    val initAuthority = existingDetail?.plainField(VaultTemplateContract.DOC_ISSUING_AUTHORITY).orEmpty()
    val initIssueDate = existingDetail?.plainField(VaultTemplateContract.DOC_ISSUE_DATE).orEmpty()
    val initDocExpiry = existingDetail?.plainField(VaultTemplateContract.DOC_EXPIRY_DATE).orEmpty()
    val initBirthDate = existingDetail?.plainField(VaultTemplateContract.DOC_BIRTH_DATE).orEmpty()
    val initSshHost = existingDetail?.plainField(VaultTemplateContract.SSH_HOST).orEmpty()
    val initSshPort = existingDetail?.plainField(VaultTemplateContract.SSH_PORT) ?: VaultTemplateContract.SSH_DEFAULT_PORT
    val initSshPub = existingDetail?.plainField(VaultTemplateContract.SSH_PUBLIC_KEY).orEmpty()
    val initWifiSsid = existingDetail?.plainField(VaultTemplateContract.WIFI_SSID).orEmpty()
    val initWifiSec = existingDetail?.plainField(VaultTemplateContract.WIFI_SECURITY) ?: "WPA3"
    val initWifiHidden = existingDetail?.plainField(VaultTemplateContract.WIFI_HIDDEN).equals("true", ignoreCase = true)

    var cardHolder by remember(formKey) { mutableStateOf(initCardHolder) }
    var cardExpiry by remember(formKey) { mutableStateOf(initCardExpiry) }
    var cardBrand by remember(formKey) { mutableStateOf(initCardBrand) }
    var cardBank by remember(formKey) { mutableStateOf(initCardBank) }
    var cardBilling by remember(formKey) { mutableStateOf(initCardBilling) }
    var docType by remember(formKey) { mutableStateOf(initDocType) }
    var fullName by remember(formKey) { mutableStateOf(initFullName) }
    var issuingCountry by remember(formKey) { mutableStateOf(initCountry) }
    var issuingAuthority by remember(formKey) { mutableStateOf(initAuthority) }
    var issueDate by remember(formKey) { mutableStateOf(initIssueDate) }
    var docExpiryDate by remember(formKey) { mutableStateOf(initDocExpiry) }
    var birthDate by remember(formKey) { mutableStateOf(initBirthDate) }
    var sshHost by remember(formKey) { mutableStateOf(initSshHost) }
    var sshPort by remember(formKey) { mutableStateOf(initSshPort) }
    var sshPublicKey by remember(formKey) { mutableStateOf(initSshPub) }
    var wifiSsid by remember(formKey) { mutableStateOf(initWifiSsid) }
    var wifiSecurity by remember(formKey) { mutableStateOf(initWifiSec) }
    var wifiHidden by remember(formKey) { mutableStateOf(initWifiHidden) }

    val initialCustomFields = remember(formKey) {
        val rawPlain = existingDetail?.customFields?.filter { !it.isProtected && it.plainValue != null }?.map { it.key to it.plainValue!! }.orEmpty()
        filterEditableCustomFields(rawPlain, initialKind, initialSubtype)
    }
    val customFields = remember(formKey) { mutableStateListOf<Pair<String, String>>().apply { addAll(initialCustomFields) } }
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
    val sshPrivateKeyState = remember(formKey) { TextFieldState() }
    val wifiPasswordState = remember(formKey) { TextFieldState() }

    val validation = validateEntryEditForm(title = title, totpInput = totpState.text, clearExistingTotp = clearExistingTotp)
    val titleErrorText = if (showValidationErrors && validation.titleError != null) stringResource(R.string.edit_error_title_required) else null
    val totpErrorText = if (showValidationErrors && validation.totpError != null) stringResource(R.string.edit_error_totp_invalid) else null

    val supportedBlocks = remember(selectedKind) { supportedEntryBlocksFor(selectedKind) }
    val visibleBlocks = resolveVisibleEntryBlocks(
        blockOrder = blockOrder, kind = selectedKind,
        hasExistingTotp = existingDetail?.summary?.hasTotp == true && !clearExistingTotp,
        hasTotpInput = totpState.text.isNotEmpty(), hasUrls = urlsMultiline.isNotBlank() || androidAppsMultiline.isNotBlank(),
        hasNotes = notes.isNotBlank(), hasCustomFields = customFields.isNotEmpty() || pendingProtectedFields.isNotEmpty() || newFieldKey.isNotBlank(),
        explicitlyShown = explicitlyShownBlocks,
    ).filter { it !in hiddenOptionalBlocks }
    val addableBlocks = blockOrder.filter { it in supportedBlocks && it !in visibleBlocks }

    val initialSnapshot = remember(formKey) {
        EntryEditFormSnapshot(
            kind = initialKind, groupUuid = initialGroupUuid, isFavorite = initialFavorite, iconKey = initialIconKey,
            expiryDaysOption = initialExpiryOption, title = initialTitle, username = initialUsername, urlsMultiline = mergedInitialUrls,
            tagsCsv = initialTagsCsv, notes = initialNotes, noteMarkdown = initialNoteMarkdown, clearExistingTotp = false,
            cardHolder = initCardHolder, cardExpiry = initCardExpiry, cardBrand = initCardBrand, cardBank = initCardBank,
            cardBilling = initCardBilling, docType = initDocType, fullName = initFullName, issuingCountry = initCountry,
            issuingAuthority = initAuthority, issueDate = initIssueDate, birthDate = initBirthDate, customFields = initialCustomFields,
            blockOrder = initialBlockOrder, templateSubtype = initialSubtype, customExpiryEpochSec = initialCustomExpiry,
            androidAppsMultiline = initialAndroidAppsStr, docExpiryDate = initDocExpiry, sshHost = initSshHost, sshPort = initSshPort,
            sshPublicKey = initSshPub, wifiSsid = initWifiSsid, wifiSecurity = initWifiSec, wifiHidden = initWifiHidden,
        )
    }
    val currentSnapshot = EntryEditFormSnapshot(
        kind = selectedKind, groupUuid = selectedGroupUuid, isFavorite = isFavorite, iconKey = selectedIconKey,
        expiryDaysOption = expiryDaysOption, title = title, username = username, urlsMultiline = urlsMultiline,
        tagsCsv = tagsCsv, notes = notes, noteMarkdown = noteMarkdown, clearExistingTotp = clearExistingTotp,
        cardHolder = cardHolder, cardExpiry = cardExpiry, cardBrand = cardBrand, cardBank = cardBank,
        cardBilling = cardBilling, docType = docType, fullName = fullName, issuingCountry = issuingCountry,
        issuingAuthority = issuingAuthority, issueDate = issueDate, birthDate = birthDate, customFields = customFields.toList(),
        newFieldKey = newFieldKey, newFieldValue = newFieldValue,
        hasPendingSecretInput = passwordState.text.isNotEmpty() || totpState.text.isNotEmpty() ||
            cardNumberState.text.isNotEmpty() || cardCvvState.text.isNotEmpty() || cardPinState.text.isNotEmpty() ||
            docNumberState.text.isNotEmpty() || sshPrivateKeyState.text.isNotEmpty() || wifiPasswordState.text.isNotEmpty() ||
            newProtectedFieldState.text.isNotEmpty() || pendingProtectedFields.isNotEmpty(),
        blockOrder = blockOrder, templateSubtype = templateSubtype, customExpiryEpochSec = customExpiryEpochSec,
        androidAppsMultiline = androidAppsMultiline, docExpiryDate = docExpiryDate, sshHost = sshHost, sshPort = sshPort,
        sshPublicKey = sshPublicKey, wifiSsid = wifiSsid, wifiSecurity = wifiSecurity, wifiHidden = wifiHidden,
    )
    val hasUnsavedChanges = !isLoadingExisting && hasUnsavedEntryChanges(initialSnapshot, currentSnapshot)

    fun clearAllSecretStates() {
        passwordState.clearText(); totpState.clearText(); cardNumberState.clearText(); cardCvvState.clearText()
        cardPinState.clearText(); docNumberState.clearText(); sshPrivateKeyState.clearText(); wifiPasswordState.clearText()
        newProtectedFieldState.clearText()
        pendingProtectedFields.forEach { it.second.fill('\u0000') }; pendingProtectedFields.clear()
    }

    fun requestCancel() {
        if (hasUnsavedChanges && !state.isSaving) showDiscardDialog = true else { clearAllSecretStates(); onCancelClick() }
    }

    BackHandler(enabled = hasUnsavedChanges && !state.isSaving) { showDiscardDialog = true }

    val untitledNoteFallback = stringResource(R.string.vault_entry_untitled)
    fun submitSave() {
        val resolvedTitle = if (selectedKind == EntryKind.SecureNote && title.isBlank() && notes.isNotBlank()) {
            resolveMonicaNoteTitle(title, notes, untitledNoteFallback)
        } else {
            title
        }
        val effectiveValidation = if (resolvedTitle != title) {
            validateEntryEditForm(title = resolvedTitle, totpInput = totpState.text, clearExistingTotp = clearExistingTotp)
        } else {
            validation
        }
        if (!effectiveValidation.isValid) { showValidationErrors = true; haptics.reject(); return }
        if (resolvedTitle != title) { title = resolvedTitle }
        haptics.confirm()
        val pwChars = if (passwordState.text.isNotEmpty()) passwordState.text.toZeroizableCharArray() else null
        val totpChars = when { clearExistingTotp -> CharArray(0); totpState.text.isNotEmpty() -> totpState.text.toZeroizableCharArray(); else -> null }
        val protectedMap = LinkedHashMap<String, CharArray>()
        when {
            selectedKind == EntryKind.BankCard -> {
                if (cardNumberState.text.isNotEmpty()) protectedMap[VaultTemplateContract.CARD_NUMBER] = VaultTemplateContract.normalizeCardNumberDigits(cardNumberState.text).toCharArray()
                if (cardCvvState.text.isNotEmpty()) protectedMap[VaultTemplateContract.CARD_CVV] = cardCvvState.text.toZeroizableCharArray()
                if (cardPinState.text.isNotEmpty()) protectedMap[VaultTemplateContract.CARD_PIN] = cardPinState.text.toZeroizableCharArray()
            }
            selectedKind == EntryKind.IdentityDoc && docNumberState.text.isNotEmpty() -> protectedMap[VaultTemplateContract.DOC_NUMBER] = docNumberState.text.toZeroizableCharArray()
            templateSubtype == VaultTemplateContract.TEMPLATE_SSH && sshPrivateKeyState.text.isNotEmpty() -> protectedMap[VaultTemplateContract.SSH_PRIVATE_KEY] = sshPrivateKeyState.text.toZeroizableCharArray()
            templateSubtype == VaultTemplateContract.TEMPLATE_WIFI && wifiPasswordState.text.isNotEmpty() -> protectedMap[VaultTemplateContract.WIFI_PASSWORD] = wifiPasswordState.text.toZeroizableCharArray()
        }
        pendingProtectedFields.forEach { (k, chars) -> if (k.isNotBlank() && chars.isNotEmpty()) protectedMap[k.trim()] = chars.copyOf() }

        val plainMap = LinkedHashMap<String, String>()
        customFields.forEach { (k, v) -> if (k.isNotBlank()) plainMap[k.trim()] = v }
        serializeEntryBlockOrder(blockOrder, selectedKind)?.let { plainMap[VETRA_BLOCK_ORDER_KEY] = it }
        val urlList = urlsMultiline.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
        val appPkgs = androidAppsMultiline.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
        plainMap.putAll(buildKp2aUrlCustomFields(extraUrls = urlList.drop(1), androidPackages = appPkgs))
        collectTemplatePlainFields(
            selectedKind, templateSubtype, noteMarkdown, cardHolder, cardExpiry, cardBrand, cardBank, cardBilling,
            docType, fullName, issuingCountry, issuingAuthority, issueDate, docExpiryDate, birthDate,
            sshHost, sshPort, sshPublicKey, wifiSsid, wifiSecurity, wifiHidden, plainMap,
        )
        val (resolvedExpires, resolvedExpirySec) = resolveEntryExpiry(expiryDaysOption, customExpiryEpochSec)
        onEvent(
            EntryEditEvent.Save(
                existingEntryUuid = existingEntryUuid, groupUuid = selectedGroupUuid, kind = selectedKind,
                title = resolvedTitle, username = username, passwordChars = pwChars, totpUriChars = totpChars,
                urls = urlList, tags = tagsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                notes = notes, isFavorite = isFavorite, iconKey = selectedIconKey,
                plainCustomFields = plainMap, protectedCustomFieldsChars = protectedMap,
                preserveUnlistedProtectedFields = true, expires = resolvedExpires, expiryTimeEpochSec = resolvedExpirySec,
            ),
        )
    }

    DisposableEffect(formKey) { onDispose { clearAllSecretStates() } }

    if (selectedKind == EntryKind.SecureNote && !isLoadingExisting) {
        MonicaNoteEditorView(
            isEditing = existingEntryUuid != null, title = title, onTitleChange = { title = it }, notes = notes, onNotesChange = { notes = it },
            tagsCsv = tagsCsv, onTagsCsvChange = { tagsCsv = it }, isFavorite = isFavorite, onToggleFavorite = { isFavorite = !isFavorite },
            availableGroups = availableGroups, selectedGroupUuid = selectedGroupUuid, onSelectGroup = { selectedGroupUuid = it },
            isSaving = state.isSaving, isScreenRecordingActive = isScreenRecordingActive, errorMessage = state.errorMessage,
            onBackClick = ::requestCancel, onSaveClick = ::submitSave, modifier = modifier,
        )
        if (showDiscardDialog) EntryEditDiscardChangesDialog({ showDiscardDialog = false; clearAllSecretStates(); onCancelClick() }, { showDiscardDialog = false })
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                EntryEditTopBar(existingEntryUuid != null, state.isSaving, isLoadingExisting, isFavorite, ::requestCancel) { haptics.segmentTick(); isFavorite = !isFavorite }
                VetraScreenRecordingBanner(isScreenRecordingActive, message = stringResource(R.string.detail_screen_recording_warning))
            }
        },
        floatingActionButton = { if (!isLoadingExisting) EntryEditSavingFab(isSaving = state.isSaving, onClick = ::submitSave) },
    ) { innerPadding ->
        if (isLoadingExisting) {
            if (loadExistingTimedOut || state.errorMessage != null) {
                EntryEditLoadErrorState(state.errorMessage, { loadExistingTimedOut = false; loadRetryNonce += 1; onRetryLoadExisting?.invoke() }, onCancelClick, Modifier.padding(innerPadding))
            } else {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.edit_loading_existing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            return@Scaffold
        }

        val customAvatarBitmap = remember(selectedIconKey, importedCustomIcons.size) {
            val uuid = selectedIconKey?.removePrefix("custom:")?.takeIf { selectedIconKey?.startsWith("custom:") == true }
            decodeBytesToImageBitmap(uuid?.let { importedCustomIcons[it] ?: customIconBytesProvider?.invoke(it) })
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.errorMessage?.let { err -> VaultBannerCard(err, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer) }
            EntryEditGroupSelectorRow(availableGroups, selectedGroupUuid) { selectedGroupUuid = it }
            EntryEditKindChipsRow(
                selectedKind = selectedKind, isFavorite = isFavorite, enabled = existingEntryUuid == null && !state.isSaving,
                onSelectKind = { nextKind ->
                    selectedKind = nextKind
                    if (existingDetail == null) {
                        blockOrder = defaultEntryBlockOrder(nextKind); hiddenOptionalBlocks = emptySet()
                        explicitlyShownBlocks = if (nextKind == EntryKind.Login) setOf(EntryContentBlock.URLS, EntryContentBlock.TOTP) else emptySet()
                    }
                },
                onToggleFavorite = { haptics.segmentTick(); isFavorite = !isFavorite },
                templateSubtype = templateSubtype, onSelectTemplateSubtype = { templateSubtype = it },
            )
            EntryEditTitleAvatarCard(
                title = title, onTitleChange = { title = it }, titleErrorText = titleErrorText,
                urls = urlsMultiline.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList(),
                selectedKind = selectedKind, selectedIconKey = selectedIconKey, customAvatarBitmap = customAvatarBitmap,
                enabled = !state.isSaving, onOpenIconPicker = { showIconPickerDialog = true },
            )

            EntryEditReorderableBlocksList(
                visibleBlocks = visibleBlocks, enabled = !state.isSaving,
                onReorderVisible = { fromIdx, toIdx -> blockOrder = reorderVisibleBlocksInFullOrder(blockOrder, visibleBlocks, fromIdx, toIdx) },
                onMoveUp = { b -> val i = visibleBlocks.indexOf(b); if (i > 0) blockOrder = reorderVisibleBlocksInFullOrder(blockOrder, visibleBlocks, i, i - 1) },
                onMoveDown = { b -> val i = visibleBlocks.indexOf(b); if (i in 0 until visibleBlocks.lastIndex) blockOrder = reorderVisibleBlocksInFullOrder(blockOrder, visibleBlocks, i, i + 1) },
                isBlockRemovable = { b -> isEntryBlockRemovable(b, selectedKind) },
                isBlockNonEmpty = { b -> isEntryBlockNonEmpty(b, totpState.text.isNotEmpty(), existingDetail?.summary?.hasTotp == true && !clearExistingTotp, urlsMultiline.isNotBlank() || androidAppsMultiline.isNotBlank(), notes.isNotBlank(), customFields.isNotEmpty() || pendingProtectedFields.isNotEmpty() || newFieldKey.isNotBlank() || newFieldValue.isNotBlank() || newProtectedFieldState.text.isNotEmpty()) },
                onRemoveBlock = { b ->
                    when (b) {
                        EntryContentBlock.TOTP -> { totpState.clearText(); if (existingDetail?.summary?.hasTotp == true) clearExistingTotp = true }
                        EntryContentBlock.URLS -> { urlsMultiline = ""; androidAppsMultiline = "" }
                        EntryContentBlock.NOTES -> notes = ""
                        EntryContentBlock.CUSTOM_FIELDS -> { customFields.clear(); pendingProtectedFields.forEach { it.second.fill(' ') }; pendingProtectedFields.clear(); newFieldKey = ""; newFieldValue = ""; newProtectedFieldState.clearText() }
                        EntryContentBlock.CREDENTIALS -> Unit
                    }
                    explicitlyShownBlocks -= b; hiddenOptionalBlocks += b
                },
            ) { block ->
                when (block) {
                    EntryContentBlock.CREDENTIALS -> when {
                        selectedKind == EntryKind.BankCard -> BankCardEditorSection(cardNumberState, cardCvvState, cardPinState, cardHolder, { cardHolder = it }, cardExpiry, { cardExpiry = it }, cardBrand, { cardBrand = it }, cardBank, { cardBank = it }, cardBilling, { cardBilling = it }, !state.isSaving, isScreenRecordingActive)
                        selectedKind == EntryKind.IdentityDoc -> IdentityDocEditorSection(docType, { docType = it }, fullName, { fullName = it }, docNumberState, issuingCountry, { issuingCountry = it }, issuingAuthority, { issuingAuthority = it }, issueDate, { issueDate = it }, docExpiryDate, { docExpiryDate = it }, birthDate, { birthDate = it }, !state.isSaving, isScreenRecordingActive, onAttachDocumentPhoto)
                        templateSubtype == VaultTemplateContract.TEMPLATE_SSH -> SshKeyEditorSection(username, { username = it }, sshHost, { sshHost = it }, sshPort, { sshPort = it }, sshPublicKey, { sshPublicKey = it }, sshPrivateKeyState, !state.isSaving, isScreenRecordingActive)
                        templateSubtype == VaultTemplateContract.TEMPLATE_WIFI -> WifiEditorSection(wifiSsid, { wifiSsid = it }, wifiSecurity, { wifiSecurity = it }, wifiPasswordState, wifiHidden, { wifiHidden = !wifiHidden }, !state.isSaving, isScreenRecordingActive)
                        else -> EntryEditLoginCredentialsFields(existingEntryUuid != null, state.isSaving, isScreenRecordingActive, username, { username = it }, passwordState) { showGeneratorSheet = true }
                    }
                    EntryContentBlock.TOTP -> EntryEditTotpBlockFields(state.isSaving, isScreenRecordingActive, totpState, totpErrorText, existingDetail?.summary?.hasTotp == true, clearExistingTotp, { clearExistingTotp = !clearExistingTotp }, { showTotpQrSheet = true }, title)
                    EntryContentBlock.URLS -> EntryEditUrlsBlockFields(urlsMultiline, { urlsMultiline = it }, !state.isSaving, androidAppsMultiline, { androidAppsMultiline = it })
                    EntryContentBlock.NOTES -> EntryEditNotesBlockFields(selectedKind == EntryKind.SecureNote, noteMarkdown, { noteMarkdown = it }, notes, { notes = it }, !state.isSaving)
                    EntryContentBlock.CUSTOM_FIELDS -> CustomFieldsEditorSection(selectedKind, customFields, pendingProtectedFields, newFieldKey, { newFieldKey = it }, newFieldValue, { newFieldValue = it }, newFieldProtected, { newFieldProtected = !newFieldProtected }, newProtectedFieldState, isScreenRecordingActive, !state.isSaving)
                }
            }

            if (addableBlocks.isNotEmpty()) {
                FilledTonalButton(enabled = !state.isSaving, onClick = { showAddContentSheet = true }, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(VetraIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.edit_add_content_action), modifier = Modifier.padding(start = 6.dp))
                }
            }
            AttachmentsEditSection(existingDetail?.attachments.orEmpty(), !state.isSaving, onAddAttachment, onRemoveAttachment)
            EntryEditMetadataSection(
                expanded = metadataExpanded, onToggle = { metadataExpanded = !metadataExpanded }, tagsCsv = tagsCsv, onTagsChange = { tagsCsv = it },
                expiryDaysOption = expiryDaysOption, onSelectExpiryDays = { days -> expiryDaysOption = days; if (days != EXPIRY_OPTION_CUSTOM_DATE) customExpiryEpochSec = null },
                enabled = !state.isSaving, customExpiryEpochSec = customExpiryEpochSec, onOpenCustomDatePicker = { showExpiryPicker = true },
            )
            Spacer(modifier = Modifier.navigationBarsPadding().height(88.dp))
        }
    }

    if (showAddContentSheet) EntryEditAddContentSheet(addableBlocks, { hiddenOptionalBlocks -= it; explicitlyShownBlocks += it }, { showAddContentSheet = false }) { metadataExpanded = true; showExpiryPicker = true }
    if (showIconPickerDialog) {
        EntryEditMonicaIconPickerDialog(
            selectedIconKey = selectedIconKey, availableCustomIcons = availableCustomIcons, importedCustomIcons = importedCustomIcons,
            customIconBytesProvider = customIconBytesProvider, onSelectIconKey = { selectedIconKey = it }, onClearIcon = { selectedIconKey = null },
            onImportCustomIcon = { uuid, pngBytes -> importedCustomIcons[uuid] = pngBytes; onImportCustomIcon?.invoke(uuid, pngBytes) },
            onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker, onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            onDismiss = { showIconPickerDialog = false },
        )
    }
    if (showExpiryPicker) EntryExpiryPickerDialog(customExpiryEpochSec, { customExpiryEpochSec = it; expiryDaysOption = EXPIRY_OPTION_CUSTOM_DATE }) { showExpiryPicker = false }
    EntryEditSheets(showGeneratorSheet, showTotpQrSheet, passwordState, totpState, isScreenRecordingActive, onBeforeLaunchExternalPicker, onExternalPickerLaunchFailed, { clearExistingTotp = false }, { showGeneratorSheet = false }, { showTotpQrSheet = false })
    if (showDiscardDialog) EntryEditDiscardChangesDialog({ showDiscardDialog = false; clearAllSecretStates(); onCancelClick() }, { showDiscardDialog = false })
}
