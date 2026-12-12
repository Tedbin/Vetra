package dev.tedbin.vetra.feature.steam

import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

data class SteamConfirmationItem(
    val id: String,
    val nonce: String,
    val headline: String,
    val summary: String,
    val typeLabel: String,
)

interface SteamNetworkTransport {
    suspend fun postQueryTime(): Result<String>
    suspend fun getConfirmationList(url: String, cookieHeader: String): Result<String>
    suspend fun executeConfirmationOp(url: String, cookieHeader: String): Result<Boolean>
}

/**
 * Strict HTTPS-only Steam transport.
 * Security invariants:
 * - NEVER logs URLs containing hashes, cookies, or session tokens.
 * - Rejects non-HTTPS, non-default ports, userinfo, and disallowed hosts.
 * - Rejects CRLF / semicolon injection in Cookie headers.
 */
class HttpsSteamNetworkTransport(
    private val timeoutMs: Int = 8_000,
    private val maxResponseBytes: Int = 262_144,
) : SteamNetworkTransport {
    override suspend fun postQueryTime(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = openHttps("https://api.steampowered.com/ITwoFactorService/QueryTime/v1/", "POST")
            conn.doOutput = true
            conn.setRequestProperty("Content-Length", "0")
            try {
                conn.outputStream.use { /* empty POST body */ }
                readBoundedBody(conn)
            } finally {
                conn.disconnect()
            }
        }
    }

    override suspend fun getConfirmationList(url: String, cookieHeader: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                validateCookieHeader(cookieHeader)
                val conn = openHttps(url, "GET")
                conn.setRequestProperty("Cookie", cookieHeader)
                try {
                    readBoundedBody(conn)
                } finally {
                    conn.disconnect()
                }
            }
        }

    override suspend fun executeConfirmationOp(url: String, cookieHeader: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                validateCookieHeader(cookieHeader)
                val conn = openHttps(url, "GET")
                conn.setRequestProperty("Cookie", cookieHeader)
                try {
                    val body = readBoundedBody(conn)
                    val parsed = SteamJsonParser.parseObject(body)
                    parsed?.get("success") == true
                } finally {
                    conn.disconnect()
                }
            }
        }

    private fun openHttps(rawUrl: String, method: String): HttpsURLConnection {
        val uri = URI.create(rawUrl)
        require(uri.scheme.equals("https", ignoreCase = true)) { "Steam transport requires HTTPS" }
        require(uri.port == -1 && uri.rawUserInfo == null) { "Disallowed port or userInfo in Steam URL" }
        val host = uri.host?.lowercase().orEmpty()
        require(host == "api.steampowered.com" || host == "steamcommunity.com") {
            "Disallowed Steam host: $host"
        }
        val conn = uri.toURL().openConnection() as HttpsURLConnection
        conn.instanceFollowRedirects = false
        conn.requestMethod = method
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        return conn
    }

    private fun validateCookieHeader(cookieHeader: String) {
        require(!cookieHeader.contains('\r') && !cookieHeader.contains('\n') && !cookieHeader.contains(';')) {
            "Invalid control or delimiter characters in Steam cookie header"
        }
    }

    private fun readBoundedBody(conn: HttpsURLConnection): String {
        val code = conn.responseCode
        if (code !in 200..299) error("Steam HTTP $code")
        return conn.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var total = 0
            while (true) {
                val r = input.read(buf)
                if (r < 0) break
                total += r
                if (total > maxResponseBytes) error("Steam response exceeds safety limit")
                out.write(buf, 0, r)
            }
            out.toString(Charsets.UTF_8.name())
        }
    }
}

class SteamTimeAligner(
    private val transport: SteamNetworkTransport = HttpsSteamNetworkTransport(),
    private val localClockSec: () -> Long = { System.currentTimeMillis() / 1000L },
    private val monotonicSec: () -> Long = { System.nanoTime() / 1_000_000_000L },
) {
    @Volatile
    private var anchoredServerTimeSec: Long? = null

    @Volatile
    private var anchoredMonotonicSec: Long = 0L

    suspend fun fetchOffsetSeconds(): Result<Long> = transport.postQueryTime().mapCatching { body ->
        val root = SteamJsonParser.parseObject(body)
        val respObj = root?.get("response") as? Map<*, *>
        val rawServerTime = respObj?.get("server_time")
        val serverTime = when (rawServerTime) {
            is Number -> rawServerTime.toLong()
            is String -> rawServerTime.toLongOrNull()
            else -> null
        } ?: error("Missing server_time in Steam QueryTime response")
        anchoredServerTimeSec = serverTime
        anchoredMonotonicSec = monotonicSec()
        (serverTime - localClockSec()).coerceIn(-MAX_OFFSET_SEC, MAX_OFFSET_SEC)
    }

    fun alignedNowEpochSec(fallbackOffsetSec: Long = 0L): Long {
        val serverBase = anchoredServerTimeSec
        return if (serverBase != null) {
            serverBase + (monotonicSec() - anchoredMonotonicSec).coerceAtLeast(0L)
        } else {
            localClockSec() + fallbackOffsetSec
        }
    }

    companion object {
        const val MAX_OFFSET_SEC: Long = 86_400L
    }
}

class SteamConfirmationClient(
    private val transport: SteamNetworkTransport = HttpsSteamNetworkTransport(),
) {
    suspend fun fetchConfirmations(
        handle: VaultHandle,
        entryUuid: String,
        steamId: String,
        deviceId: String,
        alignedTimeSec: Long,
    ): Result<List<SteamConfirmationItem>> {
        val tokens = handle.readSteamSessionTokens(entryUuid)
        return try {
            val accessBytes = tokens.accessTokenUtf8
                ?: return Result.failure(IllegalStateException("Steam access token not configured"))
            val cookie = buildValidatedCookie(steamId, accessBytes.decodeToString())
                ?: return Result.failure(IllegalArgumentException("Invalid Steam session cookie characters"))
            val hash = handle.computeSteamConfirmationHash(entryUuid, "conf", alignedTimeSec)
            val query = buildString {
                append("p=").append(urlEnc(deviceId))
                append("&a=").append(urlEnc(steamId))
                append("&k=").append(urlEnc(hash))
                append("&t=").append(alignedTimeSec)
                append("&m=react&tag=conf")
            }
            val url = "https://steamcommunity.com/mobileconf/getlist?$query"
            transport.getConfirmationList(url, cookie).map { parseConfirmationsJson(it) }
        } finally {
            tokens.accessTokenUtf8?.fill(0)
            tokens.refreshTokenUtf8?.fill(0)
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
    ): Result<Boolean> {
        val tokens = handle.readSteamSessionTokens(entryUuid)
        return try {
            val accessBytes = tokens.accessTokenUtf8
                ?: return Result.failure(IllegalStateException("Steam access token not configured"))
            val cookie = buildValidatedCookie(steamId, accessBytes.decodeToString())
                ?: return Result.failure(IllegalArgumentException("Invalid Steam session cookie characters"))
            val op = if (allow) "allow" else "cancel"
            val hash = handle.computeSteamConfirmationHash(entryUuid, op, alignedTimeSec)
            val query = buildString {
                append("op=").append(op)
                append("&p=").append(urlEnc(deviceId))
                append("&a=").append(urlEnc(steamId))
                append("&k=").append(urlEnc(hash))
                append("&t=").append(alignedTimeSec)
                append("&m=react&tag=").append(op)
                append("&cid=").append(urlEnc(confirmation.id))
                append("&ck=").append(urlEnc(confirmation.nonce))
            }
            val url = "https://steamcommunity.com/mobileconf/ajaxop?$query"
            transport.executeConfirmationOp(url, cookie)
        } finally {
            tokens.accessTokenUtf8?.fill(0)
            tokens.refreshTokenUtf8?.fill(0)
        }
    }

    companion object {
        private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")

        private fun buildValidatedCookie(steamId: String, accessToken: String): String? {
            if (steamId.any { it == '\r' || it == '\n' || it == ';' }) return null
            if (accessToken.any { it == '\r' || it == '\n' || it == ';' }) return null
            return "steamLoginSecure=${steamId}%7C%7C$accessToken"
        }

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

private class SteamJsonParser(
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
            val parser = SteamJsonParser(json)
            val result = parser.parseValue() as? Map<*, *> ?: return null
            @Suppress("UNCHECKED_CAST")
            result as Map<String, Any?>
        }.getOrNull()
    }
}
