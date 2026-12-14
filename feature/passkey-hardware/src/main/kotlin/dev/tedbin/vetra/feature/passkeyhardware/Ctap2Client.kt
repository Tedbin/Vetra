package dev.tedbin.vetra.feature.passkeyhardware

import java.math.BigInteger
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM CTAP2 PIN Protocol 1 cryptography (P-256 ECDH + AES-256-CBC + HMAC-SHA256)
 * and high-level [Ctap2HardwareClient] orchestrating `getInfo` -> `clientPIN` ->
 * `makeCredential` / `getAssertion` over any [Ctap2Transport] (NFC ISO-DEP or USB HID).
 *
 * Security invariants:
 * - Zero Compose or UI dependency.
 * - All PIN UTF-8 bytes, shared secrets, decrypted PIN tokens, and HMAC keys are zeroized in `finally`.
 */
object Ctap2ClientPinCrypto {
    private val ZERO_IV = ByteArray(16)

    data class EphemeralAgreement(
        val platformCoseKey: CborValue.Map,
        val sharedSecret: ByteArray,
    ) {
        fun zeroize() {
            Arrays.fill(sharedSecret, 0.toByte())
        }
    }

    fun computeSharedSecret(authenticatorCoseKey: CborValue.Map): EphemeralAgreement {
        val kty = (authenticatorCoseKey.findUnsigned(1) as? CborValue.Unsigned)?.value
        val crv = (authenticatorCoseKey.findNegative(-1) as? CborValue.Unsigned)?.value
        require(kty == 2L && crv == 1L) { "Authenticator COSE key must be EC2 P-256 (kty=$kty, crv=$crv)" }
        val peerX = (authenticatorCoseKey.findNegative(-2) as? CborValue.Bytes)?.value
            ?: error("Authenticator COSE key missing x coordinate")
        val peerY = (authenticatorCoseKey.findNegative(-3) as? CborValue.Bytes)?.value
            ?: error("Authenticator COSE key missing y coordinate")
        require(peerX.size == 32 && peerY.size == 32) { "P-256 COSE coordinates must be 32 bytes" }

        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val platformPair = kpg.generateKeyPair()
        val platformPub = platformPair.public as ECPublicKey
        val params = AlgorithmParameters.getInstance("EC").apply {
            init(ECGenParameterSpec("secp256r1"))
        }.getParameterSpec(ECParameterSpec::class.java)

        val peerPoint = ECPoint(BigInteger(1, peerX), BigInteger(1, peerY))
        val peerKey = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(peerPoint, params))

        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(platformPair.private)
        ka.doPhase(peerKey, true)
        val rawEcdhSecret = ka.generateSecret()
        val sharedSecret = try {
            MessageDigest.getInstance("SHA-256").digest(rawEcdhSecret)
        } finally {
            Arrays.fill(rawEcdhSecret, 0.toByte())
        }

        val platformX = toFixed32Bytes(platformPub.w.affineX)
        val platformY = toFixed32Bytes(platformPub.w.affineY)
        val coseKey = CborValue.Map(
            listOf(
                CborValue.Unsigned(1) to CborValue.Unsigned(2), // kty = EC2
                CborValue.Unsigned(3) to CborValue.Negative(-25), // alg = ECDH-ES+HKDF-256
                CborValue.Negative(-1) to CborValue.Unsigned(1), // crv = P-256
                CborValue.Negative(-2) to CborValue.Bytes(platformX),
                CborValue.Negative(-3) to CborValue.Bytes(platformY),
            ),
        )
        return EphemeralAgreement(platformCoseKey = coseKey, sharedSecret = sharedSecret)
    }

    fun encryptPinHashV1(sharedSecret: ByteArray, pinChars: CharArray): ByteArray {
        val pinUtf8 = charArrayToUtf8(pinChars)
        var pinSha256: ByteArray? = null
        var first16: ByteArray? = null
        try {
            pinSha256 = MessageDigest.getInstance("SHA-256").digest(pinUtf8)
            first16 = pinSha256.copyOfRange(0, 16)
            val cipher = Cipher.getInstance("AES/CBC/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(sharedSecret, "AES"), IvParameterSpec(ZERO_IV))
            return cipher.doFinal(first16)
        } finally {
            Arrays.fill(pinUtf8, 0.toByte())
            if (pinSha256 != null) Arrays.fill(pinSha256, 0.toByte())
            if (first16 != null) Arrays.fill(first16, 0.toByte())
        }
    }

    fun decryptPinTokenV1(sharedSecret: ByteArray, encryptedPinToken: ByteArray): ByteArray {
        require(encryptedPinToken.isNotEmpty() && encryptedPinToken.size % 16 == 0) {
            "Invalid encrypted PIN token length ${encryptedPinToken.size}"
        }
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(sharedSecret, "AES"), IvParameterSpec(ZERO_IV))
        return cipher.doFinal(encryptedPinToken)
    }

    fun computePinUvAuthParamV1(pinToken: ByteArray, clientDataHash: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(pinToken, "HmacSHA256"))
        val full = mac.doFinal(clientDataHash)
        return try {
            full.copyOfRange(0, 16)
        } finally {
            Arrays.fill(full, 0.toByte())
        }
    }

    private fun charArrayToUtf8(chars: CharArray): ByteArray {
        val bb = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
        val out = ByteArray(bb.remaining())
        bb.get(out)
        if (bb.hasArray()) Arrays.fill(bb.array(), 0.toByte())
        return out
    }

    private fun toFixed32Bytes(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(32)
        if (raw.size == 32) {
            System.arraycopy(raw, 0, out, 0, 32)
        } else if (raw.size > 32) {
            System.arraycopy(raw, raw.size - 32, out, 0, 32)
        } else {
            System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
        }
        return out
    }
}

class Ctap2HardwareClient(
    private val transport: Ctap2Transport,
) {
    fun obtainPinUvAuthParam(
        clientDataHash: ByteArray,
        pinChars: CharArray,
    ): ByteArray {
        val agreement = negotiateKeyAgreement()
        try {
            return obtainPinUvAuthParamWithAgreement(clientDataHash, pinChars, agreement)
        } finally {
            agreement.zeroize()
        }
    }

    private fun negotiateKeyAgreement(): Ctap2ClientPinCrypto.EphemeralAgreement {
        val kaResp = transport.transceiveCtap2(Ctap2Protocol.buildClientPinGetKeyAgreementCommand())
        require(kaResp.status == Ctap2Status.OK) { "CTAP2 getKeyAgreement failed: ${kaResp.status}" }
        val kaMap = kaResp.payload as? CborValue.Map ?: error("Missing getKeyAgreement CBOR map")
        val authCoseKey = kaMap.findUnsigned(1) as? CborValue.Map ?: error("Missing authenticator COSE key")
        return Ctap2ClientPinCrypto.computeSharedSecret(authCoseKey)
    }

    private fun obtainPinUvAuthParamWithAgreement(
        clientDataHash: ByteArray,
        pinChars: CharArray,
        agreement: Ctap2ClientPinCrypto.EphemeralAgreement,
    ): ByteArray {
        var pinHashEnc: ByteArray? = null
        var pinToken: ByteArray? = null
        try {
            pinHashEnc = Ctap2ClientPinCrypto.encryptPinHashV1(agreement.sharedSecret, pinChars)
            val tokenResp = transport.transceiveCtap2(
                Ctap2Protocol.buildClientPinGetPinTokenCommand(
                    pinProtocol = Ctap2Protocol.PIN_PROTOCOL_V1,
                    platformCoseKey = agreement.platformCoseKey,
                    pinHashEnc = pinHashEnc,
                ),
            )
            require(tokenResp.status == Ctap2Status.OK) {
                when (tokenResp.status) {
                    Ctap2Status.PIN_INVALID -> "Hardware security key PIN is incorrect"
                    Ctap2Status.PIN_BLOCKED -> "Hardware security key PIN is blocked"
                    Ctap2Status.PIN_NOT_SET -> "Hardware security key has no PIN configured"
                    else -> "CTAP2 getPinToken failed: ${tokenResp.status}"
                }
            }
            val tokenMap = tokenResp.payload as? CborValue.Map ?: error("Missing getPinToken CBOR map")
            val encToken = (tokenMap.findUnsigned(2) as? CborValue.Bytes)?.value
                ?: error("Missing encrypted pinToken")
            pinToken = Ctap2ClientPinCrypto.decryptPinTokenV1(agreement.sharedSecret, encToken)
            return Ctap2ClientPinCrypto.computePinUvAuthParamV1(pinToken, clientDataHash)
        } finally {
            if (pinHashEnc != null) Arrays.fill(pinHashEnc, 0.toByte())
            if (pinToken != null) Arrays.fill(pinToken, 0.toByte())
        }
    }

    fun makeCredential(
        clientDataHash: ByteArray,
        rpId: String,
        rpName: String,
        userId: ByteArray,
        userName: String,
        userDisplayName: String,
        excludeCredentialIds: List<ByteArray> = emptyList(),
        pinChars: CharArray? = null,
        enableHmacSecret: Boolean = false,
    ): Ctap2MakeCredentialResult {
        val pinAuth = if (pinChars != null && pinChars.isNotEmpty()) {
            obtainPinUvAuthParam(clientDataHash, pinChars)
        } else {
            null
        }
        try {
            val cmd = Ctap2Protocol.buildMakeCredentialCommand(
                clientDataHash = clientDataHash,
                rpId = rpId,
                rpName = rpName,
                userId = userId,
                userName = userName,
                userDisplayName = userDisplayName,
                excludeCredentialIds = excludeCredentialIds,
                residentKey = true,
                userVerificationRequired = pinAuth == null,
                pinUvAuthParam = pinAuth,
                pinProtocol = if (pinAuth != null) Ctap2Protocol.PIN_PROTOCOL_V1 else null,
                enableHmacSecret = enableHmacSecret,
            )
            val resp = transport.transceiveCtap2(cmd)
            return Ctap2Protocol.parseMakeCredentialResponse(resp)
        } finally {
            if (pinAuth != null) Arrays.fill(pinAuth, 0.toByte())
        }
    }

    fun getAssertion(
        rpId: String,
        clientDataHash: ByteArray,
        allowCredentialIds: List<ByteArray> = emptyList(),
        pinChars: CharArray? = null,
    ): Ctap2GetAssertionResult {
        val pinAuth = if (pinChars != null && pinChars.isNotEmpty()) {
            obtainPinUvAuthParam(clientDataHash, pinChars)
        } else {
            null
        }
        try {
            val cmd = Ctap2Protocol.buildGetAssertionCommand(
                rpId = rpId,
                clientDataHash = clientDataHash,
                allowCredentialIds = allowCredentialIds,
                userVerificationRequired = pinAuth == null,
                pinUvAuthParam = pinAuth,
                pinProtocol = if (pinAuth != null) Ctap2Protocol.PIN_PROTOCOL_V1 else null,
            )
            val resp = transport.transceiveCtap2(cmd)
            return Ctap2Protocol.parseGetAssertionResponse(resp)
        } finally {
            if (pinAuth != null) Arrays.fill(pinAuth, 0.toByte())
        }
    }

    fun getDeviceCapabilities(): Ctap2DeviceCapabilities {
        val resp = transport.transceiveCtap2(Ctap2Protocol.buildGetInfoCommand())
        return Ctap2Extensions.parseGetInfoCapabilities(resp)
    }

    fun getAssertionWithPrf(
        rpId: String,
        clientDataHash: ByteArray,
        prfSalt1: ByteArray,
        prfSalt2: ByteArray? = null,
        allowCredentialIds: List<ByteArray> = emptyList(),
        pinChars: CharArray? = null,
    ): Pair<Ctap2GetAssertionResult, Ctap2HmacSecretOutputs?> {
        val agreement = negotiateKeyAgreement()
        var pinAuth: ByteArray? = null
        try {
            if (pinChars != null && pinChars.isNotEmpty()) {
                pinAuth = obtainPinUvAuthParamWithAgreement(clientDataHash, pinChars, agreement)
            }
            val (saltEnc, saltAuth) = Ctap2Extensions.encryptHmacSecretSaltsV1(
                sharedSecret = agreement.sharedSecret,
                salt1 = prfSalt1,
                salt2 = prfSalt2,
            )
            val extMap = Ctap2Extensions.buildHmacSecretGetAssertionExtension(
                platformCoseKey = agreement.platformCoseKey,
                saltEnc = saltEnc,
                saltAuth = saltAuth,
            )
            val cmd = Ctap2Protocol.buildGetAssertionCommand(
                rpId = rpId,
                clientDataHash = clientDataHash,
                allowCredentialIds = allowCredentialIds,
                userVerificationRequired = pinAuth == null,
                pinUvAuthParam = pinAuth,
                pinProtocol = if (pinAuth != null) Ctap2Protocol.PIN_PROTOCOL_V1 else null,
                extensions = extMap,
            )
            val resp = transport.transceiveCtap2(cmd)
            val assertion = Ctap2Protocol.parseGetAssertionResponse(resp)
            val encHmacOut = Ctap2Extensions.extractHmacSecretFromAssertionAuthData(assertion.authenticatorData)
            val decryptedPrf = encHmacOut?.let {
                Ctap2Extensions.decryptHmacSecretOutputV1(agreement.sharedSecret, it)
            }
            return assertion to decryptedPrf
        } finally {
            agreement.zeroize()
            if (pinAuth != null) Arrays.fill(pinAuth, 0.toByte())
        }
    }
}
