package dev.tedbin.vetra.feature.vault

import android.content.Context

/**
 * Non-secret generator configuration persisted in local SharedPreferences so switching tabs
 * or reopening the embedded generator sheet preserves user preferences.
 *
 * Security invariant: NEVER store generated secrets, keys, or session history here.
 */
internal data class GeneratorPrefsState(
    val selectedMode: GeneratorMode = GeneratorMode.PASSWORD,
    // Password
    val pwLength: Int = 20,
    val pwUpper: Boolean = true,
    val pwLower: Boolean = true,
    val pwDigits: Boolean = true,
    val pwSymbols: Boolean = true,
    val pwExcludeSimilar: Boolean = false,
    val pwExcludeAmbiguous: Boolean = false,
    val pwMinUpper: Int = 1,
    val pwMinLower: Int = 1,
    val pwMinDigits: Int = 2,
    val pwMinSymbols: Int = 2,
    val pwCustomSymbols: String = "",
    val pwExcludedSymbols: String = "",
    // Memorable
    val memorableWords: Int = 3,
    val memorableSeparator: String = "-",
    val memorableCapitalize: Boolean = true,
    val memorableIncludeDigits: Boolean = true,
    val memorableIncludeSymbol: Boolean = false,
    // Passphrase
    val phraseWords: Int = 5,
    val phraseSeparator: String = "-",
    val phraseCapitalize: Boolean = true,
    val phraseIncludeNumber: Boolean = true,
    val phraseFixedWord: String = "",
    // PIN
    val pinLength: Int = 6,
    // Username & Local Email Alias
    val aliasSubMode: UsernameAliasSubMode = UsernameAliasSubMode.RANDOM_USERNAME,
    val usernameLength: Int = 12,
    val usernameIncludeDigits: Boolean = true,
    val usernameCapitalize: Boolean = false,
    val usernamePrefix: String = "",
    val aliasBaseEmail: String = "",
    val aliasTagLength: Int = 8,
    // SSH Key
    val sshAlgorithm: SshKeyAlgorithm = SshKeyAlgorithm.ED25519,
)

internal object GeneratorPreferencesStore {
    private const val PREFS_NAME = "vetra_generator_prefs"

    fun load(context: Context): GeneratorPrefsState {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mode = sp.getString("mode", null)
            ?.let { runCatching { GeneratorMode.valueOf(it) }.getOrNull() }
            ?: GeneratorMode.PASSWORD
        val subMode = sp.getString("alias_sub_mode", null)
            ?.let { runCatching { UsernameAliasSubMode.valueOf(it) }.getOrNull() }
            ?: UsernameAliasSubMode.RANDOM_USERNAME
        val sshAlgo = sp.getString("ssh_algorithm", null)
            ?.let { runCatching { SshKeyAlgorithm.valueOf(it) }.getOrNull() }
            ?: SshKeyAlgorithm.ED25519

        return GeneratorPrefsState(
            selectedMode = mode,
            pwLength = sp.getInt("pw_length", 20).coerceIn(4, 128),
            pwUpper = sp.getBoolean("pw_upper", true),
            pwLower = sp.getBoolean("pw_lower", true),
            pwDigits = sp.getBoolean("pw_digits", true),
            pwSymbols = sp.getBoolean("pw_symbols", true),
            pwExcludeSimilar = sp.getBoolean("pw_exclude_similar", false),
            pwExcludeAmbiguous = sp.getBoolean("pw_exclude_ambiguous", false),
            pwMinUpper = sp.getInt("pw_min_upper", 1).coerceIn(0, 12),
            pwMinLower = sp.getInt("pw_min_lower", 1).coerceIn(0, 12),
            pwMinDigits = sp.getInt("pw_min_digits", 2).coerceIn(0, 12),
            pwMinSymbols = sp.getInt("pw_min_symbols", 2).coerceIn(0, 12),
            pwCustomSymbols = sp.getString("pw_custom_symbols", "").orEmpty(),
            pwExcludedSymbols = sp.getString("pw_excluded_symbols", "").orEmpty(),
            memorableWords = sp.getInt("mem_words", 3).coerceIn(2, 8),
            memorableSeparator = sp.getString("mem_sep", "-") ?: "-",
            memorableCapitalize = sp.getBoolean("mem_cap", true),
            memorableIncludeDigits = sp.getBoolean("mem_digits", true),
            memorableIncludeSymbol = sp.getBoolean("mem_sym", false),
            phraseWords = sp.getInt("phrase_words", 5).coerceIn(1, 20),
            phraseSeparator = sp.getString("phrase_sep", "-") ?: "-",
            phraseCapitalize = sp.getBoolean("phrase_cap", true),
            phraseIncludeNumber = sp.getBoolean("phrase_num", true),
            phraseFixedWord = sp.getString("phrase_fixed", "").orEmpty(),
            pinLength = sp.getInt("pin_length", 6).coerceIn(4, 16),
            aliasSubMode = subMode,
            usernameLength = sp.getInt("user_length", 12).coerceIn(4, 32),
            usernameIncludeDigits = sp.getBoolean("user_digits", true),
            usernameCapitalize = sp.getBoolean("user_cap", false),
            usernamePrefix = sp.getString("user_prefix", "").orEmpty(),
            aliasBaseEmail = sp.getString("alias_email", "").orEmpty(),
            aliasTagLength = sp.getInt("alias_tag_len", 8).coerceIn(4, 16),
            sshAlgorithm = sshAlgo,
        )
    }

    fun save(context: Context, state: GeneratorPrefsState) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("mode", state.selectedMode.name)
            .putInt("pw_length", state.pwLength)
            .putBoolean("pw_upper", state.pwUpper)
            .putBoolean("pw_lower", state.pwLower)
            .putBoolean("pw_digits", state.pwDigits)
            .putBoolean("pw_symbols", state.pwSymbols)
            .putBoolean("pw_exclude_similar", state.pwExcludeSimilar)
            .putBoolean("pw_exclude_ambiguous", state.pwExcludeAmbiguous)
            .putInt("pw_min_upper", state.pwMinUpper)
            .putInt("pw_min_lower", state.pwMinLower)
            .putInt("pw_min_digits", state.pwMinDigits)
            .putInt("pw_min_symbols", state.pwMinSymbols)
            .putString("pw_custom_symbols", state.pwCustomSymbols)
            .putString("pw_excluded_symbols", state.pwExcludedSymbols)
            .putInt("mem_words", state.memorableWords)
            .putString("mem_sep", state.memorableSeparator)
            .putBoolean("mem_cap", state.memorableCapitalize)
            .putBoolean("mem_digits", state.memorableIncludeDigits)
            .putBoolean("mem_sym", state.memorableIncludeSymbol)
            .putInt("phrase_words", state.phraseWords)
            .putString("phrase_sep", state.phraseSeparator)
            .putBoolean("phrase_cap", state.phraseCapitalize)
            .putBoolean("phrase_num", state.phraseIncludeNumber)
            .putString("phrase_fixed", state.phraseFixedWord)
            .putInt("pin_length", state.pinLength)
            .putString("alias_sub_mode", state.aliasSubMode.name)
            .putInt("user_length", state.usernameLength)
            .putBoolean("user_digits", state.usernameIncludeDigits)
            .putBoolean("user_cap", state.usernameCapitalize)
            .putString("user_prefix", state.usernamePrefix)
            .putString("alias_email", state.aliasBaseEmail)
            .putInt("alias_tag_len", state.aliasTagLength)
            .putString("ssh_algorithm", state.sshAlgorithm.name)
            .apply()
    }
}
