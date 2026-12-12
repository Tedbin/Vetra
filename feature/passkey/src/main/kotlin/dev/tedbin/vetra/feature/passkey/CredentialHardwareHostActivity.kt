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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.provider.PendingIntentHandler
import androidx.credentials.provider.ProviderCreateCredentialRequest
import androidx.credentials.provider.ProviderGetCredentialRequest
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraTheme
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
    private val statusText = mutableStateOf("Ready to authenticate")
    private val errorText = mutableStateOf<String?>(null)
    private val isBusy = mutableStateOf(false)
    private val isUnlockedState = mutableStateOf(false)

    private var mode: String = MODE_ASSERT
    private var entryUuid: String? = null
    private var credentialIdB64Url: String? = null
    private var verifiedOrigin: String? = null
    private var rpId: String? = null
    private var providerGetReq: ProviderGetCredentialRequest? = null
    private var providerCreateReq: ProviderCreateCredentialRequest? = null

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
        verifiedOrigin = intent.getStringExtra(EXTRA_VERIFIED_ORIGIN)
        rpId = intent.getStringExtra(EXTRA_RP_ID)
        providerGetReq = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
        providerCreateReq = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
        refreshUnlockedState()

        registerReceiver(
            usbPermissionReceiver,
            IntentFilter(ACTION_USB_PERMISSION),
            Context.RECEIVER_NOT_EXPORTED,
        )

        if (mode == MODE_ASSERT && isUnlockedState.value && providerGetReq != null && entryUuid != null) {
            performSoftwarePasskeyAssertion()
        }

        setContent {
            val passwordState = remember { TextFieldState() }
            VetraTheme {
                Surface {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (rpId.isNullOrBlank()) "Vetra Passkey ($mode)" else "Vetra Passkey · $rpId",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(text = statusText.value, style = MaterialTheme.typography.bodyMedium)
                        errorText.value?.let { err ->
                            Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }

                        if (!isUnlockedState.value) {
                            VetraSecurePasswordField(
                                state = passwordState,
                                label = "Master Password",
                                enabled = !isBusy.value,
                            )
                            Button(
                                enabled = !isBusy.value,
                                onClick = {
                                    val chars = passwordState.text.toString().toCharArray()
                                    passwordState.clearText()
                                    unlockVaultInPlace(chars)
                                },
                            ) {
                                Text(if (isBusy.value) "Unlocking..." else "Unlock Vault")
                            }
                        } else {
                            when (mode) {
                                MODE_CREATE -> Button(
                                    enabled = !isBusy.value,
                                    onClick = { performSoftwarePasskeyRegistration() },
                                ) {
                                    Text(if (isBusy.value) "Saving..." else "Save Passkey to Vetra Vault")
                                }
                                MODE_ASSERT -> Button(
                                    enabled = !isBusy.value,
                                    onClick = { performSoftwarePasskeyAssertion() },
                                ) {
                                    Text(if (isBusy.value) "Signing..." else "Sign with Vetra Passkey")
                                }
                                else -> Button(onClick = { finishWithUnlockedRetryHint() }) {
                                    Text("Done — Continue")
                                }
                            }
                            OutlinedButton(
                                enabled = !isBusy.value,
                                onClick = { requestFirstUsbFidoPermission() },
                            ) {
                                Text("Use USB / NFC Hardware Key")
                            }
                        }

                        OutlinedButton(enabled = !isBusy.value, onClick = { cancelAndFinish() }) {
                            Text("Cancel")
                        }
                    }
                }
            }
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
        val flags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        adapter.enableReaderMode(
            this,
            { tag ->
                HardwareFidoProbe.probeNfcTagBlocking(tag)?.let { msg ->
                    statusText.value = msg
                }
            },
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
            val result = withContext(Dispatchers.IO) { unlocker(passwordChars) }
            passwordChars.fill('\u0000')
            isBusy.value = false
            result.onSuccess {
                refreshUnlockedState()
                statusText.value = "Vault unlocked"
                if (mode == MODE_CREATE && providerCreateReq != null) {
                    performSoftwarePasskeyRegistration()
                } else if (mode == MODE_ASSERT && providerGetReq != null && entryUuid != null) {
                    performSoftwarePasskeyAssertion()
                }
            }.onFailure { err ->
                errorText.value = err.message ?: "Invalid master password"
            }
        }
    }

    private fun performSoftwarePasskeyAssertion() {
        val handle = VetraCredentialProviderService.sessionProvider?.invoke()?.session?.value?.vaultHandle
        val targetEntryUuid = entryUuid
        val origin = verifiedOrigin
        val option = providerGetReq?.credentialOptions?.filterIsInstance<GetPublicKeyCredentialOption>()?.firstOrNull()
        val credId = credentialIdB64Url
        if (handle == null || handle.isLocked() || targetEntryUuid == null || origin == null || option == null || credId == null) {
            failGetCredential("Passkey assertion context unavailable")
            return
        }
        val parsed = PasskeyWebAuthnBuilder.parseGetRequest(option.requestJson) ?: run {
            failGetCredential("Malformed WebAuthn assertion request")
            return
        }

        isBusy.value = true
        statusText.value = "Signing WebAuthn assertion..."
        activityScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val clientDataJson = PasskeyWebAuthnBuilder.buildClientDataJson(
                        type = "webauthn.get",
                        challenge = parsed.challenge,
                        origin = origin,
                    )
                    val clientDataHash = option.clientDataHash ?: PasskeyWebAuthnBuilder.sha256(clientDataJson)
                    val assertion = handle.signPasskeyAssertion(targetEntryUuid, clientDataHash, userVerified = true)
                    PasskeyWebAuthnBuilder.buildGetAssertionResponseJson(credId, clientDataJson, assertion)
                }
            }
            isBusy.value = false
            result.onSuccess { responseJson ->
                val resultIntent = Intent()
                PendingIntentHandler.setGetCredentialResponse(
                    resultIntent,
                    GetCredentialResponse(PublicKeyCredential(responseJson)),
                )
                setResult(RESULT_OK, resultIntent)
                finish()
            }.onFailure { err ->
                failGetCredential(err.message ?: "Passkey assertion failed")
            }
        }
    }

    private fun performSoftwarePasskeyRegistration() {
        val handle = VetraCredentialProviderService.sessionProvider?.invoke()?.session?.value?.vaultHandle
        val origin = verifiedOrigin
        val createReq = providerCreateReq?.callingRequest as? CreatePublicKeyCredentialRequest
        if (handle == null || handle.isLocked() || origin == null || createReq == null) {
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

        isBusy.value = true
        statusText.value = "Creating passkey in KDBX vault..."
        activityScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val clientDataJson = PasskeyWebAuthnBuilder.buildClientDataJson(
                        type = "webauthn.create",
                        challenge = parsed.challenge,
                        origin = origin,
                    )
                    val clientDataHash = createReq.clientDataHash ?: PasskeyWebAuthnBuilder.sha256(clientDataJson)
                    val registration = handle.createPasskeyEntry(
                        rpId = rpId ?: parsed.rpId,
                        userName = parsed.userName,
                        userDisplayName = parsed.userDisplayName,
                        userHandle = parsed.userHandle,
                        clientDataHash = clientDataHash,
                        userVerified = true,
                        bindToEntryUuid = null,
                    )
                    VetraCredentialProviderService.persistMutationProvider?.invoke()
                    PasskeyWebAuthnBuilder.buildCreateRegistrationResponseJson(clientDataJson, registration)
                }
            }
            isBusy.value = false
            result.onSuccess { responseJson ->
                val resultIntent = Intent()
                PendingIntentHandler.setCreateCredentialResponse(
                    resultIntent,
                    CreatePublicKeyCredentialResponse(responseJson),
                )
                setResult(RESULT_OK, resultIntent)
                finish()
            }.onFailure { err ->
                failCreateCredential(err.message ?: "Passkey creation failed")
            }
        }
    }

    private fun finishWithUnlockedRetryHint() {
        val resultIntent = Intent()
        PendingIntentHandler.setGetCredentialException(
            resultIntent,
            GetCredentialCancellationException("Vault unlocked — please select your passkey again"),
        )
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
