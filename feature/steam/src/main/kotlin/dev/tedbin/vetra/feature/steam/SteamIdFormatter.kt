package dev.tedbin.vetra.feature.steam

import androidx.compose.runtime.Immutable
import java.io.ByteArrayOutputStream
import java.util.UUID

enum class SteamBindMethod {
    MAFILE,
    SECRET_ONLY,
    CREDENTIALS,
    QR_LOGIN,
}

@Immutable
data class SteamIdBundle(
    val steamId64: String,
    val steamId3: String,
    val steamId2: String,
    val friendCode: String,
    val accountId32: Long,
)

object SteamIdFormatter {
    private const val STEAM_ID64_BASE = 76561197960265728L
    private const val MAX_ACCOUNT_ID32 = 0xFFFFFFFFL
    private val STEAM_ID3_REGEX = Regex("""^\[U:1:(\d+)]$""", RegexOption.IGNORE_CASE)
    private val STEAM_ID2_REGEX = Regex("""^STEAM_[01]:([01]):(\d+)$""", RegexOption.IGNORE_CASE)

    fun parseToSteamId64(rawInput: String): Long? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        STEAM_ID3_REGEX.matchEntire(trimmed)?.let { m ->
            val accountId = m.groupValues[1].toLongOrNull() ?: return null
            if (accountId !in 1L..MAX_ACCOUNT_ID32) return null
            return STEAM_ID64_BASE + accountId
        }

        STEAM_ID2_REGEX.matchEntire(trimmed)?.let { m ->
            val y = m.groupValues[1].toLongOrNull() ?: return null
            val z = m.groupValues[2].toLongOrNull() ?: return null
            val accountId = z * 2L + y
            if (accountId !in 1L..MAX_ACCOUNT_ID32) return null
            return STEAM_ID64_BASE + accountId
        }

        val digits = trimmed.toLongOrNull() ?: return null
        if (digits in 1L..MAX_ACCOUNT_ID32) {
            return STEAM_ID64_BASE + digits
        }
        if (digits > STEAM_ID64_BASE && (digits - STEAM_ID64_BASE) <= MAX_ACCOUNT_ID32) {
            return digits
        }
        return null
    }

    fun formatFromAny(rawInput: String): SteamIdBundle? {
        val id64 = parseToSteamId64(rawInput) ?: return null
        val accountId = id64 - STEAM_ID64_BASE
        val y = accountId and 1L
        val z = accountId ushr 1
        return SteamIdBundle(
            steamId64 = id64.toString(),
            steamId3 = "[U:1:$accountId]",
            steamId2 = "STEAM_0:$y:$z",
            friendCode = accountId.toString(),
            accountId32 = accountId,
        )
    }

    fun hasNonBlank(chars: CharArray?): Boolean {
        if (chars == null || chars.isEmpty()) return false
        for (ch in chars) {
            if (!ch.isWhitespace()) return true
        }
        return false
    }

    /**
     * Trims leading/trailing whitespace from [chars] and encodes the slice directly into a
     * zeroizable UTF-8 [ByteArray] without allocating any immutable [String].
     */
    fun toTrimmedZeroizableUtf8Bytes(chars: CharArray?): ByteArray? {
        if (chars == null || chars.isEmpty()) return null
        var start = 0
        var end = chars.size
        while (start < end && chars[start].isWhitespace()) start++
        while (end > start && chars[end - 1].isWhitespace()) end--
        if (start >= end) return null

        val out = ZeroizableByteArrayOutputStream((end - start) * 3)
        return try {
            writeUtf8Chars(out, chars, start, end)
            out.toByteArray()
        } finally {
            out.zeroize()
        }
    }

    /**
     * Builds a Monica / SDA compatible `.maFile` JSON payload directly from zeroizable
     * [CharArray] secret buffers without ever converting secrets into immutable [String]s.
     */
    fun buildMaFileJsonBytes(
        accountName: String,
        sharedSecretChars: CharArray,
        identitySecretChars: CharArray? = null,
        steamIdRaw: String = "",
        revocationCodeChars: CharArray? = null,
        deviceId: String = "android:${UUID.randomUUID()}",
        accessTokenChars: CharArray? = null,
        refreshTokenChars: CharArray? = null,
    ): ByteArray {
        val resolvedId64 = parseToSteamId64(steamIdRaw)?.toString()
            ?: steamIdRaw.trim()
        val cleanAccount = accountName.trim()
        val cleanDevice = deviceId.trim().ifEmpty { "android:${UUID.randomUUID()}" }

        val out = ZeroizableByteArrayOutputStream(512)
        return try {
            out.write('{'.code)
            var firstField = true

            fun writeSep() {
                if (!firstField) out.write(','.code)
                firstField = false
            }

            fun writePlainStringField(key: String, value: String) {
                writeSep()
                writeJsonKey(out, key)
                writeJsonString(out, value)
            }

            fun writeCharArrayField(key: String, chars: CharArray?) {
                val range = trimmedRange(chars) ?: return
                writeSep()
                writeJsonKey(out, key)
                writeJsonEscapedChars(out, chars!!, range.first, range.second)
            }

            writeCharArrayField("shared_secret", sharedSecretChars)
            if (cleanAccount.isNotEmpty()) {
                writePlainStringField("account_name", cleanAccount)
            }
            writeCharArrayField("identity_secret", identitySecretChars)
            writeCharArrayField("revocation_code", revocationCodeChars)
            writePlainStringField("device_id", cleanDevice)
            if (resolvedId64.isNotEmpty()) {
                writePlainStringField("steamid", resolvedId64)
            }

            val accessRange = trimmedRange(accessTokenChars)
            val refreshRange = trimmedRange(refreshTokenChars)
            if (resolvedId64.isNotEmpty() || accessRange != null || refreshRange != null) {
                writeSep()
                writeJsonKey(out, "Session")
                out.write('{'.code)
                var firstSess = true
                fun writeSessSep() {
                    if (!firstSess) out.write(','.code)
                    firstSess = false
                }
                if (resolvedId64.isNotEmpty()) {
                    writeSessSep()
                    writeJsonKey(out, "SteamID")
                    writeJsonString(out, resolvedId64)
                }
                if (cleanAccount.isNotEmpty()) {
                    writeSessSep()
                    writeJsonKey(out, "AccountName")
                    writeJsonString(out, cleanAccount)
                }
                writeSessSep()
                writeJsonKey(out, "DeviceID")
                writeJsonString(out, cleanDevice)
                if (accessRange != null) {
                    writeSessSep()
                    writeJsonKey(out, "AccessToken")
                    writeJsonEscapedChars(out, accessTokenChars!!, accessRange.first, accessRange.second)
                }
                if (refreshRange != null) {
                    writeSessSep()
                    writeJsonKey(out, "RefreshToken")
                    writeJsonEscapedChars(out, refreshTokenChars!!, refreshRange.first, refreshRange.second)
                }
                out.write('}'.code)
            }

            out.write('}'.code)
            out.toByteArray()
        } finally {
            out.zeroize()
        }
    }

    private fun trimmedRange(chars: CharArray?): Pair<Int, Int>? {
        if (chars == null || chars.isEmpty()) return null
        var start = 0
        var end = chars.size
        while (start < end && chars[start].isWhitespace()) start++
        while (end > start && chars[end - 1].isWhitespace()) end--
        return if (start < end) start to end else null
    }

    private fun writeJsonKey(out: ZeroizableByteArrayOutputStream, key: String) {
        writeJsonString(out, key)
        out.write(':'.code)
    }

    private fun writeJsonString(out: ZeroizableByteArrayOutputStream, value: String) {
        out.write('"'.code)
        var i = 0
        while (i < value.length) {
            i = writeJsonEscapedCharAt(out, value[i], i, value.length) { value[it] }
        }
        out.write('"'.code)
    }

    private fun writeJsonEscapedChars(
        out: ZeroizableByteArrayOutputStream,
        chars: CharArray,
        start: Int,
        end: Int,
    ) {
        out.write('"'.code)
        var i = start
        while (i < end) {
            i = writeJsonEscapedCharAt(out, chars[i], i, end) { chars[it] }
        }
        out.write('"'.code)
    }

    private inline fun writeJsonEscapedCharAt(
        out: ZeroizableByteArrayOutputStream,
        ch: Char,
        index: Int,
        end: Int,
        charAt: (Int) -> Char,
    ): Int {
        when (ch) {
            '"' -> { out.write('\\'.code); out.write('"'.code); return index + 1 }
            '\\' -> { out.write('\\'.code); out.write('\\'.code); return index + 1 }
            '\b' -> { out.write('\\'.code); out.write('b'.code); return index + 1 }
            '\u000C' -> { out.write('\\'.code); out.write('f'.code); return index + 1 }
            '\n' -> { out.write('\\'.code); out.write('n'.code); return index + 1 }
            '\r' -> { out.write('\\'.code); out.write('r'.code); return index + 1 }
            '\t' -> { out.write('\\'.code); out.write('t'.code); return index + 1 }
        }
        val code = ch.code
        if (code < 0x20) {
            out.write('\\'.code)
            out.write('u'.code)
            out.write('0'.code)
            out.write('0'.code)
            out.write(HEX_LOWER[(code ushr 4) and 0xF])
            out.write(HEX_LOWER[code and 0xF])
            return index + 1
        }
        return writeUtf8CodePoint(out, ch, index, end, charAt)
    }

    private fun writeUtf8Chars(
        out: ZeroizableByteArrayOutputStream,
        chars: CharArray,
        start: Int,
        end: Int,
    ) {
        var i = start
        while (i < end) {
            i = writeUtf8CodePoint(out, chars[i], i, end) { chars[it] }
        }
    }

    private inline fun writeUtf8CodePoint(
        out: ZeroizableByteArrayOutputStream,
        ch: Char,
        index: Int,
        end: Int,
        charAt: (Int) -> Char,
    ): Int {
        val code = ch.code
        if (code < 0x80) {
            out.write(code)
            return index + 1
        }
        if (code < 0x800) {
            out.write(0xC0 or (code ushr 6))
            out.write(0x80 or (code and 0x3F))
            return index + 1
        }
        if (Character.isHighSurrogate(ch) && index + 1 < end) {
            val low = charAt(index + 1)
            if (Character.isLowSurrogate(low)) {
                val cp = Character.toCodePoint(ch, low)
                out.write(0xF0 or (cp ushr 18))
                out.write(0x80 or ((cp ushr 12) and 0x3F))
                out.write(0x80 or ((cp ushr 6) and 0x3F))
                out.write(0x80 or (cp and 0x3F))
                return index + 2
            }
        }
        out.write(0xE0 or (code ushr 12))
        out.write(0x80 or ((code ushr 6) and 0x3F))
        out.write(0x80 or (code and 0x3F))
        return index + 1
    }

    private val HEX_LOWER = intArrayOf(
        '0'.code, '1'.code, '2'.code, '3'.code, '4'.code, '5'.code, '6'.code, '7'.code,
        '8'.code, '9'.code, 'a'.code, 'b'.code, 'c'.code, 'd'.code, 'e'.code, 'f'.code,
    )

    private class ZeroizableByteArrayOutputStream(initialCapacity: Int) : ByteArrayOutputStream(initialCapacity) {
        fun zeroize() {
            buf.fill(0)
            count = 0
        }
    }
}
