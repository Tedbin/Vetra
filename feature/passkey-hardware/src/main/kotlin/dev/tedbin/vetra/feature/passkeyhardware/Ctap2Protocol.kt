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
    PIN_AUTH_INVALID(0x33),
    PIN_NOT_SET(0x35),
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

data class Ctap2MakeCredentialResult(
    val fmt: String,
    val authenticatorData: ByteArray,
    val attestationObjectCbor: ByteArray,
    val credentialId: ByteArray,
)

data class Ctap2GetAssertionResult(
    val credentialId: ByteArray?,
    val authenticatorData: ByteArray,
    val signature: ByteArray,
    val userId: ByteArray,
)

/**
 * Pure CTAP2 command encoder, response parser & ISO 7816-4 APDU / CTAPHID 64-byte framing engine.
 * Zero Compose or UI dependency.
 */
object Ctap2Protocol {
    const val CMD_MAKE_CREDENTIAL: Byte = 0x01
    const val CMD_GET_ASSERTION: Byte = 0x02
    const val CMD_GET_INFO: Byte = 0x04
    const val CMD_CLIENT_PIN: Byte = 0x06

    const val PIN_PROTOCOL_V1: Int = 1
    const val PIN_SUBCMD_GET_KEY_AGREEMENT: Long = 0x02
    const val PIN_SUBCMD_GET_PIN_TOKEN: Long = 0x05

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

    fun buildClientPinGetKeyAgreementCommand(pinProtocol: Int = PIN_PROTOCOL_V1): ByteArray {
        val cbor = CborCodec.encode(
            CborValue.Map(
                listOf(
                    CborValue.Unsigned(1) to CborValue.Unsigned(pinProtocol.toLong()),
                    CborValue.Unsigned(2) to CborValue.Unsigned(PIN_SUBCMD_GET_KEY_AGREEMENT),
                ),
            ),
        )
        return byteArrayOf(CMD_CLIENT_PIN) + cbor
    }

    fun buildClientPinGetPinTokenCommand(
        pinProtocol: Int = PIN_PROTOCOL_V1,
        platformCoseKey: CborValue.Map,
        pinHashEnc: ByteArray,
    ): ByteArray {
        val cbor = CborCodec.encode(
            CborValue.Map(
                listOf(
                    CborValue.Unsigned(1) to CborValue.Unsigned(pinProtocol.toLong()),
                    CborValue.Unsigned(2) to CborValue.Unsigned(PIN_SUBCMD_GET_PIN_TOKEN),
                    CborValue.Unsigned(3) to platformCoseKey,
                    CborValue.Unsigned(6) to CborValue.Bytes(pinHashEnc),
                ),
            ),
        )
        return byteArrayOf(CMD_CLIENT_PIN) + cbor
    }

    fun buildMakeCredentialCommand(
        clientDataHash: ByteArray,
        rpId: String,
        rpName: String,
        userId: ByteArray,
        userName: String,
        userDisplayName: String,
        excludeCredentialIds: List<ByteArray> = emptyList(),
        residentKey: Boolean = true,
        userVerificationRequired: Boolean = false,
        pinUvAuthParam: ByteArray? = null,
        pinProtocol: Int? = null,
        enableHmacSecret: Boolean = false,
    ): ByteArray {
        require(clientDataHash.size == 32) { "clientDataHash must be 32 bytes" }
        val rpMap = CborValue.Map(
            listOf(
                CborValue.Text("id") to CborValue.Text(rpId),
                CborValue.Text("name") to CborValue.Text(rpName.ifBlank { rpId }),
            ),
        )
        val userMap = CborValue.Map(
            listOf(
                CborValue.Text("id") to CborValue.Bytes(userId),
                CborValue.Text("name") to CborValue.Text(userName.ifBlank { rpId }),
                CborValue.Text("displayName") to CborValue.Text(userDisplayName.ifBlank { userName }),
            ),
        )
        val pubKeyCredParams = CborValue.Array(
            listOf(
                CborValue.Map(
                    listOf(
                        CborValue.Text("alg") to CborValue.Negative(-7), // ES256
                        CborValue.Text("type") to CborValue.Text("public-key"),
                    ),
                ),
                CborValue.Map(
                    listOf(
                        CborValue.Text("alg") to CborValue.Negative(-8), // EdDSA
                        CborValue.Text("type") to CborValue.Text("public-key"),
                    ),
                ),
            ),
        )
        val mapEntries = mutableListOf<Pair<CborValue, CborValue>>(
            CborValue.Unsigned(1) to CborValue.Bytes(clientDataHash),
            CborValue.Unsigned(2) to rpMap,
            CborValue.Unsigned(3) to userMap,
            CborValue.Unsigned(4) to pubKeyCredParams,
        )
        if (excludeCredentialIds.isNotEmpty()) {
            val excludeList = excludeCredentialIds.map { id ->
                CborValue.Map(
                    listOf(
                        CborValue.Text("id") to CborValue.Bytes(id),
                        CborValue.Text("type") to CborValue.Text("public-key"),
                    ),
                )
            }
            mapEntries.add(CborValue.Unsigned(5) to CborValue.Array(excludeList))
        }
        if (enableHmacSecret) {
            mapEntries.add(
                CborValue.Unsigned(6) to CborValue.Map(
                    listOf(CborValue.Text("hmac-secret") to CborValue.Bool(true)),
                ),
            )
        }
        val options = mutableListOf<Pair<CborValue, CborValue>>(
            CborValue.Text("rk") to CborValue.Bool(residentKey),
        )
        if (pinUvAuthParam == null && userVerificationRequired) {
            options.add(CborValue.Text("uv") to CborValue.Bool(true))
        }
        mapEntries.add(CborValue.Unsigned(7) to CborValue.Map(options))
        if (pinUvAuthParam != null) {
            mapEntries.add(CborValue.Unsigned(8) to CborValue.Bytes(pinUvAuthParam))
            mapEntries.add(CborValue.Unsigned(9) to CborValue.Unsigned((pinProtocol ?: PIN_PROTOCOL_V1).toLong()))
        }
        val cbor = CborCodec.encode(CborValue.Map(mapEntries))
        return byteArrayOf(CMD_MAKE_CREDENTIAL) + cbor
    }

    fun buildGetAssertionCommand(
        rpId: String,
        clientDataHash: ByteArray,
        allowCredentialIds: List<ByteArray> = emptyList(),
        userVerificationRequired: Boolean = true,
        pinUvAuthParam: ByteArray? = null,
        pinProtocol: Int? = null,
        extensions: CborValue.Map? = null,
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
        if (extensions != null) {
            mapEntries.add(CborValue.Unsigned(4) to extensions)
        }
        if (pinUvAuthParam != null) {
            mapEntries.add(CborValue.Unsigned(6) to CborValue.Bytes(pinUvAuthParam))
            mapEntries.add(CborValue.Unsigned(7) to CborValue.Unsigned((pinProtocol ?: PIN_PROTOCOL_V1).toLong()))
        } else {
            mapEntries.add(
                CborValue.Unsigned(5) to CborValue.Map(
                    listOf(CborValue.Text("uv") to CborValue.Bool(userVerificationRequired)),
                ),
            )
        }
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

    fun parseMakeCredentialResponse(response: Ctap2Response): Ctap2MakeCredentialResult {
        require(response.status == Ctap2Status.OK) { "CTAP2 makeCredential failed: ${response.status}" }
        val map = response.payload as? CborValue.Map ?: error("Missing makeCredential CBOR map")
        val fmt = (map.findUnsigned(1) as? CborValue.Text)?.value ?: "none"
        val authData = (map.findUnsigned(2) as? CborValue.Bytes)?.value
            ?: error("Missing authData in makeCredential response")
        val attStmt = map.findUnsigned(3) ?: CborValue.Map(emptyList())
        val credentialId = extractCredentialIdFromAuthData(authData)
        val attestationObject = CborCodec.encode(
            CborValue.Map(
                listOf(
                    CborValue.Text("fmt") to CborValue.Text(fmt),
                    CborValue.Text("attStmt") to attStmt,
                    CborValue.Text("authData") to CborValue.Bytes(authData),
                ),
            ),
        )
        return Ctap2MakeCredentialResult(
            fmt = fmt,
            authenticatorData = authData,
            attestationObjectCbor = attestationObject,
            credentialId = credentialId,
        )
    }

    fun parseGetAssertionResponse(response: Ctap2Response): Ctap2GetAssertionResult {
        require(response.status == Ctap2Status.OK) { "CTAP2 getAssertion failed: ${response.status}" }
        val map = response.payload as? CborValue.Map ?: error("Missing getAssertion CBOR map")
        val credMap = map.findUnsigned(1) as? CborValue.Map
        val credId = (credMap?.findText("id") as? CborValue.Bytes)?.value
        val authData = (map.findUnsigned(2) as? CborValue.Bytes)?.value
            ?: error("Missing authData in getAssertion response")
        val signature = (map.findUnsigned(3) as? CborValue.Bytes)?.value
            ?: error("Missing signature in getAssertion response")
        val userMap = map.findUnsigned(4) as? CborValue.Map
        val userId = (userMap?.findText("id") as? CborValue.Bytes)?.value ?: ByteArray(0)
        return Ctap2GetAssertionResult(
            credentialId = credId,
            authenticatorData = authData,
            signature = signature,
            userId = userId,
        )
    }

    fun extractCredentialIdFromAuthData(authData: ByteArray): ByteArray {
        // WebAuthn authData: 32B rpIdHash + 1B flags + 4B signCount = 37B header;
        // if AT flag (0x40) is set: +16B AAGUID (offset 37..52) + 2B credIdLen (offset 53..54) + credId
        require(authData.size >= 55) { "authData too short to contain attested credential data" }
        val flags = authData[32].toInt() and 0xFF
        require((flags and 0x40) != 0) { "authData missing AT (attested credential data) flag" }
        val len = ((authData[53].toInt() and 0xFF) shl 8) or (authData[54].toInt() and 0xFF)
        require(len > 0 && 55 + len <= authData.size) { "Invalid credentialId length $len in authData" }
        return authData.copyOfRange(55, 55 + len)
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

internal fun CborValue.Map.findUnsigned(key: Long): CborValue? =
    entries.firstOrNull { (k, _) -> k is CborValue.Unsigned && k.value == key }?.second

internal fun CborValue.Map.findNegative(key: Long): CborValue? =
    entries.firstOrNull { (k, _) -> k is CborValue.Negative && k.value == key }?.second

internal fun CborValue.Map.findText(key: String): CborValue? =
    entries.firstOrNull { (k, _) -> k is CborValue.Text && k.value == key }?.second
