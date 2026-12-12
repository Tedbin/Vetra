package dev.tedbin.vetra.core.dalverifier

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection

sealed interface DalVerificationResult {
    data object Verified : DalVerificationResult
    data class Rejected(val reason: String) : DalVerificationResult
    data class NetworkError(val reason: String) : DalVerificationResult
}

fun interface AssetLinksFetcher {
    suspend fun fetchAssetLinksJson(rpId: String): Result<String>
}

class HttpsAssetLinksFetcher(
    private val connectTimeoutMs: Int = 5_000,
    private val readTimeoutMs: Int = 5_000,
    private val maxBytes: Int = 65_536,
) : AssetLinksFetcher {
    override suspend fun fetchAssetLinksJson(rpId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanHost = normalizeRpIdHost(rpId)
                ?: error("Invalid RP ID host")
            val uri = URI("https", cleanHost, "/.well-known/assetlinks.json", null)
            val conn = (uri.toURL().openConnection() as? HttpsURLConnection)
                ?: error("HTTPS connection required for DAL verification")
            conn.instanceFollowRedirects = false
            conn.requestMethod = "GET"
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.setRequestProperty("Accept", "application/json")
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("HTTP $code from assetlinks.json")
                }
                conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(4096)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        total += read
                        if (total > maxBytes) {
                            error("assetlinks.json exceeds $maxBytes byte safety cap")
                        }
                        out.write(buf, 0, read)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            } finally {
                conn.disconnect()
            }
        }
    }
}

/**
 * Digital Asset Links verifier for Android Passkeys and Autofill app-to-web origin binding.
 *
 * Strictly enforces:
 * - HTTPS-only `/.well-known/assetlinks.json` retrieval (no redirects, 64 KiB cap)
 * - Exact `delegate_permission/common.get_login_creds` relation
 * - `namespace == "android_app"`, exact `package_name`, and normalized 64-hex SHA-256 cert fingerprint
 * - Bounded TTL cache (max 256 entries; 15 min verified, 2 min rejected)
 */
class DalVerifier(
    private val fetcher: AssetLinksFetcher = HttpsAssetLinksFetcher(),
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val verifiedTtlMs: Long = 15L * 60L * 1000L,
    private val rejectedTtlMs: Long = 2L * 60L * 1000L,
    private val maxCacheEntries: Int = MAX_CACHE_ENTRIES,
) {
    private data class CacheEntry(
        val result: DalVerificationResult,
        val expiresAtMs: Long,
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    suspend fun verifyAndroidApp(
        rpId: String,
        packageName: String,
        signingCertSha256: String,
    ): DalVerificationResult {
        val cleanHost = normalizeRpIdHost(rpId)
            ?: return DalVerificationResult.Rejected("Invalid RP ID host")
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty()) {
            return DalVerificationResult.Rejected("Empty package name")
        }
        val normalizedFingerprint = normalizeSha256Fingerprint(signingCertSha256)
            ?: return DalVerificationResult.Rejected("Invalid SHA-256 certificate fingerprint")

        val cacheKey = "$cleanHost|$cleanPkg|$normalizedFingerprint"
        val now = clockEpochMs()
        cache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { return it.result }

        val fetchResult = fetcher.fetchAssetLinksJson(cleanHost)
        val json = fetchResult.getOrElse { err ->
            return DalVerificationResult.NetworkError(err.message ?: "Network error")
        }

        val verified = evaluateAssetLinksJson(
            json = json,
            packageName = cleanPkg,
            normalizedFingerprint = normalizedFingerprint,
        )
        val result = if (verified) {
            DalVerificationResult.Verified
        } else {
            DalVerificationResult.Rejected("No matching DAL statement for $cleanPkg on $cleanHost")
        }
        val ttl = if (verified) verifiedTtlMs else rejectedTtlMs
        pruneCacheIfNeeded(now)
        cache[cacheKey] = CacheEntry(result, now + ttl)
        return result
    }

    fun clearCache() {
        cache.clear()
    }

    private fun pruneCacheIfNeeded(now: Long) {
        if (cache.size < maxCacheEntries) return
        cache.entries.removeIf { it.value.expiresAtMs <= now }
        while (cache.size >= maxCacheEntries) {
            val oldestKey = cache.entries.minByOrNull { it.value.expiresAtMs }?.key ?: break
            cache.remove(oldestKey)
        }
    }

    companion object {
        const val REQUIRED_RELATION = "delegate_permission/common.get_login_creds"
        const val MAX_CACHE_ENTRIES = 256

        fun normalizeSha256Fingerprint(raw: String): String? {
            val cleaned = raw.replace(":", "").replace(" ", "").trim().uppercase()
            if (cleaned.length != 64) return null
            if (!cleaned.all { it in '0'..'9' || it in 'A'..'F' }) return null
            return cleaned
        }

        fun evaluateAssetLinksJson(
            json: String,
            packageName: String,
            normalizedFingerprint: String,
        ): Boolean {
            val statements = parseAssetLinksStatements(json) ?: return false
            return statements.any { stmt ->
                stmt.relations.contains(REQUIRED_RELATION) &&
                    stmt.namespace == "android_app" &&
                    stmt.packageName == packageName &&
                    stmt.sha256CertFingerprints.any { fp ->
                        normalizeSha256Fingerprint(fp) == normalizedFingerprint
                    }
            }
        }
    }
}

internal fun normalizeRpIdHost(rpId: String): String? {
    val trimmed = rpId.trim().lowercase().trimEnd('.')
    if (trimmed.isEmpty() || trimmed.length > 253) return null
    if (trimmed.all { it.isDigit() || it == '.' }) return null
    if (!trimmed.contains('.')) return null
    val labels = trimmed.split('.')
    if (labels.any { label ->
            label.isEmpty() ||
                label.length > 63 ||
                label.startsWith('-') ||
                label.endsWith('-') ||
                !label.all { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '-' }
        }
    ) {
        return null
    }
    return trimmed
}

internal data class AssetLinkStatement(
    val relations: List<String>,
    val namespace: String?,
    val packageName: String?,
    val sha256CertFingerprints: List<String>,
)

/**
 * Minimal, dependency-free strict JSON parser for `assetlinks.json` statement arrays so
 * `:core:dal-verifier` runs identically on pure JVM unit tests and Android runtime without
 * pulling third-party JSON or HTTP libraries.
 */
internal fun parseAssetLinksStatements(json: String): List<AssetLinkStatement>? {
    val parser = MinimalJsonParser(json)
    val root = runCatching { parser.parseValue() }.getOrNull() as? List<*> ?: return null
    return root.mapNotNull { item ->
        val obj = item as? Map<*, *> ?: return@mapNotNull null
        val relations = (obj["relation"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val target = obj["target"] as? Map<*, *> ?: return@mapNotNull null
        val namespace = target["namespace"] as? String
        val pkg = target["package_name"] as? String
        val fingerprints = (target["sha256_cert_fingerprints"] as? List<*>)
            ?.mapNotNull { it as? String }
            ?: emptyList()
        AssetLinkStatement(relations, namespace, pkg, fingerprints)
    }
}

private class MinimalJsonParser(
    private val src: String,
    private val maxDepth: Int = 16,
) {
    private var pos = 0

    fun parseValue(depth: Int = 0): Any? {
        if (depth > maxDepth) error("JSON nesting depth exceeds $maxDepth")
        skipWs()
        if (pos >= src.length) error("Unexpected EOF")
        return when (src[pos]) {
            '[' -> parseArray(depth + 1)
            '{' -> parseObject(depth + 1)
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", null)
            else -> parseNumber()
        }
    }

    private fun parseArray(depth: Int): List<Any?> {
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
                else -> error("Expected ',' or ']' at $pos")
            }
        }
    }

    private fun parseObject(depth: Int): Map<String, Any?> {
        expect('{')
        val map = LinkedHashMap<String, Any?>()
        skipWs()
        if (peek() == '}') {
            pos++
            return map
        }
        while (true) {
            skipWs()
            val key = parseString()
            skipWs()
            expect(':')
            val value = parseValue(depth)
            map[key] = value
            skipWs()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return map
                }
                else -> error("Expected ',' or '}' at $pos")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            when (ch) {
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
                            if (pos + 4 > src.length) error("Truncated unicode escape")
                            val hex = src.substring(pos, pos + 4)
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> error("Invalid escape \\$esc")
                    }
                }
                else -> sb.append(ch)
            }
        }
        error("Unterminated string")
    }

    private fun parseLiteral(expected: String, value: Any?): Any? {
        if (!src.startsWith(expected, pos)) error("Expected $expected")
        pos += expected.length
        return value
    }

    private fun parseNumber(): Number {
        val start = pos
        while (pos < src.length && src[pos] in "-0123456789.eE+") pos++
        val token = src.substring(start, pos)
        return token.toLongOrNull() ?: token.toDouble()
    }

    private fun skipWs() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'

    private fun expect(c: Char) {
        if (pos >= src.length || src[pos] != c) error("Expected '$c' at $pos")
        pos++
    }
}
