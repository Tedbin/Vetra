package dev.tedbin.vetra.feature.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.GroupSummary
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
    val otpSnapshot: OtpCodeSnapshot? = null,
    val isDeleted: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

sealed interface EntryDetailEvent {
    data object Reload : EntryDetailEvent
    data object ToggleRevealPassword : EntryDetailEvent
    data object HideSecrets : EntryDetailEvent
    data class RefreshOtp(val nowEpochSec: Long, val steamOffsetSec: Long = 0L) : EntryDetailEvent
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
                EntryDetailEvent.HideSecrets -> {
                    revealedPassword = null
                }
                is EntryDetailEvent.RefreshOtp -> {
                    otpNowSec = event.nowEpochSec
                    otpSteamOffset = event.steamOffsetSec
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
                        statusMessage = "History version restored"
                        errorMessage = null
                        reloadTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Restore failed"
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
                        isDeleted = true
                        errorMessage = null
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Delete failed"
                    }
                    isBusy = false
                }
                EntryDetailEvent.RestoreFromRecycleBin -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            handle.restoreEntry(entryUuid)
                        }
                        onPersistMutation()
                        statusMessage = "Entry restored from recycle bin"
                        errorMessage = null
                        reloadTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Restore failed"
                    }
                    isBusy = false
                }
                EntryDetailEvent.ToggleFavorite -> {
                    val current = detail ?: return@collect
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            val plainFields = current.customFields
                                .filter { !it.isProtected && it.plainValue != null }
                                .associate { it.key to it.plainValue!! }
                            handle.updateEntry(
                                entryUuid,
                                EntryDraft(
                                    groupUuid = current.summary.groupUuid,
                                    kind = current.summary.kind,
                                    title = current.summary.title,
                                    username = current.username,
                                    urls = current.summary.urls,
                                    tags = current.summary.tags,
                                    notes = current.notes,
                                    isFavorite = !current.summary.isFavorite,
                                    iconKey = current.summary.iconKey,
                                    plainCustomFields = plainFields,
                                ),
                            )
                        }
                        onPersistMutation()
                        statusMessage = if (current.summary.isFavorite) "Removed from favorites" else "Added to favorites"
                        errorMessage = null
                        reloadTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Update failed"
                    }
                    isBusy = false
                }
                is EntryDetailEvent.MoveToGroup -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            handle.moveEntry(entryUuid, event.targetGroupUuid)
                        }
                        onPersistMutation()
                        statusMessage = "Entry moved"
                        errorMessage = null
                        reloadTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Move failed"
                    }
                    isBusy = false
                }
                is EntryDetailEvent.DeleteAttachment -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            handle.deleteAttachment(entryUuid, event.name)
                        }
                        onPersistMutation()
                        statusMessage = "Attachment \"${event.name}\" deleted"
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

    val isInRecycleBin = detail?.summary?.groupUuid?.let { gUuid ->
        groups.any { it.uuid == gUuid && it.isRecycleBin }
    } ?: false

    return EntryDetailUiState(
        detail = detail,
        groups = groups,
        isInRecycleBin = isInRecycleBin,
        isReadOnlyLegacyKdbx3 = handle.isReadOnlyLegacyKdbx3(),
        revealedPassword = revealedPassword,
        otpSnapshot = otpSnapshot,
        isDeleted = isDeleted,
        isBusy = isBusy,
        statusMessage = statusMessage,
        errorMessage = errorMessage,
    )
}
