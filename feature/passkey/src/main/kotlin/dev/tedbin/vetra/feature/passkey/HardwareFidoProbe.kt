package dev.tedbin.vetra.feature.passkey

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.nfc.Tag
import android.nfc.tech.IsoDep
import dev.tedbin.vetra.feature.passkeyhardware.Ctap2Protocol
import dev.tedbin.vetra.feature.passkeyhardware.NfcIsoDepCtapTransport
import dev.tedbin.vetra.feature.passkeyhardware.UsbHidCtapTransport

/**
 * Blocking USB HID / NFC ISO-DEP CTAP2 hardware key probe helpers (always call on Dispatchers.IO).
 */
internal object HardwareFidoProbe {

    fun findFidoHidInterface(device: UsbDevice): UsbInterface? {
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_HID) return intf
        }
        return null
    }

    fun probeUsbDeviceBlocking(context: Context, device: UsbDevice): String {
        val usbManager = context.getSystemService(UsbManager::class.java) ?: return "USB service unavailable"
        val hidInterface = findFidoHidInterface(device) ?: return "Device has no FIDO2 HID interface"
        var epIn: UsbEndpoint? = null
        var epOut: UsbEndpoint? = null
        for (i in 0 until hidInterface.endpointCount) {
            val ep = hidInterface.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_INT) {
                if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep
                if (ep.direction == UsbConstants.USB_DIR_OUT) epOut = ep
            }
        }
        if (epIn == null || epOut == null) return "FIDO2 HID endpoints unavailable"
        val conn = usbManager.openDevice(device) ?: return "Unable to open USB security key"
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

    fun probeNfcTagBlocking(tag: Tag): String? {
        val isoDep = IsoDep.get(tag) ?: return null
        return runCatching {
            NfcIsoDepCtapTransport(isoDep).use { transport ->
                transport.connectAndSelectFido2()
                val info = transport.transceiveCtap2(Ctap2Protocol.buildGetInfoCommand())
                "NFC FIDO2 Key ready (status=${info.status})"
            }
        }.getOrElse { err ->
            "NFC error: ${err.message}"
        }
    }
}
