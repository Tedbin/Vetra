package dev.tedbin.vetra.feature.passkey

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.nfc.Tag
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.PendingIntentHandler
import androidx.credentials.provider.ProviderCreateCredentialRequest
import androidx.credentials.provider.ProviderGetCredentialRequest
import dev.tedbin.vetra.core.dalverifier.DalVerifier
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.session.ScreenRecordingGuard
import dev.tedbin.vetra.core.session.VetraPreferencesStore
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Arrays

/**
 * Modal host for Android Credential Manager Passkey assertions, registrations,
 * inline unlock, and real NFC / USB-C FIDO2 CTAP2 hardware keys (zero Haze).
 */
class CredentialHardwareHostActivity : ComponentActivity() {

    private var nfcAdapter: NfcAdapter? = null
    private var screenCaptureProtectionEnabled: Boolean = true
    private val originResolver by lazy { PasskeyOriginResolver(DalVerifier()) }
    private val screenRecordingGuard by lazy { ScreenRecordingGuard(windowManager, mainExecutor) }
    private val statusText = mutableStateOf("")
    private val errorText = mutableStateOf<String?>(null)
    private val isBusy = mutableStateOf(false)
    private val isUnlockedState = mutableStateOf(false)
    private val hardwarePinState = TextFieldState()

    private var mode: String = MODE_ASSERT
    private var entryUuid: String? = null
    private var credentialIdB64Url: String? = null
    private var rpId: String? = null
    private var userVerifiedThisSession: Boolean = false
    private var providerGetReq: ProviderGetCredentialRequest? = null
    private var providerCreateReq: ProviderCreateCredentialRequest? = null
    private var beginGetReq: BeginGetCredentialRequest? = null

    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_USB_PERMISSION) return
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            if (!granted || device == null) {
                statusText.value = getString(R.string.passkey_host_status_usb_denied)
                return
            }
            executeHardwareFidoFlow(usbDevice = device, nfcTag = null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        screenCaptureProtectionEnabled = prefs.screenCaptureProtectionEnabled
        if (screenCaptureProtectionEnabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        nfcAdapter = getSystemService(NfcManager::class.java)?.defaultAdapter
        statusText.value = getString(R.string.passkey_host_status_ready)

        val prefs = VetraPreferencesStore(this).read()
        val themeMode = runCatching { VetraThemeMode.valueOf(prefs.themeMode) }.getOrDefault(VetraThemeMode.SYSTEM)
        val palette = runCatching { VetraColorPalette.valueOf(prefs.colorPalette) }.getOrDefault(VetraColorPalette.DYNAMIC_MONET)

        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_ASSERT
        entryUuid = intent.getStringExtra(EXTRA_ENTRY_UUID)
        credentialIdB64Url = intent.getStringExtra(EXTRA_CREDENTIAL_ID)
        rpId = intent.getStringExtra(EXTRA_RP_ID)
        providerGetReq = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
        providerCreateReq = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
        beginGetReq = PendingIntentHandler.retrieveBeginGetCredentialRequest(intent)
        userVerifiedThisSession =
            providerGetReq?.biometricPromptResult?.isSuccessful == true ||
                providerCreateReq?.biometricPromptResult?.isSuccessful == true
        refreshUnlockedState()

        registerReceiver(usbPermissionReceiver, IntentFilter(ACTION_USB_PERMISSION), Context.RECEIVER_NOT_EXPORTED)

        if (userVerifiedThisSession && isUnlockedState.value) {
            if (mode == MODE_ASSERT && providerGetReq != null && entryUuid != null) {
                performSoftwarePasskeyAssertion()
            } else if (mode == MODE_CREATE && providerCreateReq != null) {
                performSoftwarePasskeyRegistration()
            }
        }

        setContent {
            CredentialHardwareHostContent(
                mode = mode,
                rpId = rpId,
                statusText = statusText.value,
                errorText = errorText.value,
                isBusy = isBusy.value,
                isUnlocked = isUnlockedState.value,
                isScreenRecordingActive = screenCaptureProtectionEnabled && screenRecordingGuard.isScreenRecording.collectAsState().value,
                themeMode = themeMode,
                amoledBlack = prefs.amoledBlack,
                colorPalette = palette,
                hardwarePinState = hardwarePinState,
                onUnlockWithPassword = { chars -> unlockVaultInPlace(chars) },
                onSavePasskey = { performSoftwarePasskeyRegistration() },
                onSignPasskey = { performSoftwarePasskeyAssertion() },
                onContinueUnlocked = { finishUnlockActionWithCredentials() },
                onUseHardwareKey = { requestFirstUsbFidoPermission() },
                onCancel = { cancelAndFinish() },
            )
        }
    }

    override fun onDestroy() {
        hardwarePinState.clearText()
        activityScope.cancel()
        runCatching { unregisterReceiver(usbPermissionReceiver) }
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        if (screenCaptureProtectionEnabled) screenRecordingGuard.start()
    }

    override fun onStop() {
        screenRecordingGuard.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        val adapter = nfcAdapter ?: return
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        adapter.enableReaderMode(
            this,
            { tag -> executeHardwareFidoFlow(usbDevice = null, nfcTag = tag) },
            flags,
            null,
        )
    }

    override fun onPause() {
        runCatching { nfcAdapter?.disableReaderMode(this) }
        super.onPause()
    }

    private fun refreshUnlockedState() {
        val handle = VetraCredentialProviderService.sessionProvider?.invoke()?.session?.value?.vaultHandle
        isUnlockedState.value = handle != null && !handle.isLocked()
    }

    private fun unlockVaultInPlace(passwordChars: CharArray) {
        val unlocker = VetraCredentialProviderService.unlockWithPasswordProvider
        if (unlocker == null) {
            passwordChars.fill('\u0000')
            errorText.value = "Vault unlock handler is not initialized"
            return
        }
        isBusy.value = true
        errorText.value = null
        activityScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { unlocker(passwordChars) }
            } finally {
                passwordChars.fill('\u0000')
            }
            isBusy.value = false
            result.onSuccess {
                userVerifiedThisSession = true
                refreshUnlockedState()
                statusText.value = getString(R.string.passkey_host_status_unlocked)
                when {
                    mode == MODE_CREATE && providerCreateReq != null -> performSoftwarePasskeyRegistration()
                    mode == MODE_ASSERT && providerGetReq != null && entryUuid != null -> performSoftwarePasskeyAssertion()
                    mode == MODE_UNLOCK -> finishUnlockActionWithCredentials()
                }
            }.onFailure { err ->
                errorText.value = err.message ?: "Invalid master password"
            }
        }
    }

    private suspend fun verifyCallerOrigin(callingAppInfo: CallingAppInfo, requestedRpId: String): ResolvedPasskeyOrigin {
        val certSha256 = VetraCredentialProviderService.extractPrimaryCertSha256(callingAppInfo)
            ?: return ResolvedPasskeyOrigin.Rejected("Unable to verify caller certificate")
        val privilegedOrigin = VetraCredentialProviderService.resolvePrivilegedOrigin(callingAppInfo)
        return originResolver.resolve(
            rpId = requestedRpId,
            callingPackageName = callingAppInfo.packageName,
            signingCertSha256Bytes = certSha256,
            privilegedOrigin = privilegedOrigin,
        )
    }

    private fun executeHardwareFidoFlow(usbDevice: UsbDevice?, nfcTag: Tag?) {
        activityScope.launch(Dispatchers.Main.immediate) {
            if (isBusy.value) return@launch
            val pinChars = if (hardwarePinState.text.isNotEmpty()) {
                hardwarePinState.text.toZeroizableCharArray().also { hardwarePinState.clearText() }
            } else {
                null
            }
            isBusy.value = true
            errorText.value = null
            statusText.value = getString(R.string.passkey_host_status_communicating_hw)
            try {
                val outcome = withContext(Dispatchers.IO) {
                    HardwareFidoProbe.runHardwareRequest(
                        context = this@CredentialHardwareHostActivity,
                        mode = mode,
                        usbDevice = usbDevice,
                        nfcTag = nfcTag,
                        providerCreateReq = providerCreateReq,
                        providerGetReq = providerGetReq,
                        fallbackCredentialIdB64Url = credentialIdB64Url,
                        pinChars = pinChars,
                        verifyOrigin = ::verifyCallerOrigin,
                    )
                }
                when (outcome) {
                    is HardwareFidoOutcome.CreateResponse -> finishWithCreateResponse(outcome.responseJson)
                    is HardwareFidoOutcome.GetResponse -> finishWithGetResponse(outcome.responseJson)
                    is HardwareFidoOutcome.ProbeInfo -> statusText.value = outcome.summary
                }
            } catch (t: Throwable) {
                errorText.value = t.message ?: "Hardware FIDO2 operation failed"
                statusText.value = getString(R.string.passkey_host_status_hw_error)
            } finally {
                if (pinChars != null) Arrays.fill(pinChars, '\u0000')
                isBusy.value = false
            }
        }
    }

    private fun performSoftwarePasskeyAssertion() {
        val handle = VetraCredentialProviderService.sessionProvider?.invoke()?.session?.value?.vaultHandle
        val targetEntryUuid = entryUuid
        val req = providerGetReq
        val option = req?.credentialOptions?.filterIsInstance<GetPublicKeyCredentialOption>()?.firstOrNull()
        val credId = credentialIdB64Url
        if (handle == null || handle.isLocked() || targetEntryUuid == null || req == null || option == null || credId == null) {
            failGetCredential("Passkey assertion context unavailable")
            return
        }
        isBusy.value = true
        statusText.value = getString(R.string.passkey_host_status_signing)
        val uvFlag = userVerifiedThisSession
        activityScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    SoftwarePasskeyExecutor.executeAssertion(
                        handle = handle,
                        targetEntryUuid = targetEntryUuid,
                        req = req,
                        option = option,
                        credentialIdB64Url = credId,
                        expectedRpId = rpId,
                        userVerified = uvFlag,
                        verifyOrigin = ::verifyCallerOrigin,
                    )
                }
            }
            isBusy.value = false
            result.onSuccess(::finishWithGetResponse)
                .onFailure { err -> failGetCredential(err.message ?: "Passkey assertion failed") }
        }
    }

    private fun performSoftwarePasskeyRegistration() {
        val handle = VetraCredentialProviderService.sessionProvider?.invoke()?.session?.value?.vaultHandle
        val req = providerCreateReq
        val createReq = req?.callingRequest as? CreatePublicKeyCredentialRequest
        if (handle == null || handle.isLocked() || req == null || createReq == null) {
            failCreateCredential("Passkey registration context unavailable")
            return
        }
        isBusy.value = true
        statusText.value = getString(R.string.passkey_host_status_saving)
        val uvFlag = userVerifiedThisSession
        activityScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    SoftwarePasskeyExecutor.executeRegistration(
                        handle = handle,
                        req = req,
                        createReq = createReq,
                        expectedRpId = rpId,
                        userVerified = uvFlag,
                        verifyOrigin = ::verifyCallerOrigin,
                    )
                }
            }
            isBusy.value = false
            result.onSuccess(::finishWithCreateResponse)
                .onFailure { err -> failCreateCredential(err.message ?: "Passkey creation failed") }
        }
    }

    private fun finishUnlockActionWithCredentials() {
        val handle = VetraCredentialProviderService.sessionProvider?.invoke()?.session?.value?.vaultHandle
        val pendingBeginReq = beginGetReq
        if (handle == null || handle.isLocked() || pendingBeginReq == null) {
            cancelAndFinish()
            return
        }
        isBusy.value = true
        activityScope.launch {
            val response = withContext(Dispatchers.IO) {
                VetraCredentialProviderService.buildUnlockedBeginGetResponse(
                    context = this@CredentialHardwareHostActivity,
                    request = pendingBeginReq,
                    handle = handle,
                    originResolver = originResolver,
                )
            }
            isBusy.value = false
            if (response != null) {
                val resultIntent = Intent()
                PendingIntentHandler.setBeginGetCredentialResponse(resultIntent, response)
                setResult(RESULT_OK, resultIntent)
                finish()
            } else {
                failGetCredential("Unable to build passkey list after unlock")
            }
        }
    }

    private fun finishWithGetResponse(responseJson: String) {
        val resultIntent = Intent()
        PendingIntentHandler.setGetCredentialResponse(resultIntent, GetCredentialResponse(PublicKeyCredential(responseJson)))
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    private fun finishWithCreateResponse(responseJson: String) {
        val resultIntent = Intent()
        PendingIntentHandler.setCreateCredentialResponse(resultIntent, CreatePublicKeyCredentialResponse(responseJson))
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    private fun failGetCredential(message: String) {
        val resultIntent = Intent()
        PendingIntentHandler.setGetCredentialException(resultIntent, GetCredentialUnknownException(message))
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    private fun failCreateCredential(message: String) {
        val resultIntent = Intent()
        PendingIntentHandler.setCreateCredentialException(resultIntent, CreateCredentialUnknownException(message))
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    private fun cancelAndFinish() {
        val resultIntent = Intent()
        if (mode == MODE_CREATE) {
            PendingIntentHandler.setCreateCredentialException(resultIntent, CreateCredentialCancellationException("User cancelled"))
        } else {
            PendingIntentHandler.setGetCredentialException(resultIntent, GetCredentialCancellationException("User cancelled"))
        }
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    private fun requestFirstUsbFidoPermission() {
        val usbManager = getSystemService(UsbManager::class.java) ?: return
        val fidoDevice = usbManager.deviceList.values.firstOrNull { HardwareFidoProbe.findFidoHidInterface(it) != null }
        if (fidoDevice == null) {
            statusText.value = getString(R.string.passkey_host_status_no_usb_key)
            return
        }
        if (usbManager.hasPermission(fidoDevice)) {
            executeHardwareFidoFlow(usbDevice = fidoDevice, nfcTag = null)
        } else {
            val pi = PendingIntent.getBroadcast(
                this,
                3001,
                Intent(ACTION_USB_PERMISSION).setPackage(packageName),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            usbManager.requestPermission(fidoDevice, pi)
        }
    }

    companion object {
        const val EXTRA_MODE = "vetra.passkey.extra.MODE"
        const val EXTRA_ENTRY_UUID = "vetra.passkey.extra.ENTRY_UUID"
        const val EXTRA_CREDENTIAL_ID = "vetra.passkey.extra.CREDENTIAL_ID"
        const val EXTRA_RP_ID = "vetra.passkey.extra.RP_ID"
        const val EXTRA_VERIFIED_ORIGIN = "vetra.passkey.extra.VERIFIED_ORIGIN"
        const val MODE_ASSERT = "ASSERT"
        const val MODE_CREATE = "CREATE"
        const val MODE_UNLOCK = "UNLOCK"
        private const val ACTION_USB_PERMISSION = "dev.tedbin.vetra.USB_FIDO_PERMISSION"
    }
}
