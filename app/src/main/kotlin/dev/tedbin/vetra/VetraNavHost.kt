package dev.tedbin.vetra

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.vetraGlassBackground
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.navigation.EntryDetailKey
import dev.tedbin.vetra.core.navigation.UnlockKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.VetraOverlayHost
import dev.tedbin.vetra.core.navigation.WalRecoveryKey
import dev.tedbin.vetra.core.navigation.rememberSaveableVetraBackStack
import dev.tedbin.vetra.core.navigation.sanitizeBackStackForLockState
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.core.vaultapi.VaultHandle

/**
 * Navigation 3 host wiring Vetra routes with lock-state backstack sanitization and
 * P0-3 SAF conflict alert banner. Route registrations live in [VetraVaultRoutes]
 * and [VetraToolsAndSettingsRoutes].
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

    val hasBiometricSlot = remember(prefs.activeVaultId, biometricRefreshNonce) {
        controller.biometricKeyStore.hasSlot(prefs.activeVaultId)
    }
    val hardwareTier = remember(prefs.activeVaultId, biometricRefreshNonce) {
        controller.biometricKeyStore.hardwareTier(prefs.activeVaultId)
    }

    VetraOverlayHost {
        Scaffold { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassBackground(glassState)
                    .padding(innerPadding),
            ) {
                if (isUnlocked && activeConflict != null && backStack.lastOrNull() !is WalRecoveryKey) {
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
                                text = conflict?.reason ?: "Cloud & local edits diverged",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { backStack.add(WalRecoveryKey(prefs.activeVaultId)) },
                            ) {
                                Text("Resolve")
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavDisplay(
                        backStack = backStack,
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        entryProvider = entryProvider {
                            registerVetraVaultRoutes(
                                controller = controller,
                                unlockedHandle = unlockedHandle,
                                backStack = backStack,
                                glassState = glassState,
                                scope = scope,
                                prefs = prefs,
                                isScreenRecordingActive = isScreenRecordingActive,
                                selectedKeyfileName = selectedKeyfileName,
                                hasBiometricSlot = hasBiometricSlot,
                                isUnlocking = isUnlocking,
                                unlockError = unlockError,
                                attachmentReloadNonce = attachmentReloadNonce,
                                twoPaneSelectedEntryUuid = twoPaneSelectedEntryUuid,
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
                            )

                            registerVetraToolsAndSettingsRoutes(
                                controller = controller,
                                unlockedHandle = unlockedHandle,
                                backStack = backStack,
                                scope = scope,
                                diagnosticLog = diagnosticLog,
                                prefs = prefs,
                                isScreenRecordingActive = isScreenRecordingActive,
                                selectedKeyfileName = selectedKeyfileName,
                                pendingEncryptedMaFileName = pendingEncryptedMaFileName,
                                steamReloadNonce = steamReloadNonce,
                                hasBiometricSlot = hasBiometricSlot,
                                hardwareTier = hardwareTier,
                                settingsStatusMessage = settingsStatusMessage,
                                settingsErrorMessage = settingsErrorMessage,
                                persistMutation = persistMutation,
                                onCopySensitive = onCopySensitive,
                                onEnrollBiometric = onEnrollBiometric,
                                onDisableBiometric = onDisableBiometric,
                                onRekeyMasterPassword = onRekeyMasterPassword,
                                onPickKeyfile = onPickKeyfile,
                                onClearKeyfile = onClearKeyfile,
                                onPickExternalKdbx = onPickExternalKdbx,
                                onClipboardDelayChanged = onClipboardDelayChanged,
                                onAutoLockTimeoutChanged = onAutoLockTimeoutChanged,
                                onOpenAutofillSettings = onOpenAutofillSettings,
                                onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
                                onExportStandardKdbx = onExportStandardKdbx,
                                onExportLocalSnapshot = onExportLocalSnapshot,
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
    }
}
