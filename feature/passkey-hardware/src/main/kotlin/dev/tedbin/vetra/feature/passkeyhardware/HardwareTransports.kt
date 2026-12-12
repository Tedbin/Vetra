package dev.tedbin.vetra.feature.passkeyhardware

import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.nfc.tech.IsoDep
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom

interface Ctap2Transport : AutoCloseable {
    val transportType: HardwareTransportType
    fun transceiveCtap2(commandPayload: ByteArray): Ctap2Response
}

/**
 * NFC ISO-DEP transport implementing FIDO2 AID selection, chained short APDUs,
 * and `SW=61XX` GET RESPONSE reassembly.
 */
class NfcIsoDepCtapTransport(
    private val isoDep: IsoDep,
    private val timeoutMs: Int = 5_000,
) : Ctap2Transport {
    override val transportType: HardwareTransportType = HardwareTransportType.NFC

    fun connectAndSelectFido2() {
        if (!isoDep.isConnected) {
            isoDep.connect()
        }
        isoDep.timeout = timeoutMs
        val selectResp = isoDep.transceive(Ctap2Protocol.buildSelectFido2Apdu())
        require(selectResp.size >= 2 && selectResp[selectResp.size - 2] == 0x90.toByte() && selectResp.last() == 0x00.toByte()) {
            "Hardware key does not expose FIDO2/CTAP2 applet"
        }
    }

    override fun transceiveCtap2(commandPayload: ByteArray): Ctap2Response {
        val apdus = Ctap2Protocol.wrapCtap2IntoChainedApdus(commandPayload)
        var rawResp = ByteArray(0)
        for (apdu in apdus) {
            rawResp = isoDep.transceive(apdu)
        }
        val assembled = ByteArrayOutputStream()
        while (rawResp.size >= 2) {
            val sw1 = rawResp[rawResp.size - 2].toInt() and 0xFF
            val sw2 = rawResp[rawResp.size - 1].toInt() and 0xFF
            assembled.write(rawResp, 0, rawResp.size - 2)
            if (sw1 == 0x90 && sw2 == 0x00) {
                break
            } else if (sw1 == 0x61) {
                rawResp = isoDep.transceive(Ctap2Protocol.buildGetResponseApdu(sw2))
            } else {
                error("NFC APDU failed with SW=${"%02X%02X".format(sw1, sw2)}")
            }
        }
        return Ctap2Protocol.parseCtap2Response(assembled.toByteArray())
    }

    override fun close() {
        runCatching { isoDep.close() }
    }
}

/**
 * USB HID CTAPHID transport implementing 64-byte interrupt packet framing (`CTAPHID_INIT` + `CTAPHID_CBOR`).
 */
class UsbHidCtapTransport(
    private val connection: UsbDeviceConnection,
    private val endpointIn: UsbEndpoint,
    private val endpointOut: UsbEndpoint,
    private val timeoutMs: Int = 5_000,
) : Ctap2Transport {
    override val transportType: HardwareTransportType = HardwareTransportType.USB_HID
    private var channelId: Int = Ctap2Protocol.CTAPHID_BROADCAST_CID

    fun initializeChannel(): Int {
        val nonce = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val resp = transceiveHid(Ctap2Protocol.CTAPHID_BROADCAST_CID, Ctap2Protocol.CTAPHID_INIT, nonce)
        require(resp.size >= 12 && resp.copyOfRange(0, 8).contentEquals(nonce)) {
            "Invalid CTAPHID_INIT response"
        }
        channelId = ByteBuffer.wrap(resp, 8, 4).int
        return channelId
    }

    override fun transceiveCtap2(commandPayload: ByteArray): Ctap2Response {
        if (channelId == Ctap2Protocol.CTAPHID_BROADCAST_CID) {
            initializeChannel()
        }
        val cborResp = transceiveHid(channelId, Ctap2Protocol.CTAPHID_CBOR, commandPayload)
        return Ctap2Protocol.parseCtap2Response(cborResp)
    }

    private fun transceiveHid(cid: Int, cmd: Byte, payload: ByteArray): ByteArray {
        val packets = Ctap2Protocol.encodeCtapHidPackets(cid, cmd, payload)
        for (pkt in packets) {
            val sent = connection.bulkTransfer(endpointOut, pkt, pkt.size, timeoutMs)
            require(sent == pkt.size) { "USB HID write failed ($sent/${pkt.size})" }
        }
        val first = ByteArray(Ctap2Protocol.CTAPHID_PACKET_SIZE)
        val read = connection.bulkTransfer(endpointIn, first, first.size, timeoutMs)
        require(read >= 7) { "USB HID read timeout/short packet ($read)" }
        val buf = ByteBuffer.wrap(first)
        buf.int // cid
        buf.get() // cmd
        val totalLen = buf.short.toInt() and 0xFFFF
        val out = ByteArrayOutputStream(totalLen)
        val initialChunk = minOf(totalLen, Ctap2Protocol.CTAPHID_PACKET_SIZE - 7)
        out.write(first, 7, initialChunk)
        while (out.size() < totalLen) {
            val cont = ByteArray(Ctap2Protocol.CTAPHID_PACKET_SIZE)
            val r = connection.bulkTransfer(endpointIn, cont, cont.size, timeoutMs)
            require(r >= 5) { "USB HID continuation read failed ($r)" }
            val chunk = minOf(totalLen - out.size(), Ctap2Protocol.CTAPHID_PACKET_SIZE - 5)
            out.write(cont, 5, chunk)
        }
        return out.toByteArray()
    }

    override fun close() {
        runCatching { connection.close() }
    }
}
