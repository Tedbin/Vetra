package dev.tedbin.vetra.feature.steam

import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URL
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
 * Security invariant: NEVER logs URLs containing hashes, cookies, or session tokens.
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
                val conn = openHttps(url, "GET")
                conn.setRequestProperty("Cookie", cookieHeader)
                try {
                    val body = readBoundedBody(conn)
                    body.contains("\"success\":true") || body.contains("\"success\": true")
                } finally {
                    conn.disconnect()
                }
            }
        }

    private fun openHttps(rawUrl: String, method: String): HttpsURLConnection {
        val uri = URI(rawUrl)
        require(uri.scheme.equals("https", ignoreCase = true)) { "Steam transport requires HTTPS" }
        val host = uri.host?.lowercase().orEmpty()
        require(host == "api.steampowered.com" || host == "steamcommunity.com") {
            "Disallowed Steam host: $host"
        }
        val conn = URL(rawUrl).openConnection() as HttpsURLConnection
        conn.instanceFollowRedirects = false
        conn.requestMethod = method
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        return conn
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
) {
    suspend fun fetchOffsetSeconds(): Result<Long> = transport.postQueryTime().mapCatching { body ->
        val serverTime = Regex(""""server_time"\s*:\s*"?(\d+)"?""")
            .find(body)
            ?.groupValues
            ?.getOrNull(1)
            ?.toLongOrNull()
            ?: error("Missing server_time in Steam QueryTime response")
        (serverTime - localClockSec()).coerceIn(-MAX_OFFSET_SEC, MAX_OFFSET_SEC)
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
        val accessBytes = tokens.accessTokenUtf8
            ?: return Result.failure(IllegalStateException("Steam access token not configured"))
        return try {
            val hash = handle.computeSteamConfirmationHash(entryUuid, "conf", alignedTimeSec)
            val query = buildString {
                append("p=").append(urlEnc(deviceId))
                append("&a=").append(urlEnc(steamId))
                append("&k=").append(urlEnc(hash))
                append("&t=").append(alignedTimeSec)
                append("&m=react&tag=conf")
            }
            val url = "https://steamcommunity.com/mobileconf/getlist?$query"
            val cookie = "steamLoginSecure=${steamId}%7C%7C${accessBytes.decodeToString()}"
            transport.getConfirmationList(url, cookie).map { parseConfirmationsJson(it) }
        } finally {
            accessBytes.fill(0)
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
        val accessBytes = tokens.accessTokenUtf8
            ?: return Result.failure(IllegalStateException("Steam access token not configured"))
        return try {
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
            val cookie = "steamLoginSecure=${steamId}%7C%7C${accessBytes.decodeToString()}"
            transport.executeConfirmationOp(url, cookie)
        } finally {
            accessBytes.fill(0)
            tokens.refreshTokenUtf8?.fill(0)
        }
    }

    companion object {
        private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")

        internal fun parseConfirmationsJson(json: String): List<SteamConfirmationItem> {
            val blockRegex = Regex("""\{[^{}]*"id"\s*:\s*"([^"]+)"[^{}]*"nonce"\s*:\s*"([^"]+)"[^{}]*\}""")
            val headlineRegex = Regex(""""headline"\s*:\s*"([^"]*)"""")
            val summaryRegex = Regex(""""summary"\s*:\s*\[\s*"([^"]*)"""")
            val typeRegex = Regex(""""type_name"\s*:\s*"([^"]*)"""")
            return blockRegex.findAll(json).map { match ->
                val block = match.value
                SteamConfirmationItem(
                    id = match.groupValues[1],
                    nonce = match.groupValues[2],
                    headline = headlineRegex.find(block)?.groupValues?.getOrNull(1).orEmpty().ifBlank { "Steam Confirmation" },
                    summary = summaryRegex.find(block)?.groupValues?.getOrNull(1).orEmpty(),
                    typeLabel = typeRegex.find(block)?.groupValues?.getOrNull(1).orEmpty().ifBlank { "Trade/Login" },
                )
            }.toList()
        }
    }
}
