package dev.tedbin.vetra

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.model.CsvImportFormat
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.navigation.AuthenticatorKey
import dev.tedbin.vetra.core.navigation.DedupKey
import dev.tedbin.vetra.core.navigation.EntryDetailKey
import dev.tedbin.vetra.core.navigation.EntryEditKey
import dev.tedbin.vetra.core.navigation.GeneratorKey
import dev.tedbin.vetra.core.navigation.PasskeyManagerKey
import dev.tedbin.vetra.core.navigation.SecureNotesKey
import dev.tedbin.vetra.core.navigation.SecurityCenterKey
import dev.tedbin.vetra.core.navigation.SteamKey
import dev.tedbin.vetra.core.navigation.VetraRoute
import dev.tedbin.vetra.core.navigation.WalletCardsKey
import dev.tedbin.vetra.core.session.BiometricCapability
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import dev.tedbin.vetra.core.session.PersistedRecentVault
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.dedup.DedupEvent
import dev.tedbin.vetra.feature.dedup.DedupPresenter
import dev.tedbin.vetra.feature.dedup.DedupScreen
import dev.tedbin.vetra.feature.passkey.PasskeyManagerScreen
import dev.tedbin.vetra.feature.steam.SteamGuardEvent
import dev.tedbin.vetra.feature.steam.SteamGuardPresenter
import dev.tedbin.vetra.feature.steam.SteamGuardScreen
import dev.tedbin.vetra.feature.vault.GeneratorScreen
import dev.tedbin.vetra.feature.vault.SecureNotesScreen
import dev.tedbin.vetra.feature.vault.WalletCardsScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

internal data class VetraNavLiveState(
    val unlockedHandle: VaultHandle?,
    val prefs: VetraSecurityPreferences,
    val isScreenRecordingActive: Boolean,
    val selectedKeyfileName: String?,
    val pendingEncryptedMaFileName: String?,
    val steamReloadNonce: Int,
    val attachmentReloadNonce: Int,
    val hasBiometricSlot: Boolean,
    val biometricCapability: BiometricCapability,
    val hardwareTier: HardwareKeystoreTier,
    val biometricInvalidated: Boolean = false,
    val keyfileNeedsReselect: Boolean = false,
    val settingsStatusMessage: String?,
    val settingsErrorMessage: String?,
    val settingsFeedbackNonce: Int,
    val isUnlocking: Boolean,
    val unlockError: String?,
    val twoPaneSelectedEntryUuid: String?,
    val recentVaults: List<PersistedRecentVault> = emptyList(),
    val switchingVaultTargetName: String? = null,
    val authShowPasskeys: Boolean = false,
    val authQrTriggerNonce: Int = 0,
)

/**
 * Navigation 3 entries for Authenticator, Generator, Security Center, Wallet Cards, Secure Notes,
 * Passkey Manager, Steam Guard, Dedup, and delegated Settings / WAL Recovery routes.
 */
internal fun EntryProviderScope<VetraRoute>.registerVetraToolsAndSettingsRoutes(
    controller: VetraVaultController,
    liveState: State<VetraNavLiveState>,
    backStack: MutableList<VetraRoute>,
    glassState: VetraGlassState,
    scope: CoroutineScope,
    diagnosticLog: SanitizedDiagnosticLog,
    onConsumeAuthQrTrigger: () -> Unit = {},
    onPasskeyDetailVisibilityChanged: (Boolean) -> Unit = {},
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
                showPasskeys = live.authShowPasskeys,
                unifiedProgressBar = live.prefs.authenticatorUnifiedProgressBar,
                twoColumn = live.prefs.authenticatorTwoColumn,
                onToggleTwoColumn = m5Callbacks.onAuthenticatorTwoColumnChanged,
                liveNotificationEnabled = live.prefs.authenticatorLiveNotificationEnabled,
                onLiveNotificationEnabledChanged = m5Callbacks.onAuthenticatorLiveNotificationChanged,
                externalQrTriggerNonce = live.authQrTriggerNonce,
                onConsumeQrTrigger = onConsumeAuthQrTrigger,
                isScreenRecordingActive = live.isScreenRecordingActive,
                persistMutation = persistMutation,
                onCopyCode = onCopySensitive,
                onOpenSteamGuard = { backStack.add(SteamKey) },
                onOpenEntry = { uuid -> backStack.add(EntryDetailKey(uuid)) },
                onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
                onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
                onPasskeyDetailVisibilityChanged = onPasskeyDetailVisibilityChanged,
            )
        }
    }

    entry<GeneratorKey> {
        val live = liveState.value
        val showBackButton = !isDockChromeRoute(GeneratorKey, live.prefs.dockTabIds)
        val generatedLabel = stringResource(R.string.generator_copy_label)
        GeneratorScreen(
            onBackClick = if (showBackButton) {
                { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
            } else null,
            onCopySensitive = onCopySensitive,
            onSaveToVault = { secret ->
                if (secret.isNotBlank()) onCopySensitive(generatedLabel, secret)
                backStack.add(EntryEditKey(entryUuid = null, groupUuid = null))
            },
            glassState = glassState,
        )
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
            onBackClick = if (backStack.size > 1) {
                { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
            } else null,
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
            showBackButton = !isDockChromeRoute(WalletCardsKey, live.prefs.dockTabIds),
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
            showBackButton = !isDockChromeRoute(SecureNotesKey, live.prefs.dockTabIds),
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
            showBackButton = backStack.size > 1,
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
            showBackButton = !isDockChromeRoute(SteamKey, live.prefs.dockTabIds),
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

    registerVetraSettingsAndRecoveryRoutes(
        controller = controller,
        liveState = liveState,
        backStack = backStack,
        glassState = glassState,
        scope = scope,
        diagnosticLog = diagnosticLog,
        m5Callbacks = m5Callbacks,
        onEnrollBiometric = onEnrollBiometric,
        onDisableBiometric = onDisableBiometric,
        onRekeyMasterPassword = onRekeyMasterPassword,
        onScreenCaptureProtectionChanged = onScreenCaptureProtectionChanged,
        onPickKeyfile = onPickKeyfile,
        onClearKeyfile = onClearKeyfile,
        onPickExternalKdbx = onPickExternalKdbx,
        onSelectRecentVault = onSelectRecentVault,
        onClipboardDelayChanged = onClipboardDelayChanged,
        onAutoLockTimeoutChanged = onAutoLockTimeoutChanged,
        onAutofillSubdomainMatchChanged = onAutofillSubdomainMatchChanged,
        onAutofillAutoCopyTotpChanged = onAutofillAutoCopyTotpChanged,
        onAddExcludedAutofillPackage = onAddExcludedAutofillPackage,
        onRemoveExcludedAutofillPackage = onRemoveExcludedAutofillPackage,
        onOpenAutofillSettings = onOpenAutofillSettings,
        onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
        onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
        onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
        onImportCsv = onImportCsv,
        onExportStandardKdbx = onExportStandardKdbx,
        onExportLocalSnapshot = onExportLocalSnapshot,
        onExportDiagnosticLog = onExportDiagnosticLog,
    )
}
