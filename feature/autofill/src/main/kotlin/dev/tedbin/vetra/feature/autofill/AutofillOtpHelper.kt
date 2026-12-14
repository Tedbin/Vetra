package dev.tedbin.vetra.feature.autofill

import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.util.Arrays
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

data class HotpConfig(
    val secretBase32: String,
    val counter: Long,
    val digits: Int = 6,
    val algorithm: String = "SHA1",
    val label: String = "",
    val issuer: String = "",
)

data class AutofillOtpResult(
    val code: String,
    val isHotp: Boolean,
    val periodSec: Int = 30,
    val remainingSec: Int = 30,
    val nextCounter: Long? = null,
)

/**
 * Pure offline OTP resolver for Autofill & Secure IME supporting both TOTP (via VaultHandle)
 * and RFC 4226 HOTP (`otpauth://hotp/...` URIs). Zero network, immediate secret zeroization.
 */
object AutofillOtpHelper {

    fun resolveAutofillOtp(
        handle: VaultHandle,
        entry: EntrySummary,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
    ): AutofillOtpResult? {
        if (handle.isLocked()) return null

        // 1. Prefer native TOTP / Steam OTP from VaultHandle
        if (entry.hasTotp) {
            val totp = runCatching {
                handle.computeOtpBatch(listOf(entry.uuid), nowEpochSec, 0L).firstOrNull()
            }.getOrNull()
            if (totp != null && totp.code.isNotBlank()) {
                return AutofillOtpResult(
                    code = totp.code,
                    isHotp = false,
                    periodSec = totp.periodSec,
                    remainingSec = totp.remainingSec,
                )
            }
        }

        // 2. Check protected TotpUri field for RFC 4226 HOTP (`otpauth://hotp/...`)
        val uriBytes = runCatching {
            handle.revealSecretUtf8(entry.uuid, SecretFieldKey.TotpUri)
        }.getOrNull()
        if (uriBytes != null && uriBytes.isNotEmpty()) {
            try {
                val raw = uriBytes.decodeToString().trim()
                val config = parseHotpUri(raw)
                if (config != null) {
                    val code = computeHotpCode(config) ?: return null
                    return AutofillOtpResult(
                        code = code,
                        isHotp = true,
                        periodSec = 0,
                        remainingSec = 0,
                        nextCounter = config.counter + 1L,
                    )
                }
            } finally {
                Arrays.fill(uriBytes, 0.toByte())
            }
        }

        // 3. Fallback: inspect custom fields (e.g. `otp` / `HOTP`) for an `otpauth://hotp/` URI
        val detail = runCatching { handle.getEntryDetail(entry.uuid) }.getOrNull() ?: return null
        val hotpField = detail.customFields.firstOrNull { field ->
            field.key.equals("otp", ignoreCase = true) ||
                field.key.equals("hotp", ignoreCase = true) ||
                field.plainValue?.startsWith("otpauth://hotp/", ignoreCase = true) == true
        } ?: return null

        val rawHotpUri = if (hotpField.isProtected) {
            val secretBytes = runCatching {
                handle.revealSecretUtf8(entry.uuid, SecretFieldKey.CustomProtected, hotpField.key)
            }.getOrNull() ?: return null
            try {
                secretBytes.decodeToString().trim()
            } finally {
                Arrays.fill(secretBytes, 0.toByte())
            }
        } else {
            hotpField.plainValue?.trim().orEmpty()
        }
        val config = parseHotpUri(rawHotpUri) ?: return null
        val code = computeHotpCode(config) ?: return null
        return AutofillOtpResult(
            code = code,
            isHotp = true,
            periodSec = 0,
            remainingSec = 0,
            nextCounter = config.counter + 1L,
        )
    }

    fun parseHotpUri(rawUri: String): HotpConfig? {
        val trimmed = rawUri.trim()
        if (!trimmed.startsWith("otpauth://hotp/", ignoreCase = true)) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val params = parseQueryParams(uri.rawQuery.orEmpty())
        val secret = params["secret"]?.trim()?.uppercase()?.replace(" ", "").orEmpty()
        if (secret.isEmpty()) return null
        val counter = params["counter"]?.toLongOrNull()?.takeIf { it >= 0L } ?: 0L
        val digits = params["digits"]?.toIntOrNull()?.coerceIn(6, 8) ?: 6
        val algorithm = params["algorithm"]?.uppercase()?.takeIf {
            it == "SHA1" || it == "SHA256" || it == "SHA512"
        } ?: "SHA1"
        val label = uri.path?.removePrefix("/")?.let { decodeUrl(it) }.orEmpty()
        val issuer = params["issuer"].orEmpty()
        return HotpConfig(
            secretBase32 = secret,
            counter = counter,
            digits = digits,
            algorithm = algorithm,
            label = label,
            issuer = issuer,
        )
    }

    fun computeHotpCode(config: HotpConfig): String? =
        computeHotpCode(
            secretBase32 = config.secretBase32,
            counter = config.counter,
            digits = config.digits,
            algorithm = config.algorithm,
        )

    fun computeHotpCode(
        secretBase32: String,
        counter: Long,
        digits: Int = 6,
        algorithm: String = "SHA1",
    ): String? {
        if (counter < 0L) return null
        val safeDigits = digits.coerceIn(6, 8)
        val keyBytes = decodeBase32(secretBase32) ?: return null
        val hmacAlgo = when (algorithm.uppercase()) {
            "SHA256" -> "HmacSHA256"
            "SHA512" -> "HmacSHA512"
            else -> "HmacSHA1"
        }
        return try {
            val counterBytes = ByteBuffer.allocate(8).putLong(counter).array()
            val mac = Mac.getInstance(hmacAlgo)
            mac.init(SecretKeySpec(keyBytes, hmacAlgo))
            val hash = mac.doFinal(counterBytes)
            val offset = hash[hash.size - 1].toInt() and 0x0F
            val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
            val modulo = 10.0.pow(safeDigits).toInt()
            val otp = binary % modulo
            otp.toString().padStart(safeDigits, '0')
        } catch (_: Throwable) {
            null
        } finally {
            Arrays.fill(keyBytes, 0.toByte())
        }
    }

    internal fun decodeBase32(input: String): ByteArray? {
        val clean = input.uppercase().filter { it != '=' && !it.isWhitespace() && it != '-' }
        if (clean.isEmpty()) return null
        val out = ByteArray((clean.length * 5) / 8)
        var buffer = 0
        var bitsLeft = 0
        var outIndex = 0
        for (ch in clean) {
            val value = when (ch) {
                in 'A'..'Z' -> ch.code - 'A'.code
                in '2'..'7' -> ch.code - '2'.code + 26
                else -> return null
            }
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                if (outIndex < out.size) {
                    out[outIndex++] = ((buffer shr bitsLeft) and 0xFF).toByte()
                }
            }
        }
        return if (outIndex == 0) null else out.copyOf(outIndex)
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        return buildMap {
            for (pair in rawQuery.split('&')) {
                val idx = pair.indexOf('=')
                if (idx <= 0) continue
                val key = decodeUrl(pair.substring(0, idx)).lowercase()
                val value = decodeUrl(pair.substring(idx + 1))
                put(key, value)
            }
        }
    }

    private fun decodeUrl(raw: String): String =
        runCatching { URLDecoder.decode(raw, Charsets.UTF_8.name()) }.getOrDefault(raw)
}
