package dev.tedbin.vetra.feature.autofill

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.session.ScreenRecordingGuard
import dev.tedbin.vetra.core.session.VetraPreferencesStore
import dev.tedbin.vetra.core.session.toZeroizableCharArray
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
            // Non-saveable TextFieldState so master password never enters Android SavedState.
            val isScreenRecording = screenCaptureProtectionEnabled && screenRecordingGuard.isScreenRecording.collectAsState().value
            val passwordState = remember { TextFieldState() }
            DisposableEffect(Unit) {
                onDispose { passwordState.clearText() }
            }
            VetraTheme(
                themeMode = themeMode,
                amoledBlack = prefs.amoledBlack,
                colorPalette = palette,
                glassEnabled = false,
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.autofill_picker_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = if (!isUnlocked.value) {
                                stringResource(R.string.autofill_picker_unlock_prompt, targetDomain)
                            } else {
                                stringResource(R.string.autofill_picker_select_prompt, targetDomain)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )

                        errorMessage.value?.let { err ->
                            Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }

                        if (!isUnlocked.value) {
                            if (canUseBiometric) {
                                Button(
                                    enabled = !isBusy.value,
                                    onClick = { unlockWithBiometrics(prefs.autofillSubdomainMatch) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(R.string.autofill_picker_biometric_btn))
                                }
                            }
                            VetraSecurePasswordField(
                                state = passwordState,
                                label = stringResource(R.string.autofill_picker_master_password),
                                enabled = !isBusy.value,
                                isScreenRecordingActive = isScreenRecording,
                                revealLabel = stringResource(R.string.autofill_picker_reveal_password),
                                hideLabel = stringResource(R.string.autofill_picker_hide_password),
                            )
                            Button(
                                enabled = !isBusy.value,
                                onClick = {
                                    val chars = passwordState.text.toZeroizableCharArray()
                                    passwordState.clearText()
                                    unlockAndFill(chars, prefs.autofillSubdomainMatch)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    stringResource(
                                        if (isBusy.value) R.string.autofill_picker_unlocking else R.string.autofill_picker_unlock_btn,
                                    ),
                                )
                            }
                        } else {
                            OutlinedTextField(
                                value = searchQuery.value,
                                onValueChange = { q ->
                                    searchQuery.value = q
                                    loadManualEntries(q)
                                },
                                label = { Text(stringResource(R.string.autofill_picker_search)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            LazyColumn(
                                modifier = Modifier.weight(1f, fill = false),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(manualEntries.value, key = { it.uuid }) { entry ->
                                    Card(
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            fillWithSelectedEntry(
                                                entry = entry,
                                                autoCopyTotp = prefs.autofillAutoCopyTotp,
                                                clipboardDelaySec = prefs.clipboardClearDelaySec,
                                            )
                                        },
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        ),
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(entry.title, style = MaterialTheme.typography.titleSmall)
                                            if (entry.subtitle.isNotBlank()) {
                                                Text(
                                                    entry.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            enabled = !isBusy.value,
                            onClick = {
                                clearLoadedSensitiveUiState()
                                setResult(RESULT_CANCELED)
                                finish()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.autofill_picker_cancel))
                        }
                    }
                }
            }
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
