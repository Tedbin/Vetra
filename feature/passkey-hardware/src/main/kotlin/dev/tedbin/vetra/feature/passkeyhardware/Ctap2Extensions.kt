package dev.tedbin.vetra.feature.passkeyhardware

import java.security.MessageDigest
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * CTAP2 Authenticator GetInfo capabilities parsed from CBOR map keys 1..4.
 */
data class Ctap2DeviceCapabilities(
    val versions: List<String>,
    val extensions: List<String>,
    val aaguidHex: String,
    val supportsHmacSecret: Boolean,
    val supportsCredMgmt: Boolean,
    val clientPinSet: Boolean,
)

/**
 * Decrypted CTAP2 `hmac-secret` (WebAuthn PRF) extension outputs.
 */
data class Ctap2HmacSecretOutputs(
    val output1: ByteArray,
    val output2: ByteArray? = null,
) {
    fun zeroize() {
        Arrays.fill(output1, 0.toByte())
        if (output2 != null) Arrays.fill(output2, 0.toByte())
    }
}

/**
 * CTAP2 Credential Management (`0x0A`) metadata response.
 */
data class Ctap2CredMgmtMetadata(
    val existingResidentCredentialsCount: Int,
    val maxPossibleRemainingResidentCredentialsCount: Int,
)

/**
 * CTAP2 `hmac-secret` (PRF) and `authenticatorCredentialManagement` (0x0A) protocol codecs.
 */
object Ctap2Extensions {
    const val CMD_CREDENTIAL_MANAGEMENT: Byte = 0x0A
    const val SUBCMD_GET_CREDS_METADATA: Long = 0x01L
    const val SUBCMD_ENUMERATE_RPS_BEGIN: Long = 0x02L
    const val SUBCMD_ENUMERATE_RPS_NEXT: Long = 0x03L
    const val SUBCMD_ENUMERATE_CREDS_BEGIN: Long = 0x04L
    const val SUBCMD_ENUMERATE_CREDS_NEXT: Long = 0x05L
    const val SUBCMD_DELETE_CREDENTIAL: Long = 0x06L

    private val ZERO_IV = ByteArray(16)
    private val PRF_SALT_PREFIX = "WebAuthn PRF\u0000".toByteArray(Charsets.UTF_8)

    fun parseGetInfoCapabilities(response: Ctap2Response): Ctap2DeviceCapabilities {
        require(response.status == Ctap2Status.OK) { "CTAP2 getInfo failed: ${response.status}" }
        val map = response.payload as? CborValue.Map ?: error("Missing getInfo CBOR map")
        val versions = (map.findUnsigned(1) as? CborValue.Array)
            ?.items
            ?.mapNotNull { (it as? CborValue.Text)?.value }
            .orEmpty()
        val extensions = (map.findUnsigned(2) as? CborValue.Array)
            ?.items
            ?.mapNotNull { (it as? CborValue.Text)?.value }
            .orEmpty()
        val aaguidBytes = (map.findUnsigned(3) as? CborValue.Bytes)?.value ?: ByteArray(0)
        val aaguidHex = aaguidBytes.joinToString("") { "%02x".format(it) }
        val options = map.findUnsigned(4) as? CborValue.Map
        val clientPinSet = (options?.findText("clientPin") as? CborValue.Bool)?.value == true
        val credMgmtOpt = (options?.findText("credMgmt") as? CborValue.Bool)?.value == true ||
            (options?.findText("credentialMgmtPreview") as? CborValue.Bool)?.value == true
        val supportsHmacSecret = extensions.any {
            it.equals("hmac-secret", ignoreCase = true) || it.equals("hmac-secret-mc", ignoreCase = true)
        }
        return Ctap2DeviceCapabilities(
            versions = versions,
            extensions = extensions,
            aaguidHex = aaguidHex,
            supportsHmacSecret = supportsHmacSecret,
            supportsCredMgmt = credMgmtOpt,
            clientPinSet = clientPinSet,
        )
    }

    /**
     * Hashes WebAuthn PRF salt per WebAuthn Level 3: `SHA-256("WebAuthn PRF\0" || salt)`.
     */
    fun hashPrfSalt(rawSalt: ByteArray): ByteArray {
        require(rawSalt.isNotEmpty()) { "PRF salt must not be empty" }
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(PRF_SALT_PREFIX)
        digest.update(rawSalt)
        return digest.digest()
    }

    /**
     * Encrypts 1 or 2 hashed 32-byte PRF salts using CTAP2 PIN Protocol 1 (`AES-256-CBC` zero IV)
     * and computes 16-byte `HMAC-SHA256` `saltAuth`.
     */
    fun encryptHmacSecretSaltsV1(
        sharedSecret: ByteArray,
        salt1: ByteArray,
        salt2: ByteArray? = null,
    ): Pair<ByteArray, ByteArray> {
        val h1 = hashPrfSalt(salt1)
        val h2 = salt2?.let { hashPrfSalt(it) }
        val plainSalts = if (h2 != null) h1 + h2 else h1
        try {
            val cipher = Cipher.getInstance("AES/CBC/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(sharedSecret, "AES"), IvParameterSpec(ZERO_IV))
            val saltEnc = cipher.doFinal(plainSalts)
            val saltAuth = Ctap2ClientPinCrypto.computePinUvAuthParamV1(sharedSecret, saltEnc)
            return saltEnc to saltAuth
        } finally {
            Arrays.fill(h1, 0.toByte())
            if (h2 != null) Arrays.fill(h2, 0.toByte())
            Arrays.fill(plainSalts, 0.toByte())
        }
    }

    fun decryptHmacSecretOutputV1(
        sharedSecret: ByteArray,
        encryptedOutput: ByteArray,
    ): Ctap2HmacSecretOutputs {
        require(encryptedOutput.size == 32 || encryptedOutput.size == 64) {
            "Invalid hmac-secret encrypted output length: ${encryptedOutput.size}"
        }
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(sharedSecret, "AES"), IvParameterSpec(ZERO_IV))
        val plain = cipher.doFinal(encryptedOutput)
        return if (plain.size == 64) {
            val out1 = plain.copyOfRange(0, 32)
            val out2 = plain.copyOfRange(32, 64)
            Arrays.fill(plain, 0.toByte())
            Ctap2HmacSecretOutputs(output1 = out1, output2 = out2)
        } else {
            Ctap2HmacSecretOutputs(output1 = plain, output2 = null)
        }
    }

    fun buildHmacSecretGetAssertionExtension(
        platformCoseKey: CborValue.Map,
        saltEnc: ByteArray,
        saltAuth: ByteArray,
    ): CborValue.Map = CborValue.Map(
        listOf(
            CborValue.Text("hmac-secret") to CborValue.Map(
                listOf(
                    CborValue.Unsigned(1) to platformCoseKey,
                    CborValue.Unsigned(2) to CborValue.Bytes(saltEnc),
                    CborValue.Unsigned(3) to CborValue.Bytes(saltAuth),
                ),
            ),
        ),
    )

    /**
     * Extracts encrypted `"hmac-secret"` bytes from WebAuthn `authData` when ED flag (0x80) is set.
     * Supports standard 37-byte assertion authData (AT=0, ED=1).
     */
    fun extractHmacSecretFromAssertionAuthData(authData: ByteArray): ByteArray? {
        if (authData.size <= 37) return null
        val flags = authData[32].toInt() and 0xFF
        val hasEd = (flags and 0x80) != 0
        val hasAt = (flags and 0x40) != 0
        if (!hasEd || hasAt) return null
        val extBytes = authData.copyOfRange(37, authData.size)
        val extMap = runCatching { CborCodec.decode(extBytes) as? CborValue.Map }.getOrNull() ?: return null
        return (extMap.findText("hmac-secret") as? CborValue.Bytes)?.value
    }

    fun buildCredentialManagementCommand(
        subCommand: Long,
        subCommandParams: CborValue.Map? = null,
        pinUvAuthParam: ByteArray? = null,
        pinProtocol: Long? = null,
    ): ByteArray {
        val entries = mutableListOf<Pair<CborValue, CborValue>>(
            CborValue.Unsigned(1) to CborValue.Unsigned(subCommand),
        )
        if (subCommandParams != null) {
            entries.add(CborValue.Unsigned(2) to subCommandParams)
        }
        if (pinProtocol != null) {
            entries.add(CborValue.Unsigned(3) to CborValue.Unsigned(pinProtocol))
        }
        if (pinUvAuthParam != null) {
            entries.add(CborValue.Unsigned(4) to CborValue.Bytes(pinUvAuthParam))
        }
        return byteArrayOf(CMD_CREDENTIAL_MANAGEMENT) + CborCodec.encode(CborValue.Map(entries))
    }

    fun buildCredMgmtPinUvAuthMessage(
        subCommand: Long,
        subCommandParams: CborValue.Map? = null,
    ): ByteArray {
        val prefix = byteArrayOf(subCommand.toByte())
        return if (subCommandParams == null) prefix else prefix + CborCodec.encode(subCommandParams)
    }

    fun parseCredMgmtMetadata(response: Ctap2Response): Ctap2CredMgmtMetadata {
        require(response.status == Ctap2Status.OK) {
            "CTAP2 CredentialManagement getCredsMetadata failed: ${response.status}"
        }
        val map = response.payload as? CborValue.Map ?: error("Missing CredentialManagement CBOR map")
        val existing = (map.findUnsigned(1) as? CborValue.Unsigned)?.value?.toInt() ?: 0
        val remaining = (map.findUnsigned(2) as? CborValue.Unsigned)?.value?.toInt() ?: 0
        return Ctap2CredMgmtMetadata(
            existingResidentCredentialsCount = existing,
            maxPossibleRemainingResidentCredentialsCount = remaining,
        )
    }

    fun buildDeleteCredentialParams(credentialId: ByteArray): CborValue.Map = CborValue.Map(
        listOf(
            CborValue.Unsigned(2) to CborValue.Map(
                listOf(
                    CborValue.Text("id") to CborValue.Bytes(credentialId),
                    CborValue.Text("type") to CborValue.Text("public-key"),
                ),
            ),
        ),
    )

    internal fun computeHmacSha256First16(key: ByteArray, message: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        val full = mac.doFinal(message)
        return try {
            full.copyOfRange(0, 16)
        } finally {
            Arrays.fill(full, 0.toByte())
        }
    }
}
