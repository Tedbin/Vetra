package dev.tedbin.vetra.feature.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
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
    val selectedGroupUuid: String? = null,
    val selectedKind: EntryKind? = null,
    val favoritesOnly: Boolean = false,
    val searchQuery: String = "",
    val otpByEntryUuid: Map<String, OtpCodeSnapshot> = emptyMap(),
    val isReadOnlyLegacyKdbx3: Boolean = false,
    val isLoading: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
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
    data class ToggleFavoritesOnly(val enabled: Boolean) : VaultListEvent
    data class RefreshOtps(val nowEpochSec: Long, val steamOffsetSec: Long = 0L) : VaultListEvent
    data class CreateGroup(val name: String, val parentUuid: String? = null) : VaultListEvent
    data class DeleteGroup(val groupUuid: String) : VaultListEvent
    data object EmptyRecycleBin : VaultListEvent
    data class RestoreEntry(val entryUuid: String) : VaultListEvent
    data class ToggleFavorite(val entryUuid: String) : VaultListEvent
}

@Composable
fun VaultListPresenter(
    handle: VaultHandle,
    events: Flow<VaultListEvent>,
    onPersistMutation: suspend () -> Unit = {},
    initialNowEpochSec: Long = System.currentTimeMillis() / 1000L,
    enableTicker: Boolean = true,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): VaultListUiState {
    var groups by remember(handle) { mutableStateOf<List<GroupSummary>>(emptyList()) }
    var entries by remember(handle) { mutableStateOf<List<EntrySummary>>(emptyList()) }
    var selectedGroupUuid by remember(handle) { mutableStateOf<String?>(null) }
    var selectedKind by remember(handle) { mutableStateOf<EntryKind?>(null) }
    var favoritesOnly by remember(handle) { mutableStateOf(false) }
    var searchQuery by remember(handle) { mutableStateOf("") }
    var otpByEntryUuid by remember(handle) { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }
    var isBusy by remember(handle) { mutableStateOf(false) }
    var statusMessage by remember(handle) { mutableStateOf<String?>(null) }
    var errorMessage by remember(handle) { mutableStateOf<String?>(null) }
    var refreshTick by remember(handle) { mutableStateOf(0) }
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
                        withContext(ioDispatcher) {
                            handle.createGroup(event.parentUuid, trimmed)
                        }
                        onPersistMutation()
                        statusMessage = "Group \"$trimmed\" created"
                        errorMessage = null
                        refreshTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to create group"
                    }
                    isBusy = false
                }
                is VaultListEvent.DeleteGroup -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            handle.deleteGroup(event.groupUuid)
                        }
                        onPersistMutation()
                        if (selectedGroupUuid == event.groupUuid) {
                            selectedGroupUuid = null
                        }
                        statusMessage = "Group deleted"
                        errorMessage = null
                        refreshTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to delete group"
                    }
                    isBusy = false
                }
                VaultListEvent.EmptyRecycleBin -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            handle.emptyRecycleBin()
                        }
                        onPersistMutation()
                        statusMessage = "Recycle bin emptied"
                        errorMessage = null
                        refreshTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to empty recycle bin"
                    }
                    isBusy = false
                }
                is VaultListEvent.RestoreEntry -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            handle.restoreEntry(event.entryUuid)
                        }
                        onPersistMutation()
                        statusMessage = "Entry restored"
                        errorMessage = null
                        refreshTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to restore entry"
                    }
                    isBusy = false
                }
                is VaultListEvent.ToggleFavorite -> {
                    if (handle.isLocked()) return@collect
                    isBusy = true
                    runCatching {
                        withContext(ioDispatcher) {
                            val detail = handle.getEntryDetail(event.entryUuid)
                            val plainFields = detail.customFields
                                .filter { !it.isProtected && it.plainValue != null }
                                .associate { it.key to it.plainValue!! }
                            handle.updateEntry(
                                event.entryUuid,
                                EntryDraft(
                                    groupUuid = detail.summary.groupUuid,
                                    kind = detail.summary.kind,
                                    title = detail.summary.title,
                                    username = detail.username,
                                    urls = detail.summary.urls,
                                    tags = detail.summary.tags,
                                    notes = detail.notes,
                                    isFavorite = !detail.summary.isFavorite,
                                    iconKey = detail.summary.iconKey,
                                    plainCustomFields = plainFields,
                                ),
                            )
                        }
                        onPersistMutation()
                        errorMessage = null
                        refreshTick += 1
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to update favorite"
                    }
                    isBusy = false
                }
            }
        }
    }

    LaunchedEffect(handle, selectedGroupUuid, selectedKind, favoritesOnly, searchQuery, refreshTick) {
        if (handle.isLocked()) {
            groups = emptyList()
            entries = emptyList()
            otpByEntryUuid = emptyMap()
            return@LaunchedEffect
        }
        runCatching {
            val (loadedGroups, queried) = withContext(ioDispatcher) {
                val g = handle.listGroups()
                val e = handle.listEntries(
                    groupUuid = selectedGroupUuid,
                    kindFilter = selectedKind,
                    query = searchQuery.takeIf { it.isNotBlank() },
                )
                g to e
            }
            groups = loadedGroups
            entries = if (favoritesOnly) {
                queried.filter { it.isFavorite }
            } else {
                queried
            }
            errorMessage = null
        }.onFailure { err ->
            errorMessage = err.message ?: "Failed to load vault entries"
        }
    }

    LaunchedEffect(handle, entries, otpNowSec, otpSteamOffset) {
        if (handle.isLocked()) {
            otpByEntryUuid = emptyMap()
            return@LaunchedEffect
        }
        val totpUuids = entries.filter { it.hasTotp }.map { it.uuid }
        if (totpUuids.isEmpty()) {
            otpByEntryUuid = emptyMap()
        } else {
            runCatching {
                val snapshots = withContext(ioDispatcher) {
                    handle.computeOtpBatch(totpUuids, otpNowSec, otpSteamOffset)
                }
                otpByEntryUuid = snapshots.associateBy { it.entryUuid }
            }
        }
    }

    return VaultListUiState(
        groups = groups,
        entries = entries,
        selectedGroupUuid = selectedGroupUuid,
        selectedKind = selectedKind,
        favoritesOnly = favoritesOnly,
        searchQuery = searchQuery,
        otpByEntryUuid = otpByEntryUuid,
        isReadOnlyLegacyKdbx3 = handle.isReadOnlyLegacyKdbx3(),
        isLoading = false,
        isBusy = isBusy,
        statusMessage = statusMessage,
        errorMessage = errorMessage,
    )
}
