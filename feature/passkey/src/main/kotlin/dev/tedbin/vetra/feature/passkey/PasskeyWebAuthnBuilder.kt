package dev.tedbin.vetra.feature.passkey

import dev.tedbin.vetra.core.model.PasskeyAssertionResult
import dev.tedbin.vetra.core.model.PasskeyRegistrationResult
import java.security.MessageDigest
import java.util.Base64

internal data class ParsedWebAuthnGetRequest(
    val rpId: String,
    val challenge: String,
    val allowCredentialIds: List<String>,
    val hasPrfExtension: Boolean = false,
    val prfRequest: WebAuthnPrfRequest? = null,
)

internal data class ParsedWebAuthnCreateRequest(
    val rpId: String,
    val rpName: String,
    val challenge: String,
    val userHandle: ByteArray,
    val userName: String,
    val userDisplayName: String,
    val excludeCredentialIds: List<String> = emptyList(),
    val hasPrfExtension: Boolean = false,
    val prfRequest: WebAuthnPrfRequest? = null,
)

/**
 * Compatibility record for KeePassXC / KDBX `KPEX_PASSKEY_HMAC` secret material
 * reserved for WebAuthn `hmac-secret` / `prf` extension interoperability.
 */
data class KpexPasskeyHmacMetadata(
    val rawValue: String,
    val decodedSecretBytes: ByteArray?,
    val prfSupported: Boolean,
)

/**
 * Pure-JVM W3C WebAuthn Level 2 JSON parser & PublicKeyCredential response builder.
 *
 * Security invariants:
 * - Strict depth-bounded JSON parsing (never regex), rejecting trailing garbage.
 * - Non-blank `challenge` required for both assertion and registration requests.
 * - Proper RFC 8259 string escaping when serializing `clientDataJSON` and response JSON.
 * - Base64URL without padding for all binary fields per WebAuthn specification.
 */
object PasskeyWebAuthnBuilder {

    const val KPEX_PASSKEY_HMAC_KEY: String = "KPEX_PASSKEY_HMAC"

    private val b64UrlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val b64UrlDecoder = Base64.getUrlDecoder()

    /**
     * Reads `KPEX_PASSKEY_HMAC` from KDBX custom fields (supporting Base64URL, Base64, or Hex)
     * to preserve forward compatibility with WebAuthn PRF / hmac-secret extensions.
     */
    fun parseKpexPasskeyHmac(customFields: Map<String, String>): KpexPasskeyHmacMetadata? {
        val raw = customFields[KPEX_PASSKEY_HMAC_KEY]
            ?: customFields.entries.firstOrNull { it.key.equals(KPEX_PASSKEY_HMAC_KEY, ignoreCase = true) }?.value
            ?: return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val decoded = decodeHexOrNull(trimmed) ?: decodeBase64UrlFlexible(trimmed)
        return KpexPasskeyHmacMetadata(
            rawValue = trimmed,
            decodedSecretBytes = decoded,
            prfSupported = decoded != null && decoded.size >= 32,
        )
    }

    internal fun parseGetRequest(requestJson: String): ParsedWebAuthnGetRequest? {
        val root = StrictWebAuthnJsonParser.parseObject(requestJson) ?: return null
        val rpId = (root["rpId"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val challenge = (root["challenge"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val allowCreds = (root["allowCredentials"] as? List<*>)
            ?.mapNotNull { item -> (item as? Map<*, *>)?.get("id") as? String }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val extensions = root["extensions"] as? Map<*, *>
        return ParsedWebAuthnGetRequest(
            rpId = rpId,
            challenge = challenge,
            allowCredentialIds = allowCreds,
            hasPrfExtension = extensions?.containsKey("prf") == true,
            prfRequest = PasskeyPrfSupport.parsePrfExtension(extensions),
        )
    }

    internal fun parseCreateRequest(requestJson: String): ParsedWebAuthnCreateRequest? {
        val root = StrictWebAuthnJsonParser.parseObject(requestJson) ?: return null
        val rp = root["rp"] as? Map<*, *> ?: return null
        val rpId = (rp["id"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val rpName = (rp["name"] as? String).orEmpty().ifBlank { rpId }
        val challenge = (root["challenge"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val user = root["user"] as? Map<*, *> ?: return null
        val userIdStr = (user["id"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val userHandle = decodeBase64UrlFlexible(userIdStr) ?: return null
        val userName = (user["name"] as? String).orEmpty().ifBlank { rpId }
        val userDisplayName = (user["displayName"] as? String).orEmpty().ifBlank { userName }
        val excludeCreds = (root["excludeCredentials"] as? List<*>)
            ?.mapNotNull { item -> (item as? Map<*, *>)?.get("id") as? String }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val extensions = root["extensions"] as? Map<*, *>
        return ParsedWebAuthnCreateRequest(
            rpId = rpId,
            rpName = rpName,
            challenge = challenge,
            userHandle = userHandle,
            userName = userName,
            userDisplayName = userDisplayName,
            excludeCredentialIds = excludeCreds,
            hasPrfExtension = extensions?.containsKey("prf") == true,
            prfRequest = PasskeyPrfSupport.parsePrfExtension(extensions),
        )
    }

    fun buildClientDataJson(
        type: String,
        challenge: String,
        origin: String,
        crossOrigin: Boolean = false,
    ): ByteArray {
        val json = buildString {
            append('{')
            append("\"type\":\"").append(escapeJson(type)).append("\",")
            append("\"challenge\":\"").append(escapeJson(challenge)).append("\",")
            append("\"origin\":\"").append(escapeJson(origin)).append("\",")
            append("\"crossOrigin\":").append(crossOrigin)
            append('}')
        }
        return json.toByteArray(Charsets.UTF_8)
    }

    fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    fun buildGetAssertionResponseJson(
        credentialIdB64Url: String,
        clientDataJson: ByteArray,
        assertion: PasskeyAssertionResult,
        prfOutputs: WebAuthnPrfOutputs? = null,
    ): String {
        val clientDataB64 = b64UrlEncoder.encodeToString(clientDataJson)
        val authDataB64 = b64UrlEncoder.encodeToString(assertion.authenticatorData)
        val sigB64 = b64UrlEncoder.encodeToString(assertion.signature)
        val userHandleB64 = b64UrlEncoder.encodeToString(assertion.userHandle)
        val extJson = buildPrfExtensionResultsJson(prfEnabled = false, prfOutputs = prfOutputs)
        return buildString {
            append('{')
            append("\"id\":\"").append(escapeJson(credentialIdB64Url)).append("\",")
            append("\"rawId\":\"").append(escapeJson(credentialIdB64Url)).append("\",")
            append("\"type\":\"public-key\",")
            append("\"authenticatorAttachment\":\"platform\",")
            append("\"response\":{")
            append("\"clientDataJSON\":\"").append(clientDataB64).append("\",")
            append("\"authenticatorData\":\"").append(authDataB64).append("\",")
            append("\"signature\":\"").append(sigB64).append("\",")
            append("\"userHandle\":\"").append(userHandleB64).append('"')
            append("},")
            append("\"clientExtensionResults\":").append(extJson)
            append('}')
        }
    }

    fun buildCreateRegistrationResponseJson(
        clientDataJson: ByteArray,
        registration: PasskeyRegistrationResult,
        prfEnabled: Boolean = false,
        prfOutputs: WebAuthnPrfOutputs? = null,
    ): String {
        val clientDataB64 = b64UrlEncoder.encodeToString(clientDataJson)
        val attestationB64 = b64UrlEncoder.encodeToString(registration.attestationObject)
        val authDataB64 = b64UrlEncoder.encodeToString(registration.authenticatorData)
        val extJson = buildPrfExtensionResultsJson(prfEnabled = prfEnabled || prfOutputs != null, prfOutputs = prfOutputs)
        return buildString {
            append('{')
            append("\"id\":\"").append(escapeJson(registration.credentialIdB64Url)).append("\",")
            append("\"rawId\":\"").append(escapeJson(registration.credentialIdB64Url)).append("\",")
            append("\"type\":\"public-key\",")
            append("\"authenticatorAttachment\":\"platform\",")
            append("\"response\":{")
            append("\"clientDataJSON\":\"").append(clientDataB64).append("\",")
            append("\"attestationObject\":\"").append(attestationB64).append("\",")
            append("\"authenticatorData\":\"").append(authDataB64).append("\",")
            append("\"transports\":[\"internal\",\"hybrid\"]")
            append("},")
            append("\"clientExtensionResults\":").append(extJson)
            append('}')
        }
    }

    private fun buildPrfExtensionResultsJson(
        prfEnabled: Boolean,
        prfOutputs: WebAuthnPrfOutputs?,
    ): String {
        if (!prfEnabled && prfOutputs == null) return "{}"
        return buildString {
            append("{\"prf\":{")
            var hasField = false
            if (prfEnabled) {
                append("\"enabled\":true")
                hasField = true
            }
            if (prfOutputs != null) {
                if (hasField) append(',')
                append("\"results\":{\"first\":\"")
                    .append(b64UrlEncoder.encodeToString(prfOutputs.first)).append('"')
                if (prfOutputs.second != null) {
                    append(",\"second\":\"").append(b64UrlEncoder.encodeToString(prfOutputs.second)).append('"')
                }
                append('}')
            }
            append("}}")
        }
    }

    private fun decodeHexOrNull(raw: String): ByteArray? {
        val clean = raw.replace(":", "").replace(" ", "")
        if (clean.length < 64 || clean.length % 2 != 0) return null
        if (!clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun decodeBase64UrlFlexible(encoded: String): ByteArray? = runCatching {
        val normalized = encoded.trim().replace('+', '-').replace('/', '_').trimEnd('=')
        b64UrlDecoder.decode(normalized)
    }.getOrNull()

    private fun escapeJson(value: String): String = buildString(value.length + 8) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append("\\u%04x".format(ch.code))
                } else {
                    append(ch)
                }
            }
        }
    }
}

internal class StrictWebAuthnJsonParser(
    private val src: String,
    private val maxDepth: Int = 16,
) {
    private var pos = 0

    fun parseValue(depth: Int = 0): Any? {
        if (depth > maxDepth) error("JSON depth exceeded")
        skipWs()
        if (pos >= src.length) error("EOF")
        return when (src[pos]) {
            '{' -> parseObj(depth + 1)
            '[' -> parseArr(depth + 1)
            '"' -> parseStr()
            't' -> parseLit("true", true)
            'f' -> parseLit("false", false)
            'n' -> parseLit("null", null)
            else -> parseNum()
        }
    }

    private fun parseObj(depth: Int): Map<String, Any?> {
        expect('{')
        val map = LinkedHashMap<String, Any?>()
        skipWs()
        if (peek() == '}') {
            pos++
            return map
        }
        while (true) {
            skipWs()
            val k = parseStr()
            skipWs()
            expect(':')
            map[k] = parseValue(depth)
            skipWs()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return map
                }
                else -> error("Expected ',' or '}'")
            }
        }
    }

    private fun parseArr(depth: Int): List<Any?> {
        expect('[')
        val list = mutableListOf<Any?>()
        skipWs()
        if (peek() == ']') {
            pos++
            return list
        }
        while (true) {
            list.add(parseValue(depth))
            skipWs()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return list
                }
                else -> error("Expected ',' or ']'")
            }
        }
    }

    private fun parseStr(): String {
        expect('"')
        val sb = StringBuilder()
        while (pos < src.length) {
            when (val ch = src[pos++]) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= src.length) error("Unterminated escape")
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) error("Truncated unicode")
                            sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                            pos += 4
                        }
                        else -> error("Invalid escape")
                    }
                }
                else -> sb.append(ch)
            }
        }
        error("Unterminated string")
    }

    private fun parseLit(lit: String, v: Any?): Any? {
        if (!src.startsWith(lit, pos)) error("Expected $lit")
        pos += lit.length
        return v
    }

    private fun parseNum(): Number {
        val start = pos
        while (pos < src.length && src[pos] in "-0123456789.eE+") pos++
        val tok = src.substring(start, pos)
        return tok.toLongOrNull() ?: tok.toDouble()
    }

    private fun skipWs() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'
    private fun expect(c: Char) {
        if (pos >= src.length || src[pos] != c) error("Expected $c")
        pos++
    }

    companion object {
        fun parseObject(json: String): Map<String, Any?>? = runCatching {
            val parser = StrictWebAuthnJsonParser(json)
            val result = parser.parseValue() as? Map<*, *> ?: return null
            parser.skipWs()
            if (parser.pos != json.length) return null
            @Suppress("UNCHECKED_CAST")
            result as Map<String, Any?>
        }.getOrNull()
    }
}
