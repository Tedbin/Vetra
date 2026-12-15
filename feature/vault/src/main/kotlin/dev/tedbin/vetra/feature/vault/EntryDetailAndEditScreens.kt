package dev.tedbin.vetra.feature.vault

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockHeight
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryKind
import kotlinx.coroutines.launch

@Composable
fun EntryDetailScreen(
    state: EntryDetailUiState,
    isScreenRecordingActive: Boolean,
    onEvent: (EntryDetailEvent) -> Unit,
    onEditClick: (String) -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
    onAddAttachment: (entryUuid: String) -> Unit,
    onPreviewAttachment: (entryUuid: String, attachmentName: String) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    heroModifier: Modifier = Modifier,
    clipboardClearDelaySec: Int = 30,
) {
    val context = LocalContext.current
    val haptics = rememberVetraHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val detail = state.detail
    var showMoveGroupDialog by remember { mutableStateOf(false) }
    var showPermanentDeleteDialog by remember { mutableStateOf(false) }
    var pendingDeleteAttachmentName by remember { mutableStateOf<String?>(null) }
    var activeQrPayload by remember { mutableStateOf<DetailQrPayload?>(null) }
    var pendingCardCropUri by remember { mutableStateOf<Uri?>(null) }

    val cardPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) pendingCardCropUri = uri
    }

    val undoLabel = stringResource(R.string.delete_undo_action)
    val trashedMsg = stringResource(R.string.delete_trashed_snackbar, detail?.summary?.title.orEmpty())
    val canMoveGroup = remember(state.groups) { state.groups.count { !it.isRecycleBin } > 1 }
    val bottomDockHeight = LocalVetraBottomDockHeight.current

    fun triggerCopyWithFeedback(label: String, value: String) {
        if (value.isEmpty()) return
        haptics.confirm()
        onCopySensitive(label, value)
        val message = context.getString(R.string.detail_copied_with_countdown, label, clipboardClearDelaySec)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        }
    }

    fun triggerPasswordCopy() {
        val revealed = state.revealedPassword
        if (revealed != null) {
            triggerCopyWithFeedback("Password", revealed)
        } else {
            onEvent(EntryDetailEvent.QuickCopyPassword(::triggerCopyWithFeedback))
        }
    }

    val topBarQrAction: (() -> Unit)? = when {
        isScreenRecordingActive || detail == null -> null
        state.otpSnapshot != null -> {
            {
                onEvent(
                    EntryDetailEvent.QuickLoadTotpUri { uri ->
                        activeQrPayload = DetailQrPayload("TOTP", uri, DetailCodeFormat.QrCode)
                    },
                )
            }
        }
        !state.revealedPassword.isNullOrEmpty() -> {
            { activeQrPayload = DetailQrPayload("Password", state.revealedPassword) }
        }
        else -> null
    }

    val topBarHistoryAction: (() -> Unit)? = if (detail != null && detail.historyTimestampsEpochSec.isNotEmpty()) {
        { scope.launch { scrollState.animateScrollTo(scrollState.maxValue) } }
    } else null

    LaunchedEffect(isScreenRecordingActive) {
        if (isScreenRecordingActive) {
            activeQrPayload = null
            onEvent(EntryDetailEvent.HideSecrets)
        }
    }

    LaunchedEffect(state.pendingUndoTrash) {
        if (state.pendingUndoTrash) {
            val result = snackbarHostState.showSnackbar(trashedMsg, undoLabel, duration = SnackbarDuration.Short)
            onEvent(if (result == SnackbarResult.ActionPerformed) EntryDetailEvent.RestoreFromRecycleBin else EntryDetailEvent.ConfirmTrashLeave)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                EntryDetailTopBar(
                    title = detail?.let { resolveEntryDisplayTitle(it.summary, stringResource(R.string.vault_entry_untitled)) }.orEmpty(),
                    showActions = detail != null && !state.isReadOnlyLegacyKdbx3,
                    isFavorite = detail?.summary?.isFavorite == true,
                    isInRecycleBin = state.isInRecycleBin,
                    canMoveGroup = canMoveGroup,
                    isBusy = state.isBusy,
                    onBackClick = onBackClick,
                    onToggleFavorite = {
                        haptics.confirm()
                        onEvent(EntryDetailEvent.ToggleFavorite)
                    },
                    onEditClick = { detail?.let { onEditClick(it.summary.uuid) } },
                    onMoveGroupClick = { showMoveGroupDialog = true },
                    onDeleteClick = {
                        haptics.reject()
                        if (state.isInRecycleBin) {
                            showPermanentDeleteDialog = true
                        } else {
                            onEvent(EntryDetailEvent.TrashWithUndo)
                        }
                    },
                    onShareQrClick = topBarQrAction,
                    onHistoryClick = topBarHistoryAction,
                )
                VetraScreenRecordingBanner(
                    visible = isScreenRecordingActive,
                    message = stringResource(R.string.detail_screen_recording_warning),
                )
            }
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { innerPadding ->
        if (state.isLoading && detail == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.detail_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(scrollState)
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
        ) {
            state.statusMessage?.let { msg ->
                Box(modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                    VaultBannerCard(
                        text = msg,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            state.errorMessage?.let { err ->
                Box(modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                    VaultBannerCard(
                        text = err,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }

            if (detail == null) {
                Box(modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                    VetraEmptyStateCard(
                        icon = VetraIcons.Vault,
                        title = stringResource(R.string.detail_entry_not_found),
                        subtitle = stringResource(R.string.detail_entry_not_found_subtitle),
                    )
                }
                return@Column
            }

            val kind = detail.summary.kind
            val groupName = state.groups.firstOrNull { it.uuid == detail.summary.groupUuid }?.name
                ?: stringResource(R.string.vault_group_root)
            Box(modifier = heroModifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                EntryDetailLightweightHeroCard(
                    detail = detail,
                    groupName = groupName,
                    isBusy = state.isBusy,
                    isReadOnly = state.isReadOnlyLegacyKdbx3,
                    isInRecycleBin = state.isInRecycleBin,
                    onRestoreClick = {
                        haptics.confirm()
                        onEvent(EntryDetailEvent.RestoreFromRecycleBin)
                    },
                )
            }

            val reservedKeys = remember(kind) { reservedCustomFieldKeysFor(kind) }
            val (specialBlocks, consumedSpecialKeys) = remember(detail.customFields, reservedKeys) {
                extractSpecialReadonlyBlocks(detail.customFields, reservedKeys)
            }
            val blockOrder = remember(detail.customFields, kind) {
                parseBlockOrder(detail.customFields, kind)
            }
            val urls = remember(detail.summary.urls, detail.customFields) {
                collectEntryDetailUrls(detail.summary.urls, detail.customFields)
            }
            val mergesCoreCredentials = kind != EntryKind.BankCard &&
                kind != EntryKind.IdentityDoc &&
                kind != EntryKind.SecureNote
            val mergesTotpIntoCredentials = mergesCoreCredentials && kind != EntryKind.TotpOnly
            val (facetUrls, httpUrls) = remember(urls) {
                urls.partition { EntryFacetAppResolver.isFacetUri(it) }
            }

            blockOrder.forEach { blockId ->
                when (blockId) {
                    EntryDetailBlockId.CREDENTIALS -> {
                        when (kind) {
                            EntryKind.BankCard -> Box(modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                                BankCardWalletView(
                                    detail = detail,
                                    revealedProtectedFields = state.revealedProtectedFields,
                                    isScreenRecordingActive = isScreenRecordingActive,
                                    onToggleRevealField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
                                    onQuickCopyProtected = { key ->
                                        onEvent(EntryDetailEvent.QuickCopyProtectedField(key, ::triggerCopyWithFeedback))
                                    },
                                    onCopyPlain = ::triggerCopyWithFeedback,
                                    cardPhotoBytes = state.cardPhotoBytes,
                                    onImportCardPhoto = if (!state.isReadOnlyLegacyKdbx3 && !state.isBusy) {
                                        { cardPhotoPicker.launch("image/*") }
                                    } else {
                                        null
                                    },
                                )
                            }
                            EntryKind.IdentityDoc -> Box(modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                                IdentityDocCardView(
                                    detail = detail,
                                    revealedProtectedFields = state.revealedProtectedFields,
                                    isScreenRecordingActive = isScreenRecordingActive,
                                    onToggleRevealField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
                                    onQuickCopyProtected = { key ->
                                        onEvent(EntryDetailEvent.QuickCopyProtectedField(key, ::triggerCopyWithFeedback))
                                    },
                                )
                            }
                            EntryKind.SecureNote, EntryKind.TotpOnly -> Unit
                            else -> EntryDetailCredentialsGroup(
                                username = detail.username,
                                revealedPassword = state.revealedPassword,
                                passwordStrengthTier = state.passwordStrengthTier,
                                inlineUrls = httpUrls,
                                otpSnapshot = if (mergesTotpIntoCredentials) state.otpSnapshot else null,
                                nextOtpSnapshot = if (mergesTotpIntoCredentials) state.nextOtpSnapshot else null,
                                isScreenRecordingActive = isScreenRecordingActive,
                                onToggleRevealPassword = { onEvent(EntryDetailEvent.ToggleRevealPassword) },
                                onCopyUsername = { triggerCopyWithFeedback("Username", detail.username) },
                                onCopyPassword = ::triggerPasswordCopy,
                                onCopyUrl = { url -> triggerCopyWithFeedback("URL", url) },
                                onCopyTotp = { code -> triggerCopyWithFeedback("TOTP", code) },
                                onShowTotpQr = {
                                    onEvent(
                                        EntryDetailEvent.QuickLoadTotpUri { uri ->
                                            activeQrPayload = DetailQrPayload("TOTP", uri, DetailCodeFormat.QrCode)
                                        },
                                    )
                                },
                                onShowQr = { activeQrPayload = it },
                            )
                        }
                    }

                    EntryDetailBlockId.TOTP -> {
                        if (!mergesTotpIntoCredentials) {
                            state.otpSnapshot?.let { otp ->
                                EntryDetailTotpCard(
                                    otp = otp,
                                    nextOtp = state.nextOtpSnapshot,
                                    isScreenRecordingActive = isScreenRecordingActive,
                                    onShowTotpQr = {
                                        onEvent(
                                            EntryDetailEvent.QuickLoadTotpUri { uri ->
                                                activeQrPayload = DetailQrPayload("TOTP", uri, DetailCodeFormat.QrCode)
                                            },
                                        )
                                    },
                                    onCopyTotp = { code -> triggerCopyWithFeedback("TOTP", code) },
                                )
                            }
                        }
                    }

                    EntryDetailBlockId.URLS -> {
                        val remainingUrls = if (mergesCoreCredentials && kind != EntryKind.TotpOnly) facetUrls else urls
                        EntryDetailUrlsCard(
                            urls = remainingUrls,
                            onCopyUrl = { url -> triggerCopyWithFeedback("URL", url) },
                        )
                    }

                    EntryDetailBlockId.NOTES -> {
                        if (kind == EntryKind.SecureNote) {
                            Box(modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                                SecureNoteReaderView(
                                    detail = detail,
                                    onCopyNotes = { triggerCopyWithFeedback("Notes", it) },
                                    onToggleTaskItem = if (!state.isReadOnlyLegacyKdbx3 && !state.isBusy) {
                                        { lineIndex, checked ->
                                            haptics.segmentTick()
                                            onEvent(EntryDetailEvent.ToggleMarkdownTask(lineIndex, checked))
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                        } else {
                            EntryDetailNotesCard(
                                notes = detail.notes,
                                onCopyNotes = { triggerCopyWithFeedback("Notes", it) },
                            )
                        }
                    }

                    EntryDetailBlockId.CUSTOM_FIELDS -> {
                        EntryDetailCustomFieldsCard(
                            detail = detail,
                            revealedProtectedFields = state.revealedProtectedFields,
                            isScreenRecordingActive = isScreenRecordingActive,
                            hasParsedTotp = state.otpSnapshot != null || detail.summary.hasTotp,
                            excludedKeys = consumedSpecialKeys,
                            onEvent = onEvent,
                            onCopyWithFeedback = ::triggerCopyWithFeedback,
                        )
                    }

                    EntryDetailBlockId.SPECIAL_DATA -> {
                        EntryDetailSpecialBlocksSection(
                            blocks = specialBlocks,
                            revealedProtectedFields = state.revealedProtectedFields,
                            isScreenRecordingActive = isScreenRecordingActive,
                            onToggleRevealProtectedField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
                            onQuickCopyProtectedField = { key ->
                                onEvent(EntryDetailEvent.QuickCopyProtectedField(key, ::triggerCopyWithFeedback))
                            },
                            onCopyPlain = ::triggerCopyWithFeedback,
                            onShowQr = { activeQrPayload = it },
                        )
                    }
                }
            }

            EntryDetailAttachmentsCard(
                detail = detail,
                isBusy = state.isBusy,
                isReadOnly = state.isReadOnlyLegacyKdbx3,
                onAddAttachment = onAddAttachment,
                onPreviewAttachment = onPreviewAttachment,
                onDeleteAttachment = { pendingDeleteAttachmentName = it },
            )
            EntryHistoryTimelineSection(
                detail = detail,
                previewingHistory = state.previewingHistory,
                historyPasswordChanged = state.historyPasswordChanged,
                revealedHistoryPassword = state.revealedHistoryPassword,
                revealedCurrentPassword = state.revealedPassword,
                isScreenRecordingActive = isScreenRecordingActive,
                isBusy = state.isBusy,
                isReadOnly = state.isReadOnlyLegacyKdbx3,
                onPreviewHistory = { onEvent(EntryDetailEvent.PreviewHistory(it)) },
                onDismissPreview = { onEvent(EntryDetailEvent.DismissHistoryPreview) },
                onToggleRevealHistoryPassword = { onEvent(EntryDetailEvent.ToggleRevealHistoryPassword(it)) },
                onRestoreHistory = { onEvent(EntryDetailEvent.RestoreHistory(it)) },
                onSaveAsNewEntry = { onEvent(EntryDetailEvent.SaveHistoryAsNewEntry(it)) },
            )
            EntryDetailMetadataFooter(
                detail = detail,
                groupName = groupName,
                onCopyUuid = { uuid -> triggerCopyWithFeedback("UUID", uuid) },
            )
            Spacer(modifier = Modifier.navigationBarsPadding().height(24.dp + bottomDockHeight))
        }
    }

    pendingCardCropUri?.let { cropUri ->
        CardPhotoCropDialog(
            imageUri = cropUri,
            onDismiss = { pendingCardCropUri = null },
            onCroppedJpegReady = { jpegBytes ->
                pendingCardCropUri = null
                onEvent(EntryDetailEvent.SaveCardPhoto(jpegBytes))
            },
        )
    }

    activeQrPayload?.let { payload ->
        EntryDetailQrBarcodeDialog(
            payload = payload,
            isScreenRecordingActive = isScreenRecordingActive,
            onDismiss = { activeQrPayload = null },
        )
    }

    EntryDetailDialogs(
        previewingHistory = null,
        showMoveGroupDialog = showMoveGroupDialog && detail != null,
        showPermanentDeleteDialog = showPermanentDeleteDialog && detail != null,
        entryTitle = detail?.summary?.title.orEmpty(),
        pendingDeleteAttachmentName = pendingDeleteAttachmentName,
        groups = state.groups,
        isReadOnly = state.isReadOnlyLegacyKdbx3,
        onDismissHistory = { onEvent(EntryDetailEvent.DismissHistoryPreview) },
        onRestoreHistory = { onEvent(EntryDetailEvent.RestoreHistory(it)) },
        onMoveToGroup = { onEvent(EntryDetailEvent.MoveToGroup(it)) },
        onDismissMoveGroup = { showMoveGroupDialog = false },
        onConfirmPermanentDelete = { onEvent(EntryDetailEvent.DeleteEntry(permanent = true)) },
        onDismissPermanentDelete = { showPermanentDeleteDialog = false },
        onConfirmDeleteAttachment = { onEvent(EntryDetailEvent.DeleteAttachment(it)) },
        onDismissDeleteAttachment = { pendingDeleteAttachmentName = null },
    )
}
