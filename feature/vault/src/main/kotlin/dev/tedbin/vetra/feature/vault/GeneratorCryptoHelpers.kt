package dev.tedbin.vetra.feature.vault

import java.security.SecureRandom
import java.util.UUID

enum class GeneratorMode(
    val labelRes: Int,
    val generatedTitleRes: Int,
    val settingsTitleRes: Int,
    val isCryptoKey: Boolean = false,
) {
    PASSWORD(
        labelRes = R.string.generator_mode_password,
        generatedTitleRes = R.string.generator_result_password,
        settingsTitleRes = R.string.generator_settings_password,
    ),
    MEMORABLE(
        labelRes = R.string.gen_monica_mode_memorable,
        generatedTitleRes = R.string.gen_monica_result_memorable,
        settingsTitleRes = R.string.gen_monica_settings_memorable,
    ),
    PASSPHRASE(
        labelRes = R.string.generator_mode_passphrase,
        generatedTitleRes = R.string.generator_result_passphrase,
        settingsTitleRes = R.string.generator_settings_passphrase,
    ),
    PIN(
        labelRes = R.string.generator_mode_pin,
        generatedTitleRes = R.string.generator_result_pin,
        settingsTitleRes = R.string.generator_settings_pin,
    ),
    USERNAME_ALIAS(
        labelRes = R.string.gen_monica_mode_username_alias,
        generatedTitleRes = R.string.gen_monica_result_username_alias,
        settingsTitleRes = R.string.gen_monica_settings_username_alias,
    ),
    SSH_KEY(
        labelRes = R.string.generator_mode_ssh_key,
        generatedTitleRes = R.string.generator_result_ssh_key,
        settingsTitleRes = R.string.generator_settings_ssh_key,
        isCryptoKey = true,
    ),
}

enum class UsernameAliasSubMode {
    RANDOM_USERNAME,
    EMAIL_PLUS_ALIAS,
}

internal data class GeneratorHistoryItem(
    val mode: GeneratorMode,
    val value: String,
    val timestampEpochSec: Long = System.currentTimeMillis() / 1000L,
    val wasCopied: Boolean = false,
    val id: String = UUID.randomUUID().toString(),
)

private const val GEN_UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
private const val GEN_LOWER = "abcdefghijklmnopqrstuvwxyz"
private const val GEN_DIGITS = "0123456789"
private const val GEN_DEFAULT_SYMBOLS = "!@#\$%^&*()-_=+[]{}|;:,.<>?/~"
private const val GEN_SIMILAR_CHARS = "0OlI1"
private const val GEN_AMBIGUOUS_SYMBOLS = "{}[]()/\\'\"`~,;:.<>|"
private val SECURE_RANDOM = SecureRandom()

private val OFFLINE_WORDLIST: Array<String> = arrayOf(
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

internal fun generatePasswordWithMinRules(
    length: Int,
    includeUppercase: Boolean,
    includeLowercase: Boolean,
    includeDigits: Boolean,
    includeSymbols: Boolean,
    excludeSimilar: Boolean = false,
    excludeAmbiguous: Boolean = false,
    minUppercase: Int = 0,
    minLowercase: Int = 0,
    minDigits: Int = 0,
    minSymbols: Int = 0,
    customSymbols: String = "",
    excludedSymbols: String = "",
    random: SecureRandom = SECURE_RANDOM,
): String {
    val chars = generatePasswordCharsWithMinRules(
        length = length,
        includeUppercase = includeUppercase,
        includeLowercase = includeLowercase,
        includeDigits = includeDigits,
        includeSymbols = includeSymbols,
        excludeSimilar = excludeSimilar,
        excludeAmbiguous = excludeAmbiguous,
        minUppercase = minUppercase,
        minLowercase = minLowercase,
        minDigits = minDigits,
        minSymbols = minSymbols,
        customSymbols = customSymbols,
        excludedSymbols = excludedSymbols,
        random = random,
    )
    return try {
        String(chars)
    } finally {
        chars.fill('\u0000')
    }
}

internal fun generatePasswordCharsWithMinRules(
    length: Int,
    includeUppercase: Boolean,
    includeLowercase: Boolean,
    includeDigits: Boolean,
    includeSymbols: Boolean,
    excludeSimilar: Boolean = false,
    excludeAmbiguous: Boolean = false,
    minUppercase: Int = 0,
    minLowercase: Int = 0,
    minDigits: Int = 0,
    minSymbols: Int = 0,
    customSymbols: String = "",
    excludedSymbols: String = "",
    random: SecureRandom = SECURE_RANDOM,
): CharArray {
    val targetLen = length.coerceIn(4, 128)
    fun filterSimilar(raw: String): String =
        if (excludeSimilar) raw.filterNot { it in GEN_SIMILAR_CHARS } else raw

    val rawSymbols = customSymbols.trim().ifEmpty { GEN_DEFAULT_SYMBOLS }
    val filteredSymbols = rawSymbols
        .filterNot { it.isWhitespace() }
        .filterNot { excludeAmbiguous && it in GEN_AMBIGUOUS_SYMBOLS }
        .filterNot { it in excludedSymbols }
        .toList()
        .distinct()
        .joinToString("")

    val upperPool = if (includeUppercase) filterSimilar(GEN_UPPER) else ""
    val lowerPool = if (includeLowercase) filterSimilar(GEN_LOWER) else ""
    val digitPool = if (includeDigits) filterSimilar(GEN_DIGITS) else ""
    val symbolPool = if (includeSymbols) filteredSymbols else ""

    val activePools = listOf(
        upperPool to minUppercase.coerceAtLeast(if (upperPool.isNotEmpty()) 1 else 0),
        lowerPool to minLowercase.coerceAtLeast(if (lowerPool.isNotEmpty()) 1 else 0),
        digitPool to minDigits.coerceAtLeast(if (digitPool.isNotEmpty()) 1 else 0),
        symbolPool to minSymbols.coerceAtLeast(if (symbolPool.isNotEmpty()) 1 else 0),
    ).filter { it.first.isNotEmpty() }.ifEmpty {
        listOf(filterSimilar(GEN_LOWER) to 1)
    }

    val combined = activePools.joinToString("") { it.first }
    val result = CharArray(targetLen)
    var idx = 0

    for ((pool, _) in activePools) {
        if (idx < targetLen) result[idx++] = pool[random.nextInt(pool.length)]
    }
    for ((pool, minRequired) in activePools) {
        var extra = (minRequired - 1).coerceAtLeast(0)
        while (extra > 0 && idx < targetLen) {
            result[idx++] = pool[random.nextInt(pool.length)]
            extra--
        }
    }
    while (idx < targetLen) {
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

internal fun generateMemorablePasswordValue(
    wordCount: Int = 3,
    separator: String = "-",
    capitalize: Boolean = true,
    includeDigits: Boolean = true,
    includeSymbol: Boolean = false,
    random: SecureRandom = SECURE_RANDOM,
): String {
    val count = wordCount.coerceIn(2, 8)
    val sep = separator.take(4)
    val words = MutableList(count) {
        val raw = OFFLINE_WORDLIST[random.nextInt(OFFLINE_WORDLIST.size)]
        if (capitalize) raw.replaceFirstChar { it.uppercaseChar() } else raw
    }
    if (includeDigits) {
        val target = random.nextInt(count)
        words[target] = "${words[target]}${10 + random.nextInt(90)}"
    }
    if (includeSymbol) {
        val safeSymbols = "!@#\$%&*?"
        val sym = safeSymbols[random.nextInt(safeSymbols.length)]
        val target = random.nextInt(count)
        words[target] = "${words[target]}$sym"
    }
    return words.joinToString(sep)
}

internal fun generatePassphraseValue(
    wordCount: Int,
    separator: String,
    capitalize: Boolean,
    includeNumber: Boolean,
    fixedWord: String = "",
    random: SecureRandom = SECURE_RANDOM,
): String {
    val count = wordCount.coerceIn(1, 20)
    val sep = separator.take(4)
    val trimmedFixed = fixedWord.trim()
    val hasFixed = trimmedFixed.isNotEmpty()
    val fixedIndex = if (hasFixed) random.nextInt(count) else -1
    val numberIndex = if (includeNumber) random.nextInt(count) else -1

    val parts = List(count) { i ->
        val word = if (i == fixedIndex) {
            trimmedFixed
        } else {
            val raw = OFFLINE_WORDLIST[random.nextInt(OFFLINE_WORDLIST.size)]
            if (capitalize) raw.replaceFirstChar { it.uppercaseChar() } else raw
        }
        if (i == numberIndex) "$word${random.nextInt(100)}" else word
    }
    return parts.joinToString(sep)
}

internal fun generatePinValue(length: Int, random: SecureRandom = SECURE_RANDOM): String {
    val n = length.coerceIn(4, 16)
    val chars = CharArray(n) { GEN_DIGITS[random.nextInt(GEN_DIGITS.length)] }
    return try {
        String(chars)
    } finally {
        chars.fill('\u0000')
    }
}

internal fun generateUsernameOrAliasValue(
    subMode: UsernameAliasSubMode,
    usernameLength: Int = 12,
    usernameIncludeDigits: Boolean = true,
    usernameCapitalize: Boolean = false,
    usernamePrefix: String = "",
    baseEmail: String = "user@example.com",
    aliasTagLength: Int = 8,
    random: SecureRandom = SECURE_RANDOM,
): String = when (subMode) {
    UsernameAliasSubMode.RANDOM_USERNAME -> {
        val cleanPrefix = usernamePrefix.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' }
        val totalLen = usernameLength.coerceIn(4, 32)
        val bodyLen = (totalLen - cleanPrefix.length).coerceAtLeast(3)
        val pool = if (usernameIncludeDigits) GEN_LOWER + GEN_DIGITS else GEN_LOWER
        val body = buildString(bodyLen) {
            append(GEN_LOWER[random.nextInt(GEN_LOWER.length)])
            repeat(bodyLen - 1) { append(pool[random.nextInt(pool.length)]) }
        }
        val formattedBody = if (usernameCapitalize && cleanPrefix.isEmpty()) {
            body.replaceFirstChar { it.uppercaseChar() }
        } else {
            body
        }
        cleanPrefix + formattedBody
    }

    UsernameAliasSubMode.EMAIL_PLUS_ALIAS -> {
        val trimmed = baseEmail.trim()
        val atIdx = trimmed.indexOf('@')
        val rawLocal = if (atIdx > 0) trimmed.substring(0, atIdx) else "user"
        val baseLocal = rawLocal.substringBefore('+').ifBlank { "user" }
        val domain = if (atIdx > 0 && atIdx < trimmed.lastIndex) {
            trimmed.substring(atIdx + 1).ifBlank { "example.com" }
        } else {
            "example.com"
        }
        val tagLen = aliasTagLength.coerceIn(4, 16)
        val tagPool = GEN_LOWER + GEN_DIGITS
        val tag = buildString(tagLen) {
            repeat(tagLen) { append(tagPool[random.nextInt(tagPool.length)]) }
        }
        "$baseLocal+$tag@$domain"
    }
}
