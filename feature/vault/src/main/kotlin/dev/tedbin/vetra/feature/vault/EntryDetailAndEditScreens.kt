package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraPasswordStrengthBadge
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.designsystem.rememberHighlightedPassword
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryKind

@OptIn(ExperimentalLayoutApi::class)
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
) {
    val haptics = rememberVetraHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val detail = state.detail
    var showMoveGroupDialog by remember { mutableStateOf(false) }
    var showPermanentDeleteDialog by remember { mutableStateOf(false) }
    var pendingDeleteAttachmentName by remember { mutableStateOf<String?>(null) }
    val undoLabel = stringResource(R.string.delete_undo_action)
    val trashedMsg = stringResource(R.string.delete_trashed_snackbar, detail?.summary?.title.orEmpty())

    LaunchedEffect(isScreenRecordingActive) {
        if (isScreenRecordingActive) onEvent(EntryDetailEvent.HideSecrets)
    }

    LaunchedEffect(state.pendingUndoTrash) {
        if (state.pendingUndoTrash) {
            val result = snackbarHostState.showSnackbar(
                message = trashedMsg,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                onEvent(EntryDetailEvent.RestoreFromRecycleBin)
            } else {
                onEvent(EntryDetailEvent.ConfirmTrashLeave)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(onClick = onBackClick) {
                    Icon(VetraIcons.Back, contentDescription = stringResource(R.string.detail_back))
                }
                if (detail != null && !state.isReadOnlyLegacyKdbx3) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(
                            enabled = !state.isBusy,
                            onClick = {
                                haptics.confirm()
                                onEvent(EntryDetailEvent.ToggleFavorite)
                            },
                            colors = if (detail.summary.isFavorite) {
                                IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            } else {
                                IconButtonDefaults.filledTonalIconButtonColors()
                            },
                        ) {
                            Icon(VetraIcons.Star, contentDescription = stringResource(R.string.detail_toggle_favorite), modifier = Modifier.size(20.dp))
                        }
                        FilledTonalIconButton(onClick = { onEditClick(detail.summary.uuid) }) {
                            Icon(VetraActionIcons.Edit, contentDescription = stringResource(R.string.detail_edit), modifier = Modifier.size(20.dp))
                        }
                        FilledTonalIconButton(
                            enabled = !state.isBusy,
                            onClick = {
                                haptics.reject()
                                if (state.isInRecycleBin) {
                                    showPermanentDeleteDialog = true
                                } else {
                                    onEvent(EntryDetailEvent.TrashWithUndo)
                                }
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        ) {
                            Icon(
                                imageVector = VetraActionIcons.Delete,
                                contentDescription = stringResource(
                                    if (state.isInRecycleBin) R.string.detail_delete_forever else R.string.detail_delete,
                                ),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            if (isScreenRecordingActive) {
                VaultBannerCard(
                    text = stringResource(R.string.detail_screen_recording_warning),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            state.statusMessage?.let { msg ->
                VaultBannerCard(
                    text = msg,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            state.errorMessage?.let { err ->
                VaultBannerCard(
                    text = err,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            }

            if (detail == null) {
                VetraEmptyStateCard(
                    icon = VetraIcons.Vault,
                    title = stringResource(R.string.detail_select_prompt),
                    subtitle = "",
                )
                return@Column
            }

            val groupName = state.groups.firstOrNull { it.uuid == detail.summary.groupUuid }?.name
                ?: stringResource(R.string.vault_group_root)
            EntryDetailHeroCard(
                detail = detail,
                groupName = groupName,
                isBusy = state.isBusy,
                isReadOnly = state.isReadOnlyLegacyKdbx3,
                isInRecycleBin = state.isInRecycleBin,
                canMoveGroup = state.groups.count { !it.isRecycleBin } > 1,
                onRestoreClick = {
                    haptics.confirm()
                    onEvent(EntryDetailEvent.RestoreFromRecycleBin)
                },
                onMoveGroupClick = { showMoveGroupDialog = true },
            )

            when (detail.summary.kind) {
                EntryKind.BankCard -> BankCardWalletView(
                    detail = detail,
                    revealedProtectedFields = state.revealedProtectedFields,
                    isScreenRecordingActive = isScreenRecordingActive,
                    onToggleRevealField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
                    onQuickCopyProtected = {
                        onEvent(
                            EntryDetailEvent.QuickCopyProtectedField(it) { label, secret ->
                                haptics.confirm()
                                onCopySensitive(label, secret)
                            },
                        )
                    },
                    onCopyPlain = { label, value ->
                        haptics.confirm()
                        onCopySensitive(label, value)
                    },
                )
                EntryKind.IdentityDoc -> IdentityDocCardView(
                    detail = detail,
                    revealedProtectedFields = state.revealedProtectedFields,
                    isScreenRecordingActive = isScreenRecordingActive,
                    onToggleRevealField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
                    onQuickCopyProtected = {
                        onEvent(
                            EntryDetailEvent.QuickCopyProtectedField(it) { label, secret ->
                                haptics.confirm()
                                onCopySensitive(label, secret)
                            },
                        )
                    },
                )
                EntryKind.SecureNote -> SecureNoteReaderView(
                    detail = detail,
                    onCopyNotes = {
                        haptics.confirm()
                        onCopySensitive("Notes", it)
                    },
                )
                else -> Unit
            }

            val showPasswordBlock = detail.summary.kind != EntryKind.BankCard &&
                detail.summary.kind != EntryKind.IdentityDoc &&
                detail.summary.kind != EntryKind.SecureNote
            if (detail.username.isNotBlank() || showPasswordBlock) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        if (detail.username.isNotBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(stringResource(R.string.detail_username), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(text = detail.username, style = MaterialTheme.typography.bodyLarge)
                                }
                                FilledTonalIconButton(
                                    onClick = {
                                        haptics.confirm()
                                        onCopySensitive("Username", detail.username)
                                    },
                                ) {
                                    Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (detail.username.isNotBlank() && showPasswordBlock) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        }
                        if (showPasswordBlock) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(stringResource(R.string.detail_password), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        state.passwordStrengthTier?.let { tier ->
                                            val strengthLabelRes = when (tier) {
                                                0 -> R.string.strength_weak
                                                1 -> R.string.strength_fair
                                                2 -> R.string.strength_good
                                                else -> R.string.strength_strong
                                            }
                                            VetraPasswordStrengthBadge(label = stringResource(strengthLabelRes), tier = tier)
                                        }
                                    }
                                    val masked = isScreenRecordingActive || state.revealedPassword == null
                                    if (masked) {
                                        Text(text = "••••••••••••", style = VetraSecretTypography.passwordMono)
                                    } else {
                                        Text(text = rememberHighlightedPassword(state.revealedPassword!!), style = VetraSecretTypography.passwordMono)
                                    }
                                }
                                FilledTonalIconButton(
                                    enabled = !isScreenRecordingActive,
                                    onClick = { onEvent(EntryDetailEvent.ToggleRevealPassword) },
                                ) {
                                    Icon(
                                        imageVector = VetraActionIcons.Visibility,
                                        contentDescription = stringResource(if (state.revealedPassword == null) R.string.detail_reveal else R.string.detail_hide),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                FilledTonalIconButton(
                                    onClick = {
                                        val revealed = state.revealedPassword
                                        if (revealed != null) {
                                            haptics.confirm()
                                            onCopySensitive("Password", revealed)
                                        } else {
                                            onEvent(
                                                EntryDetailEvent.QuickCopyPassword { label, secret ->
                                                    haptics.confirm()
                                                    onCopySensitive(label, secret)
                                                },
                                            )
                                        }
                                    },
                                ) {
                                    Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_blind_copy_password), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            state.otpSnapshot?.let { otp ->
                val expiringSoon = otp.remainingSec in 1..5
                VaultSectionCard(verticalSpacing = 8) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.detail_totp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = if (isScreenRecordingActive) "••••••" else formatOtpCode(otp.code),
                                style = VetraSecretTypography.otpHero,
                                color = if (expiringSoon) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                            if (expiringSoon && state.nextOtpSnapshot != null && !isScreenRecordingActive) {
                                Text(
                                    text = stringResource(R.string.vault_otp_next_preview, formatOtpCode(state.nextOtpSnapshot.code)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        VetraOtpCountdownRing(remainingSeconds = otp.remainingSec.coerceAtLeast(0), periodSeconds = otp.periodSec.coerceAtLeast(1))
                        if (!isScreenRecordingActive) {
                            FilledTonalIconButton(
                                onClick = {
                                    haptics.confirm()
                                    onCopySensitive("TOTP", otp.code)
                                },
                            ) {
                                Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    VetraOtpLinearProgress(remainingSeconds = otp.remainingSec, periodSeconds = otp.periodSec)
                }
            }

            if (detail.summary.urls.isNotEmpty()) {
                VaultSectionCard(verticalSpacing = 6) {
                    Text(stringResource(R.string.detail_urls), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    detail.summary.urls.forEach { u -> Text(u, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            if (detail.summary.tags.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    detail.summary.tags.forEach { tag -> AssistChip(onClick = {}, label = { Text("#$tag") }) }
                }
            }
            if (detail.notes.isNotBlank() && detail.summary.kind != EntryKind.SecureNote) {
                VaultSectionCard(verticalSpacing = 6) {
                    Text(stringResource(R.string.detail_notes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(detail.notes, style = MaterialTheme.typography.bodyMedium)
                }
            }

            EntryDetailCustomFieldsCard(
                detail = detail,
                revealedProtectedFields = state.revealedProtectedFields,
                isScreenRecordingActive = isScreenRecordingActive,
                onEvent = onEvent,
                onCopySensitive = onCopySensitive,
            )
            EntryDetailAttachmentsCard(
                detail = detail,
                isBusy = state.isBusy,
                isReadOnly = state.isReadOnlyLegacyKdbx3,
                onAddAttachment = onAddAttachment,
                onPreviewAttachment = onPreviewAttachment,
                onDeleteAttachment = { pendingDeleteAttachmentName = it },
            )
            EntryDetailHistorySection(
                detail = detail,
                isBusy = state.isBusy,
                isReadOnly = state.isReadOnlyLegacyKdbx3,
                onPreviewHistory = { onEvent(EntryDetailEvent.PreviewHistory(it)) },
                onRestoreHistory = { onEvent(EntryDetailEvent.RestoreHistory(it)) },
            )
            Spacer(modifier = Modifier.navigationBarsPadding().height(24.dp))
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
        )
    }

    EntryDetailDialogs(
        previewingHistory = state.previewingHistory,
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
