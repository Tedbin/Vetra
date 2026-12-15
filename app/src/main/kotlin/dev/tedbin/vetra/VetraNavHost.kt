package dev.tedbin.vetra

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dev.tedbin.vetra.core.designsystem.LocalVetraCustomIconLoader
import dev.tedbin.vetra.core.designsystem.LocalVetraFaviconEnabled
import dev.tedbin.vetra.core.designsystem.clearVetraAvatarCache
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.CsvImportFormat
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.navigation.AuthenticatorKey
import dev.tedbin.vetra.core.navigation.EntryDetailKey
import dev.tedbin.vetra.core.navigation.EntryEditKey
import dev.tedbin.vetra.core.navigation.OnboardingKey
import dev.tedbin.vetra.core.navigation.SteamKey
import dev.tedbin.vetra.core.navigation.UnlockKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.VetraOverlayHost
import dev.tedbin.vetra.core.navigation.WalRecoveryKey
import dev.tedbin.vetra.core.navigation.rememberSaveableVetraBackStack
import dev.tedbin.vetra.core.navigation.sanitizeBackStackForLockState
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.statusBarsPadding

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
)

/**
 * Navigation 3 host wiring customizable M5 Dock / NavigationRail, SharedTransitionLayout,
 * first-launch Onboarding, lock-state sanitization, auto-purge of expired Recycle Bin entries,
 * avatar CompositionLocals, and SAF conflict alert banner.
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
    settingsFeedbackNonce: Int,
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
    onEnrollBiometric: () -> Unit,
    onDisableBiometric: () -> Unit,
    onRekeyMasterPassword: (CharArray, KdfPreset) -> Unit,
    onScreenCaptureProtectionChanged: (Boolean) -> Unit,
    onClipboardDelayChanged: (Int) -> Unit,
    onAutoLockTimeoutChanged: (Int) -> Unit,
    onAutofillSubdomainMatchChanged: (Boolean) -> Unit,
    onAutofillAutoCopyTotpChanged: (Boolean) -> Unit,
    onAddExcludedAutofillPackage: (String) -> Unit,
    onRemoveExcludedAutofillPackage: (String) -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenCredentialProviderSettings: () -> Unit,
    onImportCsv: (CsvImportFormat) -> Unit,
    onExportStandardKdbx: () -> Unit,
    onExportLocalSnapshot: () -> Unit,
    onExportDiagnosticLog: () -> Unit,
    onAddAttachment: (entryUuid: String) -> Unit,
    onPreviewAttachment: (entryUuid: String, attachmentName: String) -> Unit,
    onImportSteamMaFile: () -> Unit,
    onExportSteamMaFile: (entryUuid: String) -> Unit,
    onSubmitMaFilePassphrase: (CharArray) -> Unit,
    onDismissMaFilePassphrase: () -> Unit,
    isUnlocking: Boolean,
    unlockError: String?,
    biometricInvalidated: Boolean = false,
    keyfileNeedsReselect: Boolean = false,
) {
    val context = LocalContext.current
    val haptics = rememberVetraHaptics()
    val reducedMotion = isVetraReducedMotionEnabled
    val activeSession by sessionController.session.collectAsState()
    val activeConflict by controller.activeConflict.collectAsState()
    val recentVaults by controller.recentVaultsStore.recentVaults.collectAsState()
    val switchingVaultTargetName by controller.switchingVaultTargetName.collectAsState()
    val unlockedHandle: VaultHandle? = activeSession?.vaultHandle
    val isUnlocked = unlockedHandle != null && !unlockedHandle.isLocked()

    val initialRoute = remember(prefs.onboardingCompleted) {
        if (prefs.onboardingCompleted) UnlockKey() else OnboardingKey
    }
    val backStack = rememberSaveableVetraBackStack(initialRoute)
    val glassState = rememberVetraGlassState()
    val scope = rememberCoroutineScope()
    var twoPaneSelectedEntryUuid by remember { mutableStateOf<String?>(null) }
    var vaultFabExpanded by remember { mutableStateOf(true) }
    var lastTransitionWasTabSwitch by remember { mutableStateOf(false) }
    var authFabMenuExpanded by remember { mutableStateOf(false) }
    var authShowPasskeys by rememberSaveable { mutableStateOf(false) }
    var isPasskeyDetailOpen by remember { mutableStateOf(false) }
    var authQrTriggerNonce by remember { mutableIntStateOf(0) }

    val persistMutation: suspend () -> Unit = remember(controller) {
        { controller.persistActiveVault().getOrThrow() }
    }
    val customIconLoader: ((String) -> ByteArray?)? = remember(unlockedHandle) {
        unlockedHandle?.takeIf { !it.isLocked() }?.let { handle ->
            { uuid: String -> runCatching { handle.getCustomIconBytes(uuid) }.getOrNull() }
        }
    }

    LaunchedEffect(isUnlocked) {
        sanitizeBackStackForLockState(backStack, isVaultUnlocked = isUnlocked)
        if (!isUnlocked) {
            clearVetraAvatarCache()
            AuthenticatorLiveNotificationController.dismiss(context)
            twoPaneSelectedEntryUuid = null
            authFabMenuExpanded = false; authShowPasskeys = false; isPasskeyDetailOpen = false
        } else if (backStack.lastOrNull() is UnlockKey) {
            val targetUuid = (backStack.lastOrNull() as? UnlockKey)?.pendingTargetUuid
            lastTransitionWasTabSwitch = true; backStack.clear(); backStack.add(VaultListKey)
            if (targetUuid != null) {
                lastTransitionWasTabSwitch = false
                backStack.add(EntryDetailKey(targetUuid))
            }
        }
    }

    LaunchedEffect(unlockedHandle, prefs.recycleBinRetentionDays) {
        val handle = unlockedHandle ?: return@LaunchedEffect
        if (!handle.isLocked()) {
            runCatching {
                purgeExpiredRecycleBinEntries(handle, prefs.recycleBinRetentionDays, persistMutation)
            }
        }
    }

    var biometricCapability by remember { mutableStateOf(VetraBiometricHelper.inspectDeviceCapability(context)) }
    var hasBiometricSlot by remember { mutableStateOf(false) }
    var hardwareTier by remember { mutableStateOf(HardwareKeystoreTier.UNAVAILABLE) }
    LaunchedEffect(prefs.activeVaultId, biometricRefreshNonce) {
        val (cap, slot, tier) = withContext(Dispatchers.IO) {
            val c = VetraBiometricHelper.inspectDeviceCapability(context)
            val s = controller.biometricKeyStore.hasSlot(prefs.activeVaultId)
            val t = controller.biometricKeyStore.resolvedHardwareTier(
                vaultId = prefs.activeVaultId,
                hasStrongBoxFeature = c.hasStrongBox,
                biometricHardwareAvailable = c.hardwareAvailable,
            )
            Triple(c, s, t)
        }
        biometricCapability = cap; hasBiometricSlot = slot; hardwareTier = tier
    }

    val liveState = rememberUpdatedState(
        VetraNavLiveState(
            unlockedHandle = unlockedHandle,
            prefs = prefs,
            isScreenRecordingActive = isScreenRecordingActive,
            selectedKeyfileName = selectedKeyfileName,
            pendingEncryptedMaFileName = pendingEncryptedMaFileName,
            steamReloadNonce = steamReloadNonce,
            attachmentReloadNonce = attachmentReloadNonce,
            hasBiometricSlot = hasBiometricSlot,
            biometricCapability = biometricCapability,
            hardwareTier = hardwareTier,
            biometricInvalidated = biometricInvalidated,
            keyfileNeedsReselect = keyfileNeedsReselect,
            settingsStatusMessage = settingsStatusMessage,
            settingsErrorMessage = settingsErrorMessage,
            settingsFeedbackNonce = settingsFeedbackNonce,
            isUnlocking = isUnlocking,
            unlockError = unlockError,
            twoPaneSelectedEntryUuid = twoPaneSelectedEntryUuid,
            recentVaults = recentVaults,
            switchingVaultTargetName = switchingVaultTargetName,
        ),
    )

    val currentRoute = backStack.lastOrNull()
    LaunchedEffect(currentRoute) {
        if (currentRoute != AuthenticatorKey) { authFabMenuExpanded = false; isPasskeyDetailOpen = false }
        if (currentRoute == VaultListKey) vaultFabExpanded = true
        if (backStack.size > 1) lastTransitionWasTabSwitch = false
    }

    val dockDestinations = remember(prefs.dockTabIds) { resolveDockDestinations(prefs.dockTabIds) }
    val showChrome = isUnlocked && isDockChromeRoute(currentRoute, prefs.dockTabIds)
    val isFullBleedScreen = currentRoute is UnlockKey || currentRoute is OnboardingKey

    val hideAuthenticatorFab = authShowPasskeys && isPasskeyDetailOpen
    val fabLabel = when (currentRoute) {
        VaultListKey -> stringResource(R.string.nav_action_add_entry)
        AuthenticatorKey -> if (hideAuthenticatorFab) null else stringResource(R.string.nav_action_add_token)
        else -> null
    }
    val onFabClick: (() -> Unit)? = when (currentRoute) {
        VaultListKey -> {
            { lastTransitionWasTabSwitch = false; backStack.add(EntryEditKey(entryUuid = null, groupUuid = null)) }
        }
        else -> null
    }

    CompositionLocalProvider(
        LocalVetraFaviconEnabled provides prefs.faviconFetchEnabled,
        LocalVetraCustomIconLoader provides customIconLoader,
    ) {
        VetraSharedTransitionContainer {
            VetraOverlayHost {
                VetraAdaptiveScaffold(
                    showChrome = showChrome,
                    isFullBleedScreen = isFullBleedScreen,
                    currentRoute = currentRoute,
                    dockDestinations = dockDestinations,
                    glassState = glassState,
                    fabLabel = fabLabel,
                    fabExpanded = if (currentRoute == VaultListKey) vaultFabExpanded else true,
                    fabOverlayDismissible = currentRoute == AuthenticatorKey && authFabMenuExpanded && !hideAuthenticatorFab,
                    onDismissFabOverlay = { authFabMenuExpanded = false },
                    fabContent = if (currentRoute == AuthenticatorKey && !hideAuthenticatorFab) {
                        {
                            AuthenticatorExpandableFab(
                                glassState = glassState,
                                expanded = authFabMenuExpanded,
                                reducedMotion = reducedMotion,
                                showPasskeys = authShowPasskeys,
                                onTogglePasskeys = {
                                    authFabMenuExpanded = false; authShowPasskeys = !authShowPasskeys
                                    if (!authShowPasskeys) isPasskeyDetailOpen = false
                                },
                                onToggle = { haptics.confirm(); authFabMenuExpanded = !authFabMenuExpanded },
                                onScanQr = { authFabMenuExpanded = false; authQrTriggerNonce += 1 },
                                onManualTotp = {
                                    authFabMenuExpanded = false; lastTransitionWasTabSwitch = false
                                    backStack.add(EntryEditKey(entryUuid = null, groupUuid = null))
                                },
                                onImportSteam = {
                                    authFabMenuExpanded = false; lastTransitionWasTabSwitch = true
                                    backStack.clear(); backStack.add(SteamKey)
                                },
                            )
                        }
                    } else null,
                    onSelectRoute = { route ->
                        if (backStack.lastOrNull() != route) {
                            lastTransitionWasTabSwitch = true; backStack.clear(); backStack.add(route)
                        }
                    },
                    onFabClick = onFabClick,
                    onLockVault = {
                        clearVetraAvatarCache()
                        AuthenticatorLiveNotificationController.dismiss(context)
                        onLockVault()
                    },
                    hasTopBanner = isUnlocked && activeConflict != null && currentRoute !is WalRecoveryKey,
                    banner = {
                        if (isUnlocked && activeConflict != null && currentRoute !is WalRecoveryKey) {
                            val conflict = activeConflict
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = conflict?.reason ?: stringResource(R.string.conflict_banner_default),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = {
                                            lastTransitionWasTabSwitch = false
                                            backStack.add(WalRecoveryKey(prefs.activeVaultId))
                                        },
                                    ) {
                                        Text(stringResource(R.string.nav_action_resolve))
                                    }
                                }
                            }
                        }
                    },
                ) {
                    NavDisplay(
                        backStack = backStack,
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        transitionSpec = {
                            vetraForwardTransition(
                                reducedMotion = reducedMotion,
                                isTabSwitch = lastTransitionWasTabSwitch && backStack.size == 1,
                            )
                        },
                        popTransitionSpec = { vetraPopTransition(reducedMotion = reducedMotion) },
                        predictivePopTransitionSpec = { _ -> vetraPopTransition(reducedMotion = reducedMotion) },
                        entryProvider = entryProvider {
                            val suppressBg = { (context.applicationContext as? VetraApplication)?.suppressNextBackgroundLockOnce(); Unit }
                            val clearBg = { (context.applicationContext as? VetraApplication)?.clearBackgroundLockSuppression(); Unit }

                            registerVetraVaultRoutes(
                                controller = controller,
                                liveState = liveState,
                                backStack = backStack,
                                glassState = glassState,
                                scope = scope,
                                onSelectTwoPaneEntry = { twoPaneSelectedEntryUuid = it },
                                onVaultFabExpandedChange = { vaultFabExpanded = it },
                                persistMutation = persistMutation,
                                m5Callbacks = m5Callbacks,
                                onUnlockWithPassword = onUnlockWithPassword,
                                onUnlockWithBiometric = onUnlockWithBiometric,
                                onCreateNewVault = onCreateNewVault,
                                onPickKeyfile = onPickKeyfile,
                                onClearKeyfile = onClearKeyfile,
                                onPickExternalKdbx = onPickExternalKdbx,
                                onSelectRecentVault = onSelectRecentVault,
                                onLockVault = { clearVetraAvatarCache(); onLockVault() },
                                onCopySensitive = onCopySensitive,
                                onAddAttachment = onAddAttachment,
                                onPreviewAttachment = onPreviewAttachment,
                                onBeforeLaunchExternalPicker = suppressBg,
                                onExternalPickerLaunchFailed = clearBg,
                            )

                            registerVetraToolsAndSettingsRoutes(
                                controller = controller,
                                liveState = liveState,
                                backStack = backStack,
                                glassState = glassState,
                                scope = scope,
                                diagnosticLog = diagnosticLog,
                                authShowPasskeys = authShowPasskeys,
                                authQrTriggerNonce = authQrTriggerNonce,
                                onConsumeAuthQrTrigger = { authQrTriggerNonce = 0 },
                                onPasskeyDetailVisibilityChanged = { isPasskeyDetailOpen = it },
                                persistMutation = persistMutation,
                                m5Callbacks = m5Callbacks,
                                onCopySensitive = onCopySensitive,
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
                                onBeforeLaunchExternalPicker = suppressBg,
                                onExternalPickerLaunchFailed = clearBg,
                                onImportCsv = onImportCsv,
                                onExportStandardKdbx = onExportStandardKdbx,
                                onExportLocalSnapshot = onExportLocalSnapshot,
                                onExportDiagnosticLog = onExportDiagnosticLog,
                                onImportSteamMaFile = onImportSteamMaFile,
                                onExportSteamMaFile = onExportSteamMaFile,
                                onSubmitMaFilePassphrase = onSubmitMaFilePassphrase,
                                onDismissMaFilePassphrase = onDismissMaFilePassphrase,
                            )

                            registerVetraM5Routes(
                                liveState = liveState,
                                backStack = backStack,
                                glassState = glassState,
                                scope = scope,
                                persistMutation = persistMutation,
                                m5Callbacks = m5Callbacks,
                                onOpenAutofillSettings = onOpenAutofillSettings,
                                onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
                                onPickExternalKdbx = onPickExternalKdbx,
                            )
                        },
                    )
                }
            }
        }
    }
}
