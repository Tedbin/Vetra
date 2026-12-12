package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.designsystem.rememberHighlightedPassword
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
    val detail = state.detail
    var showMoveGroupDialog by remember { mutableStateOf(false) }
    LaunchedEffect(isScreenRecordingActive) {
        if (isScreenRecordingActive) onEvent(EntryDetailEvent.HideSecrets)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedButton(onClick = onBackClick) { Text(stringResource(R.string.detail_back)) }
            if (detail != null && !state.isReadOnlyLegacyKdbx3) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = { onEvent(EntryDetailEvent.ToggleFavorite) },
                    ) { Text(if (detail.summary.isFavorite) "★" else "☆") }
                    OutlinedButton(onClick = { onEditClick(detail.summary.uuid) }) {
                        Text(stringResource(R.string.detail_edit))
                    }
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = { onEvent(EntryDetailEvent.DeleteEntry(permanent = state.isInRecycleBin)) },
                    ) {
                        Text(
                            stringResource(
                                if (state.isInRecycleBin) R.string.detail_delete_forever else R.string.detail_delete,
                            ),
                        )
                    }
                }
            }
        }

        if (isScreenRecordingActive) {
            Text(
                text = stringResource(R.string.detail_screen_recording_warning),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        state.statusMessage?.let { msg ->
            Text(text = msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
        state.errorMessage?.let { err ->
            Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        if (detail == null) {
            Text(stringResource(R.string.detail_select_prompt), style = MaterialTheme.typography.bodyLarge)
            return@Column
        }

        val groupName = state.groups.firstOrNull { it.uuid == detail.summary.groupUuid }?.name ?: "Root"
        Text(
            text = detail.summary.title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${detail.summary.kind.name} · $groupName",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (detail.summary.hasPasskey) {
                Text("· Passkey", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (detail.summary.expires && detail.summary.expiryTimeEpochSec != null) {
                Text(
                    text = "· " + stringResource(
                        R.string.detail_expires_on,
                        formatEpochTimestamp(detail.summary.expiryTimeEpochSec!!),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (!state.isReadOnlyLegacyKdbx3) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.isInRecycleBin) {
                    Button(
                        enabled = !state.isBusy,
                        onClick = { onEvent(EntryDetailEvent.RestoreFromRecycleBin) },
                    ) { Text(stringResource(R.string.vault_restore)) }
                }
                if (state.groups.count { !it.isRecycleBin } > 1) {
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = { showMoveGroupDialog = true },
                    ) { Text(stringResource(R.string.detail_move_group)) }
                }
            }
        }

        when (detail.summary.kind) {
            EntryKind.BankCard -> BankCardWalletView(
                detail = detail,
                revealedProtectedFields = state.revealedProtectedFields,
                isScreenRecordingActive = isScreenRecordingActive,
                onToggleRevealField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
                onQuickCopyProtected = { onEvent(EntryDetailEvent.QuickCopyProtectedField(it, onCopySensitive)) },
                onCopyPlain = onCopySensitive,
            )
            EntryKind.IdentityDoc -> IdentityDocCardView(
                detail = detail,
                revealedProtectedFields = state.revealedProtectedFields,
                isScreenRecordingActive = isScreenRecordingActive,
                onToggleRevealField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
                onQuickCopyProtected = { onEvent(EntryDetailEvent.QuickCopyProtectedField(it, onCopySensitive)) },
            )
            EntryKind.SecureNote -> SecureNoteReaderView(detail = detail, onCopyNotes = { onCopySensitive("Notes", it) })
            else -> Unit
        }

        if (detail.username.isNotBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.detail_username),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(text = detail.username, style = MaterialTheme.typography.bodyLarge)
                    }
                    OutlinedButton(onClick = { onCopySensitive("Username", detail.username) }) {
                        Text(stringResource(R.string.detail_copy))
                    }
                }
            }
        }

        if (detail.summary.kind != EntryKind.BankCard &&
            detail.summary.kind != EntryKind.IdentityDoc &&
            detail.summary.kind != EntryKind.SecureNote
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.detail_password),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val masked = isScreenRecordingActive || state.revealedPassword == null
                    if (masked) {
                        Text(text = "••••••••••••", style = VetraSecretTypography.passwordMono)
                    } else {
                        Text(
                            text = rememberHighlightedPassword(state.revealedPassword!!),
                            style = VetraSecretTypography.passwordMono,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = !isScreenRecordingActive,
                            onClick = { onEvent(EntryDetailEvent.ToggleRevealPassword) },
                        ) {
                            Text(
                                stringResource(
                                    if (state.revealedPassword == null) R.string.detail_reveal else R.string.detail_hide,
                                ),
                            )
                        }
                        state.revealedPassword?.takeIf { !isScreenRecordingActive }?.let { pw ->
                            OutlinedButton(onClick = { onCopySensitive("Password", pw) }) {
                                Text(stringResource(R.string.detail_copy))
                            }
                        }
                    }
                }
            }
        }

        state.otpSnapshot?.let { otp ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.detail_totp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (isScreenRecordingActive) "••••••" else formatOtpCode(otp.code),
                            style = VetraSecretTypography.otpHero,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (!isScreenRecordingActive) {
                            OutlinedButton(onClick = { onCopySensitive("TOTP", otp.code) }) {
                                Text(stringResource(R.string.detail_copy))
                            }
                        }
                    }
                    VetraOtpCountdownRing(
                        remainingSeconds = otp.remainingSec.coerceAtLeast(0),
                        periodSeconds = otp.periodSec.coerceAtLeast(1),
                    )
                }
            }
        }

        if (detail.summary.urls.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.detail_urls), style = MaterialTheme.typography.titleSmall)
                    detail.summary.urls.forEach { u -> Text(u, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }

        if (detail.summary.tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                detail.summary.tags.forEach { tag -> AssistChip(onClick = {}, label = { Text("#$tag") }) }
            }
        }

        if (detail.notes.isNotBlank() && detail.summary.kind != EntryKind.SecureNote) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.detail_notes), style = MaterialTheme.typography.titleSmall)
                    Text(detail.notes, style = MaterialTheme.typography.bodyMedium)
                }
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
            onDeleteAttachment = { onEvent(EntryDetailEvent.DeleteAttachment(it)) },
        )
        EntryDetailHistorySection(
            detail = detail,
            isBusy = state.isBusy,
            isReadOnly = state.isReadOnlyLegacyKdbx3,
            onPreviewHistory = { onEvent(EntryDetailEvent.PreviewHistory(it)) },
            onRestoreHistory = { onEvent(EntryDetailEvent.RestoreHistory(it)) },
        )
    }

    EntryDetailDialogs(
        previewingHistory = state.previewingHistory,
        showMoveGroupDialog = showMoveGroupDialog && detail != null,
        groups = state.groups,
        isReadOnly = state.isReadOnlyLegacyKdbx3,
        onDismissHistory = { onEvent(EntryDetailEvent.DismissHistoryPreview) },
        onRestoreHistory = { onEvent(EntryDetailEvent.RestoreHistory(it)) },
        onMoveToGroup = { onEvent(EntryDetailEvent.MoveToGroup(it)) },
        onDismissMoveGroup = { showMoveGroupDialog = false },
    )
}
