package dev.tedbin.vetra.feature.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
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
data class VaultListUiState(
    val groups: List<GroupSummary> = emptyList(),
    val entries: List<EntrySummary> = emptyList(),
    val availableTags: List<String> = emptyList(),
    val selectedGroupUuid: String? = null,
    val selectedKind: EntryKind? = null,
    val selectedTag: String? = null,
    val favoritesOnly: Boolean = false,
    val searchQuery: String = "",
    val otpByEntryUuid: Map<String, OtpCodeSnapshot> = emptyMap(),
    val nextOtpByEntryUuid: Map<String, OtpCodeSnapshot> = emptyMap(),
    val isReadOnlyLegacyKdbx3: Boolean = false,
    val isLegacyKdbx3: Boolean = false,
    val isLoading: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val pendingUndoTrash: PendingUndoTrash? = null,
    val requiresBatchDeletePassword: Boolean = false,
    val batchDeleteAuthError: BatchDeleteAuthErrorReason? = null,
    val batchDeletePartialProgress: BatchDeletePartialProgress? = null,
    val batchDeleteCompletedToken: Int = 0,
) {
    val isRecycleBinSelected: Boolean
        get() = selectedGroupUuid != null &&
            groups.any { it.uuid == selectedGroupUuid && it.isRecycleBin }
}

sealed interface VaultListEvent {
    data object Refresh : VaultListEvent
    data class SearchQueryChanged(val query: String) : VaultListEvent
    data class SelectGroup(val groupUuid: String?) : VaultListEvent
    data class SelectKind(val kind: EntryKind?) : VaultListEvent
    data class SelectTag(val tag: String?) : VaultListEvent
    data class ToggleFavoritesOnly(val enabled: Boolean) : VaultListEvent
    data class RefreshOtps(val nowEpochSec: Long, val steamOffsetSec: Long = 0L) : VaultListEvent
    data class CreateGroup(val name: String, val parentUuid: String? = null, val iconKey: String? = null) : VaultListEvent
    data class RenameGroup(val groupUuid: String, val newName: String, val iconKey: String? = null) : VaultListEvent
    data class UpdateGroupPolicy(val groupUuid: String, val enableSearching: Boolean, val enableAutoType: Boolean, val excludeFromSecurityAudit: Boolean) : VaultListEvent
    data class MoveGroup(val groupUuid: String, val newParentUuid: String) : VaultListEvent
    data class DeleteGroup(val groupUuid: String) : VaultListEvent
    data object EmptyRecycleBin : VaultListEvent
    data class RestoreEntry(val entryUuid: String) : VaultListEvent
    data class SwipeTrashEntry(val entryUuid: String, val entryTitle: String) : VaultListEvent
    data object ClearPendingUndoTrash : VaultListEvent
    data object ClearBatchDeleteAuthError : VaultListEvent
    data class PermanentDeleteEntry(val entryUuid: String) : VaultListEvent
    data class ToggleFavorite(val entryUuid: String) : VaultListEvent
    data class BatchSetFavorite(val entryUuids: List<String>, val favorite: Boolean) : VaultListEvent
    data class BatchMoveEntries(val entryUuids: List<String>, val targetGroupUuid: String) : VaultListEvent
    data class BatchDeleteEntries(
        val entryUuids: List<String>,
        val permanent: Boolean,
        val masterPasswordChars: CharArray? = null,
    ) : VaultListEvent
    data class BatchAddTag(val entryUuids: List<String>, val tag: String) : VaultListEvent
    data class QuickCopyPassword(
        val entryUuid: String,
        val entryTitle: String,
        val onSecretReady: (label: String, secret: String) -> Unit,
    ) : VaultListEvent
}

@Composable
fun VaultListPresenter(
    handle: VaultHandle,
    events: Flow<VaultListEvent>,
    onPersistMutation: suspend () -> Unit = {},
    onVerifyMasterPassword: (suspend (ByteArray) -> Boolean)? = null,
    initialNowEpochSec: Long = System.currentTimeMillis() / 1000L,
    enableTicker: Boolean = true,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): VaultListUiState {
    var groups by remember(handle) { mutableStateOf<List<GroupSummary>>(emptyList()) }
    var entries by remember(handle) { mutableStateOf<List<EntrySummary>>(emptyList()) }
    var availableTags by remember(handle) { mutableStateOf<List<String>>(emptyList()) }
    var selectedGroupUuid by remember(handle) { mutableStateOf<String?>(null) }
    var selectedKind by remember(handle) { mutableStateOf<EntryKind?>(null) }
    var selectedTag by remember(handle) { mutableStateOf<String?>(null) }
    var favoritesOnly by remember(handle) { mutableStateOf(false) }
    var searchQuery by remember(handle) { mutableStateOf("") }
    var otpByEntryUuid by remember(handle) { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }
    var nextOtpByEntryUuid by remember(handle) { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }
    var isBusy by remember(handle) { mutableStateOf(false) }
    var statusMessage by remember(handle) { mutableStateOf<String?>(null) }
    var errorMessage by remember(handle) { mutableStateOf<String?>(null) }
    var pendingUndoTrash by remember(handle) { mutableStateOf<PendingUndoTrash?>(null) }
    var batchDeleteAuthError by remember(handle) { mutableStateOf<BatchDeleteAuthErrorReason?>(null) }
    var batchDeletePartialProgress by remember(handle) { mutableStateOf<BatchDeletePartialProgress?>(null) }
    var batchDeleteCompletedToken by remember(handle) { mutableIntStateOf(0) }
    var refreshTick by remember(handle) { mutableIntStateOf(0) }
    var otpNowSec by remember(handle) { mutableStateOf(initialNowEpochSec) }
    var otpSteamOffset by remember(handle) { mutableStateOf(0L) }

    LaunchedEffect(handle, enableTicker) {
        if (!enableTicker) return@LaunchedEffect
        while (!handle.isLocked()) {
            delay(1_000L)
            otpNowSec = System.currentTimeMillis() / 1000L
        }
    }

    LaunchedEffect(handle, events) {
        events.collect { event ->
            when (event) {
                VaultListEvent.Refresh -> refreshTick += 1
                is VaultListEvent.SearchQueryChanged -> searchQuery = event.query
                is VaultListEvent.SelectGroup -> selectedGroupUuid = event.groupUuid
                is VaultListEvent.SelectKind -> selectedKind = event.kind
                is VaultListEvent.SelectTag -> selectedTag = event.tag
                is VaultListEvent.ToggleFavoritesOnly -> favoritesOnly = event.enabled
                is VaultListEvent.RefreshOtps -> {
                    otpNowSec = event.nowEpochSec
                    otpSteamOffset = event.steamOffsetSec
                }
                is VaultListEvent.CreateGroup -> {
                    val trimmed = event.name.trim()
                    if (handle.isLocked() || trimmed.isEmpty()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.createGroup(event.parentUuid, trimmed, event.iconKey) }
                        onPersistMutation()
                        statusMessage = "Group \"$trimmed\" created"
                        errorMessage = null
                        refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to create group" }
                    isBusy = false
                }
                is VaultListEvent.RenameGroup -> {
                    val trimmed = event.newName.trim()
                    if (handle.isLocked() || trimmed.isEmpty()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.updateGroup(event.groupUuid, trimmed, event.iconKey) }
                        onPersistMutation()
                        statusMessage = "Group renamed"; errorMessage = null; refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to rename group" }
                    isBusy = false
                }
                is VaultListEvent.UpdateGroupPolicy -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.updateGroupPolicy(event.groupUuid, event.enableSearching, event.enableAutoType, event.excludeFromSecurityAudit) }
                        onPersistMutation(); errorMessage = null; refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to update group policy" }
                    isBusy = false
                }
                is VaultListEvent.MoveGroup -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.moveGroup(event.groupUuid, event.newParentUuid) }
                        onPersistMutation()
                        statusMessage = "Group moved"; errorMessage = null; refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to move group" }
                    isBusy = false
                }
                is VaultListEvent.DeleteGroup -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.deleteGroup(event.groupUuid) }
                        onPersistMutation()
                        if (selectedGroupUuid == event.groupUuid) selectedGroupUuid = null
                        statusMessage = "Group deleted"; errorMessage = null; refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to delete group" }
                    isBusy = false
                }
                VaultListEvent.EmptyRecycleBin -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.emptyRecycleBin() }
                        onPersistMutation()
                        statusMessage = "Recycle Bin emptied"; errorMessage = null; refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to empty Recycle Bin" }
                    isBusy = false
                }
                is VaultListEvent.RestoreEntry -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.restoreEntry(event.entryUuid) }
                        onPersistMutation()
                        if (pendingUndoTrash?.entryUuid == event.entryUuid) pendingUndoTrash = null
                        statusMessage = "Entry restored"; errorMessage = null; refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to restore entry" }
                    isBusy = false
                }
                is VaultListEvent.SwipeTrashEntry -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.deleteEntry(event.entryUuid, false) }
                        onPersistMutation()
                        pendingUndoTrash = PendingUndoTrash(event.entryUuid, event.entryTitle)
                        errorMessage = null
                        refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to move entry to Recycle Bin" }
                    isBusy = false
                }
                VaultListEvent.ClearPendingUndoTrash -> pendingUndoTrash = null
                VaultListEvent.ClearBatchDeleteAuthError -> {
                    batchDeleteAuthError = null
                    batchDeletePartialProgress = null
                }
                is VaultListEvent.PermanentDeleteEntry -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.deleteEntry(event.entryUuid, true) }
                        onPersistMutation()
                        statusMessage = "Entry permanently deleted"; errorMessage = null; refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to permanently delete entry" }
                    isBusy = false
                }
                is VaultListEvent.ToggleFavorite -> {
                    if (handle.isLocked()) return@collect
                    val current = entries.firstOrNull { it.uuid == event.entryUuid } ?: return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) { handle.setEntryFavorite(event.entryUuid, !current.isFavorite) }
                        onPersistMutation()
                        errorMessage = null
                        refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Failed to toggle favorite" }
                    isBusy = false
                }
                is VaultListEvent.BatchSetFavorite -> {
                    if (handle.isLocked() || event.entryUuids.isEmpty()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            event.entryUuids.forEach { uuid -> handle.setEntryFavorite(uuid, event.favorite) }
                        }
                        onPersistMutation()
                        errorMessage = null
                        refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Batch favorite failed" }
                    isBusy = false
                }
                is VaultListEvent.BatchMoveEntries -> {
                    if (handle.isLocked() || event.entryUuids.isEmpty()) return@collect
                    isBusy = true
                    runCatching {
                        val moved = withContext(ioDispatcher) {
                            handle.batchMoveEntries(event.entryUuids, event.targetGroupUuid)
                        }
                        onPersistMutation()
                        statusMessage = "Moved $moved entries"
                        errorMessage = null
                        refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Batch move failed" }
                    isBusy = false
                }
                is VaultListEvent.BatchDeleteEntries -> {
                    if (handle.isLocked() || event.entryUuids.isEmpty()) {
                        event.masterPasswordChars?.fill('\u0000')
                        return@collect
                    }
                    isBusy = true
                    batchDeleteAuthError = null
                    batchDeletePartialProgress = null
                    when (
                        val outcome = executeGuardedBatchDelete(
                            handle = handle,
                            entryUuids = event.entryUuids,
                            permanent = event.permanent,
                            masterPasswordChars = event.masterPasswordChars,
                            onVerifyMasterPassword = onVerifyMasterPassword,
                            onPersistMutation = onPersistMutation,
                            ioDispatcher = ioDispatcher,
                        )
                    ) {
                        is GuardedBatchDeleteOutcome.Success -> {
                            statusMessage = "Deleted ${outcome.count} entries"
                            errorMessage = null
                            batchDeleteCompletedToken += 1
                            refreshTick += 1
                        }
                        is GuardedBatchDeleteOutcome.AuthFailed -> batchDeleteAuthError = outcome.reason
                        is GuardedBatchDeleteOutcome.PartialFailure -> {
                            batchDeletePartialProgress = outcome.progress
                            if (outcome.progress.processed > 0) refreshTick += 1
                        }
                    }
                    isBusy = false
                }
                is VaultListEvent.BatchAddTag -> {
                    val trimmed = event.tag.trim()
                    if (handle.isLocked() || event.entryUuids.isEmpty() || trimmed.isEmpty()) return@collect
                    isBusy = true
                    runCatching {
                        val count = withContext(ioDispatcher) { handle.batchAddTag(event.entryUuids, trimmed) }
                        onPersistMutation()
                        statusMessage = "Tagged $count entries"
                        errorMessage = null
                        refreshTick += 1
                    }.onFailure { err -> errorMessage = err.message ?: "Batch tag failed" }
                    isBusy = false
                }
                is VaultListEvent.QuickCopyPassword -> {
                    if (handle.isLocked()) return@collect
                    val raw = runCatching {
                        withContext(ioDispatcher) {
                            handle.revealSecretUtf8(event.entryUuid, SecretFieldKey.Password)
                        }
                    }.getOrNull()
                    if (raw != null) {
                        try {
                            if (raw.isNotEmpty()) event.onSecretReady(event.entryTitle, raw.decodeToString())
                        } finally {
                            raw.fill(0)
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(handle, selectedGroupUuid, selectedKind, selectedTag, favoritesOnly, searchQuery, refreshTick) {
        if (handle.isLocked()) {
            groups = emptyList()
            entries = emptyList()
            availableTags = emptyList()
            otpByEntryUuid = emptyMap()
            nextOtpByEntryUuid = emptyMap()
            return@LaunchedEffect
        }
        runCatching {
            val (loadedGroups, loadedEntries, allTags) = withContext(ioDispatcher) {
                val g = handle.listGroups()
                val includeRecycleBin = selectedGroupUuid != null &&
                    g.any { it.uuid == selectedGroupUuid && it.isRecycleBin }
                val queryKindFilter = if (selectedKind == EntryKind.Passkey) null else selectedKind
                val base = handle.listEntries(
                    groupUuid = selectedGroupUuid,
                    kindFilter = queryKindFilter,
                    query = searchQuery.takeIf { it.isNotBlank() },
                    includeRecycleBin = includeRecycleBin,
                ).filter { matchesVaultKindFilter(it, selectedKind) }
                val tags = base.flatMap { it.tags }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
                val filtered = base.filter { entry ->
                    (!favoritesOnly || entry.isFavorite) &&
                        (selectedTag == null || entry.tags.any { it.equals(selectedTag, ignoreCase = true) })
                }
                Triple(g, filtered, tags)
            }
            groups = loadedGroups
            entries = loadedEntries
            availableTags = allTags
            if (selectedTag != null && allTags.none { it.equals(selectedTag, ignoreCase = true) }) {
                selectedTag = null
            }
            if (batchDeletePartialProgress == null) errorMessage = null
        }.onFailure { err ->
            errorMessage = err.message ?: "Failed to query vault"
        }
    }

    LaunchedEffect(handle, entries, otpNowSec, otpSteamOffset) {
        if (handle.isLocked()) {
            otpByEntryUuid = emptyMap()
            nextOtpByEntryUuid = emptyMap()
            return@LaunchedEffect
        }
        val totpIds = entries.filter { it.hasTotp }.map { it.uuid }
        if (totpIds.isEmpty()) {
            otpByEntryUuid = emptyMap()
            nextOtpByEntryUuid = emptyMap()
            return@LaunchedEffect
        }
        runCatching {
            val (currentMap, nextMap) = withContext(ioDispatcher) {
                val batch = handle.computeOtpBatch(totpIds, otpNowSec, otpSteamOffset)
                val map = batch.associateBy { it.entryUuid }
                val expiringIds = batch.filter { it.remainingSec in 1..5 }.map { it.entryUuid }
                val nextBatch = if (expiringIds.isNotEmpty()) {
                    handle.computeOtpBatch(expiringIds, otpNowSec + 6L, otpSteamOffset).associateBy { it.entryUuid }
                } else {
                    emptyMap()
                }
                map to nextBatch
            }
            otpByEntryUuid = currentMap
            nextOtpByEntryUuid = nextMap
        }
    }

    return VaultListUiState(
        groups = groups,
        entries = entries,
        availableTags = availableTags,
        selectedGroupUuid = selectedGroupUuid,
        selectedKind = selectedKind,
        selectedTag = selectedTag,
        favoritesOnly = favoritesOnly,
        searchQuery = searchQuery,
        otpByEntryUuid = otpByEntryUuid,
        nextOtpByEntryUuid = nextOtpByEntryUuid,
        isReadOnlyLegacyKdbx3 = handle.isReadOnlyLegacyKdbx3(),
        isLegacyKdbx3 = handle.isLegacyKdbx3(),
        isBusy = isBusy,
        statusMessage = statusMessage,
        errorMessage = errorMessage,
        pendingUndoTrash = pendingUndoTrash,
        requiresBatchDeletePassword = onVerifyMasterPassword != null,
        batchDeleteAuthError = batchDeleteAuthError,
        batchDeletePartialProgress = batchDeletePartialProgress,
        batchDeleteCompletedToken = batchDeleteCompletedToken,
    )
}

internal fun matchesVaultKindFilter(entry: EntrySummary, selectedKind: EntryKind?): Boolean =
    when (selectedKind) {
        null -> true
        EntryKind.Passkey -> entry.kind == EntryKind.Passkey || entry.hasPasskey
        else -> entry.kind == selectedKind
    }
