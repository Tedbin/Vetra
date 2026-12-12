package dev.tedbin.vetra.feature.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.tedbin.vetra.core.model.EntryDetail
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
    val isInRecycleBin: Boolean = false,
    val isReadOnlyLegacyKdbx3: Boolean = false,
    val revealedPassword: String? = null,
    val revealedProtectedFields: Map<String, String> = emptyMap(),
    val previewingHistory: HistoryEntryDetail? = null,
    val otpSnapshot: OtpCodeSnapshot? = null,
    val isDeleted: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

sealed interface EntryDetailEvent {
    data object Reload : EntryDetailEvent
    data object ToggleRevealPassword : EntryDetailEvent
    data class ToggleRevealProtectedField(val fieldName: String) : EntryDetailEvent
    data class QuickCopyProtectedField(
        val fieldName: String,
        val onSecretReady: (label: String, secret: String) -> Unit,
    ) : EntryDetailEvent
    data object HideSecrets : EntryDetailEvent
    data class RefreshOtp(val nowEpochSec: Long, val steamOffsetSec: Long = 0L) : EntryDetailEvent
    data class PreviewHistory(val timestampEpochSec: Long) : EntryDetailEvent
    data object DismissHistoryPreview : EntryDetailEvent
    data class RestoreHistory(val timestampEpochSec: Long) : EntryDetailEvent
    data class DeleteEntry(val permanent: Boolean = false) : EntryDetailEvent
    data object RestoreFromRecycleBin : EntryDetailEvent
    data object ToggleFavorite : EntryDetailEvent
    data class MoveToGroup(val targetGroupUuid: String) : EntryDetailEvent
    data class DeleteAttachment(val name: String) : EntryDetailEvent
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
): EntryDetailUiState {
    var detail by remember(entryUuid, handle) { mutableStateOf<EntryDetail?>(null) }
    var groups by remember(entryUuid, handle) { mutableStateOf<List<GroupSummary>>(emptyList()) }
    var revealedPassword by remember(entryUuid, handle) { mutableStateOf<String?>(null) }
    var revealedProtectedFields by remember(entryUuid, handle) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var previewingHistory by remember(entryUuid, handle) { mutableStateOf<HistoryEntryDetail?>(null) }
    var otpSnapshot by remember(entryUuid, handle) { mutableStateOf<OtpCodeSnapshot?>(null) }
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
            detail = null
            groups = emptyList()
            revealedPassword = null
            revealedProtectedFields = emptyMap()
            previewingHistory = null
            otpSnapshot = null
            return@LaunchedEffect
        }
        runCatching {
            val (loadedDetail, loadedGroups) = withContext(ioDispatcher) {
                handle.getEntryDetail(entryUuid) to handle.listGroups()
            }
            detail = loadedDetail
            groups = loadedGroups
            errorMessage = null
        }.onFailure { err ->
            errorMessage = err.message ?: "Unable to load entry"
        }
    }

    LaunchedEffect(entryUuid, handle, detail, otpNowSec, otpSteamOffset) {
        if (handle.isLocked() || detail?.summary?.hasTotp != true) {
            otpSnapshot = null
            return@LaunchedEffect
        }
        runCatching {
            otpSnapshot = withContext(ioDispatcher) {
                handle.computeOtpBatch(listOf(entryUuid), otpNowSec, otpSteamOffset).firstOrNull()
            }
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
                            withContext(ioDispatcher) {
                                handle.revealSecretUtf8(entryUuid, SecretFieldKey.Password)
                            }
                        }.getOrNull()
                        if (raw != null) {
                            try {
                                revealedPassword = raw.decodeToString()
                            } finally {
                                raw.fill(0)
                            }
                        }
                    }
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
                        if (raw != null) {
                            try {
                                revealedProtectedFields = revealedProtectedFields + (key to raw.decodeToString())
                            } finally {
                                raw.fill(0)
                            }
                        }
                    }
                }
                is EntryDetailEvent.QuickCopyProtectedField -> {
                    if (handle.isLocked()) return@collect
                    val raw = runCatching {
                        withContext(ioDispatcher) {
                            handle.revealSecretUtf8(entryUuid, SecretFieldKey.CustomProtected, event.fieldName)
                        }
                    }.getOrNull()
                    if (raw != null) {
                        try {
                            if (raw.isNotEmpty()) {
                                event.onSecretReady(event.fieldName, raw.decodeToString())
                            }
                        } finally {
                            raw.fill(0)
                        }
                    }
                }
                EntryDetailEvent.HideSecrets -> {
                    revealedPassword = null
                    revealedProtectedFields = emptyMap()
                }
                is EntryDetailEvent.RefreshOtp -> {
                    otpNowSec = event.nowEpochSec
                    otpSteamOffset = event.steamOffsetSec
                }
                is EntryDetailEvent.PreviewHistory -> {
                    if (handle.isLocked()) return@collect
                    runCatching {
                        previewingHistory = withContext(ioDispatcher) {
                            handle.getHistoryEntryDetail(entryUuid, event.timestampEpochSec)
                        }
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Unable to preview history"
                    }
                }
                EntryDetailEvent.DismissHistoryPreview -> {
                    previewingHistory = null
                }
                is EntryDetailEvent.RestoreHistory -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            handle.restoreHistoryVersion(entryUuid, event.timestampEpochSec)
                        }
                        onPersistMutation()
                        revealedPassword = null
                        revealedProtectedFields = emptyMap()
                        previewingHistory = null
                        statusMessage = "History version restored"
                        errorMessage = null
                        reloadTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to restore history"
                    }
                    isBusy = false
                }
                is EntryDetailEvent.DeleteEntry -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            handle.deleteEntry(entryUuid, event.permanent)
                        }
                        onPersistMutation()
                        revealedPassword = null
                        revealedProtectedFields = emptyMap()
                        isDeleted = true
                        errorMessage = null
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to delete entry"
                    }
                    isBusy = false
                }
                EntryDetailEvent.RestoreFromRecycleBin -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.restoreEntry(entryUuid) }
                        onPersistMutation()
                        statusMessage = "Restored from Recycle Bin"
                        errorMessage = null
                        reloadTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to restore entry"
                    }
                    isBusy = false
                }
                EntryDetailEvent.ToggleFavorite -> {
                    val current = detail ?: return@collect
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        val nextFav = !current.summary.isFavorite
                        withContext(ioDispatcher) {
                            handle.setEntryFavorite(entryUuid, nextFav)
                        }
                        onPersistMutation()
                        statusMessage = if (nextFav) "Added to Favorites" else "Removed from Favorites"
                        errorMessage = null
                        reloadTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to update favorite"
                    }
                    isBusy = false
                }
                is EntryDetailEvent.MoveToGroup -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.moveEntry(entryUuid, event.targetGroupUuid) }
                        onPersistMutation()
                        statusMessage = "Entry moved"
                        errorMessage = null
                        reloadTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to move entry"
                    }
                    isBusy = false
                }
                is EntryDetailEvent.DeleteAttachment -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.deleteAttachment(entryUuid, event.name) }
                        onPersistMutation()
                        statusMessage = "Attachment deleted"
                        errorMessage = null
                        reloadTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to delete attachment"
                    }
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
        isInRecycleBin = isInRecycleBin,
        isReadOnlyLegacyKdbx3 = handle.isReadOnlyLegacyKdbx3(),
        revealedPassword = revealedPassword,
        revealedProtectedFields = revealedProtectedFields,
        previewingHistory = previewingHistory,
        otpSnapshot = otpSnapshot,
        isDeleted = isDeleted,
        isBusy = isBusy,
        statusMessage = statusMessage,
        errorMessage = errorMessage,
    )
}
