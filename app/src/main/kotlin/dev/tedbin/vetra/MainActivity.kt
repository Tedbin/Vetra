package dev.tedbin.vetra

import android.app.LocaleManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.LocaleList
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.view.autofill.AutofillManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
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
    private val settingsFeedbackNonce = mutableIntStateOf(0)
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
        onSettingsStatus = { msg -> postSettingsStatus(msg) },
        onSettingsError = { err -> postSettingsError(err) },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

        vetraApp = application as VetraApplication
        controller = vetraApp.vaultController
        prefsState.value = controller.prefsStore.read()
        controller.recordActiveVaultInRecent()
        docLaunchers.restorePersistedKeyfileIfBound()
        clipboardManager = SensitiveClipboardManager(applicationContext)
        screenRecordingGuard = ScreenRecordingGuard(windowManager, mainExecutor)
        applyScreenCaptureProtection(prefsState.value.screenCaptureProtectionEnabled, updateGuard = false)
        diagnosticLog.record(DiagnosticCategory.LIFECYCLE, "MainActivity created")

        setContent {
            val isScreenRecording by screenRecordingGuard.isScreenRecording.collectAsState()
            val prefs = prefsState.value
            val effectiveScreenRecording = prefs.screenCaptureProtectionEnabled && isScreenRecording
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
                    isScreenRecordingActive = effectiveScreenRecording,
                    selectedKeyfileName = docLaunchers.selectedKeyfileNameState.value,
                    pendingEncryptedMaFileName = docLaunchers.pendingEncryptedMaFileNameState.value,
                    steamReloadNonce = docLaunchers.steamReloadNonce.intValue,
                    attachmentReloadNonce = docLaunchers.attachmentReloadNonce.intValue,
                    biometricRefreshNonce = biometricRefreshNonce.intValue,
                    settingsStatusMessage = settingsStatusState.value,
                    settingsErrorMessage = settingsErrorState.value,
                    settingsFeedbackNonce = settingsFeedbackNonce.intValue,
                    isUnlocking = isUnlockingState.value,
                    unlockError = unlockErrorState.value,
                    onUnlockWithPassword = { chars -> handleUnlockWithPassword(chars) },
                    onUnlockWithBiometric = { handleUnlockWithBiometric() },
                    onCreateNewVault = { name, chars, preset -> handleCreateNewVault(name, chars, preset) },
                    onPickKeyfile = { docLaunchers.launchPickKeyfile() },
                    onClearKeyfile = { docLaunchers.clearSelectedKeyfile(clearPersisted = true) },
                    onPickExternalKdbx = { docLaunchers.launchPickExternalKdbx() },
                    onSelectRecentVault = ::handleSwitchRecentVault,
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
                    onScreenCaptureProtectionChanged = { enabled ->
                        controller.prefsStore.updateScreenCaptureProtectionEnabled(enabled)
                        prefsState.value = controller.prefsStore.read()
                        applyScreenCaptureProtection(enabled, updateGuard = true)
                    },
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
                        postSettingsStatus(getString(R.string.settings_feedback_excluded_added, pkg))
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
                                    runCatching { startActivity(viewIntent) }.onFailure { vetraApp.clearBackgroundLockSuppression() }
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
        applyScreenCaptureProtection(prefsState.value.screenCaptureProtectionEnabled, updateGuard = true)
    }

    override fun onResume() {
        super.onResume()
        biometricRefreshNonce.intValue += 1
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

    private fun applyScreenCaptureProtection(enabled: Boolean, updateGuard: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (updateGuard) screenRecordingGuard.start()
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (updateGuard) screenRecordingGuard.stop()
        }
    }

    private fun postSettingsStatus(msg: String?) {
        settingsStatusState.value = msg
        if (msg != null) settingsErrorState.value = null
        settingsFeedbackNonce.intValue += 1
    }

    private fun postSettingsError(err: String?) {
        settingsErrorState.value = err
        if (err != null) settingsStatusState.value = null
        settingsFeedbackNonce.intValue += 1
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
                .onFailure { err -> unlockErrorState.value = err.message ?: getString(R.string.error_create_vault_failed) }
            isUnlockingState.value = false
        }
    }

    private fun handleDisableBiometric() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                controller.biometricKeyStore.clearSlot(prefsState.value.activeVaultId)
            }
            biometricRefreshNonce.intValue += 1
            postSettingsStatus(getString(R.string.settings_feedback_biometric_disabled))
        }
    }

    private fun handleRekey(newChars: CharArray, preset: KdfPreset) {
        lifecycleScope.launch {
            val keyfileCopy = docLaunchers.selectedKeyfileBytes?.copyOf()
            controller.rekeyMasterPassword(newChars, keyfileCopy, preset)
                .onSuccess {
                    docLaunchers.clearSelectedKeyfile()
                    biometricRefreshNonce.intValue += 1
                    postSettingsStatus(getString(R.string.settings_feedback_rekey_success))
                }
                .onFailure { err -> postSettingsError(err.message ?: getString(R.string.error_rekey_failed)) }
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
                    unlockErrorState.value = getString(R.string.error_high_memory_retry, outcome.reason)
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
                        .onFailure { err -> unlockErrorState.value = VetraBiometricHelper.friendlyErrorMessage(this@MainActivity, err) }
                    isUnlockingState.value = false
                }
            },
            onError = { msg -> unlockErrorState.value = msg },
        )
    }

    private fun handleEnrollBiometric() {
        val capability = VetraBiometricHelper.inspectDeviceCapability(this)
        if (!capability.hardwareAvailable) {
            postSettingsError(capability.unavailableReason ?: getString(R.string.biometric_err_hardware_unavailable))
            return
        }
        if (!capability.systemEnrolled) {
            vetraApp.suppressNextBackgroundLockOnce()
            val enrollIntent = Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_STRONG,
                )
            }
            val launched = listOf(enrollIntent, Intent(Settings.ACTION_SECURITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))
                .any { runCatching { startActivity(it); true }.getOrDefault(false) }
            if (launched) postSettingsStatus(getString(R.string.settings_feedback_biometric_enroll_system))
            else {
                vetraApp.clearBackgroundLockSuppression()
                postSettingsError(getString(R.string.settings_feedback_system_settings_failed))
            }
            return
        }
        val handle = sessionController.session.value?.vaultHandle ?: return
        VetraBiometricHelper.enrollBiometric(
            activity = this,
            vaultId = prefsState.value.activeVaultId,
            keyStore = controller.biometricKeyStore,
            handle = handle,
            onSuccess = { tier ->
                biometricRefreshNonce.intValue += 1
                postSettingsStatus(getString(R.string.settings_feedback_biometric_enrolled, VetraBiometricHelper.friendlyTierName(this, tier)))
            },
            onError = { msg -> postSettingsError(msg) },
        )
    }

    private fun openSystemAutofillSettings() {
        val afm = getSystemService(AutofillManager::class.java)
        if (afm != null && afm.hasEnabledAutofillServices()) {
            postSettingsStatus(getString(R.string.settings_feedback_autofill_active))
            return
        }
        vetraApp.suppressNextBackgroundLockOnce()
        val requestIntent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
            data = Uri.parse("package:$packageName")
        }
        val launched = runCatching {
            if (requestIntent.resolveActivity(packageManager) != null) {
                startActivity(requestIntent)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (!launched) {
            val fallbackLaunched = runCatching {
                startActivity(Intent(Settings.ACTION_SETTINGS))
                true
            }.getOrDefault(false)
            if (!fallbackLaunched) {
                vetraApp.clearBackgroundLockSuppression()
                postSettingsError(getString(R.string.settings_feedback_system_settings_failed))
            }
        }
    }

    private fun openSystemCredentialProviderSettings() {
        vetraApp.suppressNextBackgroundLockOnce()
        val intents = listOf(
            Intent(Settings.ACTION_CREDENTIAL_PROVIDER).apply { data = Uri.parse("package:$packageName") },
            Intent(Settings.ACTION_CREDENTIAL_PROVIDER),
            Intent(Settings.ACTION_SETTINGS),
        )
        val launched = intents.any { intent ->
            runCatching {
                if (intent.resolveActivity(packageManager) != null) {
                    startActivity(intent)
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
        }
        if (!launched) {
            vetraApp.clearBackgroundLockSuppression()
            postSettingsError(getString(R.string.settings_feedback_system_settings_failed))
        }
    }

    private fun handleSwitchRecentVault(vaultId: String) {
        lifecycleScope.launch {
            controller.switchToRecentVault(vaultId)
                .onSuccess {
                    prefsState.value = controller.prefsStore.read()
                    docLaunchers.clearSelectedKeyfile(clearPersisted = false)
                    unlockErrorState.value = null
                    biometricRefreshNonce.intValue += 1
                }
                .onFailure { err -> postSettingsError(err.message) }
        }
    }
}
