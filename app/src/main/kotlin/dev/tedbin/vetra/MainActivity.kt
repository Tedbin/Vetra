package dev.tedbin.vetra

import android.app.LocaleManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.provider.Settings
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.view.View
import android.view.autofill.AutofillManager
import androidx.activity.SystemBarStyle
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
import dev.tedbin.vetra.core.designsystem.VetraCatppuccinFlavor
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.VetraSeedColor
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.VetraUiScale
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.BiometricCompositeKeyStore
import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.core.session.KeyfileRecoveryReason
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.ScreenRecordingGuard
import dev.tedbin.vetra.core.session.SensitiveClipboardManager
import dev.tedbin.vetra.core.session.TemporaryScreenshotAllowance
import dev.tedbin.vetra.core.session.TemporaryScreenshotHost
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.core.session.WindowPrivacyGuard
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Inject
class MainActivity(
    private val sessionController: VaultSessionController,
    private val diagnosticLog: SanitizedDiagnosticLog,
) : FragmentActivity(), TemporaryScreenshotHost {

    private lateinit var vetraApp: VetraApplication
    private lateinit var controller: VetraVaultController
    private lateinit var clipboardManager: SensitiveClipboardManager
    private lateinit var screenRecordingGuard: ScreenRecordingGuard
    private val tempScreenshotAllowance = TemporaryScreenshotAllowance()
    private var tempScreenshotRestoreJob: Job? = null

    private val prefsState = mutableStateOf(VetraSecurityPreferences())
    private val isUnlockingState = mutableStateOf(false)
    private val unlockErrorState = mutableStateOf<String?>(null)
    private val biometricInvalidatedState = mutableStateOf(false)
    private val keyfileNeedsReselectState = mutableStateOf(false)
    private val settingsStatusState = mutableStateOf<String?>(null)
    private val settingsErrorState = mutableStateOf<String?>(null)
    private val settingsFeedbackNonce = mutableIntStateOf(0)
    private val biometricRefreshNonce = mutableIntStateOf(0)
    private var highMemoryAcknowledged: Boolean = false

    private val docLaunchers = VetraDocumentLaunchers(
        activity = this,
        vetraAppProvider = { vetraApp },
        controllerProvider = { controller },
        onPrefsUpdated = { refreshPrefs() },
        onResetHighMemoryAck = { highMemoryAcknowledged = false },
        onUnlockBusyChanged = { isUnlockingState.value = it },
        onUnlockError = { err ->
            unlockErrorState.value = err
            if (err != null && (err.contains("keyfile", ignoreCase = true) ||
                    BiometricCompositeKeyStore.diagnoseKeyfileError(IllegalStateException(err)) != KeyfileRecoveryReason.NONE)
            ) keyfileNeedsReselectState.value = true
        },
        onSettingsStatus = { msg -> postSettingsStatus(msg) },
        onSettingsError = { err -> postSettingsError(err) },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        configureEdgeToEdgeSystemBars()
        disableSystemAutofillForHostUi()

        vetraApp = application as VetraApplication
        controller = vetraApp.vaultController
        refreshPrefs()
        controller.syncCoordinator.setImmediateFlushMode(prefsState.value.immediateFlushEnabled)
        controller.recordActiveVaultInRecent()
        docLaunchers.restorePersistedKeyfileIfBound()
        clipboardManager = SensitiveClipboardManager(
            context = applicationContext,
            backgroundClearScheduler = { delayMs -> ClipboardAutoClearWorker.schedule(applicationContext, delayMs) },
            backgroundClearCanceller = { ClipboardAutoClearWorker.cancel(applicationContext) },
        )
        screenRecordingGuard = ScreenRecordingGuard(windowManager, mainExecutor)
        applyScreenCaptureProtection(prefsState.value.screenCaptureProtectionEnabled, updateGuard = false)
        diagnosticLog.record(DiagnosticCategory.LIFECYCLE, "MainActivity created")

        val m5Callbacks = createVetraM5Callbacks(controller, ::refreshPrefs, ::applyAppLanguage)

        setContent {
            val isScreenRecording by screenRecordingGuard.isScreenRecording.collectAsState()
            val prefs = prefsState.value
            val effectiveScreenRecording = WindowPrivacyGuard.shouldProtectScreen(
                prefs.screenCaptureProtectionEnabled,
                tempScreenshotAllowance.isAllowedNow(),
            ) && isScreenRecording

            VetraTheme(
                themeMode = VetraThemeMode.fromStored(prefs.themeMode),
                amoledBlack = prefs.amoledBlack,
                colorPalette = VetraColorPalette.fromStored(prefs.colorPalette),
                glassEnabled = prefs.glassEffectEnabled,
                seedColor = VetraSeedColor.fromStored(prefs.seedColorName),
                catppuccinFlavor = VetraCatppuccinFlavor.fromStored(prefs.catppuccinFlavorName),
                uiScale = VetraUiScale.fromStored("${prefs.uiScalePercent}%"),
                hapticsLevel = VetraHapticsLevel.fromStored(prefs.hapticsLevelName),
                reduceMotion = prefs.reduceMotionEnabled,
                solidHighContrastMode = prefs.solidHighContrastMode,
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
                    m5Callbacks = m5Callbacks,
                    isUnlocking = isUnlockingState.value,
                    unlockError = unlockErrorState.value,
                    biometricInvalidated = biometricInvalidatedState.value,
                    keyfileNeedsReselect = keyfileNeedsReselectState.value,
                    onUnlockWithPassword = ::handleUnlockWithPassword,
                    onUnlockWithBiometric = ::handleUnlockWithBiometric,
                    onCreateNewVault = ::handleCreateNewVault,
                    onPickKeyfile = { keyfileNeedsReselectState.value = false; docLaunchers.launchPickKeyfile() },
                    onClearKeyfile = { keyfileNeedsReselectState.value = false; docLaunchers.clearSelectedKeyfile(clearPersisted = true) },
                    onPickExternalKdbx = { docLaunchers.launchPickExternalKdbx() },
                    onSelectRecentVault = ::handleSwitchRecentVault,
                    onLockVault = { vetraApp.lockVaultProcessWide("User locked vault") },
                    onCopySensitive = { label, secret -> clipboardManager.copySensitive(label, secret, prefsState.value.clipboardClearDelaySec * 1000L) },
                    onEnrollBiometric = ::handleEnrollBiometric,
                    onDisableBiometric = ::handleDisableBiometric,
                    onRekeyMasterPassword = ::handleRekey,
                    onScreenCaptureProtectionChanged = { enabled ->
                        if (enabled) revokeTemporaryScreenshotAllowance()
                        controller.prefsStore.updateScreenCaptureProtectionEnabled(enabled)
                        refreshPrefs()
                        applyScreenCaptureProtection(enabled, updateGuard = true)
                    },
                    onClipboardDelayChanged = { controller.prefsStore.updateClipboardClearDelaySec(it); refreshPrefs() },
                    onAutoLockTimeoutChanged = { controller.prefsStore.updateAutoLockBackgroundTimeoutSec(it); refreshPrefs() },
                    onAutofillSubdomainMatchChanged = { controller.prefsStore.updateAutofillRules(subdomainMatch = it); refreshPrefs() },
                    onAutofillAutoCopyTotpChanged = { controller.prefsStore.updateAutofillRules(autoCopyTotp = it); refreshPrefs() },
                    onAddExcludedAutofillPackage = { pkg ->
                        controller.prefsStore.updateAutofillRules(excludedPackages = prefsState.value.autofillExcludedPackages + pkg)
                        refreshPrefs()
                        postSettingsStatus(getString(R.string.settings_feedback_excluded_added, pkg))
                    },
                    onRemoveExcludedAutofillPackage = { controller.prefsStore.updateAutofillRules(excludedPackages = prefsState.value.autofillExcludedPackages - it); refreshPrefs() },
                    onOpenAutofillSettings = ::openSystemAutofillSettings,
                    onOpenCredentialProviderSettings = ::openSystemCredentialProviderSettings,
                    onImportCsv = { fmt -> docLaunchers.launchImportCsv(fmt) },
                    onExportStandardKdbx = { docLaunchers.launchExportStandardKdbx() },
                    onExportLocalSnapshot = { docLaunchers.launchExportLocalSnapshot() },
                    onExportDiagnosticLog = { docLaunchers.launchExportDiagnostics() },
                    onAddAttachment = { uuid -> docLaunchers.launchAddAttachment(uuid) },
                    onPreviewAttachment = { uuid, name ->
                        lifecycleScope.launch {
                            controller.issueAttachmentPreviewIntent(uuid, name).onSuccess { viewIntent ->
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

    private fun configureEdgeToEdgeSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
    }

    private fun disableSystemAutofillForHostUi() {
        window?.decorView?.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        findViewById<View?>(android.R.id.content)?.importantForAutofill =
            View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }

    private fun refreshPrefs() { prefsState.value = controller.prefsStore.read() }

    override fun allowTemporaryScreenshot(durationMs: Long) {
        tempScreenshotAllowance.allowTemporarily(durationMs)
        applyScreenCaptureProtection(prefsState.value.screenCaptureProtectionEnabled, updateGuard = true)
        tempScreenshotRestoreJob?.cancel()
        tempScreenshotRestoreJob = lifecycleScope.launch {
            delay(durationMs.coerceAtLeast(1_000L))
            revokeTemporaryScreenshotAllowance()
            applyScreenCaptureProtection(prefsState.value.screenCaptureProtectionEnabled, updateGuard = true)
        }
    }

    override fun temporaryScreenshotRemainingMs(): Long = tempScreenshotAllowance.remainingMs()

    private fun revokeTemporaryScreenshotAllowance() {
        tempScreenshotRestoreJob?.cancel()
        tempScreenshotRestoreJob = null
        tempScreenshotAllowance.revoke()
    }

    override fun onStart() {
        super.onStart()
        vetraApp.cancelBackgroundAutoLock()
        applyScreenCaptureProtection(prefsState.value.screenCaptureProtectionEnabled, updateGuard = true)
    }

    override fun onResume() {
        super.onResume()
        disableSystemAutofillForHostUi()
        biometricRefreshNonce.intValue += 1
    }

    override fun onStop() {
        revokeTemporaryScreenshotAllowance()
        WindowPrivacyGuard.applyToActivity(this, prefsState.value.screenCaptureProtectionEnabled)
        screenRecordingGuard.stop()
        clipboardManager.onAppBackgrounded()
        if (!isChangingConfigurations) vetraApp.scheduleBackgroundAutoLock(prefsState.value.autoLockBackgroundTimeoutSec)
        super.onStop()
    }

    override fun onDestroy() {
        tempScreenshotRestoreJob?.cancel()
        docLaunchers.close()
        clipboardManager.close()
        super.onDestroy()
    }

    private fun applyScreenCaptureProtection(enabled: Boolean, updateGuard: Boolean) {
        val protectScreen = WindowPrivacyGuard.shouldProtectScreen(enabled, tempScreenshotAllowance.isAllowedNow())
        WindowPrivacyGuard.applyToActivity(this, protectScreen)
        if (updateGuard) {
            if (protectScreen) screenRecordingGuard.start() else screenRecordingGuard.stop()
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
        controller.prefsStore.updateDisplayAndMotion(appLocaleTag = languageTag)
        refreshPrefs()
        getSystemService(LocaleManager::class.java)?.applicationLocales =
            if (languageTag.isBlank()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(languageTag)
    }

    private fun handleCreateNewVault(name: String, chars: CharArray, preset: KdfPreset) {
        lifecycleScope.launch {
            isUnlockingState.value = true
            unlockErrorState.value = null
            controller.createNewVault(name, chars, docLaunchers.selectedKeyfileBytes, preset)
                .onSuccess { refreshPrefs(); docLaunchers.clearSelectedKeyfile() }
                .onFailure { err -> unlockErrorState.value = err.message ?: getString(R.string.error_create_vault_failed) }
            isUnlockingState.value = false
        }
    }

    private fun handleDisableBiometric() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { controller.biometricKeyStore.clearSlot(prefsState.value.activeVaultId) }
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
                UnlockOutcome.Success -> { highMemoryAcknowledged = false; keyfileNeedsReselectState.value = false; docLaunchers.clearSelectedKeyfile() }
                is UnlockOutcome.HighMemoryWarning -> { highMemoryAcknowledged = true; unlockErrorState.value = getString(R.string.error_high_memory_retry, outcome.reason) }
                is UnlockOutcome.Failure -> {
                    unlockErrorState.value = outcome.message
                    if (BiometricCompositeKeyStore.diagnoseKeyfileError(IllegalStateException(outcome.message)) != KeyfileRecoveryReason.NONE) {
                        keyfileNeedsReselectState.value = true
                    }
                }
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
                    controller.unlockWithBiometricCipher(cipher).onFailure { err ->
                        if (err is KeyPermanentlyInvalidatedException) biometricInvalidatedState.value = true
                        unlockErrorState.value = VetraBiometricHelper.friendlyErrorMessage(this@MainActivity, err)
                    }
                    isUnlockingState.value = false
                }
            },
            onError = { msg ->
                if (msg == getString(R.string.biometric_err_invalidated)) { biometricInvalidatedState.value = true; biometricRefreshNonce.intValue += 1 }
                unlockErrorState.value = msg
            },
        )
    }

    private fun handleEnrollBiometric() {
        val capability = VetraBiometricHelper.inspectDeviceCapability(this)
        if (!capability.hardwareAvailable) { postSettingsError(capability.unavailableReason ?: getString(R.string.biometric_err_hardware_unavailable)); return }
        if (!capability.systemEnrolled) {
            vetraApp.suppressNextBackgroundLockOnce()
            val enrollIntent = Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BiometricManager.Authenticators.BIOMETRIC_STRONG)
            }
            val launched = listOf(enrollIntent, Intent(Settings.ACTION_SECURITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))
                .any { runCatching { startActivity(it); true }.getOrDefault(false) }
            if (launched) postSettingsStatus(getString(R.string.settings_feedback_biometric_enroll_system))
            else { vetraApp.clearBackgroundLockSuppression(); postSettingsError(getString(R.string.settings_feedback_system_settings_failed)) }
            return
        }
        val handle = sessionController.session.value?.vaultHandle ?: return
        VetraBiometricHelper.enrollBiometric(
            activity = this,
            vaultId = prefsState.value.activeVaultId,
            keyStore = controller.biometricKeyStore,
            handle = handle,
            onSuccess = { tier ->
                biometricInvalidatedState.value = false; biometricRefreshNonce.intValue += 1
                postSettingsStatus(getString(R.string.settings_feedback_biometric_enrolled, VetraBiometricHelper.friendlyTierName(this, tier)))
            },
            onError = { msg -> postSettingsError(msg) },
        )
    }

    private fun openSystemAutofillSettings() {
        val afm = getSystemService(AutofillManager::class.java)
        if (afm != null && afm.hasEnabledAutofillServices()) { postSettingsStatus(getString(R.string.settings_feedback_autofill_active)); return }
        vetraApp.suppressNextBackgroundLockOnce()
        val requestIntent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply { data = Uri.parse("package:$packageName") }
        val launched = runCatching { if (requestIntent.resolveActivity(packageManager) != null) { startActivity(requestIntent); true } else false }.getOrDefault(false)
        if (!launched) {
            val fallback = runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)); true }.getOrDefault(false)
            if (!fallback) { vetraApp.clearBackgroundLockSuppression(); postSettingsError(getString(R.string.settings_feedback_system_settings_failed)) }
        }
    }

    private fun openSystemCredentialProviderSettings() {
        vetraApp.suppressNextBackgroundLockOnce()
        val intents = listOf(
            Intent(Settings.ACTION_CREDENTIAL_PROVIDER).apply { data = Uri.parse("package:$packageName") },
            Intent(Settings.ACTION_CREDENTIAL_PROVIDER),
            Intent(Settings.ACTION_SETTINGS),
        )
        val launched = intents.any { intent -> runCatching { if (intent.resolveActivity(packageManager) != null) { startActivity(intent); true } else false }.getOrDefault(false) }
        if (!launched) { vetraApp.clearBackgroundLockSuppression(); postSettingsError(getString(R.string.settings_feedback_system_settings_failed)) }
    }

    private fun handleSwitchRecentVault(vaultId: String) {
        lifecycleScope.launch {
            controller.switchToRecentVault(vaultId)
                .onSuccess {
                    refreshPrefs()
                    docLaunchers.clearSelectedKeyfile(clearPersisted = false)
                    unlockErrorState.value = null
                    biometricRefreshNonce.intValue += 1
                }
                .onFailure { err -> postSettingsError(err.message) }
        }
    }
}
