package dev.tedbin.vetra

import android.app.LocaleManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.LocaleList
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.ScreenRecordingGuard
import dev.tedbin.vetra.core.session.SensitiveClipboardManager
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Inject
class MainActivity(
    private val sessionController: VaultSessionController,
    private val diagnosticLog: SanitizedDiagnosticLog,
) : FragmentActivity() {

    private lateinit var vetraApp: VetraApplication
    private lateinit var controller: VetraVaultController
    private lateinit var clipboardManager: SensitiveClipboardManager
    private lateinit var screenRecordingGuard: ScreenRecordingGuard

    private val prefsState = mutableStateOf(VetraSecurityPreferences())
    private val isUnlockingState = mutableStateOf(false)
    private val unlockErrorState = mutableStateOf<String?>(null)
    private val settingsStatusState = mutableStateOf<String?>(null)
    private val settingsErrorState = mutableStateOf<String?>(null)
    private val biometricRefreshNonce = mutableIntStateOf(0)
    private var highMemoryAcknowledged: Boolean = false

    private val docLaunchers = VetraDocumentLaunchers(
        activity = this,
        vetraAppProvider = { vetraApp },
        controllerProvider = { controller },
        onPrefsUpdated = { prefsState.value = controller.prefsStore.read() },
        onResetHighMemoryAck = { highMemoryAcknowledged = false },
        onUnlockBusyChanged = { isUnlockingState.value = it },
        onUnlockError = { unlockErrorState.value = it },
        onSettingsStatus = { settingsStatusState.value = it },
        onSettingsError = { settingsErrorState.value = it },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

        vetraApp = application as VetraApplication
        controller = vetraApp.vaultController
        prefsState.value = controller.prefsStore.read()
        docLaunchers.restorePersistedKeyfileIfBound()
        clipboardManager = SensitiveClipboardManager(applicationContext)
        screenRecordingGuard = ScreenRecordingGuard(windowManager, mainExecutor)
        diagnosticLog.record(DiagnosticCategory.LIFECYCLE, "MainActivity created")

        setContent {
            val isScreenRecording by screenRecordingGuard.isScreenRecording.collectAsState()
            val prefs = prefsState.value
            val themeMode = runCatching { VetraThemeMode.valueOf(prefs.themeMode) }
                .getOrDefault(VetraThemeMode.SYSTEM)
            val colorPalette = runCatching { VetraColorPalette.valueOf(prefs.colorPalette) }
                .getOrDefault(VetraColorPalette.DYNAMIC_MONET)

            VetraTheme(
                themeMode = themeMode,
                amoledBlack = prefs.amoledBlack,
                colorPalette = colorPalette,
                glassEnabled = prefs.glassEffectEnabled,
            ) {
                VetraNavHost(
                    controller = controller,
                    sessionController = sessionController,
                    diagnosticLog = diagnosticLog,
                    prefs = prefs,
                    isScreenRecordingActive = isScreenRecording,
                    selectedKeyfileName = docLaunchers.selectedKeyfileNameState.value,
                    pendingEncryptedMaFileName = docLaunchers.pendingEncryptedMaFileNameState.value,
                    steamReloadNonce = docLaunchers.steamReloadNonce.intValue,
                    attachmentReloadNonce = docLaunchers.attachmentReloadNonce.intValue,
                    biometricRefreshNonce = biometricRefreshNonce.intValue,
                    settingsStatusMessage = settingsStatusState.value,
                    settingsErrorMessage = settingsErrorState.value,
                    isUnlocking = isUnlockingState.value,
                    unlockError = unlockErrorState.value,
                    onUnlockWithPassword = { chars -> handleUnlockWithPassword(chars) },
                    onUnlockWithBiometric = { handleUnlockWithBiometric() },
                    onCreateNewVault = { name, chars, preset -> handleCreateNewVault(name, chars, preset) },
                    onPickKeyfile = { docLaunchers.launchPickKeyfile() },
                    onClearKeyfile = { docLaunchers.clearSelectedKeyfile(clearPersisted = true) },
                    onPickExternalKdbx = { docLaunchers.launchPickExternalKdbx() },
                    onLockVault = { vetraApp.lockVaultProcessWide("User locked vault") },
                    onCopySensitive = { label, secret ->
                        clipboardManager.copySensitive(
                            label = label,
                            secret = secret,
                            overrideDelayMs = prefsState.value.clipboardClearDelaySec * 1000L,
                        )
                    },
                    onEnrollBiometric = { handleEnrollBiometric() },
                    onDisableBiometric = { handleDisableBiometric() },
                    onRekeyMasterPassword = { newChars, preset -> handleRekey(newChars, preset) },
                    onClipboardDelayChanged = { sec ->
                        controller.prefsStore.updateClipboardClearDelaySec(sec)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onAutoLockTimeoutChanged = { sec ->
                        controller.prefsStore.updateAutoLockBackgroundTimeoutSec(sec)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onThemeModeChanged = { mode ->
                        controller.prefsStore.updateAppearance(themeMode = mode.name)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onAmoledBlackChanged = { enabled ->
                        controller.prefsStore.updateAppearance(amoledBlack = enabled)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onColorPaletteChanged = { palette ->
                        controller.prefsStore.updateAppearance(colorPalette = palette.name)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onGlassEffectChanged = { enabled ->
                        controller.prefsStore.updateAppearance(glassEffectEnabled = enabled)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onLanguageTagChanged = { tag -> applyAppLanguage(tag) },
                    onFaviconFetchChanged = { enabled ->
                        controller.prefsStore.updateFaviconFetchEnabled(enabled)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onAutofillSubdomainMatchChanged = { enabled ->
                        controller.prefsStore.updateAutofillRules(subdomainMatch = enabled)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onAutofillAutoCopyTotpChanged = { enabled ->
                        controller.prefsStore.updateAutofillRules(autoCopyTotp = enabled)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onAddExcludedAutofillPackage = { pkg ->
                        val updated = prefsState.value.autofillExcludedPackages + pkg
                        controller.prefsStore.updateAutofillRules(excludedPackages = updated)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onRemoveExcludedAutofillPackage = { pkg ->
                        val updated = prefsState.value.autofillExcludedPackages - pkg
                        controller.prefsStore.updateAutofillRules(excludedPackages = updated)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onOpenAutofillSettings = { openSystemAutofillSettings() },
                    onOpenCredentialProviderSettings = { openSystemCredentialProviderSettings() },
                    onImportCsv = { fmt -> docLaunchers.launchImportCsv(fmt) },
                    onExportStandardKdbx = { docLaunchers.launchExportStandardKdbx() },
                    onExportLocalSnapshot = { docLaunchers.launchExportLocalSnapshot() },
                    onExportDiagnosticLog = { docLaunchers.launchExportDiagnostics() },
                    onAddAttachment = { uuid -> docLaunchers.launchAddAttachment(uuid) },
                    onPreviewAttachment = { uuid, name ->
                        lifecycleScope.launch {
                            controller.issueAttachmentPreviewIntent(uuid, name)
                                .onSuccess { viewIntent ->
                                    vetraApp.suppressNextBackgroundLockOnce()
                                    runCatching { startActivity(viewIntent) }
                                }
                        }
                    },
                    onImportSteamMaFile = { docLaunchers.launchImportSteamMaFile() },
                    onExportSteamMaFile = { uuid -> docLaunchers.launchExportSteamMaFile(uuid) },
                    onSubmitMaFilePassphrase = { docLaunchers.submitMaFilePassphrase(it) },
                    onDismissMaFilePassphrase = { docLaunchers.dismissMaFilePassphrase() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vetraApp.cancelBackgroundAutoLock()
        screenRecordingGuard.start()
    }

    override fun onStop() {
        screenRecordingGuard.stop()
        if (!isChangingConfigurations) {
            vetraApp.scheduleBackgroundAutoLock(prefsState.value.autoLockBackgroundTimeoutSec)
        }
        super.onStop()
    }

    override fun onDestroy() {
        docLaunchers.close()
        clipboardManager.close()
        super.onDestroy()
    }

    private fun applyAppLanguage(languageTag: String) {
        controller.prefsStore.updateAppearance(languageTag = languageTag)
        prefsState.value = controller.prefsStore.read()
        val localeManager = getSystemService(LocaleManager::class.java)
        if (localeManager != null) {
            localeManager.applicationLocales = if (languageTag.isBlank()) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(languageTag)
            }
        }
    }

    private fun handleCreateNewVault(name: String, chars: CharArray, preset: KdfPreset) {
        lifecycleScope.launch {
            isUnlockingState.value = true
            unlockErrorState.value = null
            controller.createNewVault(name, chars, docLaunchers.selectedKeyfileBytes, preset)
                .onSuccess {
                    prefsState.value = controller.prefsStore.read()
                    docLaunchers.clearSelectedKeyfile()
                }
                .onFailure { err -> unlockErrorState.value = err.message ?: "Create failed" }
            isUnlockingState.value = false
        }
    }

    private fun handleDisableBiometric() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                controller.biometricKeyStore.clearSlot(prefsState.value.activeVaultId)
            }
            biometricRefreshNonce.intValue += 1
            settingsStatusState.value = "Biometric unlock disabled"
            settingsErrorState.value = null
        }
    }

    private fun handleRekey(newChars: CharArray, preset: KdfPreset) {
        lifecycleScope.launch {
            settingsStatusState.value = null
            settingsErrorState.value = null
            val keyfileCopy = docLaunchers.selectedKeyfileBytes?.copyOf()
            controller.rekeyMasterPassword(newChars, keyfileCopy, preset)
                .onSuccess {
                    docLaunchers.clearSelectedKeyfile()
                    biometricRefreshNonce.intValue += 1
                    settingsStatusState.value = "Master key updated (re-enroll biometric if needed)"
                }
                .onFailure { err -> settingsErrorState.value = err.message ?: "Rekey failed" }
        }
    }

    private fun handleUnlockWithPassword(chars: CharArray) {
        lifecycleScope.launch {
            isUnlockingState.value = true
            unlockErrorState.value = null
            when (val outcome = controller.unlockWithPassword(chars, docLaunchers.selectedKeyfileBytes, highMemoryAcknowledged)) {
                UnlockOutcome.Success -> {
                    highMemoryAcknowledged = false
                    docLaunchers.clearSelectedKeyfile()
                }
                is UnlockOutcome.HighMemoryWarning -> {
                    highMemoryAcknowledged = true
                    unlockErrorState.value = "${outcome.reason}. Tap Unlock again to proceed."
                }
                is UnlockOutcome.Failure -> unlockErrorState.value = outcome.message
            }
            isUnlockingState.value = false
        }
    }

    private fun handleUnlockWithBiometric() {
        VetraBiometricHelper.authenticateForUnlock(
            activity = this,
            vaultId = prefsState.value.activeVaultId,
            keyStore = controller.biometricKeyStore,
            onAuthenticatedCipher = { cipher ->
                lifecycleScope.launch {
                    isUnlockingState.value = true
                    unlockErrorState.value = null
                    controller.unlockWithBiometricCipher(cipher)
                        .onFailure { err -> unlockErrorState.value = err.message ?: "Biometric unlock failed" }
                    isUnlockingState.value = false
                }
            },
            onError = { msg -> unlockErrorState.value = msg },
        )
    }

    private fun handleEnrollBiometric() {
        val handle = sessionController.session.value?.vaultHandle ?: return
        VetraBiometricHelper.enrollBiometric(
            activity = this,
            vaultId = prefsState.value.activeVaultId,
            keyStore = controller.biometricKeyStore,
            handle = handle,
            onSuccess = { tier ->
                biometricRefreshNonce.intValue += 1
                settingsStatusState.value = "Biometric enrolled (${tier.name})"
                settingsErrorState.value = null
            },
            onError = { msg ->
                settingsErrorState.value = msg
                settingsStatusState.value = null
            },
        )
    }

    private fun openSystemAutofillSettings() {
        val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }

    private fun openSystemCredentialProviderSettings() {
        val intent = Intent(Settings.ACTION_CREDENTIAL_PROVIDER).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }
}
