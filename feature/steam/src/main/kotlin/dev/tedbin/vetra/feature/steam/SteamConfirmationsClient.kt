package dev.tedbin.vetra.feature.steam

import dev.tedbin.vetra.core.vaultapi.VaultHandle
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class SteamConfirmationItem(
    val id: String,
    val nonce: String,
    val headline: String,
    val summary: String,
    val typeLabel: String,
)

class SteamNetworkConsentException(
    val endpointHost: String,
) : SecurityException(
    "Explicit user confirmation is required before contacting $endpointHost",
)

/**
 * Sanitizes any network or parser error message so that Steam secrets, HMAC hashes,
 * session tokens, and cookies can never leak into logs, exceptions, or UI diagnostics.
 */
object SteamSecretSanitizer {
    private val SENSITIVE_QUERY_REGEX = Regex(
        pattern = """(?i)([?&](?:k|ck|access_token|refresh_token|identity_secret|shared_secret|steamLoginSecure)=)[^&\s]+""",
    )
    private val SENSITIVE_COOKIE_REGEX = Regex(
        pattern = """(?i)(steamLoginSecure=)[^;\s,]+""",
    )
    private val SENSITIVE_KV_REGEX = Regex(
        pattern = """(?i)\b(identity_secret|shared_secret|access_token|refresh_token|bearer)\s*[:=]\s*["']?[^\s"',;}]+["']?""",
    )

    fun sanitizeErrorMessage(
        raw: String?,
        fallback: String = "Steam network request failed",
        sensitiveValues: List<String> = emptyList(),
    ): String {
        if (raw.isNullOrBlank()) return fallback
        var cleaned: String = raw
        for (secret in sensitiveValues) {
            if (secret.length >= 4) {
                cleaned = cleaned.replace(secret, "[REDACTED]")
            }
        }
        cleaned = SENSITIVE_QUERY_REGEX.replace(cleaned, "$1[REDACTED]")
        cleaned = SENSITIVE_COOKIE_REGEX.replace(cleaned, "$1[REDACTED]")
        cleaned = SENSITIVE_KV_REGEX.replace(cleaned) { match ->
            "${match.groupValues[1]}=[REDACTED]"
        }
        return cleaned.trim().ifEmpty { fallback }
    }

    fun sanitizeThrowable(
        throwable: Throwable,
        fallback: String = "Steam network request failed",
        sensitiveValues: List<String> = emptyList(),
    ): String {
        if (throwable is SteamNetworkConsentException) {
            return throwable.message ?: fallback
        }
        return sanitizeErrorMessage(
            raw = throwable.message,
            fallback = fallback,
            sensitiveValues = sensitiveValues,
        )
    }
}

/**
 * Standard Steam mobile confirmation HMAC-SHA1 signer:
 * `Base64(HMAC-SHA1(key = Base64Decode(identity_secret), data = be_u64(timestamp) || tag[0..32]))`
 * with deterministic zeroization of all key and intermediate byte buffers in `finally`.
 */
object SteamConfirmationSigner {
    private const val MAX_TAG_BYTES = 32

    fun computeConfirmationHash(
        identitySecretBase64: CharArray,
        tag: String,
        timestampSec: Long,
    ): String {
        var keyBytes: ByteArray? = null
        var tagBytes: ByteArray? = null
        var payload: ByteArray? = null
        var macBytes: ByteArray? = null
        try {
            keyBytes = decodeSteamBase64Secret(identitySecretBase64)
            require(keyBytes.isNotEmpty()) { "identity_secret cannot be empty" }

            val rawTag = tag.toByteArray(StandardCharsets.UTF_8)
            val tagLen = minOf(rawTag.size, MAX_TAG_BYTES)
            tagBytes = rawTag

            payload = ByteArray(8 + tagLen)
            for (i in 0 until 8) {
                payload[i] = ((timestampSec ushr (56 - i * 8)) and 0xFFL).toByte()
            }
            System.arraycopy(rawTag, 0, payload, 8, tagLen)

            val mac = Mac.getInstance("HmacSHA1")
            mac.init(SecretKeySpec(keyBytes, "HmacSHA1"))
            macBytes = mac.doFinal(payload)
            return Base64.getEncoder().encodeToString(macBytes)
        } finally {
            keyBytes?.fill(0)
            tagBytes?.fill(0)
            payload?.fill(0)
            macBytes?.fill(0)
        }
    }

    private fun decodeSteamBase64Secret(secretChars: CharArray): ByteArray {
        val cleaned = CharArray(secretChars.size)
        var outIdx = 0
        var i = 0
        var utf8Bytes: ByteArray? = null
        try {
            while (i < secretChars.size) {
                val c = secretChars[i]
                if (c == '\\' && i + 1 < secretChars.size && secretChars[i + 1] == '/') {
                    cleaned[outIdx++] = '/'
                    i += 2
                    continue
                }
                if (!c.isWhitespace()) {
                    cleaned[outIdx++] = when (c) {
                        '-' -> '+'
                        '_' -> '/'
                        else -> c
                    }
                }
                i++
            }
            val encoded: ByteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(cleaned, 0, outIdx))
            utf8Bytes = ByteArray(encoded.remaining())
            encoded.get(utf8Bytes)
            if (encoded.hasArray()) {
                encoded.array().fill(0)
            }
            return Base64.getDecoder().decode(utf8Bytes)
        } finally {
            cleaned.fill('\u0000')
            utf8Bytes?.fill(0)
        }
    }
}

/**
 * Strictly on-demand Steam trade & market confirmation client.
 * Never performs background polling; refuses any network call unless `userConsented == true`.
 */
class SteamConfirmationsClient(
    private val transport: SteamNetworkTransport = HttpsSteamNetworkTransport(),
) {
    suspend fun fetchConfirmations(
        handle: VaultHandle,
        entryUuid: String,
        steamId: String,
        deviceId: String,
        alignedTimeSec: Long,
        userConsented: Boolean = false,
    ): Result<List<SteamConfirmationItem>> {
        if (!userConsented) {
            return Result.failure(SteamNetworkConsentException(STEAM_COMMUNITY_HOST))
        }
        val tokens = handle.readSteamSessionTokens(entryUuid)
        var accessTokenChars: CharArray? = null
        var hashValue = ""
        var accessTokenForRedaction = ""
        return try {
            val accessBytes = tokens.accessTokenUtf8
                ?: return Result.failure(IllegalStateException("Steam access token not configured"))
            accessTokenChars = utf8BytesToCharArray(accessBytes)
            if (!isValidCookieToken(steamId) || !isValidCookieToken(accessTokenChars)) {
                return Result.failure(IllegalArgumentException("Invalid Steam session cookie characters"))
            }
            accessTokenForRedaction = String(accessTokenChars)
            val cookie = "steamLoginSecure=${steamId}%7C%7C$accessTokenForRedaction"
            hashValue = handle.computeSteamConfirmationHash(entryUuid, "conf", alignedTimeSec)
            val query = buildString {
                append("p=").append(urlEnc(deviceId))
                append("&a=").append(urlEnc(steamId))
                append("&k=").append(urlEnc(hashValue))
                append("&t=").append(alignedTimeSec)
                append("&m=react&tag=conf")
            }
            val url = "https://$STEAM_COMMUNITY_HOST/mobileconf/getlist?$query"
            transport.getConfirmationList(url, cookie)
                .mapCatching { parseConfirmationsJson(it) }
                .recoverCatching { err ->
                    throw IllegalStateException(
                        SteamSecretSanitizer.sanitizeThrowable(
                            throwable = err,
                            fallback = "Failed to load Steam confirmations",
                            sensitiveValues = listOf(accessTokenForRedaction, hashValue, cookie),
                        ),
                    )
                }
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(
                    SteamSecretSanitizer.sanitizeThrowable(
                        throwable = t,
                        fallback = "Failed to load Steam confirmations",
                        sensitiveValues = listOf(accessTokenForRedaction, hashValue),
                    ),
                ),
            )
        } finally {
            tokens.accessTokenUtf8?.fill(0)
            tokens.refreshTokenUtf8?.fill(0)
            accessTokenChars?.fill('\u0000')
        }
    }

    suspend fun respondToConfirmation(
        handle: VaultHandle,
        entryUuid: String,
        steamId: String,
        deviceId: String,
        confirmation: SteamConfirmationItem,
        allow: Boolean,
        alignedTimeSec: Long,
        userConsented: Boolean = false,
    ): Result<Boolean> {
        if (!userConsented) {
            return Result.failure(SteamNetworkConsentException(STEAM_COMMUNITY_HOST))
        }
        val tokens = handle.readSteamSessionTokens(entryUuid)
        var accessTokenChars: CharArray? = null
        var hashValue = ""
        var accessTokenForRedaction = ""
        return try {
            val accessBytes = tokens.accessTokenUtf8
                ?: return Result.failure(IllegalStateException("Steam access token not configured"))
            accessTokenChars = utf8BytesToCharArray(accessBytes)
            if (!isValidCookieToken(steamId) || !isValidCookieToken(accessTokenChars)) {
                return Result.failure(IllegalArgumentException("Invalid Steam session cookie characters"))
            }
            accessTokenForRedaction = String(accessTokenChars)
            val cookie = "steamLoginSecure=${steamId}%7C%7C$accessTokenForRedaction"
            val op = if (allow) "allow" else "cancel"
            hashValue = handle.computeSteamConfirmationHash(entryUuid, op, alignedTimeSec)
            val query = buildString {
                append("op=").append(op)
                append("&p=").append(urlEnc(deviceId))
                append("&a=").append(urlEnc(steamId))
                append("&k=").append(urlEnc(hashValue))
                append("&t=").append(alignedTimeSec)
                append("&m=react&tag=").append(op)
                append("&cid=").append(urlEnc(confirmation.id))
                append("&ck=").append(urlEnc(confirmation.nonce))
            }
            val url = "https://$STEAM_COMMUNITY_HOST/mobileconf/ajaxop?$query"
            transport.executeConfirmationOp(url, cookie)
                .recoverCatching { err ->
                    throw IllegalStateException(
                        SteamSecretSanitizer.sanitizeThrowable(
                            throwable = err,
                            fallback = "Steam confirmation action failed",
                            sensitiveValues = listOf(accessTokenForRedaction, hashValue, cookie),
                        ),
                    )
                }
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(
                    SteamSecretSanitizer.sanitizeThrowable(
                        throwable = t,
                        fallback = "Steam confirmation action failed",
                        sensitiveValues = listOf(accessTokenForRedaction, hashValue),
                    ),
                ),
            )
        } finally {
            tokens.accessTokenUtf8?.fill(0)
            tokens.refreshTokenUtf8?.fill(0)
            accessTokenChars?.fill('\u0000')
        }
    }

    companion object {
        const val STEAM_COMMUNITY_HOST = "steamcommunity.com"

        private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")

        private fun utf8BytesToCharArray(bytes: ByteArray): CharArray {
            val cb = StandardCharsets.UTF_8.decode(ByteBuffer.wrap(bytes))
            val chars = CharArray(cb.remaining())
            cb.get(chars)
            if (cb.hasArray()) {
                cb.array().fill('\u0000')
            }
            return chars
        }

        private fun isValidCookieToken(value: String): Boolean =
            value.isNotBlank() && value.none { it == '\r' || it == '\n' || it == ';' }

        private fun isValidCookieToken(value: CharArray): Boolean =
            value.isNotEmpty() &&
                value.any { !it.isWhitespace() } &&
                value.none { it == '\r' || it == '\n' || it == ';' }

        internal fun parseConfirmationsJson(json: String): List<SteamConfirmationItem> {
            val root = SteamJsonParser.parseObject(json) ?: return emptyList()
            val confList = root["conf"] as? List<*> ?: return emptyList()
            return confList.mapNotNull { item ->
                val obj = item as? Map<*, *> ?: return@mapNotNull null
                val id = obj["id"]?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val nonce = obj["nonce"]?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val headline = (obj["headline"] as? String).orEmpty().ifBlank { "Steam Confirmation" }
                val summaryList = (obj["summary"] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                val summary = summaryList.joinToString(" · ")
                val typeLabel = (obj["type_name"] as? String).orEmpty().ifBlank { "Trade/Login" }
                SteamConfirmationItem(
                    id = id,
                    nonce = nonce,
                    headline = headline,
                    summary = summary,
                    typeLabel = typeLabel,
                )
            }
        }
    }
}

typealias SteamConfirmationClient = SteamConfirmationsClient
