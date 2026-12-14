package dev.tedbin.vetra.feature.passkey

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * WebAuthn Level 3 PRF (`extensions.prf.eval` / `evalByCredential`) salt inputs.
 */
data class WebAuthnPrfEvalInputs(
    val first: ByteArray,
    val second: ByteArray? = null,
)

/**
 * Parsed WebAuthn `extensions.prf` request.
 */
data class WebAuthnPrfRequest(
    val eval: WebAuthnPrfEvalInputs? = null,
    val evalByCredential: Map<String, WebAuthnPrfEvalInputs> = emptyMap(),
) {
    fun resolveForCredential(normalizedCredId: String): WebAuthnPrfEvalInputs? =
        evalByCredential[normalizedCredId] ?: eval
}

/**
 * Evaluated WebAuthn PRF 32-byte outputs (`first` and optional `second`).
 */
data class WebAuthnPrfOutputs(
    val first: ByteArray,
    val second: ByteArray? = null,
) {
    fun zeroize() {
        Arrays.fill(first, 0.toByte())
        if (second != null) Arrays.fill(second, 0.toByte())
    }
}

/**
 * Pure-JVM WebAuthn Level 3 PRF extension parser & HMAC-SHA256 evaluator matching
 * `vetra_crypto::passkey::evaluate_passkey_prf`:
 * `HMAC-SHA256(key = secret, msg = SHA-256("WebAuthn PRF\0" || salt))`.
 */
object PasskeyPrfSupport {
    const val KPEX_PASSKEY_HMAC_KEY: String = "KPEX_PASSKEY_HMAC"
    const val KPEX_PASSKEY_PRF_ENABLED_KEY: String = "KPEX_PASSKEY_PRF_ENABLED"
    const val KPEX_PASSKEY_PRF_SECRET_KEY: String = "KPEX_PASSKEY_PRF_SECRET"

    private val PRF_PREFIX = "WebAuthn PRF\u0000".toByteArray(Charsets.UTF_8)
    private val b64UrlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val b64UrlDecoder = Base64.getUrlDecoder()

    fun generateHmacSecretB64Url(): String {
        val raw = ByteArray(32)
        try {
            SecureRandom().nextBytes(raw)
            return b64UrlEncoder.encodeToString(raw)
        } finally {
            Arrays.fill(raw, 0.toByte())
        }
    }

    fun decodeHmacSecretBytes(raw: String): ByteArray? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val hexClean = trimmed.replace(":", "").replace(" ", "")
        if (hexClean.length >= 64 && hexClean.length % 2 == 0 && hexClean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return ByteArray(hexClean.length / 2) { i ->
                hexClean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }
        val decoded = decodeB64UrlFlexible(trimmed) ?: return null
        return decoded.takeIf { it.size >= 32 }
    }

    fun parsePrfExtension(extensions: Map<*, *>?): WebAuthnPrfRequest? {
        val prfMap = extensions?.get("prf") as? Map<*, *> ?: return null
        val eval = parseEvalObject(prfMap["eval"] as? Map<*, *>)
        val byCredRaw = prfMap["evalByCredential"] as? Map<*, *>
        val byCred = LinkedHashMap<String, WebAuthnPrfEvalInputs>()
        byCredRaw?.forEach { (k, v) ->
            val credId = (k as? String)?.trim()?.replace('+', '-')?.replace('/', '_')?.trimEnd('=')
            val evalInputs = parseEvalObject(v as? Map<*, *>)
            if (!credId.isNullOrEmpty() && evalInputs != null) {
                byCred[credId] = evalInputs
            }
        }
        return WebAuthnPrfRequest(eval = eval, evalByCredential = byCred)
    }

    fun evaluatePrfHmacSha256(
        secretBytes: ByteArray,
        inputs: WebAuthnPrfEvalInputs,
    ): WebAuthnPrfOutputs {
        require(secretBytes.isNotEmpty() && inputs.first.isNotEmpty()) {
            "PRF secret and first salt must be non-empty"
        }
        val firstOut = evaluateSingleSalt(secretBytes, inputs.first)
        val secondOut = inputs.second?.takeIf { it.isNotEmpty() }?.let { evaluateSingleSalt(secretBytes, it) }
        return WebAuthnPrfOutputs(first = firstOut, second = secondOut)
    }

    private fun evaluateSingleSalt(secretBytes: ByteArray, salt: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(PRF_PREFIX)
        digest.update(salt)
        val hashedSalt = digest.digest()
        try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(secretBytes, "HmacSHA256"))
            return mac.doFinal(hashedSalt)
        } finally {
            Arrays.fill(hashedSalt, 0.toByte())
        }
    }

    private fun parseEvalObject(map: Map<*, *>?): WebAuthnPrfEvalInputs? {
        if (map == null) return null
        val firstStr = (map["first"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val firstBytes = decodeB64UrlFlexible(firstStr)?.takeIf { it.isNotEmpty() } ?: return null
        val secondStr = (map["second"] as? String)?.takeIf { it.isNotBlank() }
        val secondBytes = secondStr?.let { decodeB64UrlFlexible(it)?.takeIf { b -> b.isNotEmpty() } }
        return WebAuthnPrfEvalInputs(first = firstBytes, second = secondBytes)
    }

    private fun decodeB64UrlFlexible(raw: String): ByteArray? = runCatching {
        val normalized = raw.trim().replace('+', '-').replace('/', '_').trimEnd('=')
        b64UrlDecoder.decode(normalized)
    }.getOrNull()
}
