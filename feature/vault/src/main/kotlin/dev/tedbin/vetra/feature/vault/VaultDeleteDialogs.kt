package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Composable
internal fun PermanentDeleteEntryDialog(
    entryTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.delete_permanent_title),
        icon = VetraActionIcons.Warning,
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(stringResource(R.string.delete_permanent_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.group_cancel)) }
        },
    ) {
        Text(
            text = stringResource(R.string.delete_permanent_message, entryTitle),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun EmptyRecycleBinDialog(
    itemCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.delete_empty_bin_title),
        icon = VetraActionIcons.Warning,
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(stringResource(R.string.delete_empty_bin_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.group_cancel)) }
        },
    ) {
        Text(
            text = stringResource(R.string.delete_empty_bin_message, itemCount),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun DeleteAttachmentDialog(
    attachmentName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.delete_attachment_title),
        icon = VetraActionIcons.Warning,
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(stringResource(R.string.detail_delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.group_cancel)) }
        },
    ) {
        Text(
            text = stringResource(R.string.delete_attachment_message, attachmentName),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun BatchDeleteConfirmDialog(
    count: Int,
    permanent: Boolean,
    requireMasterPassword: Boolean,
    isBusy: Boolean,
    isScreenRecordingActive: Boolean,
    authErrorReason: BatchDeleteAuthErrorReason?,
    partialProgress: BatchDeletePartialProgress?,
    onConfirm: (CharArray?) -> Unit,
    onDismiss: () -> Unit,
) {
    val passwordState = remember { TextFieldState() }
    DisposableEffect(Unit) { onDispose { passwordState.clearText() } }

    fun submitConfirm() {
        if (isBusy) return
        val chars = if (requireMasterPassword) {
            passwordState.text.toZeroizableCharArray().also { passwordState.clearText() }
        } else {
            null
        }
        onConfirm(chars)
    }

    val errorText = when (authErrorReason) {
        BatchDeleteAuthErrorReason.PASSWORD_REQUIRED -> stringResource(R.string.delete_batch_password_required)
        BatchDeleteAuthErrorReason.INVALID_PASSWORD -> stringResource(R.string.delete_batch_password_invalid)
        BatchDeleteAuthErrorReason.VERIFICATION_FAILED -> stringResource(R.string.delete_batch_verification_failed)
        null -> null
    }

    VetraDialog(
        onDismissRequest = {
            passwordState.clearText()
            onDismiss()
        },
        title = stringResource(
            if (permanent) R.string.delete_batch_title_permanent else R.string.delete_batch_title_trash,
            count,
        ),
        icon = VetraActionIcons.Warning,
        confirmButton = {
            Button(
                enabled = !isBusy && (!requireMasterPassword || passwordState.text.isNotEmpty()),
                onClick = ::submitConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(
                    stringResource(
                        if (permanent) R.string.delete_batch_confirm_permanent else R.string.delete_batch_confirm_trash,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isBusy,
                onClick = {
                    passwordState.clearText()
                    onDismiss()
                },
            ) { Text(stringResource(R.string.group_cancel)) }
        },
    ) {
        Text(
            text = stringResource(
                if (permanent) R.string.delete_batch_message_permanent else R.string.delete_batch_message_trash,
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (requireMasterPassword) {
            VetraSecurePasswordField(
                state = passwordState,
                label = stringResource(R.string.delete_batch_password_hint),
                errorText = errorText,
                enabled = !isBusy,
                isScreenRecordingActive = isScreenRecordingActive,
                revealLabel = stringResource(R.string.unlock_show),
                hideLabel = stringResource(R.string.unlock_hide),
                imeAction = ImeAction.Done,
                onKeyboardAction = ::submitConfirm,
            )
        } else if (errorText != null) {
            Text(
                text = errorText,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        partialProgress?.let { progress ->
            val progressText = stringResource(
                R.string.delete_batch_partial_progress,
                progress.processed,
                progress.total,
            )
            Text(
                text = if (progress.detail.isNullOrBlank()) progressText else "$progressText (${progress.detail})",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
internal fun VaultListDeleteOverlays(
    showEmptyBinDialog: Boolean,
    recycleBinItemCount: Int,
    pendingPermanentDeleteEntry: EntrySummary?,
    showBatchDeleteDialog: Boolean,
    selectedUuids: Set<String>,
    state: VaultListUiState,
    isScreenRecordingActive: Boolean,
    onEvent: (VaultListEvent) -> Unit,
    onDismissEmptyBin: () -> Unit,
    onDismissPermanentDelete: () -> Unit,
    onDismissBatchDelete: () -> Unit,
) {
    if (showEmptyBinDialog) {
        EmptyRecycleBinDialog(
            itemCount = recycleBinItemCount,
            onConfirm = {
                onDismissEmptyBin()
                onEvent(VaultListEvent.EmptyRecycleBin)
            },
            onDismiss = onDismissEmptyBin,
        )
    }
    pendingPermanentDeleteEntry?.let { entry ->
        PermanentDeleteEntryDialog(
            entryTitle = entry.title,
            onConfirm = {
                onDismissPermanentDelete()
                onEvent(VaultListEvent.PermanentDeleteEntry(entry.uuid))
            },
            onDismiss = onDismissPermanentDelete,
        )
    }
    if (showBatchDeleteDialog && selectedUuids.isNotEmpty()) {
        BatchDeleteConfirmDialog(
            count = selectedUuids.size,
            permanent = state.isRecycleBinSelected,
            requireMasterPassword = state.requiresBatchDeletePassword,
            isBusy = state.isBusy,
            isScreenRecordingActive = isScreenRecordingActive,
            authErrorReason = state.batchDeleteAuthError,
            partialProgress = state.batchDeletePartialProgress,
            onConfirm = { passwordChars ->
                onEvent(
                    VaultListEvent.BatchDeleteEntries(
                        entryUuids = selectedUuids.toList(),
                        permanent = state.isRecycleBinSelected,
                        masterPasswordChars = passwordChars,
                    ),
                )
            },
            onDismiss = {
                onEvent(VaultListEvent.ClearBatchDeleteAuthError)
                onDismissBatchDelete()
            },
        )
    }
}
