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

data class PassphraseGeneratorConfig(
    val wordCount: Int = 5,
    val separator: String = "-",
    val capitalize: Boolean = true,
    val includeNumber: Boolean = true,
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

    // Curated 256-word unambiguous diceware wordlist (8 bits/word, offline)
    private val WORDLIST: Array<String> = arrayOf(
        "acorn", "agate", "alder", "amber", "anchor", "anise", "anvil", "apex",
        "apron", "arbor", "arrow", "aspen", "atlas", "atoll", "audio", "aurora",
        "badge", "baker", "bamboo", "banjo", "baron", "basalt", "basin", "beacon",
        "birch", "bison", "blaze", "bloom", "boulder", "brass", "breeze", "bridge",
        "brook", "cabin", "cactus", "cairn", "camel", "canal", "canyon", "capri",
        "cargo", "carob", "cedar", "cello", "chalk", "charm", "chess", "chime",
        "cider", "cinder", "citrus", "cliff", "cloak", "cloud", "clover", "cobalt",
        "cobra", "cocoa", "comet", "compass", "copper", "coral", "cornet", "cosmos",
        "crane", "crater", "creek", "crest", "cricket", "crown", "crystal", "cypress",
        "dagger", "dahlia", "daisy", "delta", "denim", "desert", "diode", "dolphin",
        "domino", "dragon", "drift", "drum", "dune", "eagle", "earth", "ebony",
        "echo", "eddy", "egret", "elder", "ember", "emerald", "engine", "epoch",
        "ermine", "falcon", "fathom", "fennel", "fern", "ferry", "fiber", "field",
        "finch", "fjord", "flame", "flint", "flora", "flute", "forest", "forge",
        "fossil", "fox", "frost", "galaxy", "garnet", "geyser", "ginger", "glacier",
        "glade", "glider", "globe", "granite", "grove", "harbor", "harvest", "hawk",
        "hazel", "hearth", "helium", "heron", "hickory", "horizon", "husky", "ibis",
        "icicle", "indigo", "inlet", "iris", "iron", "island", "ivory", "jackal",
        "jade", "jaguar", "jasper", "juniper", "kayak", "kelp", "kestrel", "kettle",
        "kindle", "koala", "lagoon", "lantern", "larch", "lark", "laser", "laurel",
        "lava", "lemon", "lemur", "lichen", "lilac", "linden", "linen", "lotus",
        "lunar", "lynx", "magnet", "magpie", "mango", "mantis", "maple", "marble",
        "marsh", "marten", "meadow", "melon", "mercury", "mesa", "meteor", "mica",
        "millet", "mint", "mirage", "monarch", "moose", "moss", "muffin", "mulberry",
        "nebula", "nectar", "needle", "newt", "nickel", "nimbus", "north", "nutmeg",
        "oak", "oasis", "obsidian", "ocelot", "ochre", "olive", "omega", "onyx",
        "opal", "orbit", "orchid", "oriole", "osprey", "otter", "owl", "oyster",
        "paddle", "palace", "palm", "panda", "papaya", "parrot", "pebble", "pelican",
        "pepper", "perch", "petal", "pewter", "phoenix", "piano", "pine", "piper",
        "planet", "plaza", "plover", "plum", "polar", "poplar", "prism", "puffin",
        "pulsar", "puma", "quartz", "quail", "quasar", "quince", "quiver", "rabbit",
        "radish", "raven", "redwood", "reef", "ridge", "ripple", "river", "robin",
    )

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
        for (pool in pools) {
            if (idx < clampedLength) {
                result[idx++] = pool[random.nextInt(pool.length)]
            }
        }
        while (idx < clampedLength) {
            result[idx++] = combined[random.nextInt(combined.length)]
        }
        for (i in result.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = result[i]
            result[i] = result[j]
            result[j] = tmp
        }
        return result
    }

    fun generatePassphrase(
        config: PassphraseGeneratorConfig = PassphraseGeneratorConfig(),
        random: SecureRandom = secureRandom,
    ): CharArray {
        val count = config.wordCount.coerceIn(3, 12)
        val sep = config.separator.ifEmpty { "-" }.take(2)
        val numberIdx = if (config.includeNumber) random.nextInt(count) else -1
        val maxWordLen = WORDLIST.maxOf { it.length }
        val sb = StringBuilder(count * (maxWordLen + sep.length) + 4)
        return try {
            for (i in 0 until count) {
                if (i > 0) sb.append(sep)
                val raw = WORDLIST[random.nextInt(WORDLIST.size)]
                if (config.capitalize && raw.isNotEmpty()) {
                    sb.append(raw[0].uppercaseChar()).append(raw, 1, raw.length)
                } else {
                    sb.append(raw)
                }
                if (i == numberIdx) {
                    sb.append(random.nextInt(100))
                }
            }
            CharArray(sb.length) { idx -> sb[idx] }
        } finally {
            for (i in 0 until sb.length) sb.setCharAt(i, '\u0000')
            sb.setLength(0)
        }
    }

    fun estimateEntropyBits(config: PasswordGeneratorConfig): Int {
        val pools = buildPools(config)
        if (pools.isEmpty()) return 0
        val alphabetSize = pools.sumOf { it.length }
        if (alphabetSize <= 1) return 0
        val clampedLength = config.length.coerceIn(8, 128)
        return (clampedLength * log2(alphabetSize.toDouble())).toInt()
    }

    fun estimatePassphraseEntropyBits(config: PassphraseGeneratorConfig): Int {
        val count = config.wordCount.coerceIn(3, 12)
        val baseBits = count * log2(WORDLIST.size.toDouble())
        val bonus = if (config.includeNumber) log2(100.0 * count) else 0.0
        return (baseBits + bonus).toInt()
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
