package dev.tedbin.vetra.core.session

import java.security.SecureRandom
import kotlin.math.log2

data class PasswordGeneratorConfig(
    val length: Int = 20,
    val includeUppercase: Boolean = true,
    val includeLowercase: Boolean = true,
    val includeDigits: Boolean = true,
    val includeSymbols: Boolean = true,
    val excludeAmbiguous: Boolean = true,
)

/**
 * Cryptographically secure password and passphrase generator backed by [SecureRandom].
 *
 * Guarantees at least one character from every enabled character class (shuffled via
 * Fisher-Yates using [SecureRandom]) and returns a [CharArray] so callers can zeroize
 * the buffer when no longer needed.
 */
object PasswordGenerator {
    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val DIGITS = "0123456789"
    private const val SYMBOLS = "!@#$%^&*()-_=+[]{};:,.?"
    private const val AMBIGUOUS = "0O1lI|"

    private val secureRandom = SecureRandom()

    fun generate(
        config: PasswordGeneratorConfig = PasswordGeneratorConfig(),
        random: SecureRandom = secureRandom,
    ): CharArray {
        val clampedLength = config.length.coerceIn(8, 128)
        val pools = buildPools(config)
        require(pools.isNotEmpty()) { "At least one character class must be enabled" }
        val combined = pools.joinToString(separator = "")
        val result = CharArray(clampedLength)
        var idx = 0
        // Guarantee at least one character from each enabled pool
        for (pool in pools) {
            if (idx < clampedLength) {
                result[idx++] = pool[random.nextInt(pool.length)]
            }
        }
        while (idx < clampedLength) {
            result[idx++] = combined[random.nextInt(combined.length)]
        }
        // Fisher-Yates shuffle
        for (i in result.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = result[i]
            result[i] = result[j]
            result[j] = tmp
        }
        return result
    }

    fun estimateEntropyBits(config: PasswordGeneratorConfig): Int {
        val pools = buildPools(config)
        if (pools.isEmpty()) return 0
        val alphabetSize = pools.sumOf { it.length }
        if (alphabetSize <= 1) return 0
        val clampedLength = config.length.coerceIn(8, 128)
        return (clampedLength * log2(alphabetSize.toDouble())).toInt()
    }

    private fun buildPools(config: PasswordGeneratorConfig): List<String> {
        fun filter(raw: String): String =
            if (config.excludeAmbiguous) raw.filterNot { it in AMBIGUOUS } else raw

        val pools = mutableListOf<String>()
        if (config.includeUppercase) filter(UPPER).takeIf { it.isNotEmpty() }?.let(pools::add)
        if (config.includeLowercase) filter(LOWER).takeIf { it.isNotEmpty() }?.let(pools::add)
        if (config.includeDigits) filter(DIGITS).takeIf { it.isNotEmpty() }?.let(pools::add)
        if (config.includeSymbols) filter(SYMBOLS).takeIf { it.isNotEmpty() }?.let(pools::add)
        return pools
    }
}
