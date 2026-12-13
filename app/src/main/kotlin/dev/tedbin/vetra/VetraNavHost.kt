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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.model.CsvImportFormat
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.navigation.AuthenticatorKey
import dev.tedbin.vetra.core.navigation.EntryDetailKey
import dev.tedbin.vetra.core.navigation.EntryEditKey
import dev.tedbin.vetra.core.navigation.UnlockKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.VetraOverlayHost
import dev.tedbin.vetra.core.navigation.VetraTopLevelTab
import dev.tedbin.vetra.core.navigation.WalRecoveryKey
import dev.tedbin.vetra.core.navigation.rememberSaveableVetraBackStack
import dev.tedbin.vetra.core.navigation.sanitizeBackStackForLockState
import dev.tedbin.vetra.core.navigation.showsTopLevelChrome
import dev.tedbin.vetra.core.navigation.toTopLevelTabOrNull
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.core.vaultapi.VaultHandle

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
    val settingsStatusMessage: String?,
    val settingsErrorMessage: String?,
    val settingsFeedbackNonce: Int,
    val isUnlocking: Boolean,
    val unlockError: String?,
    val twoPaneSelectedEntryUuid: String?,
)

/**
 * Navigation 3 host wiring Vetra's 4-Tab adaptive architecture, lock-state backstack
 * sanitization, reactive [VetraNavLiveState] observation inside cached NavEntries,
 * and P0-3 SAF conflict alert banner.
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
    onScreenCaptureProtectionChanged: (Boolean) -> Unit,
    onClipboardDelayChanged: (Int) -> Unit,
    onAutoLockTimeoutChanged: (Int) -> Unit,
    onThemeModeChanged: (VetraThemeMode) -> Unit,
    onAmoledBlackChanged: (Boolean) -> Unit,
    onColorPaletteChanged: (VetraColorPalette) -> Unit,
    onGlassEffectChanged: (Boolean) -> Unit,
    onLanguageTagChanged: (String) -> Unit,
    onFaviconFetchChanged: (Boolean) -> Unit,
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
) {
    val context = LocalContext.current
    val activeSession by sessionController.session.collectAsState()
    val activeConflict by controller.activeConflict.collectAsState()
    val unlockedHandle: VaultHandle? = activeSession?.vaultHandle
    val isUnlocked = unlockedHandle != null && !unlockedHandle.isLocked()

    val backStack = rememberSaveableVetraBackStack(UnlockKey())
    val glassState = rememberVetraGlassState()
    val scope = rememberCoroutineScope()
    var twoPaneSelectedEntryUuid by remember { mutableStateOf<String?>(null) }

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
        biometricCapability = cap
        hasBiometricSlot = slot
        hardwareTier = tier
    }

    // Wrap all dynamic state in rememberUpdatedState so cached NavDisplay entries
    // immediately observe mutations without requiring a tab switch.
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
            settingsStatusMessage = settingsStatusMessage,
            settingsErrorMessage = settingsErrorMessage,
            settingsFeedbackNonce = settingsFeedbackNonce,
            isUnlocking = isUnlocking,
            unlockError = unlockError,
            twoPaneSelectedEntryUuid = twoPaneSelectedEntryUuid,
        ),
    )

    val currentRoute = backStack.lastOrNull()
    val showChrome = isUnlocked && (currentRoute?.showsTopLevelChrome() == true)
    val isFullBleedScreen = currentRoute is UnlockKey
    val activeTab = currentRoute?.toTopLevelTabOrNull()

    val fabLabel = when (currentRoute) {
        VaultListKey -> stringResource(R.string.nav_action_add_entry)
        AuthenticatorKey -> stringResource(R.string.nav_action_add_token)
        else -> null
    }
    val onFabClick: (() -> Unit)? = when (currentRoute) {
        VaultListKey -> { { backStack.add(EntryEditKey(entryUuid = null, groupUuid = null)) } }
        AuthenticatorKey -> { { backStack.add(EntryEditKey(entryUuid = null, groupUuid = null)) } }
        else -> null
    }

    VetraOverlayHost {
        VetraAdaptiveScaffold(
            showChrome = showChrome,
            isFullBleedScreen = isFullBleedScreen,
            activeTab = activeTab,
            glassState = glassState,
            fabLabel = fabLabel,
            onSelectTab = { tab: VetraTopLevelTab ->
                if (backStack.lastOrNull() != tab.rootRoute) {
                    backStack.clear()
                    backStack.add(tab.rootRoute)
                }
            },
            onFabClick = onFabClick,
            onLockVault = onLockVault,
            banner = {
                if (isUnlocked && activeConflict != null && currentRoute !is WalRecoveryKey) {
                    val conflict = activeConflict
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                                onClick = { backStack.add(WalRecoveryKey(prefs.activeVaultId)) },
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
                entryProvider = entryProvider {
                    registerVetraVaultRoutes(
                        controller = controller,
                        liveState = liveState,
                        backStack = backStack,
                        glassState = glassState,
                        scope = scope,
                        onSelectTwoPaneEntry = { twoPaneSelectedEntryUuid = it },
                        persistMutation = persistMutation,
                        onUnlockWithPassword = onUnlockWithPassword,
                        onUnlockWithBiometric = onUnlockWithBiometric,
                        onCreateNewVault = onCreateNewVault,
                        onPickKeyfile = onPickKeyfile,
                        onClearKeyfile = onClearKeyfile,
                        onPickExternalKdbx = onPickExternalKdbx,
                        onLockVault = onLockVault,
                        onCopySensitive = onCopySensitive,
                        onAddAttachment = onAddAttachment,
                        onPreviewAttachment = onPreviewAttachment,
                onBeforeLaunchExternalPicker = { (context.applicationContext as? VetraApplication)?.suppressNextBackgroundLockOnce() },
                onExternalPickerLaunchFailed = { (context.applicationContext as? VetraApplication)?.clearBackgroundLockSuppression() },
                    )

                    registerVetraToolsAndSettingsRoutes(
                        controller = controller,
                        liveState = liveState,
                        backStack = backStack,
                        glassState = glassState,
                        scope = scope,
                        diagnosticLog = diagnosticLog,
                        persistMutation = persistMutation,
                        onCopySensitive = onCopySensitive,
                        onEnrollBiometric = onEnrollBiometric,
                        onDisableBiometric = onDisableBiometric,
                        onRekeyMasterPassword = onRekeyMasterPassword,
                        onScreenCaptureProtectionChanged = onScreenCaptureProtectionChanged,
                        onPickKeyfile = onPickKeyfile,
                        onClearKeyfile = onClearKeyfile,
                        onPickExternalKdbx = onPickExternalKdbx,
                        onClipboardDelayChanged = onClipboardDelayChanged,
                        onAutoLockTimeoutChanged = onAutoLockTimeoutChanged,
                        onThemeModeChanged = onThemeModeChanged,
                        onAmoledBlackChanged = onAmoledBlackChanged,
                        onColorPaletteChanged = onColorPaletteChanged,
                        onGlassEffectChanged = onGlassEffectChanged,
                        onLanguageTagChanged = onLanguageTagChanged,
                        onFaviconFetchChanged = onFaviconFetchChanged,
                        onAutofillSubdomainMatchChanged = onAutofillSubdomainMatchChanged,
                        onAutofillAutoCopyTotpChanged = onAutofillAutoCopyTotpChanged,
                        onAddExcludedAutofillPackage = onAddExcludedAutofillPackage,
                        onRemoveExcludedAutofillPackage = onRemoveExcludedAutofillPackage,
                        onOpenAutofillSettings = onOpenAutofillSettings,
                        onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
                onBeforeLaunchExternalPicker = { (context.applicationContext as? VetraApplication)?.suppressNextBackgroundLockOnce() },
                onExternalPickerLaunchFailed = { (context.applicationContext as? VetraApplication)?.clearBackgroundLockSuppression() },
                        onImportCsv = onImportCsv,
                        onExportStandardKdbx = onExportStandardKdbx,
                        onExportLocalSnapshot = onExportLocalSnapshot,
                        onExportDiagnosticLog = onExportDiagnosticLog,
                        onImportSteamMaFile = onImportSteamMaFile,
                        onExportSteamMaFile = onExportSteamMaFile,
                        onSubmitMaFilePassphrase = onSubmitMaFilePassphrase,
                        onDismissMaFilePassphrase = onDismissMaFilePassphrase,
                    )
                },
            )
        }
    }
}
