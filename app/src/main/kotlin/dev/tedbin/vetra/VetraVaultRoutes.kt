package dev.tedbin.vetra

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.navigation.EntryDetailKey
import dev.tedbin.vetra.core.navigation.EntryEditKey
import dev.tedbin.vetra.core.navigation.SettingsKey
import dev.tedbin.vetra.core.navigation.UnlockKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.VetraRoute
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.vault.EntryDetailEvent
import dev.tedbin.vetra.feature.vault.EntryDetailPresenter
import dev.tedbin.vetra.feature.vault.EntryDetailScreen
import dev.tedbin.vetra.feature.vault.EntryEditEvent
import dev.tedbin.vetra.feature.vault.EntryEditPresenter
import dev.tedbin.vetra.feature.vault.EntryEditScreen
import dev.tedbin.vetra.feature.vault.VaultAdaptivePaneLayout
import dev.tedbin.vetra.feature.vault.VaultListEvent
import dev.tedbin.vetra.feature.vault.VaultListPresenter
import dev.tedbin.vetra.feature.vault.VaultListScreen
import dev.tedbin.vetra.feature.vault.VaultUnlockScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Navigation 3 entries for the core Vault flow: Unlock, VaultList (with adaptive two-pane
 * brand empty state to avoid automatic secret exposure), EntryDetail, and EntryEdit.
 */
internal fun EntryProviderScope<VetraRoute>.registerVetraVaultRoutes(
    controller: VetraVaultController,
    unlockedHandle: VaultHandle?,
    backStack: MutableList<VetraRoute>,
    glassState: VetraGlassState,
    scope: CoroutineScope,
    prefs: VetraSecurityPreferences,
    isScreenRecordingActive: Boolean,
    selectedKeyfileName: String?,
    hasBiometricSlot: Boolean,
    isUnlocking: Boolean,
    unlockError: String?,
    attachmentReloadNonce: Int,
    twoPaneSelectedEntryUuid: String?,
    onSelectTwoPaneEntry: (String?) -> Unit,
    persistMutation: suspend () -> Unit,
    onUnlockWithPassword: (CharArray) -> Unit,
    onUnlockWithBiometric: () -> Unit,
    onCreateNewVault: (vaultName: String, passwordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
    onPickKeyfile: () -> Unit,
    onClearKeyfile: () -> Unit,
    onPickExternalKdbx: () -> Unit,
    onLockVault: () -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
    onAddAttachment: (entryUuid: String) -> Unit,
    onPreviewAttachment: (entryUuid: String, attachmentName: String) -> Unit,
) {
    entry<UnlockKey> {
        VaultUnlockScreen(
            glassState = glassState,
            activeVaultName = prefs.boundVaultDisplayName,
            boundSafUriDisplay = prefs.boundSafUri,
            selectedKeyfileName = selectedKeyfileName,
            isUnlocking = isUnlocking,
            errorMessage = unlockError,
            hasBiometricSlot = hasBiometricSlot,
            isScreenRecordingActive = isScreenRecordingActive,
            onUnlockWithPassword = onUnlockWithPassword,
            onUnlockWithBiometric = onUnlockWithBiometric,
            onPickKeyfile = onPickKeyfile,
            onClearKeyfile = onClearKeyfile,
            onPickVaultFile = onPickExternalKdbx,
            onCreateNewVault = onCreateNewVault,
        )
    }

    entry<VaultListKey> {
        val handle = unlockedHandle ?: return@entry
        val listEvents = remember(handle) { MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 16) }
        val listState = VaultListPresenter(
            handle = handle,
            events = listEvents,
            onPersistMutation = persistMutation,
        )
        VaultAdaptivePaneLayout(
            hasDetail = false,
            listPane = { isTwoPane ->
                VaultListScreen(
                    state = listState,
                    onEvent = { listEvents.tryEmit(it) },
                    onEntryClick = { uuid ->
                        onSelectTwoPaneEntry(uuid)
                        if (!isTwoPane) {
                            backStack.add(EntryDetailKey(uuid))
                        }
                    },
                    onCreateEntryClick = {
                        val grp = listState.selectedGroupUuid
                            ?: listState.groups.firstOrNull { !it.isRecycleBin }?.uuid
                            ?: ""
                        backStack.add(EntryEditKey(entryUuid = null, groupUuid = grp))
                    },
                    onUpgradeKdbx3Click = {
                        scope.launch {
                            controller.upgradeKdbx3ToKdbx4()
                            listEvents.tryEmit(VaultListEvent.Refresh)
                        }
                    },
                    onLockClick = onLockVault,
                    onOpenSettingsClick = {
                        backStack.clear()
                        backStack.add(SettingsKey)
                    },
                    isScreenRecordingActive = isScreenRecordingActive,
                    onCopySensitive = onCopySensitive,
                )
            },
            detailPane = {
                val selected = twoPaneSelectedEntryUuid
                if (selected == null) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = VetraIcons.Vault,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                modifier = Modifier.size(52.dp),
                            )
                            Text(
                                text = stringResource(R.string.two_pane_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(R.string.two_pane_empty_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    val detailEvents = remember(handle, selected) {
                        MutableSharedFlow<EntryDetailEvent>(extraBufferCapacity = 16)
                    }
                    LaunchedEffect(attachmentReloadNonce) {
                        if (attachmentReloadNonce > 0) detailEvents.tryEmit(EntryDetailEvent.Reload)
                    }
                    val detailState = EntryDetailPresenter(
                        entryUuid = selected,
                        handle = handle,
                        events = detailEvents,
                        onPersistMutation = persistMutation,
                    )
                    LaunchedEffect(detailState.isDeleted) {
                        if (detailState.isDeleted) {
                            onSelectTwoPaneEntry(null)
                            listEvents.tryEmit(VaultListEvent.Refresh)
                        }
                    }
                    LaunchedEffect(
                        detailState.detail?.summary?.isFavorite,
                        detailState.detail?.summary?.groupUuid,
                    ) {
                        if (detailState.detail != null) {
                            listEvents.tryEmit(VaultListEvent.Refresh)
                        }
                    }
                    EntryDetailScreen(
                        state = detailState,
                        isScreenRecordingActive = isScreenRecordingActive,
                        onEvent = { detailEvents.tryEmit(it) },
                        onEditClick = { uuid ->
                            backStack.add(EntryEditKey(uuid, detailState.detail?.summary?.groupUuid))
                        },
                        onCopySensitive = onCopySensitive,
                        onAddAttachment = onAddAttachment,
                        onPreviewAttachment = onPreviewAttachment,
                        onBackClick = { onSelectTwoPaneEntry(null) },
                    )
                }
            },
        )
    }

    entry<EntryDetailKey> { key ->
        val handle = unlockedHandle ?: return@entry
        val events = remember(handle, key.entryUuid) {
            MutableSharedFlow<EntryDetailEvent>(extraBufferCapacity = 16)
        }
        LaunchedEffect(attachmentReloadNonce) {
            if (attachmentReloadNonce > 0) events.tryEmit(EntryDetailEvent.Reload)
        }
        val detailState = EntryDetailPresenter(
            entryUuid = key.entryUuid,
            handle = handle,
            events = events,
            onPersistMutation = persistMutation,
        )
        LaunchedEffect(detailState.isDeleted) {
            if (detailState.isDeleted && backStack.size > 1) {
                backStack.removeAt(backStack.lastIndex)
            }
        }
        EntryDetailScreen(
            state = detailState,
            isScreenRecordingActive = isScreenRecordingActive,
            onEvent = { events.tryEmit(it) },
            onEditClick = { uuid ->
                backStack.add(EntryEditKey(uuid, detailState.detail?.summary?.groupUuid))
            },
            onCopySensitive = onCopySensitive,
            onAddAttachment = onAddAttachment,
            onPreviewAttachment = onPreviewAttachment,
            onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
        )
    }

    entry<EntryEditKey> { key ->
        val handle = unlockedHandle ?: return@entry
        val events = remember(handle, key.entryUuid) {
            MutableSharedFlow<EntryEditEvent>(extraBufferCapacity = 16)
        }
        val editState = EntryEditPresenter(
            handle = handle,
            events = events,
            onPersistMutation = persistMutation,
        )
        var existing by remember(handle, key.entryUuid) { mutableStateOf<EntryDetail?>(null) }
        var groups by remember(handle) { mutableStateOf<List<GroupSummary>>(emptyList()) }
        LaunchedEffect(handle, key.entryUuid) {
            withContext(Dispatchers.IO) {
                groups = runCatching { handle.listGroups() }.getOrDefault(emptyList())
                existing = key.entryUuid?.let { uuid ->
                    runCatching { handle.getEntryDetail(uuid) }.getOrNull()
                }
            }
        }
        LaunchedEffect(editState.savedEntryUuid) {
            if (editState.savedEntryUuid != null && backStack.size > 1) {
                backStack.removeAt(backStack.lastIndex)
            }
        }
        EntryEditScreen(
            existingEntryUuid = key.entryUuid,
            defaultGroupUuid = key.groupUuid ?: existing?.summary?.groupUuid ?: "",
            availableGroups = groups,
            existingDetail = existing,
            isScreenRecordingActive = isScreenRecordingActive,
            state = editState,
            onEvent = { events.tryEmit(it) },
            onCancelClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
        )
    }
}
