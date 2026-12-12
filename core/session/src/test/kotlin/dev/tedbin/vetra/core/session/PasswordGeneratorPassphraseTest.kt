package dev.tedbin.vetra.core.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class PasswordGeneratorPassphraseTest {

    @Test
    fun generatePassphraseProducesExpectedWordCountAndZeroizableCharArray() {
        val cfg = PassphraseGeneratorConfig(
            wordCount = 5,
            separator = "-",
            capitalize = true,
            includeNumber = true,
        )
        val chars = PasswordGenerator.generatePassphrase(cfg, SecureRandom.getInstance("SHA1PRNG"))
        try {
            val text = String(chars)
            val parts = text.split("-")
            assertEquals(5, parts.size)
            assertTrue(parts.all { it.first().isUpperCase() })
            assertTrue(text.any { it.isDigit() })
        } finally {
            chars.fill('\u0000')
        }
    }

    @Test
    fun estimatePassphraseEntropyScalesWithWordCount() {
        val four = PasswordGenerator.estimatePassphraseEntropyBits(PassphraseGeneratorConfig(wordCount = 4, includeNumber = false))
        val six = PasswordGenerator.estimatePassphraseEntropyBits(PassphraseGeneratorConfig(wordCount = 6, includeNumber = true))
        assertTrue(four >= 28)
        assertTrue(six > four)
    }
}
