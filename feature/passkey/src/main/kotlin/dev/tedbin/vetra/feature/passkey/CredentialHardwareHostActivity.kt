package dev.tedbin.vetra.feature.passkey

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.nfc.tech.IsoDep
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.provider.PendingIntentHandler
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.feature.passkeyhardware.Ctap2Protocol
import dev.tedbin.vetra.feature.passkeyhardware.NfcIsoDepCtapTransport
import dev.tedbin.vetra.feature.passkeyhardware.UsbHidCtapTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lightweight modal host for Credential Provider actions and hardware FIDO2 (NFC / USB-C) keys.
 *
 * Manifest & security invariants:
 * - `launchMode="standard"`, `taskAffinity=""`, `excludeFromRecents="true"`.
 * - `FLAG_SECURE` + `IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`.
 * - Uses `NfcManager.defaultAdapter` with `FLAG_READER_SKIP_NDEF_CHECK` to prevent NDEF hijacking.
 * - Filters USB devices by `USB_CLASS_HID`, requests permission via explicit-package `PendingIntent`,
 *   and receives permission results via `RECEIVER_NOT_EXPORTED` receiver.
 * - Bridges Credential Manager `PendingIntentHandler` cancellation/responses cleanly.
 */
class CredentialHardwareHostActivity : ComponentActivity() {

    private var nfcAdapter: NfcAdapter? = null
    private val statusText = mutableStateOf("Tap your NFC security key or connect via USB-C")
    private var mode: String = MODE_ASSERT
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
        val rpId = intent.getStringExtra(EXTRA_RP_ID)
        // Inspect incoming Credential Manager PendingIntent payload if present
        PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
        PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)

        registerReceiver(
            usbPermissionReceiver,
            IntentFilter(ACTION_USB_PERMISSION),
            Context.RECEIVER_NOT_EXPORTED,
        )

        setContent {
            VetraTheme {
                Surface {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (rpId.isNullOrBlank()) "Vetra Passkey ($mode)" else "Vetra Passkey · $rpId",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = statusText.value,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (mode == MODE_UNLOCK) {
                            Button(onClick = { launchMainAppForUnlock() }) {
                                Text("Open Vetra to Unlock")
                            }
                        } else {
                            Button(onClick = { requestFirstUsbFidoPermission() }) {
                                Text("Connect USB Security Key")
                            }
                        }
                        OutlinedButton(onClick = { cancelAndFinish() }) {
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
                val isoDep = IsoDep.get(tag) ?: return@enableReaderMode
                runCatching {
                    NfcIsoDepCtapTransport(isoDep).use { transport ->
                        transport.connectAndSelectFido2()
                        val info = transport.transceiveCtap2(Ctap2Protocol.buildGetInfoCommand())
                        statusText.value = "NFC FIDO2 Key ready (status=${info.status})"
                    }
                }.onFailure { err ->
                    statusText.value = "NFC error: ${err.message}"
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

    private fun launchMainAppForUnlock() {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (launchIntent != null) {
            startActivity(launchIntent)
        }
        cancelAndFinish()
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
        val device: UsbDevice = usbManager.deviceList.values.firstOrNull { findFidoHidInterface(it) != null }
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
            val message = withContext(Dispatchers.IO) {
                probeUsbFidoDeviceBlocking(device)
            }
            statusText.value = message
        }
    }

    private fun probeUsbFidoDeviceBlocking(device: UsbDevice): String {
        val usbManager = getSystemService(UsbManager::class.java)
            ?: return "USB service unavailable"
        val hidInterface = findFidoHidInterface(device)
            ?: return "Device has no FIDO2 HID interface"
        var epIn: UsbEndpoint? = null
        var epOut: UsbEndpoint? = null
        for (i in 0 until hidInterface.endpointCount) {
            val ep = hidInterface.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_INT) {
                if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep
                if (ep.direction == UsbConstants.USB_DIR_OUT) epOut = ep
            }
        }
        if (epIn == null || epOut == null) {
            return "FIDO2 HID endpoints unavailable"
        }
        val conn = usbManager.openDevice(device)
            ?: return "Unable to open USB security key"
        return runCatching {
            conn.claimInterface(hidInterface, true)
            UsbHidCtapTransport(conn, epIn, epOut).use { transport ->
                val info = transport.transceiveCtap2(Ctap2Protocol.buildGetInfoCommand())
                "USB FIDO2 Key ready (status=${info.status})"
            }
        }.getOrElse { err ->
            runCatching { conn.close() }
            "USB FIDO2 error: ${err.message}"
        }
    }

    private fun findFidoHidInterface(device: UsbDevice): UsbInterface? {
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_HID) {
                return intf
            }
        }
        return null
    }

    companion object {
        const val EXTRA_MODE = "vetra.passkey.extra.MODE"
        const val EXTRA_ENTRY_UUID = "vetra.passkey.extra.ENTRY_UUID"
        const val EXTRA_VERIFIED_ORIGIN = "vetra.passkey.extra.VERIFIED_ORIGIN"
        const val EXTRA_RP_ID = "vetra.passkey.extra.RP_ID"
        const val MODE_UNLOCK = "unlock"
        const val MODE_ASSERT = "assert"
        const val MODE_CREATE = "create"
        const val ACTION_USB_PERMISSION = "dev.tedbin.vetra.passkey.USB_PERMISSION"
    }
}
