package dev.tedbin.vetra

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.vetraGlassBackground
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.navigation.DedupKey
import dev.tedbin.vetra.core.navigation.EntryDetailKey
import dev.tedbin.vetra.core.navigation.EntryEditKey
import dev.tedbin.vetra.core.navigation.SettingsKey
import dev.tedbin.vetra.core.navigation.SteamKey
import dev.tedbin.vetra.core.navigation.UnlockKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.VetraOverlayHost
import dev.tedbin.vetra.core.navigation.WalRecoveryKey
import dev.tedbin.vetra.core.navigation.rememberSaveableVetraBackStack
import dev.tedbin.vetra.core.navigation.sanitizeBackStackForLockState
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.core.storagesaf.SafSyncResult
import dev.tedbin.vetra.core.storagesaf.WalRecord
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.dedup.DedupEvent
import dev.tedbin.vetra.feature.dedup.DedupPresenter
import dev.tedbin.vetra.feature.dedup.DedupScreen
import dev.tedbin.vetra.feature.settings.SettingsScreen
import dev.tedbin.vetra.feature.settings.SettingsUiState
import dev.tedbin.vetra.feature.settings.WalRecoveryScreen
import dev.tedbin.vetra.feature.settings.WalRecoveryUiState
import dev.tedbin.vetra.feature.steam.SteamGuardEvent
import dev.tedbin.vetra.feature.steam.SteamGuardPresenter
import dev.tedbin.vetra.feature.steam.SteamGuardScreen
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Navigation 3 host wiring all Vetra screens with adaptive wide-screen two-pane support
 * and real SAF, Biometric, Attachment, KDBX Upgrade/Rekey, and Steam `.maFile` actions.
 */
@Composable
fun VetraNavHost(
    controller: VetraVaultController,
    sessionController: VaultSessionController,
    diagnosticLog: SanitizedDiagnosticLog,
    prefs: VetraSecurityPreferences,
    isScreenRecordingActive: Boolean,
    selectedKeyfileName: String?,
    pendingEncryptedMaFileName: String?,
    steamReloadNonce: Int,
    attachmentReloadNonce: Int,
    biometricRefreshNonce: Int,
    settingsStatusMessage: String?,
    settingsErrorMessage: String?,
    onUnlockWithPassword: (CharArray) -> Unit,
    onUnlockWithBiometric: () -> Unit,
    onCreateNewVault: (vaultName: String, passwordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
    onPickKeyfile: () -> Unit,
    onClearKeyfile: () -> Unit,
    onPickExternalKdbx: () -> Unit,
    onLockVault: () -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
    onEnrollBiometric: () -> Unit,
    onDisableBiometric: () -> Unit,
    onRekeyMasterPassword: (CharArray, KdfPreset) -> Unit,
    onClipboardDelayChanged: (Int) -> Unit,
    onAutoLockTimeoutChanged: (Int) -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenCredentialProviderSettings: () -> Unit,
    onExportStandardKdbx: () -> Unit,
    onExportLocalSnapshot: () -> Unit,
    onAddAttachment: (entryUuid: String) -> Unit,
    onPreviewAttachment: (entryUuid: String, attachmentName: String) -> Unit,
    onImportSteamMaFile: () -> Unit,
    onExportSteamMaFile: (entryUuid: String) -> Unit,
    onSubmitMaFilePassphrase: (CharArray) -> Unit,
    onDismissMaFilePassphrase: () -> Unit,
    isUnlocking: Boolean,
    unlockError: String?,
) {
    val activeSession by sessionController.session.collectAsState()
    val unlockedHandle: VaultHandle? = activeSession?.vaultHandle
    val isUnlocked = unlockedHandle != null && !unlockedHandle.isLocked()

    val backStack = rememberSaveableVetraBackStack(UnlockKey())
    val glassState = rememberVetraGlassState()
    val scope = rememberCoroutineScope()
    var diagRefreshTick by remember { mutableIntStateOf(0) }
    var twoPaneSelectedEntryUuid by remember { mutableStateOf<String?>(null) }
    var walSyncBusy by remember { mutableStateOf(false) }
    var walStatusMsg by remember { mutableStateOf<String?>(null) }
    var walPrivateSpaceIsolated by remember { mutableStateOf(false) }

    val persistMutation: suspend () -> Unit = remember(controller) {
        { controller.persistActiveVault().getOrThrow() }
    }

    LaunchedEffect(isUnlocked) {
        sanitizeBackStackForLockState(backStack, isVaultUnlocked = isUnlocked)
        if (!isUnlocked) {
            twoPaneSelectedEntryUuid = null
        } else if (backStack.lastOrNull() is UnlockKey) {
            val targetUuid = (backStack.lastOrNull() as? UnlockKey)?.pendingTargetUuid
            backStack.clear()
            backStack.add(VaultListKey)
            if (targetUuid != null) backStack.add(EntryDetailKey(targetUuid))
        }
    }

    val hasBiometricSlot = remember(prefs.activeVaultId, biometricRefreshNonce) {
        controller.biometricKeyStore.hasSlot(prefs.activeVaultId)
    }
    val hardwareTier = remember(prefs.activeVaultId, biometricRefreshNonce) {
        controller.biometricKeyStore.hardwareTier(prefs.activeVaultId)
    }

    VetraOverlayHost {
        Scaffold { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassBackground(glassState)
                    .padding(innerPadding),
            ) {
                NavDisplay(
                    backStack = backStack,
                    onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                    entryProvider = entryProvider {
                        entry<UnlockKey> {
                            VaultUnlockScreen(
                                glassState = glassState,
                                activeVaultName = prefs.boundVaultDisplayName,
                                boundSafUriDisplay = prefs.boundSafUri,
                                selectedKeyfileName = selectedKeyfileName,
                                isUnlocking = isUnlocking,
                                errorMessage = unlockError,
                                hasBiometricSlot = hasBiometricSlot,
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
                                            twoPaneSelectedEntryUuid = uuid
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
                                        onOpenSettingsClick = { backStack.add(SettingsKey) },
                                    )
                                },
                                detailPane = {
                                    val selected = twoPaneSelectedEntryUuid ?: listState.entries.firstOrNull()?.uuid
                                    if (selected != null) {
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
                                                twoPaneSelectedEntryUuid = null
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
                                            onBackClick = { twoPaneSelectedEntryUuid = null },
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
                                state = editState,
                                onEvent = { events.tryEmit(it) },
                                onCancelClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            )
                        }

                        entry<SteamKey> {
                            val handle = unlockedHandle ?: return@entry
                            val events = remember(handle) { MutableSharedFlow<SteamGuardEvent>(extraBufferCapacity = 16) }
                            LaunchedEffect(steamReloadNonce) {
                                if (steamReloadNonce > 0) events.tryEmit(SteamGuardEvent.RefreshAccounts)
                            }
                            val steamState = SteamGuardPresenter(handle = handle, events = events)
                            SteamGuardScreen(
                                state = steamState,
                                isScreenRecordingActive = isScreenRecordingActive,
                                pendingEncryptedMaFileName = pendingEncryptedMaFileName,
                                onEvent = { events.tryEmit(it) },
                                onCopyCode = { code -> onCopySensitive("Steam Guard", code) },
                                onImportMaFileClick = onImportSteamMaFile,
                                onExportMaFileClick = onExportSteamMaFile,
                                onSubmitMaFilePassphrase = onSubmitMaFilePassphrase,
                                onDismissMaFilePassphrase = onDismissMaFilePassphrase,
                                onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            )
                        }

                        entry<DedupKey> {
                            val handle = unlockedHandle ?: return@entry
                            val events = remember(handle) { MutableSharedFlow<DedupEvent>(extraBufferCapacity = 16) }
                            val dedupState = DedupPresenter(handle = handle, events = events, onPersistMutation = persistMutation)
                            DedupScreen(
                                state = dedupState,
                                onEvent = { events.tryEmit(it) },
                                onOpenEntry = { uuid -> backStack.add(EntryDetailKey(uuid)) },
                                onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            )
                        }

                        entry<SettingsKey> {
                            val preview = remember(diagRefreshTick) { diagnosticLog.exportText() }
                            SettingsScreen(
                                state = SettingsUiState(
                                    hardwareKeystoreTier = hardwareTier,
                                    hasBiometricEnrolled = hasBiometricSlot,
                                    isReadOnlyLegacyKdbx3 = unlockedHandle?.isReadOnlyLegacyKdbx3() ?: false,
                                    isScreenRecordingActive = isScreenRecordingActive,
                                    clipboardClearDelaySec = prefs.clipboardClearDelaySec,
                                    autoLockBackgroundTimeoutSec = prefs.autoLockBackgroundTimeoutSec,
                                    activeVaultName = prefs.boundVaultDisplayName,
                                    boundSafUriDisplay = prefs.boundSafUri,
                                    selectedRekeyKeyfileName = selectedKeyfileName,
                                    statusMessage = settingsStatusMessage,
                                    errorMessage = settingsErrorMessage,
                                    diagnosticSizeBytes = diagnosticLog.currentSizeBytes(),
                                    diagnosticPreviewText = preview,
                                ),
                                onEnrollBiometric = onEnrollBiometric,
                                onDisableBiometric = onDisableBiometric,
                                onRekeyMasterPassword = onRekeyMasterPassword,
                                onPickRekeyKeyfile = onPickKeyfile,
                                onClearRekeyKeyfile = onClearKeyfile,
                                onClipboardDelayChanged = onClipboardDelayChanged,
                                onAutoLockTimeoutChanged = onAutoLockTimeoutChanged,
                                onOpenAutofillSettings = onOpenAutofillSettings,
                                onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
                                onOpenSteamGuard = { backStack.add(SteamKey) },
                                onOpenDedup = { backStack.add(DedupKey) },
                                onOpenWalRecovery = { backStack.add(WalRecoveryKey(prefs.activeVaultId)) },
                                onExportStandardKdbx = onExportStandardKdbx,
                                onSwitchVaultFile = onPickExternalKdbx,
                                onClearDiagnosticLog = {
                                    diagnosticLog.clear()
                                    diagRefreshTick += 1
                                },
                                onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            )
                        }

                        entry<WalRecoveryKey> { key ->
                            var walRecord by remember(key.vaultId) { mutableStateOf<WalRecord?>(null) }
                            var reloadWalTick by remember { mutableIntStateOf(0) }
                            LaunchedEffect(key.vaultId, reloadWalTick) {
                                walRecord = controller.readWalStatus(key.vaultId)
                            }
                            WalRecoveryScreen(
                                state = WalRecoveryUiState(
                                    vaultId = key.vaultId,
                                    boundSafUriDisplay = prefs.boundSafUri,
                                    syncStatus = walRecord?.state,
                                    isPrivateSpaceIsolated = walPrivateSpaceIsolated,
                                    localSnapshotExists = controller.activeVaultFile(key.vaultId).isFile,
                                    isBusy = walSyncBusy,
                                    statusMessage = walStatusMsg,
                                ),
                                onRetrySafSync = {
                                    scope.launch {
                                        walSyncBusy = true
                                        walPrivateSpaceIsolated = false
                                        val res = controller.retrySafSync()
                                        walSyncBusy = false
                                        walStatusMsg = when (res) {
                                            is SafSyncResult.Synced -> "SAF synced (${res.committedTxCount} tx committed)"
                                            SafSyncResult.NothingToSync -> "Already synced with SAF"
                                            is SafSyncResult.ConflictPendingUnlock ->
                                                "Remote conflict detected; unlock again to merge safely"
                                            is SafSyncResult.PermissionLost -> {
                                                walPrivateSpaceIsolated = res.isCrossProfileOrPrivateSpace
                                                "SAF permission lost for ${res.safUri}"
                                            }
                                            is SafSyncResult.RetryableFailure -> "Retryable error: ${res.reason}"
                                        }
                                        reloadWalTick += 1
                                    }
                                },
                                onOpenEmergencySnapshotReadOnly = { backStack.add(UnlockKey()) },
                                onExportLocalSnapshot = onExportLocalSnapshot,
                                onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            )
                        }
                    },
                )
            }
        }
    }
}
