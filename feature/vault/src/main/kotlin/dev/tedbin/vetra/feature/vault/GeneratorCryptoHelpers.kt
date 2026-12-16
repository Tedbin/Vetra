package dev.tedbin.vetra.feature.vault

import android.util.Base64
import dev.tedbin.vetra.core.session.PassphraseGeneratorConfig
import dev.tedbin.vetra.core.session.PasswordGenerator
import dev.tedbin.vetra.core.session.PasswordGeneratorConfig
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom

enum class GeneratorMode(
    val labelRes: Int,
    val generatedTitleRes: Int,
    val settingsTitleRes: Int,
) {
    PASSWORD(
        labelRes = R.string.generator_mode_password,
        generatedTitleRes = R.string.generator_result_password,
        settingsTitleRes = R.string.generator_settings_password,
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
    SYMBOL(
        labelRes = R.string.generator_mode_symbol,
        generatedTitleRes = R.string.generator_result_symbol,
        settingsTitleRes = R.string.generator_settings_symbol,
    ),
    SSH_KEY(
        labelRes = R.string.generator_mode_ssh_key,
        generatedTitleRes = R.string.generator_result_ssh_key,
        settingsTitleRes = R.string.generator_settings_ssh_key,
    ),
    GPG_KEY(
        labelRes = R.string.generator_mode_gpg_key,
        generatedTitleRes = R.string.generator_result_gpg_key,
        settingsTitleRes = R.string.generator_settings_gpg_key,
    ),
}

internal data class GeneratorHistoryItem(
    val mode: GeneratorMode,
    val value: String,
    val timestampEpochSec: Long = System.currentTimeMillis() / 1000L,
    val id: String = java.util.UUID.randomUUID().toString(),
)

internal data class LocalSshKeyPairOutput(
    val algorithmLabel: String,
    val publicKeyOpenSsh: String,
    val privateKeyPem: String,
)

internal data class LocalGpgKeyOutput(
    val keyId: String,
    val fingerprintHex: String,
    val passphrase: String,
)

private const val GENERATOR_DIGITS = "0123456789"
private const val GENERATOR_SYMBOLS = "!@#$%^&*()-_=+[]{}|;:,.<>?/~"
private val SECURE_RANDOM = SecureRandom()

internal fun generatePasswordWithMinRules(
    length: Int,
    includeUppercase: Boolean,
    includeLowercase: Boolean,
    includeDigits: Boolean,
    includeSymbols: Boolean,
    excludeAmbiguous: Boolean,
    minDigits: Int,
    minSymbols: Int,
): String {
    val safeLower = includeLowercase || (!includeUppercase && !includeDigits && !includeSymbols)
    val base = String(
        PasswordGenerator.generate(
            PasswordGeneratorConfig(
                length = length.coerceIn(4, 128),
                includeUppercase = includeUppercase,
                includeLowercase = safeLower,
                includeDigits = includeDigits,
                includeSymbols = includeSymbols,
                excludeAmbiguous = excludeAmbiguous,
            ),
        ),
    )
    val chars = base.toCharArray()
    val effectiveMinDigits = if (includeDigits) minDigits.coerceIn(0, chars.size / 2) else 0
    val effectiveMinSymbols = if (includeSymbols) minSymbols.coerceIn(0, chars.size / 2) else 0

    var currentDigits = chars.count { it.isDigit() }
    var currentSymbols = chars.count { it in GENERATOR_SYMBOLS }
    var cursor = 0
    while (currentDigits < effectiveMinDigits && cursor < chars.size) {
        if (!chars[cursor].isDigit() && chars[cursor] !in GENERATOR_SYMBOLS) {
            chars[cursor] = GENERATOR_DIGITS[SECURE_RANDOM.nextInt(GENERATOR_DIGITS.length)]
            currentDigits++
        }
        cursor++
    }
    while (currentSymbols < effectiveMinSymbols && cursor < chars.size) {
        if (!chars[cursor].isDigit() && chars[cursor] !in GENERATOR_SYMBOLS) {
            chars[cursor] = GENERATOR_SYMBOLS[SECURE_RANDOM.nextInt(GENERATOR_SYMBOLS.length)]
            currentSymbols++
        }
        cursor++
    }
    for (i in chars.lastIndex downTo 1) {
        val j = SECURE_RANDOM.nextInt(i + 1)
        val tmp = chars[i]
        chars[i] = chars[j]
        chars[j] = tmp
    }
    return String(chars)
}

internal fun generatePassphraseValue(
    wordCount: Int,
    separator: String,
    capitalize: Boolean,
    includeNumber: Boolean,
): String = String(
    PasswordGenerator.generatePassphrase(
        PassphraseGeneratorConfig(
            wordCount = wordCount.coerceIn(3, 12),
            separator = separator,
            capitalize = capitalize,
            includeNumber = includeNumber,
        ),
    ),
)

internal fun generatePinValue(length: Int): String {
    val n = length.coerceIn(4, 16)
    return buildString(n) {
        repeat(n) { append(GENERATOR_DIGITS[SECURE_RANDOM.nextInt(GENERATOR_DIGITS.length)]) }
    }
}

internal fun generateSymbolValue(length: Int): String {
    val n = length.coerceIn(4, 64)
    return buildString(n) {
        repeat(n) { append(GENERATOR_SYMBOLS[SECURE_RANDOM.nextInt(GENERATOR_SYMBOLS.length)]) }
    }
}

internal fun generateLocalSshKeyPair(): LocalSshKeyPairOutput {
    val (algo, kp) = runCatching {
        val kpg = KeyPairGenerator.getInstance("Ed25519")
        "ssh-ed25519" to kpg.generateKeyPair()
    }.getOrElse {
        val kpg = KeyPairGenerator.getInstance("EC").apply { initialize(256, SECURE_RANDOM) }
        "ecdsa-sha2-nistp256" to kpg.generateKeyPair()
    }
    val pubB64 = Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP)
    val privB64 = Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP)
    val wrappedPriv = privB64.chunked(64).joinToString("\n")
    return LocalSshKeyPairOutput(
        algorithmLabel = algo,
        publicKeyOpenSsh = "$algo $pubB64 vetra-local",
        privateKeyPem = "-----BEGIN PRIVATE KEY-----\n$wrappedPriv\n-----END PRIVATE KEY-----",
    )
}

internal fun generateLocalGpgKeyInfo(): LocalGpgKeyOutput {
    val seed = ByteArray(32).also { SECURE_RANDOM.nextBytes(it) }
    val digest = MessageDigest.getInstance("SHA-256").digest(seed)
    val hex = digest.joinToString("") { b -> "%02X".format(b) }
    val grouped = hex.chunked(4).joinToString(" ")
    val keyId = hex.takeLast(16)
    val passphrase = generatePasswordWithMinRules(
        length = 24,
        includeUppercase = true,
        includeLowercase = true,
        includeDigits = true,
        includeSymbols = true,
        excludeAmbiguous = true,
        minDigits = 3,
        minSymbols = 3,
    )
    return LocalGpgKeyOutput(
        keyId = keyId,
        fingerprintHex = grouped,
        passphrase = passphrase,
    )
}
