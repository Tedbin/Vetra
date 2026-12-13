package dev.tedbin.vetra.feature.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.HistoryEntryDetail
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Immutable
data class EntryDetailUiState(
    val detail: EntryDetail? = null,
    val groups: List<GroupSummary> = emptyList(),
    val isLoading: Boolean = true,
    val isInRecycleBin: Boolean = false,
    val isReadOnlyLegacyKdbx3: Boolean = false,
    val revealedPassword: String? = null,
    val passwordStrengthTier: Int? = null,
    val revealedProtectedFields: Map<String, String> = emptyMap(),
    val previewingHistory: HistoryEntryDetail? = null,
    val historyPasswordChanged: Boolean? = null,
    val revealedHistoryPassword: String? = null,
    val otpSnapshot: OtpCodeSnapshot? = null,
    val nextOtpSnapshot: OtpCodeSnapshot? = null,
    val cardPhotoBytes: ByteArray? = null,
    val pendingUndoTrash: Boolean = false,
    val isDeleted: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

sealed interface EntryDetailEvent {
    data object Reload : EntryDetailEvent
    data object ToggleRevealPassword : EntryDetailEvent
    data class QuickCopyPassword(
        val onSecretReady: (label: String, secret: String) -> Unit,
    ) : EntryDetailEvent
    data class ToggleRevealProtectedField(val fieldName: String) : EntryDetailEvent
    data class QuickCopyProtectedField(
        val fieldName: String,
        val onSecretReady: (label: String, secret: String) -> Unit,
    ) : EntryDetailEvent
    data class QuickLoadTotpUri(
        val onUriReady: (uri: String) -> Unit,
    ) : EntryDetailEvent
    data object HideSecrets : EntryDetailEvent
    data class RefreshOtp(val nowEpochSec: Long, val steamOffsetSec: Long = 0L) : EntryDetailEvent
    data class PreviewHistory(val timestampEpochSec: Long) : EntryDetailEvent
    data object DismissHistoryPreview : EntryDetailEvent
    data class RestoreHistory(val timestampEpochSec: Long) : EntryDetailEvent
    data class SaveHistoryAsNewEntry(val timestampEpochSec: Long) : EntryDetailEvent
    data class ToggleRevealHistoryPassword(val timestampEpochSec: Long) : EntryDetailEvent
    data class DeleteEntry(val permanent: Boolean = false) : EntryDetailEvent
    data object TrashWithUndo : EntryDetailEvent
    data object ConfirmTrashLeave : EntryDetailEvent
    data object RestoreFromRecycleBin : EntryDetailEvent
    data object ToggleFavorite : EntryDetailEvent
    data class MoveToGroup(val targetGroupUuid: String) : EntryDetailEvent
    data class DeleteAttachment(val name: String) : EntryDetailEvent
    data class ToggleMarkdownTask(val lineIndex: Int, val checked: Boolean) : EntryDetailEvent
    data class SaveCardPhoto(val jpegBytes: ByteArray) : EntryDetailEvent
}

@Composable
fun EntryDetailPresenter(
    entryUuid: String,
    handle: VaultHandle,
    events: Flow<EntryDetailEvent>,
    onPersistMutation: suspend () -> Unit = {},
    initialNowEpochSec: Long = System.currentTimeMillis() / 1000L,
    enableTicker: Boolean = true,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    onWriteAttachmentBytes: (VaultHandle, String, String, ByteArray) -> Unit = ::writeAttachmentBytesViaPipe,
    onReadAttachmentBytes: (VaultHandle, String, String) -> ByteArray? = { h, id, name ->
        readAttachmentBytesViaPipe(h, id, name)
    },
): EntryDetailUiState {
    var detail by remember(entryUuid, handle) { mutableStateOf<EntryDetail?>(null) }
    var groups by remember(entryUuid, handle) { mutableStateOf<List<GroupSummary>>(emptyList()) }
    var isLoading by remember(entryUuid, handle) { mutableStateOf(true) }
    var revealedPassword by remember(entryUuid, handle) { mutableStateOf<String?>(null) }
    var passwordStrengthTier by remember(entryUuid, handle) { mutableStateOf<Int?>(null) }
    var revealedProtectedFields by remember(entryUuid, handle) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var previewingHistory by remember(entryUuid, handle) { mutableStateOf<HistoryEntryDetail?>(null) }
    var historyPasswordChanged by remember(entryUuid, handle) { mutableStateOf<Boolean?>(null) }
    var revealedHistoryPassword by remember(entryUuid, handle) { mutableStateOf<String?>(null) }
    var otpSnapshot by remember(entryUuid, handle) { mutableStateOf<OtpCodeSnapshot?>(null) }
    var nextOtpSnapshot by remember(entryUuid, handle) { mutableStateOf<OtpCodeSnapshot?>(null) }
    var cardPhotoBytes by remember(entryUuid, handle) { mutableStateOf<ByteArray?>(null) }
    var pendingUndoTrash by remember(entryUuid, handle) { mutableStateOf(false) }
    var isDeleted by remember(entryUuid, handle) { mutableStateOf(false) }
    var isBusy by remember(entryUuid, handle) { mutableStateOf(false) }
    var statusMessage by remember(entryUuid, handle) { mutableStateOf<String?>(null) }
    var errorMessage by remember(entryUuid, handle) { mutableStateOf<String?>(null) }
    var reloadTick by remember(entryUuid, handle) { mutableStateOf(0) }
    var otpNowSec by remember(entryUuid, handle) { mutableStateOf(initialNowEpochSec) }
    var otpSteamOffset by remember(entryUuid, handle) { mutableStateOf(0L) }

    LaunchedEffect(entryUuid, handle, enableTicker) {
        if (!enableTicker) return@LaunchedEffect
        while (!handle.isLocked()) {
            delay(1_000L)
            otpNowSec = System.currentTimeMillis() / 1000L
        }
    }

    LaunchedEffect(entryUuid, handle, reloadTick) {
        if (handle.isLocked()) {
            detail = null; groups = emptyList(); isLoading = false; revealedPassword = null
            passwordStrengthTier = null; revealedProtectedFields = emptyMap(); previewingHistory = null; historyPasswordChanged = null; revealedHistoryPassword = null
            otpSnapshot = null; nextOtpSnapshot = null; cardPhotoBytes = null
            return@LaunchedEffect
        }
        if (detail == null) {
            isLoading = true
        }
        runCatching {
            val loaded = withContext(ioDispatcher) {
                val d = handle.getEntryDetail(entryUuid)
                val g = handle.listGroups()
                val supportsPassword = d.summary.kind != EntryKind.BankCard &&
                    d.summary.kind != EntryKind.IdentityDoc &&
                    d.summary.kind != EntryKind.SecureNote
                val computedTier = if (supportsPassword) {
                    val raw = runCatching {
                        handle.revealSecretUtf8(entryUuid, SecretFieldKey.Password)
                    }.getOrNull()
                    if (raw != null) { try { if (raw.isEmpty()) null else computePasswordStrengthTier(raw) } finally { raw.fill(0) } } else null
                } else {
                    null
                }
                val loadedPhoto = if (d.attachments.any { it.name == CARD_FRONT_PHOTO_ATTACHMENT }) {
                    runCatching { onReadAttachmentBytes(handle, entryUuid, CARD_FRONT_PHOTO_ATTACHMENT) }.getOrNull()
                } else {
                    null
                }
                LoadedEntryDetailBundle(d, g, computedTier, loadedPhoto)
            }
            detail = loaded.detail
            groups = loaded.groups
            passwordStrengthTier = loaded.strengthTier
            cardPhotoBytes = loaded.cardPhotoBytes
            errorMessage = null
        }.onFailure { err ->
            errorMessage = err.message ?: "Unable to load entry"
        }
        isLoading = false
    }

    LaunchedEffect(entryUuid, handle, detail, otpNowSec, otpSteamOffset) {
        if (handle.isLocked() || detail?.summary?.hasTotp != true) {
            otpSnapshot = null
            nextOtpSnapshot = null
            return@LaunchedEffect
        }
        runCatching {
            val (current, next) = withContext(ioDispatcher) {
                val cur = handle.computeOtpBatch(listOf(entryUuid), otpNowSec, otpSteamOffset).firstOrNull()
                val nxt = if (cur != null && cur.remainingSec in 1..5) {
                    handle.computeOtpBatch(listOf(entryUuid), otpNowSec + cur.periodSec.coerceAtLeast(1), otpSteamOffset)
                        .firstOrNull()
                } else {
                    null
                }
                cur to nxt
            }
            otpSnapshot = current
            nextOtpSnapshot = next
        }
    }

    LaunchedEffect(entryUuid, handle, events) {
        events.collect { event ->
            when (event) {
                EntryDetailEvent.Reload -> reloadTick += 1
                EntryDetailEvent.ToggleRevealPassword -> {
                    if (revealedPassword != null) {
                        revealedPassword = null
                    } else if (!handle.isLocked()) {
                        val raw = runCatching {
                            withContext(ioDispatcher) { handle.revealSecretUtf8(entryUuid, SecretFieldKey.Password) }
                        }.getOrNull()
                        if (raw != null) {
                            try { revealedPassword = raw.decodeToString() } finally { raw.fill(0) }
                        }
                    }
                }
                is EntryDetailEvent.QuickCopyPassword -> {
                    if (handle.isLocked()) return@collect
                    val raw = runCatching {
                        withContext(ioDispatcher) { handle.revealSecretUtf8(entryUuid, SecretFieldKey.Password) }
                    }.getOrNull()
                    if (raw != null) { try { if (raw.isNotEmpty()) event.onSecretReady("Password", raw.decodeToString()) } finally { raw.fill(0) } }
                }
                is EntryDetailEvent.ToggleRevealProtectedField -> {
                    val key = event.fieldName
                    if (revealedProtectedFields.containsKey(key)) {
                        revealedProtectedFields = revealedProtectedFields - key
                    } else if (!handle.isLocked()) {
                        val raw = runCatching {
                            withContext(ioDispatcher) {
                                handle.revealSecretUtf8(entryUuid, SecretFieldKey.CustomProtected, key)
                            }
                        }.getOrNull()
                        if (raw != null) { try { revealedProtectedFields = revealedProtectedFields + (key to raw.decodeToString()) } finally { raw.fill(0) } }
                    }
                }
                is EntryDetailEvent.QuickCopyProtectedField -> {
                    if (handle.isLocked()) return@collect
                    val raw = runCatching {
                        withContext(ioDispatcher) {
                            handle.revealSecretUtf8(entryUuid, SecretFieldKey.CustomProtected, event.fieldName)
                        }
                    }.getOrNull()
                    if (raw != null) { try { if (raw.isNotEmpty()) event.onSecretReady(event.fieldName, raw.decodeToString()) } finally { raw.fill(0) } }
                }
                is EntryDetailEvent.QuickLoadTotpUri -> {
                    if (handle.isLocked()) return@collect
                    val raw = runCatching {
                        withContext(ioDispatcher) {
                            handle.revealSecretUtf8(entryUuid, SecretFieldKey.TotpUri)
                        }
                    }.getOrNull()
                    if (raw != null) { try { if (raw.isNotEmpty()) event.onUriReady(raw.decodeToString()) } finally { raw.fill(0) } }
                }
                EntryDetailEvent.HideSecrets -> {
                    revealedPassword = null; revealedProtectedFields = emptyMap(); revealedHistoryPassword = null
                }
                is EntryDetailEvent.RefreshOtp -> {
                    otpNowSec = event.nowEpochSec
                    otpSteamOffset = event.steamOffsetSec
                }
                is EntryDetailEvent.PreviewHistory -> {
                    if (handle.isLocked()) return@collect
                    runCatching {
                        val (hist, pwdChanged) = withContext(ioDispatcher) {
                            handle.getHistoryEntryDetail(entryUuid, event.timestampEpochSec) to
                                compareHistoryPasswordChanged(handle, entryUuid, event.timestampEpochSec)
                        }
                        previewingHistory = hist; historyPasswordChanged = pwdChanged; revealedHistoryPassword = null
                    }.onFailure { err -> errorMessage = err.message ?: "Unable to preview history" }
                }
                EntryDetailEvent.DismissHistoryPreview -> {
                    previewingHistory = null; historyPasswordChanged = null; revealedHistoryPassword = null
                }
                is EntryDetailEvent.ToggleRevealHistoryPassword -> {
                    if (revealedHistoryPassword != null) {
                        revealedHistoryPassword = null
                    } else if (!handle.isLocked()) {
                        val raw = runCatching {
                            withContext(ioDispatcher) { handle.revealHistoryPasswordUtf8(entryUuid, event.timestampEpochSec) }
                        }.getOrNull()
                        if (raw != null) {
                            try { revealedHistoryPassword = raw.decodeToString() } finally { raw.fill(0) }
                        }
                        if (revealedPassword == null) {
                            val curRaw = runCatching {
                                withContext(ioDispatcher) { handle.revealSecretUtf8(entryUuid, SecretFieldKey.Password) }
                            }.getOrNull()
                            if (curRaw != null) {
                                try { revealedPassword = curRaw.decodeToString() } finally { curRaw.fill(0) }
                            }
                        }
                    }
                }
                is EntryDetailEvent.RestoreHistory -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.restoreHistoryVersion(entryUuid, event.timestampEpochSec) }
                        onPersistMutation()
                        revealedPassword = null; revealedProtectedFields = emptyMap()
                        previewingHistory = null; historyPasswordChanged = null; revealedHistoryPassword = null
                        statusMessage = "History version restored"; errorMessage = null; reloadTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to restore history" }
                    isBusy = false
                }
                is EntryDetailEvent.SaveHistoryAsNewEntry -> {
                    val current = detail ?: return@collect
                    if (handle.isLocked() || handle.isReadOnlyLegacyKdbx3()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            val hist = handle.getHistoryEntryDetail(entryUuid, event.timestampEpochSec)
                            val pwdBytes = runCatching { handle.revealHistoryPasswordUtf8(entryUuid, event.timestampEpochSec) }.getOrNull()
                            try {
                                handle.createEntry(buildHistoryCopyDraft(current, hist, pwdBytes))
                            } finally {
                                pwdBytes?.fill(0)
                            }
                        }
                        onPersistMutation()
                        statusMessage = "Saved history snapshot as new entry"; errorMessage = null
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to save history copy" }
                    isBusy = false
                }
                is EntryDetailEvent.DeleteEntry -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.deleteEntry(entryUuid, event.permanent) }
                        onPersistMutation()
                        revealedPassword = null; revealedProtectedFields = emptyMap(); pendingUndoTrash = false; isDeleted = true; errorMessage = null
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to delete entry" }
                    isBusy = false
                }
                EntryDetailEvent.TrashWithUndo -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.deleteEntry(entryUuid, false) }
                        onPersistMutation()
                        revealedPassword = null; revealedProtectedFields = emptyMap(); pendingUndoTrash = true; errorMessage = null; reloadTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to move entry to Recycle Bin" }
                    isBusy = false
                }
                EntryDetailEvent.ConfirmTrashLeave -> {
                    pendingUndoTrash = false
                    isDeleted = true
                }
                EntryDetailEvent.RestoreFromRecycleBin -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.restoreEntry(entryUuid) }
                        onPersistMutation()
                        pendingUndoTrash = false; statusMessage = "Restored from Recycle Bin"; errorMessage = null; reloadTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to restore entry" }
                    isBusy = false
                }
                EntryDetailEvent.ToggleFavorite -> {
                    val current = detail ?: return@collect
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        val nextFav = !current.summary.isFavorite
                        withContext(ioDispatcher) { handle.setEntryFavorite(entryUuid, nextFav) }
                        onPersistMutation()
                        statusMessage = if (nextFav) "Added to Favorites" else "Removed from Favorites"; errorMessage = null; reloadTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to update favorite" }
                    isBusy = false
                }
                is EntryDetailEvent.MoveToGroup -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.moveEntry(entryUuid, event.targetGroupUuid) }
                        onPersistMutation()
                        statusMessage = "Entry moved"; errorMessage = null; reloadTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to move entry" }
                    isBusy = false
                }
                is EntryDetailEvent.DeleteAttachment -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.deleteAttachment(entryUuid, event.name) }
                        onPersistMutation()
                        if (event.name == CARD_FRONT_PHOTO_ATTACHMENT) cardPhotoBytes = null; statusMessage = "Attachment deleted"; errorMessage = null; reloadTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to delete attachment" }
                    isBusy = false
                }
                is EntryDetailEvent.ToggleMarkdownTask -> {
                    val current = detail ?: return@collect
                    if (handle.isLocked() || handle.isReadOnlyLegacyKdbx3()) return@collect
                    val updatedNotes = toggleMarkdownTaskLine(current.notes, event.lineIndex, event.checked)
                    if (updatedNotes == current.notes) return@collect
                    isBusy = true
                    runCatching {
                        val draft = buildNotesUpdateDraft(current, updatedNotes)
                        withContext(ioDispatcher) { handle.updateEntry(entryUuid, draft) }
                        onPersistMutation()
                        detail = current.copy(notes = updatedNotes); statusMessage = "Checklist updated"; errorMessage = null; reloadTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to update checklist" }
                    isBusy = false
                }
                is EntryDetailEvent.SaveCardPhoto -> {
                    if (handle.isLocked() || handle.isReadOnlyLegacyKdbx3() || event.jpegBytes.isEmpty()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            onWriteAttachmentBytes(handle, entryUuid, CARD_FRONT_PHOTO_ATTACHMENT, event.jpegBytes)
                        }
                        onPersistMutation()
                        cardPhotoBytes = event.jpegBytes; statusMessage = "Card photo encrypted and saved"; errorMessage = null; reloadTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to save card photo" }
                    isBusy = false
                }
            }
        }
    }

    val isInRecycleBin = detail != null &&
        groups.any { it.uuid == detail!!.summary.groupUuid && it.isRecycleBin }

    return EntryDetailUiState(
        detail = detail,
        groups = groups,
        isLoading = isLoading,
        isInRecycleBin = isInRecycleBin,
        isReadOnlyLegacyKdbx3 = handle.isReadOnlyLegacyKdbx3(),
        revealedPassword = revealedPassword,
        passwordStrengthTier = passwordStrengthTier,
        revealedProtectedFields = revealedProtectedFields,
        previewingHistory = previewingHistory,
        historyPasswordChanged = historyPasswordChanged,
        revealedHistoryPassword = revealedHistoryPassword,
        otpSnapshot = otpSnapshot,
        nextOtpSnapshot = nextOtpSnapshot,
        cardPhotoBytes = cardPhotoBytes,
        pendingUndoTrash = pendingUndoTrash,
        isDeleted = isDeleted,
        isBusy = isBusy,
        statusMessage = statusMessage,
        errorMessage = errorMessage,
    )
}

private class LoadedEntryDetailBundle(
    val detail: EntryDetail, val groups: List<GroupSummary>, val strengthTier: Int?, val cardPhotoBytes: ByteArray?,
)
