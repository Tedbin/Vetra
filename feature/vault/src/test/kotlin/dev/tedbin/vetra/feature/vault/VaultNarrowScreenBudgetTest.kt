package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraUiScale
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Vault-specific narrow-screen (`360dp`, `1.10f` scale) layout budget regression tests covering:
 * - P03 VaultList 28-character email display with 24dp alphabet index rail clearance.
 * - P04 EntryDetail 6-digit / 8-digit TOTP and 5-character Steam Guard single-line adaptive sizing.
 */
class VaultNarrowScreenBudgetTest {

    private companion object {
        const val NARROW_VIEWPORT_DP = 360f
        const val LARGE_SCALE = 1.10f
        const val SAMPLE_28_CHAR_EMAIL = "christopher.smith@example.io"
        const val SCREEN_HORIZONTAL_PADDING_DP = 16f * 2f
        const val CARD_HORIZONTAL_PADDING_DP = 16f * 2f
        const val AVATAR_AND_GAP_DP = 40f + 12f
        const val TRAILING_SLOT_MAX_DP = 32f
        const val MONO_GLYPH_ADVANCE_RATIO = 0.62f
        const val BODY_SUBTITLE_ADVANCE_RATIO = 0.52f
    }

    private fun effectiveWidthDp(): Float = NARROW_VIEWPORT_DP / VetraUiScale.LARGE.scaleFactor

    @Test
    fun vaultList_28CharEmailWithAlphabetRail24dpClearance_keepsReadableTextColumnWithoutCollision() {
        assertEquals(28, SAMPLE_28_CHAR_EMAIL.length)
        val railClearanceDp = resolveVaultListEndPaddingDp(alphabetLetterCount = 8).toFloat()
        assertEquals(24f, railClearanceDp, 0.001f)

        val effectiveWidth = effectiveWidthDp()
        val cardWidth = effectiveWidth - SCREEN_HORIZONTAL_PADDING_DP - railClearanceDp
        val textColumnWidth = cardWidth - CARD_HORIZONTAL_PADDING_DP - AVATAR_AND_GAP_DP - TRAILING_SLOT_MAX_DP

        assertTrue(
            "Vault list text column width must stay >= 150dp with 24dp alphabet rail clearance, got ${textColumnWidth}dp",
            textColumnWidth >= 150f,
        )
        // Verify at least ~20 visible characters of a 13sp subtitle fit before single-line ellipsis at 1.1x scale
        val approxCharWidthDp = 13f * BODY_SUBTITLE_ADVANCE_RATIO * LARGE_SCALE
        val visibleChars = (textColumnWidth / approxCharWidthDp).toInt()
        assertTrue(
            "Expected >= 20 visible email chars before ellipsis on 360dp @ 110%, got $visibleChars",
            visibleChars >= 20,
        )
    }

    @Test
    fun entryDetail_blankTitleWith28CharEmail_resolvesFallbackAndAlphabetBucket() {
        val summary = EntrySummary(
            uuid = "narrow-1",
            groupUuid = "g1",
            kind = EntryKind.Login,
            title = "   ",
            subtitle = SAMPLE_28_CHAR_EMAIL,
            urls = listOf("https://example.io/login"),
            tags = emptyList(),
            isFavorite = false,
            hasTotp = true,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_700_000_000L,
        )
        val displayTitle = resolveEntryDisplayTitle(summary, "Untitled Entry")
        assertEquals(SAMPLE_28_CHAR_EMAIL, displayTitle)
        assertEquals('C', entryAlphabetBucket(displayTitle))
    }

    @Test
    fun entryDetailTotpCard_6Digit_8Digit_and5CharSteam_staySingleLineAt360dpAnd110Percent() {
        val effectiveWidth = effectiveWidthDp()
        // Outer 16dp*2 + card inner 16dp*2 + QR (48dp) + Copy (48dp) + 4dp gap
        val otpColumnWidth = effectiveWidth - SCREEN_HORIZONTAL_PADDING_DP - CARD_HORIZONTAL_PADDING_DP - (48f * 2f + 4f)
        val letterSpacingSp = VetraSecretTypography.otpHero.letterSpacing.value

        listOf(
            "482910" to "482 910",
            "12345678" to "1234 5678",
            "R7X9K" to "R7X9K",
        ).forEach { (raw, expectedFormatted) ->
            val formatted = formatOtpCode(raw)
            assertEquals(expectedFormatted, formatted)

            var fontSizeSp = VetraSecretTypography.otpHero.fontSize.value
            while (fontSizeSp > 18f) {
                val estimatedWidth = formatted.length * fontSizeSp * MONO_GLYPH_ADVANCE_RATIO * LARGE_SCALE +
                    letterSpacingSp * LARGE_SCALE * (formatted.length - 1).coerceAtLeast(0)
                if (estimatedWidth <= otpColumnWidth) break
                fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(18f)
            }
            val finalWidth = formatted.length * fontSizeSp * MONO_GLYPH_ADVANCE_RATIO * LARGE_SCALE +
                letterSpacingSp * LARGE_SCALE * (formatted.length - 1).coerceAtLeast(0)
            assertTrue("Font size floor violated for $formatted: $fontSizeSp", fontSizeSp >= 18f)
            assertTrue(
                "EntryDetail TOTP '$formatted' (${finalWidth}dp @ ${fontSizeSp}sp) exceeded ${otpColumnWidth}dp",
                finalWidth <= otpColumnWidth,
            )
        }
    }
}
