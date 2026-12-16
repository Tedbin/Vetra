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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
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
import dev.tedbin.vetra.core.designsystem.MonicaActionStrip
import dev.tedbin.vetra.core.designsystem.MonicaActionStripItem
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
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
    onInspectPasskey: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptics = rememberVetraHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val detail = state.detail
    var showMoveGroupDialog by remember { mutableStateOf(false) }
    var showPermanentDeleteDialog by remember { mutableStateOf(false) }
    var pendingDeleteAttachmentName by remember { mutableStateOf<String?>(null) }
    var activeQrPayload by remember { mutableStateOf<DetailQrPayload?>(null) }
    var pendingCardCropUri by remember { mutableStateOf<Uri?>(null) }

    val cardPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pendingCardCropUri = uri
    }

    val undoLabel = stringResource(R.string.delete_undo_action)
    val trashedMsg = stringResource(R.string.delete_trashed_snackbar, detail?.summary?.title.orEmpty())
    val canMoveGroup = remember(state.groups) { state.groups.count { !it.isRecycleBin } > 1 }
    val showActionStrip = detail != null && !state.isReadOnlyLegacyKdbx3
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
        if (revealed != null) triggerCopyWithFeedback("Password", revealed)
        else onEvent(EntryDetailEvent.QuickCopyPassword(::triggerCopyWithFeedback))
    }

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
                    isInRecycleBin = state.isInRecycleBin,
                    canMoveGroup = canMoveGroup,
                    isBusy = state.isBusy,
                    onBackClick = onBackClick,
                    onMoveGroupClick = { showMoveGroupDialog = true },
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
        floatingActionButton = {
            if (showActionStrip) {
                val isFavorite = detail.summary.isFavorite
                val revealedPw = if (isScreenRecordingActive) null else state.revealedPassword
                val hasTotp = state.otpSnapshot != null && !isScreenRecordingActive
                val stripActions = buildList {
                    add(
                        MonicaActionStripItem(
                            icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = stringResource(R.string.detail_toggle_favorite),
                            onClick = { haptics.confirm(); onEvent(EntryDetailEvent.ToggleFavorite) },
                            tint = if (isFavorite) MaterialTheme.colorScheme.primary else null,
                            enabled = !state.isBusy,
                        ),
                    )
                    add(
                        MonicaActionStripItem(
                            icon = VetraActionIcons.Edit,
                            contentDescription = stringResource(R.string.detail_edit),
                            onClick = { onEditClick(detail.summary.uuid) },
                            enabled = !state.isBusy,
                        ),
                    )
                    when {
                        !revealedPw.isNullOrEmpty() -> add(
                            MonicaActionStripItem(
                                icon = VetraIcons.QrCode,
                                contentDescription = stringResource(R.string.detail_show_qr),
                                onClick = { activeQrPayload = DetailQrPayload("Password", revealedPw) },
                                enabled = !state.isBusy,
                            ),
                        )
                        hasTotp -> add(
                            MonicaActionStripItem(
                                icon = VetraIcons.QrCode,
                                contentDescription = stringResource(R.string.detail_totp_show_qr),
                                onClick = {
                                    onEvent(EntryDetailEvent.QuickLoadTotpUri { uri -> activeQrPayload = DetailQrPayload("TOTP", uri, DetailCodeFormat.QrCode) })
                                },
                                enabled = !state.isBusy,
                            ),
                        )
                        detail.historyTimestampsEpochSec.isNotEmpty() -> add(
                            MonicaActionStripItem(
                                icon = VetraExtraIcons.History,
                                contentDescription = stringResource(R.string.detail_section_history),
                                onClick = { onEvent(EntryDetailEvent.PreviewHistory(detail.historyTimestampsEpochSec.max())) },
                                enabled = !state.isBusy,
                            ),
                        )
                    }
                    add(
                        MonicaActionStripItem(
                            icon = VetraActionIcons.Delete,
                            contentDescription = stringResource(if (state.isInRecycleBin) R.string.detail_delete_forever else R.string.detail_delete),
                            onClick = {
                                haptics.reject()
                                if (state.isInRecycleBin) showPermanentDeleteDialog = true else onEvent(EntryDetailEvent.TrashWithUndo)
                            },
                            tint = MaterialTheme.colorScheme.error,
                            enabled = !state.isBusy,
                        ),
                    )
                }
                MonicaActionStrip(
                    actions = stripActions,
                    modifier = Modifier.navigationBarsPadding(),
                )
            }
        },
    ) { innerPadding ->
        if (state.isLoading && detail == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.detail_loading), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.statusMessage?.let { msg ->
                Box(Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                    VaultBannerCard(msg, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            state.errorMessage?.let { err ->
                Box(Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                    VaultBannerCard(err, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                }
            }

            if (detail == null) {
                Box(Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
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
            if (kind != EntryKind.BankCard && kind != EntryKind.IdentityDoc && kind != EntryKind.SecureNote) {
                Box(modifier = heroModifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                    EntryDetailLightweightHeroCard(detail, groupName, state.isBusy, state.isReadOnlyLegacyKdbx3, state.isInRecycleBin, onRestoreClick = { haptics.confirm(); onEvent(EntryDetailEvent.RestoreFromRecycleBin) })
                }
            }

            val reservedKeys = remember(kind) { reservedCustomFieldKeysFor(kind) }
            val (specialBlocks, consumedSpecialKeys) = remember(detail.customFields, reservedKeys) {
                extractSpecialReadonlyBlocks(detail.customFields, reservedKeys)
            }
            val blockOrder = remember(detail.customFields, kind) { parseBlockOrder(detail.customFields, kind) }
            val urls = remember(detail.summary.urls, detail.customFields) {
                collectEntryDetailUrls(detail.summary.urls, detail.customFields)
            }
            val (facetUrls, httpUrls) = remember(urls) { urls.partition { EntryFacetAppResolver.isFacetUri(it) } }

            blockOrder.forEach { blockId ->
                when (blockId) {
                    EntryDetailBlockId.CREDENTIALS -> when (kind) {
                        EntryKind.BankCard -> Box(Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                            BankCardWalletView(
                                detail = detail,
                                revealedProtectedFields = state.revealedProtectedFields,
                                isScreenRecordingActive = isScreenRecordingActive,
                                onToggleRevealField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
                                onQuickCopyProtected = { key -> onEvent(EntryDetailEvent.QuickCopyProtectedField(key, ::triggerCopyWithFeedback)) },
                                onCopyPlain = ::triggerCopyWithFeedback,
                                cardPhotoBytes = state.cardPhotoBytes,
                                onImportCardPhoto = if (!state.isReadOnlyLegacyKdbx3 && !state.isBusy) ({ cardPhotoPicker.launch("image/*") }) else null,
                            )
                        }
                        EntryKind.IdentityDoc -> Box(Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding)) {
                            IdentityDocCardView(
                                detail = detail,
                                revealedProtectedFields = state.revealedProtectedFields,
                                isScreenRecordingActive = isScreenRecordingActive,
                                onToggleRevealField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
                                onQuickCopyProtected = { key -> onEvent(EntryDetailEvent.QuickCopyProtectedField(key, ::triggerCopyWithFeedback)) },
                            )
                        }
                        EntryKind.SecureNote -> Unit
                        else -> {
                            EntryDetailCredentialsGroup(
                                username = detail.username,
                                revealedPassword = state.revealedPassword,
                                passwordStrengthTier = state.passwordStrengthTier,
                                isScreenRecordingActive = isScreenRecordingActive,
                                onToggleRevealPassword = { onEvent(EntryDetailEvent.ToggleRevealPassword) },
                                onCopyUsername = { triggerCopyWithFeedback("Username", detail.username) },
                                onCopyPassword = ::triggerPasswordCopy,
                                onShowQr = { activeQrPayload = it },
                            )
                            WebsiteCard(urls = httpUrls, onCopyUrl = { url -> triggerCopyWithFeedback("URL", url) })
                        }
                    }

                    EntryDetailBlockId.TOTP -> state.otpSnapshot?.let { otp ->
                        EntryDetailTotpCard(
                            otp = otp,
                            nextOtp = state.nextOtpSnapshot,
                            isScreenRecordingActive = isScreenRecordingActive,
                            onShowTotpQr = {
                                onEvent(EntryDetailEvent.QuickLoadTotpUri { uri -> activeQrPayload = DetailQrPayload("TOTP", uri, DetailCodeFormat.QrCode) })
                            },
                            onCopyTotp = { code -> triggerCopyWithFeedback("TOTP", code) },
                        )
                    }

                    EntryDetailBlockId.URLS -> EntryDetailUrlsCard(
                        urls = if (kind != EntryKind.BankCard && kind != EntryKind.IdentityDoc && kind != EntryKind.SecureNote) facetUrls else urls,
                        onCopyUrl = { url -> triggerCopyWithFeedback("URL", url) },
                    )

                    EntryDetailBlockId.NOTES -> if (kind == EntryKind.SecureNote) {
                        MonicaNoteDetailView(
                            detail = detail,
                            isScreenRecordingActive = isScreenRecordingActive,
                            isBusy = state.isBusy,
                            isReadOnly = state.isReadOnlyLegacyKdbx3,
                            onCopyText = ::triggerCopyWithFeedback,
                            onToggleTaskItem = if (!state.isReadOnlyLegacyKdbx3 && !state.isBusy) {
                                { lineIndex, checked -> haptics.segmentTick(); onEvent(EntryDetailEvent.ToggleMarkdownTask(lineIndex, checked)) }
                            } else null,
                            onAddAttachment = onAddAttachment,
                            onPreviewAttachment = onPreviewAttachment,
                            onDeleteAttachment = { pendingDeleteAttachmentName = it },
                        )
                    } else {
                        EntryDetailNotesCard(notes = detail.notes, onCopyNotes = { triggerCopyWithFeedback("Notes", it) })
                    }

                    EntryDetailBlockId.CUSTOM_FIELDS -> EntryDetailCustomFieldsCard(
                        detail = detail,
                        revealedProtectedFields = state.revealedProtectedFields,
                        isScreenRecordingActive = isScreenRecordingActive,
                        hasParsedTotp = state.otpSnapshot != null || detail.summary.hasTotp,
                        excludedKeys = consumedSpecialKeys,
                        onEvent = onEvent,
                        onCopyWithFeedback = ::triggerCopyWithFeedback,
                    )

                    EntryDetailBlockId.SPECIAL_DATA -> EntryDetailSpecialBlocksSection(
                        blocks = specialBlocks,
                        revealedProtectedFields = state.revealedProtectedFields,
                        isScreenRecordingActive = isScreenRecordingActive,
                        onToggleRevealProtectedField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
                        onQuickCopyProtectedField = { key -> onEvent(EntryDetailEvent.QuickCopyProtectedField(key, ::triggerCopyWithFeedback)) },
                        onCopyPlain = ::triggerCopyWithFeedback,
                        onShowQr = { activeQrPayload = it },
                    )
                }
            }

            if (kind != EntryKind.SecureNote) {
                EntryDetailAttachmentsCard(
                    detail = detail,
                    isBusy = state.isBusy,
                    isReadOnly = state.isReadOnlyLegacyKdbx3,
                    onAddAttachment = onAddAttachment,
                    onPreviewAttachment = onPreviewAttachment,
                    onDeleteAttachment = { pendingDeleteAttachmentName = it },
                )
            }
            EntryDetailMonicaSupplementalCards(
                detail = detail, groupName = groupName, passwordStrengthTier = state.passwordStrengthTier,
                hasTotp = state.otpSnapshot != null, canMoveGroup = canMoveGroup,
                isReadOnly = state.isReadOnlyLegacyKdbx3, isInRecycleBin = state.isInRecycleBin,
                onMoveGroupClick = { showMoveGroupDialog = true }, onInspectPasskey = onInspectPasskey,
                onCopyValue = ::triggerCopyWithFeedback,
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
            Spacer(modifier = Modifier.navigationBarsPadding().height(88.dp + bottomDockHeight))
        }
    }

    pendingCardCropUri?.let { cropUri ->
        CardPhotoCropDialog(
            imageUri = cropUri,
            onDismiss = { pendingCardCropUri = null },
            onCroppedJpegReady = { jpegBytes -> pendingCardCropUri = null; onEvent(EntryDetailEvent.SaveCardPhoto(jpegBytes)) },
        )
    }
    activeQrPayload?.let { payload ->
        EntryDetailQrBarcodeDialog(payload = payload, isScreenRecordingActive = isScreenRecordingActive, onDismiss = { activeQrPayload = null })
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
