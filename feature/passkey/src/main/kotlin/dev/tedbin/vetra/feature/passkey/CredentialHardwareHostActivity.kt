package dev.tedbin.vetra.feature.passkey

import android.app.PendingIntent
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.nfc.NfcAdapter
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
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.feature.passkeyhardware.Ctap2Protocol
import dev.tedbin.vetra.feature.passkeyhardware.NfcIsoDepCtapTransport

/**
 * Lightweight modal host for Credential Provider actions and hardware FIDO2 (NFC / USB-C) keys.
 *
 * Manifest & security invariants:
 * - `launchMode="standard"`, `taskAffinity=""`, `excludeFromRecents="true"`.
 * - `FLAG_SECURE` + `IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`.
 * - NFC uses `NfcAdapter.enableReaderMode` with `FLAG_READER_SKIP_NDEF_CHECK` to prevent system
 *   NDEF tag dispatch from hijacking the hardware key tap.
 * - USB uses an explicit-package `PendingIntent` (`setPackage(packageName)`) for `UsbManager.requestPermission`.
 */
class CredentialHardwareHostActivity : ComponentActivity() {

    private var nfcAdapter: NfcAdapter? = null
    private val statusText = mutableStateOf("Tap your NFC security key or connect via USB-C")

    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)

        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_ASSERT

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
                            text = "Vetra Passkey ($mode)",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = statusText.value,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(onClick = { requestFirstUsbFidoPermission() }) {
                            Text("Connect USB Security Key")
                        }
                        OutlinedButton(
                            onClick = {
                                setResult(RESULT_CANCELED)
                                finish()
                            },
                        ) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }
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

    private fun requestFirstUsbFidoPermission() {
        val usbManager = getSystemService(UsbManager::class.java) ?: return
        val device: UsbDevice = usbManager.deviceList.values.firstOrNull() ?: run {
            statusText.value = "No USB security key detected"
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

    companion object {
        const val EXTRA_MODE = "vetra.passkey.extra.MODE"
        const val EXTRA_ENTRY_UUID = "vetra.passkey.extra.ENTRY_UUID"
        const val MODE_UNLOCK = "unlock"
        const val MODE_ASSERT = "assert"
        const val MODE_CREATE = "create"
        const val ACTION_USB_PERMISSION = "dev.tedbin.vetra.passkey.USB_PERMISSION"
    }
}
