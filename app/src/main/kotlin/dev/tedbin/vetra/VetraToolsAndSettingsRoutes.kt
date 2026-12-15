package dev.tedbin.vetra

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import dev.tedbin.vetra.core.designsystem.VetraCatppuccinFlavor
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraSeedColor
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.model.CsvImportFormat
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.navigation.AppearanceKey
import dev.tedbin.vetra.core.navigation.AuthenticatorKey
import dev.tedbin.vetra.core.navigation.DedupKey
import dev.tedbin.vetra.core.navigation.EntryDetailKey
import dev.tedbin.vetra.core.navigation.EntryEditKey
import dev.tedbin.vetra.core.navigation.OnboardingKey
import dev.tedbin.vetra.core.navigation.PasskeyManagerKey
import dev.tedbin.vetra.core.navigation.PermissionDiagnosticsKey
import dev.tedbin.vetra.core.navigation.RecycleBinKey
import dev.tedbin.vetra.core.navigation.SecureNotesKey
import dev.tedbin.vetra.core.navigation.SecurityCenterKey
import dev.tedbin.vetra.core.navigation.SettingsKey
import dev.tedbin.vetra.core.navigation.SteamKey
import dev.tedbin.vetra.core.navigation.VetraRoute
import dev.tedbin.vetra.core.navigation.WalRecoveryKey
import dev.tedbin.vetra.core.navigation.WalletCardsKey
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.storagesaf.SafSyncResult
import dev.tedbin.vetra.core.storagesaf.WalRecord
import dev.tedbin.vetra.feature.dedup.DedupEvent
import dev.tedbin.vetra.feature.dedup.DedupPresenter
import dev.tedbin.vetra.feature.dedup.DedupScreen
import dev.tedbin.vetra.feature.passkey.PasskeyManagerScreen
import dev.tedbin.vetra.feature.settings.EntryConflictItem
import dev.tedbin.vetra.feature.settings.Argon2DeviceBenchmarker
import dev.tedbin.vetra.feature.settings.AutoBackupSchedulePolicy
import dev.tedbin.vetra.feature.settings.SettingsScreen
import dev.tedbin.vetra.feature.settings.SettingsUiState
import dev.tedbin.vetra.feature.settings.WalRecoveryScreen
import dev.tedbin.vetra.feature.settings.WalRecoveryUiState
import dev.tedbin.vetra.feature.steam.SteamGuardEvent
import dev.tedbin.vetra.feature.steam.SteamGuardPresenter
import dev.tedbin.vetra.feature.steam.SteamGuardScreen
import dev.tedbin.vetra.feature.vault.SecureNotesScreen
import dev.tedbin.vetra.feature.vault.WalletCardsScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Navigation 3 entries for Authenticator, Security Center, Wallet Cards, Secure Notes,
 * Passkey Manager, Steam Guard, Dedup, Settings (with M5 entries), and WAL Recovery.
 */
internal fun EntryProviderScope<VetraRoute>.registerVetraToolsAndSettingsRoutes(
    controller: VetraVaultController,
    liveState: State<VetraNavLiveState>,
    backStack: MutableList<VetraRoute>,
    glassState: VetraGlassState,
    scope: CoroutineScope,
    diagnosticLog: SanitizedDiagnosticLog,
    authQrTriggerNonce: Int = 0,
    onConsumeAuthQrTrigger: () -> Unit = {},
    persistMutation: suspend () -> Unit,
    m5Callbacks: VetraM5Callbacks,
    onCopySensitive: (label: String, secret: String) -> Unit,
    onEnrollBiometric: () -> Unit,
    onDisableBiometric: () -> Unit,
    onRekeyMasterPassword: (CharArray, KdfPreset) -> Unit,
    onScreenCaptureProtectionChanged: (Boolean) -> Unit,
    onPickKeyfile: () -> Unit,
    onClearKeyfile: () -> Unit,
    onPickExternalKdbx: () -> Unit,
    onSelectRecentVault: (String) -> Unit = {},
    onClipboardDelayChanged: (Int) -> Unit,
    onAutoLockTimeoutChanged: (Int) -> Unit,
    onAutofillSubdomainMatchChanged: (Boolean) -> Unit,
    onAutofillAutoCopyTotpChanged: (Boolean) -> Unit,
    onAddExcludedAutofillPackage: (String) -> Unit,
    onRemoveExcludedAutofillPackage: (String) -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenCredentialProviderSettings: () -> Unit,
    onBeforeLaunchExternalPicker: () -> Unit,
    onExternalPickerLaunchFailed: () -> Unit,
    onImportCsv: (CsvImportFormat) -> Unit,
    onExportStandardKdbx: () -> Unit,
    onExportLocalSnapshot: () -> Unit,
    onExportDiagnosticLog: () -> Unit,
    onImportSteamMaFile: () -> Unit,
    onExportSteamMaFile: (entryUuid: String) -> Unit,
    onSubmitMaFilePassphrase: (CharArray) -> Unit,
    onDismissMaFilePassphrase: () -> Unit,
) {
    entry<AuthenticatorKey> {
        val live = liveState.value
        val handle = live.unlockedHandle ?: return@entry
        CompositionLocalProvider(LocalVetraAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current) {
            AuthenticatorTabScreen(
                controller = controller,
                handle = handle,
                glassState = glassState,
                twoColumn = live.prefs.authenticatorTwoColumn,
                onToggleTwoColumn = m5Callbacks.onAuthenticatorTwoColumnChanged,
                liveNotificationEnabled = live.prefs.authenticatorLiveNotificationEnabled,
                onLiveNotificationEnabledChanged = m5Callbacks.onAuthenticatorLiveNotificationChanged,
                externalQrTriggerNonce = authQrTriggerNonce,
                onConsumeQrTrigger = onConsumeAuthQrTrigger,
                isScreenRecordingActive = live.isScreenRecordingActive,
                persistMutation = persistMutation,
                onCopyCode = onCopySensitive,
                onOpenSteamGuard = { backStack.add(SteamKey) },
                onOpenEntry = { uuid -> backStack.add(EntryDetailKey(uuid)) },
                onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
                onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
                onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            )
        }
    }

    entry<SecurityCenterKey> {
        val live = liveState.value
        val handle = live.unlockedHandle ?: return@entry
        SecurityCenterTabScreen(
            handle = handle,
            glassState = glassState,
            onPersistMutation = persistMutation,
            onOpenDedup = { backStack.add(DedupKey) },
            onOpenPasskeyManager = { backStack.add(PasskeyManagerKey) },
            onOpenWalletCards = { backStack.add(WalletCardsKey) },
            onOpenSecureNotes = { backStack.add(SecureNotesKey) },
            onOpenEntry = { uuid -> backStack.add(EntryDetailKey(uuid)) },
        )
    }

    entry<WalletCardsKey> {
        val live = liveState.value
        val handle = live.unlockedHandle ?: return@entry
        WalletCardsScreen(
            handle = handle,
            onOpenEntry = { uuid -> backStack.add(EntryDetailKey(uuid)) },
            onCreateEntry = { kind ->
                backStack.add(EntryEditKey(entryUuid = null, groupUuid = null, initialKindName = kind.name))
            },
            onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
            onSaveCardPhoto = { entryUuid, jpegBytes ->
                if (!handle.isReadOnlyLegacyKdbx3()) {
                    scope.launch { controller.saveCardPhotoAttachment(entryUuid, jpegBytes) }
                }
            },
            isScreenRecordingActive = live.isScreenRecordingActive,
            glassState = glassState,
        )
    }

    entry<SecureNotesKey> {
        val live = liveState.value
        val handle = live.unlockedHandle ?: return@entry
        SecureNotesScreen(
            handle = handle,
            onOpenNote = { uuid -> backStack.add(EntryDetailKey(uuid)) },
            onCreateNote = {
                backStack.add(EntryEditKey(entryUuid = null, groupUuid = null, initialKindName = EntryKind.SecureNote.name))
            },
            onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
            glassState = glassState,
        )
    }

    entry<PasskeyManagerKey> {
        val live = liveState.value
        val handle = live.unlockedHandle ?: return@entry
        val context = LocalContext.current
        val hwBridge = remember(context) { HardwareKeyManagementBridge(context.applicationContext) }
        val hwState by hwBridge.state.collectAsState()
        PasskeyManagerScreen(
            handle = handle,
            persistMutation = persistMutation,
            onOpenEntry = { uuid -> backStack.add(EntryDetailKey(uuid)) },
            onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
            hardwareKeyState = hwState,
            onScanHardwareKey = { transport -> scope.launch { hwBridge.scanHardwareKey(transport) } },
            onSetHardwarePin = { pinChars -> scope.launch { hwBridge.setPin(pinChars) } },
            onChangeHardwarePin = { cur, next -> scope.launch { hwBridge.changePin(cur, next) } },
            onRefreshResidentCredentials = { scope.launch { hwBridge.refreshResidentCredentials() } },
            onNfcTagDiscovered = { isoDep -> scope.launch { hwBridge.scanNfcTag(isoDep) } },
            onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
            onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            isScreenRecordingActive = live.isScreenRecordingActive,
        )
    }

    entry<SteamKey> {
        val live = liveState.value
        val handle = live.unlockedHandle ?: return@entry
        val events = remember(handle) { MutableSharedFlow<SteamGuardEvent>(extraBufferCapacity = 16) }
        LaunchedEffect(live.steamReloadNonce) {
            if (live.steamReloadNonce > 0) events.tryEmit(SteamGuardEvent.RefreshAccounts)
        }
        val steamState = SteamGuardPresenter(handle = handle, events = events, onPersistMutation = persistMutation)
        SteamGuardScreen(
            state = steamState,
            isScreenRecordingActive = live.isScreenRecordingActive,
            pendingEncryptedMaFileName = live.pendingEncryptedMaFileName,
            onEvent = { events.tryEmit(it) },
            onCopyCode = { code -> onCopySensitive("Steam Guard", code) },
            onImportMaFileClick = onImportSteamMaFile,
            onExportMaFileClick = onExportSteamMaFile,
            onSubmitMaFilePassphrase = onSubmitMaFilePassphrase,
            onDismissMaFilePassphrase = onDismissMaFilePassphrase,
            onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
            onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
            showBackButton = backStack.size > 1,
            glassState = glassState,
        )
    }

    entry<DedupKey> {
        val live = liveState.value
        val handle = live.unlockedHandle ?: return@entry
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
        val live = liveState.value
        val prefs = live.prefs
        var diagRefreshTick by remember { mutableIntStateOf(0) }
        val preview = remember(diagRefreshTick, live.settingsFeedbackNonce) { diagnosticLog.exportText() }
        val themeMode = VetraThemeMode.fromStored(prefs.themeMode)
        val colorPalette = VetraColorPalette.fromStored(prefs.colorPalette)
        val phase3Actions = rememberPhase3SettingsActions(controller, scope, onBeforeLaunchExternalPicker, onExternalPickerLaunchFailed)

        SettingsScreen(
            state = SettingsUiState(
                hardwareKeystoreTier = live.hardwareTier,
                biometricHardwareAvailable = live.biometricCapability.hardwareAvailable,
                biometricSystemEnrolled = live.biometricCapability.systemEnrolled,
                hasBiometricEnrolled = live.hasBiometricSlot,
                isReadOnlyLegacyKdbx3 = live.unlockedHandle?.isReadOnlyLegacyKdbx3() ?: false,
                screenCaptureProtectionEnabled = prefs.screenCaptureProtectionEnabled,
                isScreenRecordingActive = live.isScreenRecordingActive,
                clipboardClearDelaySec = prefs.clipboardClearDelaySec,
                autoLockBackgroundTimeoutSec = prefs.autoLockBackgroundTimeoutSec,
                activeVaultId = prefs.activeVaultId,
                activeVaultName = prefs.boundVaultDisplayName,
                boundSafUriDisplay = prefs.boundSafUri,
                recentVaults = live.recentVaults.map { it.toSettingsRecentVaultItem() },
                isSwitchingVault = live.switchingVaultTargetName != null,
                switchingTargetVaultName = live.switchingVaultTargetName,
                selectedRekeyKeyfileName = live.selectedKeyfileName,
                themeMode = themeMode,
                amoledBlack = prefs.amoledBlack,
                colorPalette = colorPalette,
                glassEffectEnabled = prefs.glassEffectEnabled,
                solidHighContrastMode = prefs.solidHighContrastMode,
                languageTag = prefs.languageTag,
                faviconFetchEnabled = prefs.faviconFetchEnabled,
                autofillSubdomainMatch = prefs.autofillSubdomainMatch,
                autofillAutoCopyTotp = prefs.autofillAutoCopyTotp,
                autofillExcludedPackages = prefs.autofillExcludedPackages,
                immediateFlushEnabled = prefs.immediateFlushEnabled,
                recycleBinRetentionDays = prefs.recycleBinRetentionDays,
                autoBackupPolicy = AutoBackupSchedulePolicy.fromStored(prefs.autoBackupEnabled, prefs.autoBackupIntervalDays, prefs.autoBackupMaxRetainedCount, prefs.autoBackupRequireCharging),
                dockTabIds = prefs.dockTabIds,
                catppuccinFlavor = VetraCatppuccinFlavor.fromStored(prefs.catppuccinFlavorName),
                seedColor = VetraSeedColor.fromStored(prefs.seedColorName),
                statusMessage = phase3Actions.statusMessage ?: live.settingsStatusMessage,
                errorMessage = phase3Actions.errorMessage ?: live.settingsErrorMessage,
                feedbackNonce = live.settingsFeedbackNonce + phase3Actions.feedbackNonce,
                diagnosticSizeBytes = diagnosticLog.currentSizeBytes(),
                diagnosticPreviewText = preview,
            ),
            onEnrollBiometric = onEnrollBiometric,
            onDisableBiometric = onDisableBiometric,
            onRekeyMasterPassword = onRekeyMasterPassword,
            onScreenCaptureProtectionChanged = onScreenCaptureProtectionChanged,
            onPickRekeyKeyfile = onPickKeyfile,
            onClearRekeyKeyfile = onClearKeyfile,
            onClipboardDelayChanged = onClipboardDelayChanged,
            onAutoLockTimeoutChanged = onAutoLockTimeoutChanged,
            onThemeModeChanged = m5Callbacks.onThemeModeChanged,
            onAmoledBlackChanged = m5Callbacks.onAmoledBlackChanged,
            onColorPaletteChanged = m5Callbacks.onColorPaletteChanged,
            onGlassEffectChanged = m5Callbacks.onGlassEffectChanged,
            onSolidHighContrastModeChanged = m5Callbacks.onSolidHighContrastModeChanged,
            onLanguageTagChanged = m5Callbacks.onLanguageTagChanged,
            onFaviconFetchChanged = m5Callbacks.onFaviconFetchChanged,
            onAutofillSubdomainMatchChanged = onAutofillSubdomainMatchChanged,
            onAutofillAutoCopyTotpChanged = onAutofillAutoCopyTotpChanged,
            onAddExcludedAutofillPackage = onAddExcludedAutofillPackage,
            onRemoveExcludedAutofillPackage = onRemoveExcludedAutofillPackage,
            onOpenAutofillSettings = onOpenAutofillSettings,
            onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
            onOpenSteamGuard = { backStack.add(SteamKey) },
            onOpenDedup = { backStack.add(DedupKey) },
            onOpenWalRecovery = { backStack.add(WalRecoveryKey(prefs.activeVaultId)) },
            onOpenAppearanceScreen = { backStack.add(AppearanceKey) },
            onDockTabIdsChanged = m5Callbacks.onDockTabIdsChanged,
            onOpenPermissionDiagnostics = { backStack.add(PermissionDiagnosticsKey) },
            onOpenRecycleBin = { backStack.add(RecycleBinKey) },
            onOpenSecurityCenter = { backStack.add(SecurityCenterKey) },
            onOpenHardwareKeys = { backStack.add(PasskeyManagerKey) },
            onImmediateFlushChanged = m5Callbacks.onImmediateFlushChanged,
            onRerunOnboarding = { backStack.add(OnboardingKey) },
            onRunArgon2Benchmark = { mem, par, target ->
                Argon2DeviceBenchmarker.fromNativeReport(controller.benchmarkArgon2idOneSecond(mem, par, target), target)
            },
            onGenerateXmlV2Keyx = { scope.launch { controller.generateAndSaveXmlV2Keyx() } },
            onImportCsv = onImportCsv,
            onImportBitwardenJson = phase3Actions.onImportBitwardenJson,
            onImportOtpauthMigrationUri = phase3Actions.onImportOtpauthMigrationUri,
            onImportStratumJson = phase3Actions.onImportStratumJson,
            onAutoBackupPolicyChanged = phase3Actions.onAutoBackupPolicyChanged,
            onRunAutoBackupNow = phase3Actions.onRunAutoBackupNow,
            onExportStandardKdbx = onExportStandardKdbx,
            onSwitchVaultFile = onPickExternalKdbx,
            onSelectRecentVault = onSelectRecentVault,
            onExportDiagnosticLog = onExportDiagnosticLog,
            onClearDiagnosticLog = {
                diagnosticLog.clear()
                diagRefreshTick += 1
            },
            onBackClick = if (backStack.size > 1) {
                { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
            } else null,
            glassState = glassState,
        )
    }

    entry<WalRecoveryKey> { key ->
        val live = liveState.value
        val prefs = live.prefs
        var walRecord by remember(key.vaultId) { mutableStateOf<WalRecord?>(null) }
        var reloadWalTick by remember { mutableIntStateOf(0) }
        var walSyncBusy by remember { mutableStateOf(false) }
        var walStatusMsg by remember { mutableStateOf<String?>(null) }
        var walPrivateSpaceIsolated by remember { mutableStateOf(false) }
        var localSnapshotExists by remember(key.vaultId) { mutableStateOf(false) }
        var conflictItems by remember(key.vaultId) { mutableStateOf<List<EntryConflictItem>>(emptyList()) }

        LaunchedEffect(key.vaultId, reloadWalTick, live.unlockedHandle) {
            walRecord = controller.readWalStatus(key.vaultId)
            localSnapshotExists = withContext(Dispatchers.IO) {
                controller.activeVaultFile(key.vaultId).isFile
            }
            conflictItems = runCatching { controller.loadConflictItemsForRecovery() }.getOrDefault(emptyList())
        }

        fun runConflictResolution(strategy: SafConflictResolution) {
            scope.launch {
                walSyncBusy = true
                walStatusMsg = null
                controller.resolveSafConflict(strategy)
                    .onSuccess { msg -> walStatusMsg = msg }
                    .onFailure { err -> walStatusMsg = err.message ?: "Conflict resolution failed" }
                walSyncBusy = false
                reloadWalTick += 1
            }
        }

        WalRecoveryScreen(
            state = WalRecoveryUiState(
                vaultId = key.vaultId,
                boundSafUriDisplay = prefs.boundSafUri,
                syncStatus = walRecord?.state,
                isPrivateSpaceIsolated = walPrivateSpaceIsolated,
                localSnapshotExists = localSnapshotExists,
                isVaultUnlocked = live.unlockedHandle != null && !live.unlockedHandle.isLocked(),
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
                            "Remote conflict detected; choose Bidirectional Merge or Overwrite below"
                        is SafSyncResult.PermissionLost -> {
                            walPrivateSpaceIsolated = res.isCrossProfileOrPrivateSpace
                            "SAF permission lost for ${res.safUri}"
                        }
                        is SafSyncResult.RetryableFailure -> "Retryable error: ${res.reason}"
                    }
                    reloadWalTick += 1
                }
            },
            onBidirectionalMerge = { runConflictResolution(SafConflictResolution.BIDIRECTIONAL_MERGE) },
            onOverwriteRemoteWithLocal = { runConflictResolution(SafConflictResolution.KEEP_LOCAL_OVERWRITE_REMOTE) },
            onOverwriteLocalWithRemote = { runConflictResolution(SafConflictResolution.KEEP_REMOTE_OVERWRITE_LOCAL) },
            onExportLocalSnapshot = onExportLocalSnapshot,
            onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
            conflictItems = conflictItems,
            onApplyMergedConflicts = { resolved ->
                scope.launch {
                    walSyncBusy = true
                    walStatusMsg = null
                    val applied = controller.applyMergedConflictResolutions(resolved)
                    walStatusMsg = if (applied) {
                        "Merged ${resolved.size} conflicted entries"
                    } else {
                        "Conflict merge failed"
                    }
                    walSyncBusy = false
                    reloadWalTick += 1
                }
            },
            immediateFlushEnabled = prefs.immediateFlushEnabled,
            onToggleImmediateFlush = m5Callbacks.onImmediateFlushChanged,
            isScreenRecordingActive = live.isScreenRecordingActive,
        )
    }
}
