package dev.tedbin.vetra.feature.vault

import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToLong

enum class PasswordStrengthLevel {
    VERY_WEAK,
    WEAK,
    FAIR,
    STRONG,
    VERY_STRONG,
}

data class PasswordEntropyReport(
    val entropyBits: Double,
    val score: Int,
    val level: PasswordStrengthLevel,
    val estimatedCrackSeconds: Double,
    val crackTimeLabel: String,
    val warnings: List<String>,
)

/**
 * Pure Kotlin offline zxcvbn-style password entropy & crack-time estimator (zero network).
 * Evaluates character space, common leaked tokens, keyboard/sequence runs, repetitions,
 * date patterns, and multi-word passphrases.
 */
object PasswordEntropyEstimator {
    private const val OFFLINE_FAST_GUESSES_PER_SEC = 1e10
    private val COMMON_PASSWORDS = setOf(
        "password", "123456", "12345678", "123456789", "qwerty", "abc123",
        "admin", "letmein", "welcome", "monkey", "dragon", "iloveyou",
        "football", "master", "sunshine", "princess", "shadow", "baseball",
        "passw0rd", "p@ssword", "keepass", "vetra", "000000", "111111",
    )
    private val KEYBOARD_ROWS = listOf(
        "qwertyuiop", "asdfghjkl", "zxcvbnm", "1234567890",
        "poiuytrewq", "lkjhgfdsa", "mnbvcxz", "0987654321",
    )
    private val DATE_REGEX = Regex("(19|20)\\d{2}([-/.]?\\d{2}){0,2}")
    private val WORD_SPLIT_REGEX = Regex("[-_.\\s]+")

    fun estimate(password: CharSequence): PasswordEntropyReport {
        val len = password.length
        if (len == 0) {
            return PasswordEntropyReport(0.0, 0, PasswordStrengthLevel.VERY_WEAK, 0.0, "< 1s", emptyList())
        }

        val lowerStr = password.toString().lowercase()
        val warnings = mutableListOf<String>()

        var hasLower = false
        var hasUpper = false
        var hasDigit = false
        var hasSymbol = false
        var hasNonAscii = false
        val uniqueChars = HashSet<Char>(len)

        for (i in 0 until len) {
            val c = password[i]
            uniqueChars += c
            when {
                c in 'a'..'z' -> hasLower = true
                c in 'A'..'Z' -> hasUpper = true
                c in '0'..'9' -> hasDigit = true
                c.code < 128 -> hasSymbol = true
                else -> hasNonAscii = true
            }
        }

        var pool = 0
        if (hasLower) pool += 26
        if (hasUpper) pool += 26
        if (hasDigit) pool += 10
        if (hasSymbol) pool += 33
        if (hasNonAscii) pool += 128
        if (pool == 0) pool = 26

        var bits = len * log2(pool.toDouble())

        // Reward distinct-word passphrases (diceware style)
        val words = lowerStr.split(WORD_SPLIT_REGEX).filter { it.length >= 3 }
        if (words.size >= 3 && words.toSet().size >= 3) {
            val passphraseBits = words.toSet().size * 11.0 + (if (hasDigit) 6.0 else 0.0) + (if (hasUpper) 2.0 else 0.0)
            if (passphraseBits > bits * 0.75) {
                bits = maxOf(bits * 0.85, passphraseBits)
            }
        }

        // Penalties for weak patterns
        if (lowerStr in COMMON_PASSWORDS) {
            bits = minOf(bits, 10.0)
            warnings += "common_password"
        } else if (COMMON_PASSWORDS.any { it.length >= 5 && lowerStr.contains(it) }) {
            bits -= 18.0
            warnings += "contains_common_word"
        }

        val repeatRatio = uniqueChars.size.toDouble() / len.toDouble()
        if (len >= 4 && repeatRatio < 0.45) {
            bits *= (0.4 + repeatRatio)
            warnings += "repeated_chars"
        }

        if (hasSequentialRun(lowerStr, 4)) {
            bits -= 14.0
            warnings += "sequential_pattern"
        }

        if (hasKeyboardRun(lowerStr, 4)) {
            bits -= 14.0
            warnings += "keyboard_pattern"
        }

        if (DATE_REGEX.containsMatchIn(lowerStr)) {
            bits -= 10.0
            warnings += "date_pattern"
        }

        val finalBits = bits.coerceIn(0.0, 256.0)
        val guesses = 2.0.pow(minOf(finalBits, 128.0)) / 2.0
        val seconds = guesses / OFFLINE_FAST_GUESSES_PER_SEC
        val (score, level) = when {
            finalBits < 28.0 -> 0 to PasswordStrengthLevel.VERY_WEAK
            finalBits < 42.0 -> 1 to PasswordStrengthLevel.WEAK
            finalBits < 60.0 -> 2 to PasswordStrengthLevel.FAIR
            finalBits < 80.0 -> 3 to PasswordStrengthLevel.STRONG
            else -> 4 to PasswordStrengthLevel.VERY_STRONG
        }

        return PasswordEntropyReport(
            entropyBits = finalBits,
            score = score,
            level = level,
            estimatedCrackSeconds = seconds,
            crackTimeLabel = formatCrackTime(seconds),
            warnings = warnings.distinct(),
        )
    }

    private fun hasSequentialRun(s: String, minRun: Int): Boolean {
        if (s.length < minRun) return false
        var asc = 1
        var desc = 1
        for (i in 1 until s.length) {
            val diff = s[i].code - s[i - 1].code
            asc = if (diff == 1) asc + 1 else 1
            desc = if (diff == -1) desc + 1 else 1
            if (asc >= minRun || desc >= minRun) return true
        }
        return false
    }

    private fun hasKeyboardRun(s: String, minRun: Int): Boolean {
        if (s.length < minRun) return false
        for (i in 0..(s.length - minRun)) {
            val sub = s.substring(i, i + minRun)
            if (KEYBOARD_ROWS.any { row -> row.contains(sub) }) return true
        }
        return false
    }

    private fun formatCrackTime(seconds: Double): String = when {
        seconds < 1.0 -> "< 1s"
        seconds < 60.0 -> "${seconds.roundToLong()}s"
        seconds < 3600.0 -> "${(seconds / 60.0).roundToLong()}m"
        seconds < 86_400.0 -> "${(seconds / 3600.0).roundToLong()}h"
        seconds < 2_592_000.0 -> "${(seconds / 86_400.0).roundToLong()}d"
        seconds < 31_536_000.0 -> "${(seconds / 2_592_000.0).roundToLong()}mo"
        seconds < 3.1536e9 -> "${(seconds / 31_536_000.0).roundToLong()}y"
        else -> {
            val exp = (ln(seconds / 31_536_000.0) / ln(10.0)).toInt()
            if (exp >= 6) "10^${exp}y+" else "centuries"
        }
    }
}
