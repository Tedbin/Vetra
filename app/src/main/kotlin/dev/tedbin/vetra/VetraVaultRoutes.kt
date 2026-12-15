package dev.tedbin.vetra

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import dev.tedbin.vetra.core.designsystem.LocalVetraFaviconEnabled
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.CustomIconMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.core.navigation.EntryDetailKey
import dev.tedbin.vetra.core.navigation.EntryEditKey
import dev.tedbin.vetra.core.navigation.PasskeyManagerKey
import dev.tedbin.vetra.core.navigation.RecycleBinKey
import dev.tedbin.vetra.core.navigation.ScannerKey
import dev.tedbin.vetra.core.navigation.SecureNotesKey
import dev.tedbin.vetra.core.navigation.SettingsKey
import dev.tedbin.vetra.core.navigation.UnlockKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.VetraRoute
import dev.tedbin.vetra.core.navigation.WalletCardsKey
import dev.tedbin.vetra.feature.vault.EntryDetailEvent
import dev.tedbin.vetra.feature.vault.EntryDetailPresenter
import dev.tedbin.vetra.feature.vault.EntryDetailScreen
import dev.tedbin.vetra.feature.vault.EntryEditEvent
import dev.tedbin.vetra.feature.vault.EntryEditPresenter
import dev.tedbin.vetra.feature.vault.EntryEditScreen
import dev.tedbin.vetra.feature.vault.GroupTreeActions
import dev.tedbin.vetra.feature.vault.LocalGroupTreeActions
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
import java.util.concurrent.atomic.AtomicReference

/**
 * Navigation 3 entries for the core Vault flow: Unlock, VaultList (with adaptive two-pane,
 * M5 persisted sort/group/density), EntryDetail (with shared bounds hero), and EntryEdit.
 */
internal fun EntryProviderScope<VetraRoute>.registerVetraVaultRoutes(
    controller: VetraVaultController,
    liveState: State<VetraNavLiveState>,
    backStack: MutableList<VetraRoute>,
    glassState: VetraGlassState,
    scope: CoroutineScope,
    onSelectTwoPaneEntry: (String?) -> Unit,
    onVaultFabExpandedChange: (Boolean) -> Unit = {},
    persistMutation: suspend () -> Unit,
    m5Callbacks: VetraM5Callbacks,
    onUnlockWithPassword: (CharArray) -> Unit,
    onUnlockWithBiometric: () -> Unit,
    onCreateNewVault: (vaultName: String, passwordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
    onPickKeyfile: () -> Unit,
    onClearKeyfile: () -> Unit,
    onPickExternalKdbx: () -> Unit,
    onSelectRecentVault: (String) -> Unit = {},
    onLockVault: () -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
    onAddAttachment: (entryUuid: String) -> Unit,
    onPreviewAttachment: (entryUuid: String, attachmentName: String) -> Unit,
    onBeforeLaunchExternalPicker: () -> Unit,
    onExternalPickerLaunchFailed: () -> Unit,
) {
    val activeVaultGroupRef = AtomicReference<Pair<VaultHandle, String?>?>(null)
    entry<UnlockKey> {
        val live = liveState.value
        VaultUnlockScreen(
            glassState = glassState,
            activeVaultName = live.prefs.boundVaultDisplayName,
            boundSafUriDisplay = live.prefs.boundSafUri,
            selectedKeyfileName = live.selectedKeyfileName,
            isUnlocking = live.isUnlocking,
            errorMessage = live.unlockError,
            hasBiometricSlot = live.hasBiometricSlot,
            hardwareTier = live.hardwareTier,
            biometricInvalidated = live.biometricInvalidated,
            keyfileNeedsReselect = live.keyfileNeedsReselect,
            isScreenRecordingActive = live.isScreenRecordingActive,
            onUnlockWithPassword = onUnlockWithPassword,
            onUnlockWithBiometric = onUnlockWithBiometric,
            onPickKeyfile = onPickKeyfile,
            onClearKeyfile = onClearKeyfile,
            onPickVaultFile = onPickExternalKdbx,
            onCreateNewVault = onCreateNewVault,
            activeVaultId = live.prefs.activeVaultId,
            recentVaults = live.recentVaults.map { it.toUnlockRecentVaultItem() },
            isSwitchingVault = live.switchingVaultTargetName != null,
            onSelectRecentVault = onSelectRecentVault,
        )
    }

    entry<VaultListKey> {
        val live = liveState.value
        val handle = live.unlockedHandle ?: return@entry
        val reducedMotion = isVetraReducedMotionEnabled
        val listEvents = remember(handle) { MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 16) }
        val listState = VaultListPresenter(
            handle = handle,
            events = listEvents,
            onPersistMutation = persistMutation,
            onVerifyMasterPassword = controller::verifyActiveMasterPassword,
        )
        LaunchedEffect(handle, listState.selectedGroupUuid, listState.groups) {
            activeVaultGroupRef.set(
                handle to resolveActiveNonRecycleBinGroupUuid(listState.selectedGroupUuid, listState.groups),
            )
        }
        val groupTreeActions = remember(listEvents, backStack) {
            GroupTreeActions(
                onUpdateGroupPolicy = { uuid, policy ->
                    listEvents.tryEmit(
                        VaultListEvent.UpdateGroupPolicy(
                            groupUuid = uuid,
                            enableSearching = !policy.excludeFromSearch,
                            enableAutoType = !policy.excludeFromAutofill,
                            excludeFromSecurityAudit = policy.excludeFromSecurityAudit,
                        ),
                    )
                },
                onOpenRecycleBin = { backStack.add(RecycleBinKey) },
            )
        }
        CompositionLocalProvider(
            LocalVetraAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current,
            LocalVetraFaviconEnabled provides (live.prefs.allowOnlineFaviconFetch || live.prefs.faviconFetchEnabled),
            LocalGroupTreeActions provides groupTreeActions,
        ) {
            VaultAdaptivePaneLayout(
                hasDetail = false,
                listPane = { isTwoPane ->
                    VaultListScreen(
                        state = listState,
                        onEvent = { listEvents.tryEmit(it) },
                        onEntryClick = { uuid ->
                            onSelectTwoPaneEntry(uuid)
                            if (!isTwoPane) backStack.add(EntryDetailKey(uuid))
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
                        onOpenWalletCards = { backStack.add(WalletCardsKey) },
                        onOpenSecureNotes = { backStack.add(SecureNotesKey) },
                        isScreenRecordingActive = live.isScreenRecordingActive,
                        onCopySensitive = onCopySensitive,
                        glassState = glassState,
                        onFabExpandedChange = onVaultFabExpandedChange,
                        initialSortOrder = resolveVaultSortOrder(live.prefs.vaultSortOrder),
                        initialGroupMode = resolveVaultGroupMode(live.prefs.vaultGroupMode),
                        initialListDensity = resolveVaultListDensity(live.prefs.vaultListDensity),
                        initialShowQuickCopyActions = live.prefs.showListQuickCopy,
                        onShowQuickCopyActionsChanged = m5Callbacks.onShowListQuickCopyChanged,
                        onSortOrderChanged = { m5Callbacks.onVaultListPrefsChanged(it.name, null, null) },
                        onGroupModeChanged = { m5Callbacks.onVaultListPrefsChanged(null, it.name, null) },
                        onListDensityChanged = { m5Callbacks.onVaultListPrefsChanged(null, null, it.name) },
                        entryCardModifier = { uuid -> if (isTwoPane) Modifier else Modifier.vetraSharedEntryBounds(uuid) },
                        initialCardContentMode = resolveVaultCardContentMode(live.prefs.vaultCardContentMode),
                        onCardContentModeChanged = { m5Callbacks.onVaultCardContentModeChanged(it.name) },
                        onScanQrClick = { backStack.add(ScannerKey()) },
                        onOpenRecycleBinClick = { backStack.add(RecycleBinKey) },
                    )
                },
                detailPane = {
                    AnimatedContent(
                        targetState = live.twoPaneSelectedEntryUuid,
                        transitionSpec = {
                            val dur = if (reducedMotion) 0 else VetraMotionTokens.TAB_CROSSFADE_MS
                            fadeIn(tween(dur)) togetherWith fadeOut(tween(dur))
                        },
                        label = "two_pane_detail_transition",
                    ) { selected ->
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
                            LaunchedEffect(live.attachmentReloadNonce) {
                                if (live.attachmentReloadNonce > 0) detailEvents.tryEmit(EntryDetailEvent.Reload)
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
                                if (detailState.detail != null) listEvents.tryEmit(VaultListEvent.Refresh)
                            }
                            EntryDetailScreen(
                                state = detailState,
                                isScreenRecordingActive = live.isScreenRecordingActive,
                                onEvent = { detailEvents.tryEmit(it) },
                                onEditClick = { uuid ->
                                    backStack.add(EntryEditKey(uuid, detailState.detail?.summary?.groupUuid))
                                },
                                onCopySensitive = onCopySensitive,
                                onAddAttachment = onAddAttachment,
                                onPreviewAttachment = onPreviewAttachment,
                                onBackClick = { onSelectTwoPaneEntry(null) },
                                clipboardClearDelaySec = live.prefs.clipboardClearDelaySec,
                                onInspectPasskey = { backStack.add(PasskeyManagerKey) },
                            )
                        }
                    }
                },
            )
        }
    }

    entry<EntryDetailKey> { key ->
        val live = liveState.value
        val handle = live.unlockedHandle ?: return@entry
        val events = remember(handle, key.entryUuid) {
            MutableSharedFlow<EntryDetailEvent>(extraBufferCapacity = 16)
        }
        LaunchedEffect(live.attachmentReloadNonce) {
            if (live.attachmentReloadNonce > 0) events.tryEmit(EntryDetailEvent.Reload)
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
        CompositionLocalProvider(
            LocalVetraAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current,
            LocalVetraFaviconEnabled provides (live.prefs.allowOnlineFaviconFetch || live.prefs.faviconFetchEnabled),
        ) {
            EntryDetailScreen(
                state = detailState,
                isScreenRecordingActive = live.isScreenRecordingActive,
                onEvent = { events.tryEmit(it) },
                onEditClick = { uuid ->
                    backStack.add(EntryEditKey(uuid, detailState.detail?.summary?.groupUuid))
                },
                onCopySensitive = onCopySensitive,
                onAddAttachment = onAddAttachment,
                onPreviewAttachment = onPreviewAttachment,
                onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                heroModifier = Modifier.vetraSharedEntryBounds(key.entryUuid),
                clipboardClearDelaySec = live.prefs.clipboardClearDelaySec,
                onInspectPasskey = { backStack.add(PasskeyManagerKey) },
            )
        }
    }

    entry<EntryEditKey> { key ->
        val live = liveState.value
        val handle = live.unlockedHandle ?: return@entry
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
        var customIcons by remember(handle) { mutableStateOf<List<CustomIconMeta>>(emptyList()) }
        LaunchedEffect(handle, key.entryUuid) {
            withContext(Dispatchers.IO) {
                groups = runCatching { handle.listGroups() }.getOrDefault(emptyList())
                customIcons = runCatching { handle.listCustomIcons() }.getOrDefault(emptyList())
                existing = key.entryUuid?.let { uuid ->
                    runCatching { handle.getEntryDetail(uuid) }.getOrNull()
                }
            }
        }
        LaunchedEffect(handle, key.entryUuid, live.attachmentReloadNonce) {
            val uuid = key.entryUuid
            if (live.attachmentReloadNonce > 0 && uuid != null) {
                val refreshed = withContext(Dispatchers.IO) { runCatching { handle.getEntryDetail(uuid) }.getOrNull() }
                if (refreshed != null) existing = existing?.copy(attachments = refreshed.attachments) ?: refreshed
            }
        }
        LaunchedEffect(editState.savedEntryUuid) {
            if (editState.savedEntryUuid != null && backStack.size > 1) {
                backStack.removeAt(backStack.lastIndex)
            }
        }
        val defaultKind = key.initialKindName?.let { name ->
            EntryKind.entries.firstOrNull { it.name == name }
        } ?: EntryKind.Login
        val inheritedGroupUuid = activeVaultGroupRef.get()?.takeIf { it.first === handle }?.second
        val resolvedGroupUuid = resolveEntryEditGroupUuid(
            explicitGroupUuid = key.groupUuid,
            existingEntryGroupUuid = existing?.summary?.groupUuid,
            activeBrowsedGroupUuid = if (key.entryUuid == null) inheritedGroupUuid else null,
            groups = groups,
        )
        EntryEditScreen(
            existingEntryUuid = key.entryUuid,
            defaultGroupUuid = resolvedGroupUuid,
            defaultKind = defaultKind,
            availableGroups = groups,
            existingDetail = existing,
            isScreenRecordingActive = live.isScreenRecordingActive,
            state = editState,
            onEvent = { events.tryEmit(it) },
            onCancelClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
            onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
            onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            availableCustomIcons = customIcons,
            onAttachDocumentPhoto = key.entryUuid?.let { entryUuid ->
                { onBeforeLaunchExternalPicker(); runCatching { onAddAttachment(entryUuid) }.onFailure { onExternalPickerLaunchFailed() } }
            },
            onAddAttachment = key.entryUuid?.let { entryUuid ->
                { onBeforeLaunchExternalPicker(); runCatching { onAddAttachment(entryUuid) }.onFailure { onExternalPickerLaunchFailed() } }
            },
            onRemoveAttachment = key.entryUuid?.let { entryUuid ->
                { name ->
                    scope.launch {
                        val deleted = withContext(Dispatchers.IO) { runCatching { handle.deleteAttachment(entryUuid, name) }.isSuccess }
                        if (deleted) {
                            persistMutation()
                            val refreshed = withContext(Dispatchers.IO) { runCatching { handle.getEntryDetail(entryUuid) }.getOrNull() }
                            if (refreshed != null) existing = existing?.copy(attachments = refreshed.attachments) ?: refreshed
                        }
                    }
                }
            },
        )
    }
}

internal fun resolveActiveNonRecycleBinGroupUuid(
    selectedGroupUuid: String?,
    groups: List<GroupSummary>,
): String? {
    val selected = selectedGroupUuid?.takeIf { it.isNotBlank() } ?: return null
    val match = groups.firstOrNull { it.uuid == selected } ?: return null
    return if (match.isRecycleBin) null else match.uuid
}

internal fun resolveEntryEditGroupUuid(
    explicitGroupUuid: String?,
    existingEntryGroupUuid: String?,
    activeBrowsedGroupUuid: String?,
    groups: List<GroupSummary>,
): String {
    val validNonBin = groups.filter { !it.isRecycleBin }.map { it.uuid }.toSet()
    val explicit = explicitGroupUuid?.takeIf { it.isNotBlank() }
    if (explicit != null) return explicit
    val existing = existingEntryGroupUuid?.takeIf { it.isNotBlank() }
    if (existing != null) return existing
    val inherited = activeBrowsedGroupUuid?.takeIf { it.isNotBlank() && (validNonBin.isEmpty() || it in validNonBin) }
    if (inherited != null) return inherited
    return groups.firstOrNull { !it.isRecycleBin }?.uuid ?: ""
}
