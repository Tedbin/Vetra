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
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Modal host for Android Credential Manager Passkey assertions, registrations,
 * inline unlock, and NFC / USB-C FIDO2 hardware keys.
 */
class CredentialHardwareHostActivity : ComponentActivity() {

    private var nfcAdapter: NfcAdapter? = null
    private val originResolver by lazy { PasskeyOriginResolver(DalVerifier()) }
    private val statusText = mutableStateOf("Ready to authenticate")
    private val errorText = mutableStateOf<String?>(null)
    private val isBusy = mutableStateOf(false)
    private val isUnlockedState = mutableStateOf(false)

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
                statusText.value = "USB security key permission denied"
                return
            }
            launchUsbFidoProbe(device)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        nfcAdapter = getSystemService(NfcManager::class.java)?.defaultAdapter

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
        activityScope.cancel()
        runCatching { unregisterReceiver(usbPermissionReceiver) }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        val adapter = nfcAdapter ?: return
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        adapter.enableReaderMode(
            this,
            { tag -> HardwareFidoProbe.probeNfcTagBlocking(tag)?.let { statusText.value = it } },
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
                statusText.value = "Vault unlocked"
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
        val parsed = PasskeyWebAuthnBuilder.parseGetRequest(option.requestJson) ?: run {
            failGetCredential("Malformed WebAuthn assertion request")
            return
        }
        if (parsed.allowCredentialIds.isNotEmpty() && credId !in parsed.allowCredentialIds) {
            failGetCredential("Selected credential is not permitted by allowCredentials")
            return
        }
        val expectedRp = rpId
        if (expectedRp != null && !parsed.rpId.equals(expectedRp, ignoreCase = true)) {
            failGetCredential("Request RP ID mismatch")
            return
        }

        isBusy.value = true
        statusText.value = "Verifying caller & signing WebAuthn assertion..."
        val uvFlag = userVerifiedThisSession
        activityScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val resolved = verifyCallerOrigin(req.callingAppInfo, parsed.rpId)
                    if (resolved !is ResolvedPasskeyOrigin.Valid) {
                        error((resolved as ResolvedPasskeyOrigin.Rejected).reason)
                    }
                    val clientDataJson = PasskeyWebAuthnBuilder.buildClientDataJson(
                        type = "webauthn.get",
                        challenge = parsed.challenge,
                        origin = resolved.origin,
                    )
                    val clientDataHash = option.clientDataHash ?: PasskeyWebAuthnBuilder.sha256(clientDataJson)
                    val assertion = handle.signPasskeyAssertion(targetEntryUuid, clientDataHash, userVerified = uvFlag)
                    PasskeyWebAuthnBuilder.buildGetAssertionResponseJson(credId, clientDataJson, assertion)
                }
            }
            isBusy.value = false
            result.onSuccess { responseJson ->
                val resultIntent = Intent()
                PendingIntentHandler.setGetCredentialResponse(resultIntent, GetCredentialResponse(PublicKeyCredential(responseJson)))
                setResult(RESULT_OK, resultIntent)
                finish()
            }.onFailure { err ->
                failGetCredential(err.message ?: "Passkey assertion failed")
            }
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
        if (handle.isReadOnlyLegacyKdbx3()) {
            failCreateCredential("Vault is read-only KDBX 3.1; upgrade to KDBX 4.1 first")
            return
        }
        val parsed = PasskeyWebAuthnBuilder.parseCreateRequest(createReq.requestJson) ?: run {
            failCreateCredential("Malformed WebAuthn registration request")
            return
        }
        val expectedRp = rpId
        if (expectedRp != null && !parsed.rpId.equals(expectedRp, ignoreCase = true)) {
            failCreateCredential("Registration RP ID mismatch")
            return
        }

        isBusy.value = true
        statusText.value = "Verifying caller & creating passkey in KDBX vault..."
        val uvFlag = userVerifiedThisSession
        activityScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val resolved = verifyCallerOrigin(req.callingAppInfo, parsed.rpId)
                    if (resolved !is ResolvedPasskeyOrigin.Valid) {
                        error((resolved as ResolvedPasskeyOrigin.Rejected).reason)
                    }
                    val clientDataJson = PasskeyWebAuthnBuilder.buildClientDataJson(
                        type = "webauthn.create",
                        challenge = parsed.challenge,
                        origin = resolved.origin,
                    )
                    val clientDataHash = createReq.clientDataHash ?: PasskeyWebAuthnBuilder.sha256(clientDataJson)
                    val registration = handle.createPasskeyEntry(
                        rpId = resolved.normalizedRpId,
                        userName = parsed.userName,
                        userDisplayName = parsed.userDisplayName,
                        userHandle = parsed.userHandle,
                        clientDataHash = clientDataHash,
                        userVerified = uvFlag,
                        bindToEntryUuid = null,
                    )
                    VetraCredentialProviderService.persistMutationProvider?.invoke()
                    PasskeyWebAuthnBuilder.buildCreateRegistrationResponseJson(clientDataJson, registration)
                }
            }
            isBusy.value = false
            result.onSuccess { responseJson ->
                val resultIntent = Intent()
                PendingIntentHandler.setCreateCredentialResponse(resultIntent, CreatePublicKeyCredentialResponse(responseJson))
                setResult(RESULT_OK, resultIntent)
                finish()
            }.onFailure { err ->
                failCreateCredential(err.message ?: "Passkey creation failed")
            }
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
        when (mode) {
            MODE_CREATE -> PendingIntentHandler.setCreateCredentialException(
                resultIntent,
                CreateCredentialCancellationException("User cancelled passkey creation"),
            )
            else -> PendingIntentHandler.setGetCredentialException(
                resultIntent,
                GetCredentialCancellationException("User cancelled passkey request"),
            )
        }
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    private fun requestFirstUsbFidoPermission() {
        val usbManager = getSystemService(UsbManager::class.java) ?: return
        val device = usbManager.deviceList.values.firstOrNull { HardwareFidoProbe.findFidoHidInterface(it) != null }
            ?: run {
                statusText.value = "No USB HID FIDO2 security key detected"
                return
            }
        if (usbManager.hasPermission(device)) {
            launchUsbFidoProbe(device)
            return
        }
        val explicitIntent = Intent(ACTION_USB_PERMISSION).setPackage(packageName)
        val pi = PendingIntent.getBroadcast(
            this,
            2301,
            explicitIntent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        usbManager.requestPermission(device, pi)
        statusText.value = "Requested USB permission for ${device.deviceName}"
    }

    private fun launchUsbFidoProbe(device: UsbDevice) {
        statusText.value = "Probing USB FIDO2 security key..."
        activityScope.launch {
            statusText.value = withContext(Dispatchers.IO) {
                HardwareFidoProbe.probeUsbDeviceBlocking(this@CredentialHardwareHostActivity, device)
            }
        }
    }

    companion object {
        const val EXTRA_MODE = "vetra.passkey.extra.MODE"
        const val EXTRA_ENTRY_UUID = "vetra.passkey.extra.ENTRY_UUID"
        const val EXTRA_CREDENTIAL_ID = "vetra.passkey.extra.CREDENTIAL_ID"
        const val EXTRA_VERIFIED_ORIGIN = "vetra.passkey.extra.VERIFIED_ORIGIN"
        const val EXTRA_RP_ID = "vetra.passkey.extra.RP_ID"
        const val MODE_UNLOCK = "unlock"
        const val MODE_ASSERT = "assert"
        const val MODE_CREATE = "create"
        const val ACTION_USB_PERMISSION = "dev.tedbin.vetra.passkey.USB_PERMISSION"
    }
}
