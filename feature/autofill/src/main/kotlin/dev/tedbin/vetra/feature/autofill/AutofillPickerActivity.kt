package dev.tedbin.vetra.feature.autofill

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.FragmentActivity
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.session.ScreenRecordingGuard
import dev.tedbin.vetra.core.session.VetraPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lightweight modal unlock & manual picker for Autofill authentication datasets.
 * Zero Haze/LiquidGlass (preserves `< 150ms` cold frame), synchronized with dark/AMOLED theme,
 * protected with `FLAG_SECURE`, `IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`, and Class 3 Biometrics.
 */
class AutofillPickerActivity : FragmentActivity() {

    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val screenRecordingGuard by lazy { ScreenRecordingGuard(windowManager, mainExecutor) }
    private val isBusy = mutableStateOf(false)
    private val errorMessage = mutableStateOf<String?>(null)
    private val isUnlocked = mutableStateOf(false)
    private val searchQuery = mutableStateOf("")
    private val manualEntries = mutableStateOf<List<EntrySummary>>(emptyList())

    private var targetPackage: String? = null
    private var targetWebDomain: String? = null
    private var usernameIds: List<AutofillId> = emptyList()
    private var passwordIds: List<AutofillId> = emptyList()
    private var otpIds: List<AutofillId> = emptyList()
    private var screenCaptureProtectionEnabled: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = VetraPreferencesStore(this).read()
        screenCaptureProtectionEnabled = prefs.screenCaptureProtectionEnabled
        if (screenCaptureProtectionEnabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

        targetPackage = intent.getStringExtra(EXTRA_PACKAGE_NAME)
        targetWebDomain = intent.getStringExtra(EXTRA_WEB_DOMAIN)
        usernameIds = intent.getParcelableArrayListExtra(EXTRA_USERNAME_IDS, AutofillId::class.java).orEmpty()
        passwordIds = intent.getParcelableArrayListExtra(EXTRA_PASSWORD_IDS, AutofillId::class.java).orEmpty()
        otpIds = intent.getParcelableArrayListExtra(EXTRA_OTP_IDS, AutofillId::class.java).orEmpty()

        val themeMode = runCatching { VetraThemeMode.valueOf(prefs.themeMode) }.getOrDefault(VetraThemeMode.SYSTEM)
        val palette = runCatching { VetraColorPalette.valueOf(prefs.colorPalette) }.getOrDefault(VetraColorPalette.DYNAMIC_MONET)
        val targetDomain = targetWebDomain ?: targetPackage ?: "App"
        val canUseBiometric = VetraAutofillService.hasBiometricSlotProvider?.invoke() == true &&
            VetraAutofillService.biometricUnlockProvider != null
        observeSessionLockState()

        val currentHandle = VetraAutofillService.sessionProvider?.invoke()?.session?.value?.vaultHandle
        if (currentHandle != null && !currentHandle.isLocked()) {
            isUnlocked.value = true
            attemptAutoFillOrLoadPicker(prefs.autofillSubdomainMatch)
        }

        setContent {
            val isScreenRecording = screenCaptureProtectionEnabled && screenRecordingGuard.isScreenRecording.collectAsState().value
            AutofillPickerContent(
                targetDomain = targetDomain,
                isUnlocked = isUnlocked.value,
                isBusy = isBusy.value,
                canUseBiometric = canUseBiometric,
                isScreenRecording = isScreenRecording,
                errorMessage = errorMessage.value,
                searchQuery = searchQuery.value,
                entries = manualEntries.value,
                themeMode = themeMode,
                amoledBlack = prefs.amoledBlack,
                colorPalette = palette,
                onUnlockBiometric = { unlockWithBiometrics(prefs.autofillSubdomainMatch) },
                onUnlockPassword = { chars -> unlockAndFill(chars, prefs.autofillSubdomainMatch) },
                onSearchChange = { q ->
                    searchQuery.value = q
                    loadManualEntries(q)
                },
                onSelectEntry = { entry ->
                    fillWithSelectedEntry(
                        entry = entry,
                        autoCopyTotp = prefs.autofillAutoCopyTotp,
                        clipboardDelaySec = prefs.clipboardClearDelaySec,
                    )
                },
                onCancel = {
                    clearLoadedSensitiveUiState()
                    setResult(RESULT_CANCELED)
                    finish()
                },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        if (screenCaptureProtectionEnabled) screenRecordingGuard.start()
    }

    override fun onStop() {
        screenRecordingGuard.stop()
        clearLoadedSensitiveUiState()
        super.onStop()
    }

    override fun onDestroy() {
        clearLoadedSensitiveUiState()
        activityScope.cancel()
        super.onDestroy()
    }

    private fun observeSessionLockState() {
        val controller = VetraAutofillService.sessionProvider?.invoke() ?: return
        activityScope.launch {
            controller.session.collect { active ->
                val unlocked = active?.vaultHandle?.let { !it.isLocked() } == true
                if (!unlocked) {
                    isUnlocked.value = false
                    clearLoadedSensitiveUiState()
                }
            }
        }
    }

    private fun clearLoadedSensitiveUiState() {
        manualEntries.value = emptyList()
        searchQuery.value = ""
    }

    private fun unlockWithBiometrics(allowSubdomains: Boolean) {
        val bio = VetraAutofillService.biometricUnlockProvider ?: return
        isBusy.value = true
        errorMessage.value = null
        bio(
            this,
            {
                isBusy.value = false
                isUnlocked.value = true
                attemptAutoFillOrLoadPicker(allowSubdomains)
            },
            { msg ->
                isBusy.value = false
                errorMessage.value = msg.ifBlank { null }
            },
        )
    }

    private fun unlockAndFill(passwordChars: CharArray, allowSubdomains: Boolean) {
        val unlocker = VetraAutofillService.unlockWithPasswordProvider
        if (unlocker == null) {
            passwordChars.fill('\u0000')
            errorMessage.value = getString(R.string.autofill_picker_not_ready)
            return
        }
        isBusy.value = true
        errorMessage.value = null
        activityScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { unlocker(passwordChars) }
            } finally {
                passwordChars.fill('\u0000')
            }
            isBusy.value = false
            result.onSuccess {
                isUnlocked.value = true
                attemptAutoFillOrLoadPicker(allowSubdomains)
            }.onFailure { err ->
                errorMessage.value = err.message ?: getString(R.string.autofill_picker_invalid_pw)
            }
        }
    }

    private fun attemptAutoFillOrLoadPicker(allowSubdomains: Boolean) {
        val handle = VetraAutofillService.sessionProvider?.invoke()?.session?.value?.vaultHandle ?: return
        if (handle.isLocked()) return
        val form = ParsedAutofillForm(
            packageName = targetPackage,
            webDomain = targetWebDomain,
            webScheme = if (targetWebDomain != null) "https" else null,
            usernameIds = usernameIds,
            passwordIds = passwordIds,
            otpIds = otpIds,
        )
        isBusy.value = true
        activityScope.launch {
            val fillResponse = withContext(Dispatchers.IO) {
                VetraAutofillService.buildFillResponseForUnlockedVault(
                    context = this@AutofillPickerActivity,
                    form = form,
                    handle = handle,
                    trustedWebDomain = targetWebDomain,
                    allowSubdomains = allowSubdomains,
                )
            }
            if (fillResponse != null) {
                clearLoadedSensitiveUiState()
                val resultIntent = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, fillResponse)
                setResult(RESULT_OK, resultIntent)
                finish()
                return@launch
            }
            isBusy.value = false
            loadManualEntries(searchQuery.value)
        }
    }

    private fun loadManualEntries(query: String) {
        val handle = VetraAutofillService.sessionProvider?.invoke()?.session?.value?.vaultHandle ?: return
        if (handle.isLocked()) return
        activityScope.launch {
            manualEntries.value = withContext(Dispatchers.IO) {
                runCatching {
                    handle.listEntries(query = query.takeIf { it.isNotBlank() }).take(20)
                }.getOrDefault(emptyList())
            }
        }
    }

    private fun fillWithSelectedEntry(
        entry: EntrySummary,
        autoCopyTotp: Boolean,
        clipboardDelaySec: Int,
    ) {
        val handle = VetraAutofillService.sessionProvider?.invoke()?.session?.value?.vaultHandle ?: return
        if (handle.isLocked()) return
        isBusy.value = true
        activityScope.launch {
            val dataset = withContext(Dispatchers.IO) {
                if (otpIds.isEmpty()) {
                    val otpResult = AutofillOtpHelper.resolveAutofillOtp(handle, entry)
                    if (otpResult != null) {
                        if (autoCopyTotp) {
                            AutofillTotpPromptController.copySensitiveOtpToClipboard(
                                context = this@AutofillPickerActivity,
                                code = otpResult.code,
                                clearDelaySec = clipboardDelaySec,
                            )
                        }
                        AutofillTotpPromptController.showPostAutofillPrompt(
                            context = this@AutofillPickerActivity,
                            entryTitle = entry.title,
                            otp = otpResult,
                            clipboardDelaySec = clipboardDelaySec,
                        )
                    }
                }
                VetraAutofillService.buildEntryDataset(
                    context = this@AutofillPickerActivity,
                    usernameIds = usernameIds,
                    passwordIds = passwordIds,
                    otpIds = otpIds,
                    handle = handle,
                    entry = entry,
                )
            }
            isBusy.value = false
            if (dataset != null) {
                clearLoadedSensitiveUiState()
                val resultIntent = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset)
                setResult(RESULT_OK, resultIntent)
                finish()
            } else {
                errorMessage.value = getString(R.string.autofill_picker_no_fields)
            }
        }
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "vetra.autofill.extra.PACKAGE_NAME"
        const val EXTRA_WEB_DOMAIN = "vetra.autofill.extra.WEB_DOMAIN"
        const val EXTRA_USERNAME_IDS = "vetra.autofill.extra.USERNAME_IDS"
        const val EXTRA_PASSWORD_IDS = "vetra.autofill.extra.PASSWORD_IDS"
        const val EXTRA_OTP_IDS = "vetra.autofill.extra.OTP_IDS"
    }
}
