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
 * intermediate frame `SW=9000` verification, and bounded `SW=61XX` GET RESPONSE reassembly.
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
        for (i in apdus.indices) {
            rawResp = isoDep.transceive(apdus[i])
            if (i < apdus.lastIndex) {
                require(rawResp.size >= 2) { "Truncated NFC chained APDU status word" }
                val sw1 = rawResp[rawResp.size - 2].toInt() and 0xFF
                val sw2 = rawResp[rawResp.size - 1].toInt() and 0xFF
                require(sw1 == 0x90 && sw2 == 0x00) {
                    "NFC chained APDU frame $i failed with SW=${"%02X%02X".format(sw1, sw2)}"
                }
            }
        }
        val assembled = ByteArrayOutputStream()
        var getResponseCount = 0
        while (rawResp.size >= 2) {
            val sw1 = rawResp[rawResp.size - 2].toInt() and 0xFF
            val sw2 = rawResp[rawResp.size - 1].toInt() and 0xFF
            val dataLen = rawResp.size - 2
            require(assembled.size() + dataLen <= MAX_NFC_RESPONSE_BYTES) {
                "NFC CTAP2 response exceeds $MAX_NFC_RESPONSE_BYTES byte safety limit"
            }
            assembled.write(rawResp, 0, dataLen)
            if (sw1 == 0x90 && sw2 == 0x00) {
                break
            } else if (sw1 == 0x61) {
                getResponseCount += 1
                require(getResponseCount <= MAX_GET_RESPONSE_CHUNKS) {
                    "NFC GET RESPONSE exceeded maximum chunk count"
                }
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

    companion object {
        const val MAX_NFC_RESPONSE_BYTES: Int = 65_536
        const val MAX_GET_RESPONSE_CHUNKS: Int = 256
    }
}

/**
 * USB HID CTAPHID transport implementing 64-byte interrupt packet framing (`CTAPHID_INIT` + `CTAPHID_CBOR`)
 * with strict CID/CMD/SEQ validation, `CTAPHID_KEEPALIVE` waiting loop, `CTAPHID_ERROR` handling,
 * and 7609-byte payload cap per FIDO CTAP2 spec.
 */
class UsbHidCtapTransport(
    private val connection: UsbDeviceConnection,
    private val endpointIn: UsbEndpoint,
    private val endpointOut: UsbEndpoint,
    private val timeoutMs: Int = 5_000,
    private val cborTimeoutMs: Int = 25_000,
) : Ctap2Transport {
    override val transportType: HardwareTransportType = HardwareTransportType.USB_HID
    private var channelId: Int = Ctap2Protocol.CTAPHID_BROADCAST_CID

    fun initializeChannel(): Int {
        val nonce = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val resp = transceiveHid(Ctap2Protocol.CTAPHID_BROADCAST_CID, Ctap2Protocol.CTAPHID_INIT, nonce)
        require(resp.size >= 12 && resp.copyOfRange(0, 8).contentEquals(nonce)) {
            "Invalid CTAPHID_INIT response"
        }
        val allocatedCid = ByteBuffer.wrap(resp, 8, 4).int
        require(allocatedCid != 0 && allocatedCid != Ctap2Protocol.CTAPHID_BROADCAST_CID) {
            "Authenticator returned reserved CTAPHID channel ID $allocatedCid"
        }
        channelId = allocatedCid
        return channelId
    }

    override fun transceiveCtap2(commandPayload: ByteArray): Ctap2Response {
        if (channelId == Ctap2Protocol.CTAPHID_BROADCAST_CID) {
            initializeChannel()
        }
        val cborResp = transceiveHid(channelId, Ctap2Protocol.CTAPHID_CBOR, commandPayload, cborTimeoutMs)
        return Ctap2Protocol.parseCtap2Response(cborResp)
    }

    private fun transceiveHid(cid: Int, cmd: Byte, payload: ByteArray, waitTimeoutMs: Int = timeoutMs): ByteArray {
        val packets = Ctap2Protocol.encodeCtapHidPackets(cid, cmd, payload)
        for (pkt in packets) {
            val sent = connection.bulkTransfer(endpointOut, pkt, pkt.size, timeoutMs)
            require(sent == pkt.size) { "USB HID write failed ($sent/${pkt.size})" }
        }

        val deadlineNs = System.nanoTime() + waitTimeoutMs.toLong() * 1_000_000L
        var first: ByteArray
        var read: Int
        while (true) {
            val remainingMs = ((deadlineNs - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L).toInt()
            first = ByteArray(Ctap2Protocol.CTAPHID_PACKET_SIZE)
            read = connection.bulkTransfer(endpointIn, first, first.size, remainingMs)
            require(read >= 7) { "USB HID read timeout/short packet ($read)" }
            val buf = ByteBuffer.wrap(first, 0, read)
            val respCid = buf.int
            val respCmd = buf.get()
            if (respCid != cid) {
                if (System.nanoTime() >= deadlineNs) {
                    error("USB HID response channel ID mismatch")
                }
                continue
            }
            if (respCmd == CTAPHID_KEEPALIVE) {
                if (System.nanoTime() >= deadlineNs) {
                    error("USB HID CTAPHID_KEEPALIVE timed out")
                }
                continue
            }
            if (respCmd == CTAPHID_ERROR) {
                val errCode = if (read >= 8) first[7].toInt() and 0xFF else 0
                error("USB HID CTAPHID_ERROR (0x${"%02X".format(errCode)})")
            }
            require(respCmd == cmd) {
                "Unexpected CTAPHID command 0x${"%02X".format(respCmd.toInt() and 0xFF)}"
            }
            break
        }

        val totalLen = ByteBuffer.wrap(first, 5, 2).short.toInt() and 0xFFFF
        require(totalLen <= MAX_CTAPHID_PAYLOAD_BYTES) {
            "CTAPHID payload length $totalLen exceeds $MAX_CTAPHID_PAYLOAD_BYTES byte limit"
        }
        val out = ByteArrayOutputStream(totalLen)
        val initialChunk = minOf(totalLen, read - 7)
        out.write(first, 7, initialChunk)

        var expectedSeq = 0
        while (out.size() < totalLen) {
            val remainingMs = ((deadlineNs - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L).toInt()
            val cont = ByteArray(Ctap2Protocol.CTAPHID_PACKET_SIZE)
            val r = connection.bulkTransfer(endpointIn, cont, cont.size, remainingMs)
            require(r >= 5) { "USB HID continuation read failed ($r)" }
            val contCid = ByteBuffer.wrap(cont, 0, 4).int
            require(contCid == cid) { "USB HID continuation CID mismatch" }
            val seq = cont[4].toInt() and 0xFF
            require(seq == expectedSeq) { "USB HID continuation sequence mismatch ($seq != $expectedSeq)" }
            expectedSeq += 1
            val chunk = minOf(totalLen - out.size(), r - 5)
            out.write(cont, 5, chunk)
        }
        return out.toByteArray()
    }

    override fun close() {
        runCatching { connection.close() }
    }

    companion object {
        const val CTAPHID_KEEPALIVE: Byte = 0xBB.toByte()
        const val CTAPHID_ERROR: Byte = 0xBF.toByte()
        const val MAX_CTAPHID_PAYLOAD_BYTES: Int = 7609
    }
}
