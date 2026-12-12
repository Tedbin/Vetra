package dev.tedbin.vetra.feature.passkeyhardware

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

enum class HardwareTransportType {
    NFC,
    USB_HID,
}

enum class Ctap2Status(val code: Int) {
    OK(0x00),
    INVALID_CBOR(0x12),
    OPERATION_DENIED(0x27),
    NO_CREDENTIALS(0x2E),
    PIN_INVALID(0x31),
    PIN_BLOCKED(0x32),
    PIN_REQUIRED(0x36),
    UNKNOWN(-1);

    companion object {
        fun fromCode(code: Int): Ctap2Status =
            entries.firstOrNull { it.code == (code and 0xFF) } ?: UNKNOWN
    }
}

data class Ctap2Response(
    val status: Ctap2Status,
    val payload: CborValue?,
)

/**
 * Pure CTAP2 command encoder & ISO 7816-4 APDU / CTAPHID 64-byte framing engine.
 * Zero Compose or UI dependency.
 */
object Ctap2Protocol {
    const val CMD_MAKE_CREDENTIAL: Byte = 0x01
    const val CMD_GET_ASSERTION: Byte = 0x02
    const val CMD_GET_INFO: Byte = 0x04
    const val CMD_CLIENT_PIN: Byte = 0x06

    const val CTAPHID_BROADCAST_CID: Int = -1 // 0xFFFFFFFF
    const val CTAPHID_INIT: Byte = (0x80 or 0x06).toByte()
    const val CTAPHID_CBOR: Byte = (0x80 or 0x10).toByte()
    const val CTAPHID_PACKET_SIZE: Int = 64

    val FIDO2_AID: ByteArray = byteArrayOf(
        0xA0.toByte(), 0x00, 0x00, 0x06, 0x47, 0x2F, 0x00, 0x01,
    )

    fun buildSelectFido2Apdu(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0x00) // CLA
        out.write(0xA4) // INS = SELECT
        out.write(0x04) // P1 = Select by DF name
        out.write(0x00) // P2
        out.write(FIDO2_AID.size)
        out.write(FIDO2_AID)
        out.write(0x00) // Le
        return out.toByteArray()
    }

    fun buildGetInfoCommand(): ByteArray = byteArrayOf(CMD_GET_INFO)

    fun buildGetAssertionCommand(
        rpId: String,
        clientDataHash: ByteArray,
        allowCredentialIds: List<ByteArray> = emptyList(),
        userVerificationRequired: Boolean = true,
    ): ByteArray {
        require(clientDataHash.size == 32) { "clientDataHash must be 32 bytes" }
        val mapEntries = mutableListOf<Pair<CborValue, CborValue>>(
            CborValue.Unsigned(1) to CborValue.Text(rpId),
            CborValue.Unsigned(2) to CborValue.Bytes(clientDataHash),
        )
        if (allowCredentialIds.isNotEmpty()) {
            val allowList = allowCredentialIds.map { id ->
                CborValue.Map(
                    listOf(
                        CborValue.Text("id") to CborValue.Bytes(id),
                        CborValue.Text("type") to CborValue.Text("public-key"),
                    ),
                )
            }
            mapEntries.add(CborValue.Unsigned(3) to CborValue.Array(allowList))
        }
        mapEntries.add(
            CborValue.Unsigned(5) to CborValue.Map(
                listOf(CborValue.Text("uv") to CborValue.Bool(userVerificationRequired)),
            ),
        )
        val cbor = CborCodec.encode(CborValue.Map(mapEntries))
        return byteArrayOf(CMD_GET_ASSERTION) + cbor
    }

    fun parseCtap2Response(raw: ByteArray): Ctap2Response {
        require(raw.isNotEmpty()) { "Empty CTAP2 response" }
        val status = Ctap2Status.fromCode(raw[0].toInt() and 0xFF)
        val payload = if (raw.size > 1) {
            CborCodec.decode(raw.copyOfRange(1, raw.size))
        } else {
            null
        }
        return Ctap2Response(status = status, payload = payload)
    }

    /**
     * Wraps a CTAP2 command payload into short ISO 7816-4 chained APDUs (max 240 bytes per chunk)
     * for maximum compatibility across NFC hardware security keys.
     */
    fun wrapCtap2IntoChainedApdus(ctapPayload: ByteArray, maxChunkSize: Int = 240): List<ByteArray> {
        require(maxChunkSize in 1..255) { "Short APDU chunk size must be 1..255" }
        val chunks = mutableListOf<ByteArray>()
        var offset = 0
        while (offset < ctapPayload.size) {
            val end = minOf(offset + maxChunkSize, ctapPayload.size)
            val isLast = end == ctapPayload.size
            val chunk = ctapPayload.copyOfRange(offset, end)
            val apdu = ByteArrayOutputStream()
            apdu.write(if (isLast) 0x80 else 0x90) // CLA (0x90 = chaining)
            apdu.write(0x10) // INS = NFCCTAP_MSG
            apdu.write(0x00) // P1
            apdu.write(0x00) // P2
            apdu.write(chunk.size)
            apdu.write(chunk)
            apdu.write(0x00) // Le
            chunks.add(apdu.toByteArray())
            offset = end
        }
        return chunks
    }

    fun buildGetResponseApdu(remainingLen: Int): ByteArray = byteArrayOf(
        0x00,
        0xC0.toByte(),
        0x00,
        0x00,
        (remainingLen and 0xFF).toByte(),
    )

    /**
     * Fragments a CTAPHID message into 64-byte USB HID interrupt packets (init + continuation).
     */
    fun encodeCtapHidPackets(channelId: Int, cmd: Byte, payload: ByteArray): List<ByteArray> {
        require(payload.size <= 7609) { "CTAPHID payload exceeds 7609 byte spec limit" }
        val packets = mutableListOf<ByteArray>()
        val initPacket = ByteArray(CTAPHID_PACKET_SIZE)
        val initBuf = ByteBuffer.wrap(initPacket)
        initBuf.putInt(channelId)
        initBuf.put(cmd)
        initBuf.putShort(payload.size.toShort())
        val firstChunk = minOf(payload.size, CTAPHID_PACKET_SIZE - 7)
        initBuf.put(payload, 0, firstChunk)
        packets.add(initPacket)

        var offset = firstChunk
        var seq = 0
        while (offset < payload.size) {
            val cont = ByteArray(CTAPHID_PACKET_SIZE)
            val buf = ByteBuffer.wrap(cont)
            buf.putInt(channelId)
            buf.put((seq and 0x7F).toByte())
            val chunk = minOf(payload.size - offset, CTAPHID_PACKET_SIZE - 5)
            buf.put(payload, offset, chunk)
            packets.add(cont)
            offset += chunk
            seq += 1
        }
        return packets
    }
}
