package dev.tedbin.vetra.core.iconloader

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/**
 * Privacy-first HTTPS-only favicon fetcher gated behind explicit user opt-in (`enabled`).
 *
 * Security invariants:
 * - Strictly HTTPS (`HttpsURLConnection`) only; rejects private/local hosts, DNS-resolved
 *   loopback/RFC1918/CGNAT/ULA/link-local/multicast IPs, and HTTP redirects.
 * - Hard 128 KiB payload cap and 5-second connect/read timeouts.
 * - Atomic disk cache writes under `cacheDir/favicons/` with magic-byte validation on read & write.
 * - Never exposes network client types via public API.
 */
class FaviconFetcher(
    context: Context,
    private val maxCacheFiles: Int = 128,
) {
    private val cacheDir: File = File(context.applicationContext.cacheDir, "favicons").apply { mkdirs() }

    suspend fun fetchFaviconBytes(
        rawUrl: String,
        enabled: Boolean,
    ): ByteArray? {
        if (!enabled) return null
        val host = extractSafeHttpsHost(rawUrl) ?: return null
        return withContext(Dispatchers.IO) {
            val cacheFile = File(cacheDir, "${sha256Hex(host)}.ico")
            if (cacheFile.isFile && cacheFile.length() in 1..MAX_FAVICON_BYTES) {
                val cached = runCatching { cacheFile.readBytes() }.getOrNull()
                if (cached != null && cached.size <= MAX_FAVICON_BYTES && looksLikeSupportedImage(cached)) {
                    cacheFile.setLastModified(System.currentTimeMillis())
                    return@withContext cached
                } else {
                    runCatching { cacheFile.delete() }
                }
            }

            if (!resolvesOnlyToPublicAddresses(host)) return@withContext null
            val bytes = downloadHttpsCapped("https://$host/favicon.ico") ?: return@withContext null
            if (!looksLikeSupportedImage(bytes)) return@withContext null
            runCatching {
                writeAtomically(cacheFile, bytes)
                pruneDiskLru()
            }
            bytes
        }
    }

    fun clearCache() {
        cacheDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val tmp = File(cacheDir, "${target.name}.${System.nanoTime()}.tmp")
        try {
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
                tmp.delete()
            }
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        }
    }

    private fun downloadHttpsCapped(targetUrl: String): ByteArray? = runCatching {
        val rawConn = URL(targetUrl).openConnection()
        val conn = rawConn as? HttpsURLConnection ?: return@runCatching null
        conn.apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "Vetra-IconLoader/1.0")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.use { stream ->
                val data = stream.readNBytes(MAX_FAVICON_BYTES + 1)
                if (data.isEmpty() || data.size > MAX_FAVICON_BYTES) null else data
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun pruneDiskLru() {
        val files = cacheDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        if (files.size <= maxCacheFiles) return
        files.sortedBy { it.lastModified() }
            .take(files.size - maxCacheFiles)
            .forEach { runCatching { it.delete() } }
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }

    companion object {
        const val MAX_FAVICON_BYTES = 128 * 1024

        private val DNS_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
        private val NUMERIC_OR_HEX_LABEL_REGEX = Regex("^(?:\\d+|0x[0-9a-f]+)$")
        private val FORBIDDEN_SUFFIXES = listOf(".local", ".internal", ".lan", ".home.arpa", ".localhost")

        internal fun extractSafeHttpsHost(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("androidapp://", ignoreCase = true)) return null
            val normalized = if ("://" in trimmed) trimmed else "https://$trimmed"
            val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
            if (!uri.scheme.equals("https", ignoreCase = true)) return null
            val host = uri.host?.lowercase()?.trim()?.trimEnd('.') ?: return null
            if (host.isEmpty() || host.length > 253 || '.' !in host || ':' in host) return null
            if (host == "localhost" || FORBIDDEN_SUFFIXES.any { host.endsWith(it) }) return null
            val labels = host.split('.')
            if (labels.size < 2 || labels.any { !DNS_LABEL_REGEX.matches(it) }) return null
            // Reject numeric/octal/hex IPv4 tricks (e.g. 127.0.0.1, 0x7f.0.0.1, 2130706433)
            if (labels.all { NUMERIC_OR_HEX_LABEL_REGEX.matches(it) }) return null
            return host
        }

        internal fun isPublicRoutableAddress(address: InetAddress): Boolean {
            if (
                address.isAnyLocalAddress ||
                address.isLoopbackAddress ||
                address.isLinkLocalAddress ||
                address.isSiteLocalAddress ||
                address.isMulticastAddress
            ) {
                return false
            }
            return when (address) {
                is Inet4Address -> isPublicIpv4(address.address)
                is Inet6Address -> {
                    val bytes = address.address
                    // Reject IPv6 ULA fc00::/7
                    if ((bytes[0].toInt() and 0xFE) == 0xFC) return false
                    // Reject IPv4-mapped IPv6 (::ffff:0:0/96) pointing to non-public IPv4
                    val isIpv4Mapped = (0..9).all { bytes[it] == 0.toByte() } &&
                        bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
                    if (isIpv4Mapped) {
                        val v4 = bytes.copyOfRange(12, 16)
                        val v4Addr = runCatching { InetAddress.getByAddress(v4) }.getOrNull()
                        if (v4Addr == null || !isPublicRoutableAddress(v4Addr)) return false
                    }
                    true
                }
                else -> false
            }
        }

        private fun isPublicIpv4(bytes: ByteArray): Boolean {
            if (bytes.size != 4) return false
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // 0.0.0.0/8, 10.0.0.0/8, 100.64.0.0/10 (CGNAT), 127.0.0.0/8, 169.254.0.0/16,
            // 172.16.0.0/12, 192.168.0.0/16, 224.0.0.0/4+
            return when {
                b0 == 0 || b0 == 10 || b0 == 127 || b0 >= 224 -> false
                b0 == 100 && b1 in 64..127 -> false
                b0 == 169 && b1 == 254 -> false
                b0 == 172 && b1 in 16..31 -> false
                b0 == 192 && b1 == 168 -> false
                else -> true
            }
        }

        internal fun resolvesOnlyToPublicAddresses(host: String): Boolean {
            val resolved = runCatching { InetAddress.getAllByName(host) }.getOrNull() ?: return false
            if (resolved.isEmpty()) return false
            return resolved.all { isPublicRoutableAddress(it) }
        }

        internal fun looksLikeSupportedImage(bytes: ByteArray): Boolean {
            if (bytes.size < 4) return false
            val isPng = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
            val isIco = bytes[0] == 0x00.toByte() && bytes[1] == 0x00.toByte() &&
                bytes[2] == 0x01.toByte() && bytes[3] == 0x00.toByte()
            val isJpg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte()
            val isWebp = bytes.size >= 12 &&
                bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
                bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
            return isPng || isIco || isJpg || isWebp
        }
    }
}
