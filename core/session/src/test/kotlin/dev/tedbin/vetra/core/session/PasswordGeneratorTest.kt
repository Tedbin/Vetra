package dev.tedbin.vetra.core.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordGeneratorTest {

    @Test
    fun generatesExpectedLengthWithAllEnabledCharacterClasses() {
        val config = PasswordGeneratorConfig(
            length = 24,
            includeUppercase = true,
            includeLowercase = true,
            includeDigits = true,
            includeSymbols = true,
            excludeAmbiguous = true,
        )
        val chars = PasswordGenerator.generate(config)
        val str = chars.concatToString()
        assertEquals(24, str.length)
        assertTrue(str.any { it.isUpperCase() })
        assertTrue(str.any { it.isLowerCase() })
        assertTrue(str.any { it.isDigit() })
        assertTrue(str.any { !it.isLetterOrDigit() })
        assertFalse(str.any { it in "0O1lI|" })
        assertTrue(PasswordGenerator.estimateEntropyBits(config) >= 120)
    }

    @Test
    fun respectsDigitsOnlyConfigurationAndClampsMinimumLength() {
        val config = PasswordGeneratorConfig(
            length = 4,
            includeUppercase = false,
            includeLowercase = false,
            includeDigits = true,
            includeSymbols = false,
            excludeAmbiguous = false,
        )
        val str = PasswordGenerator.generate(config).concatToString()
        assertEquals(8, str.length)
        assertTrue(str.all { it.isDigit() })
    }
}
