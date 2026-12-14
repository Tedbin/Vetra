package dev.tedbin.vetra.core.designsystem

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated narrow-screen width budget guardrails for `360dp` physical viewport at
 * [VetraUiScale.LARGE] (`1.10f` / 110% display scaling).
 *
 * Ensures top bar titles, 28-character emails, 6/8-digit TOTP codes (with adaptive `32sp -> 18sp`
 * step-down), and 5-character Steam Guard codes stay single-line without crowding or wrapping.
 */
class VetraNarrowWidthBudgetTest {

    private companion object {
        const val NARROW_VIEWPORT_DP = 360f
        const val LARGE_SCALE = 1.10f
        const val TOP_BAR_HORIZONTAL_PADDING_DP = 16f * 2f
        const val ICON_BUTTON_TOUCH_TARGET_DP = 48f
        const val TOP_BAR_ITEM_GAP_DP = 4f
        const val MIN_TITLE_NET_WIDTH_DP = 90f
        const val MONO_GLYPH_ADVANCE_RATIO = 0.62f
        const val ADAPTIVE_OTP_MIN_SP = 18f
        const val ADAPTIVE_OTP_STEP_SP = 2f
    }

    private fun effectiveViewportDp(viewportDp: Float = NARROW_VIEWPORT_DP): Float {
        val scaled = resolveScaledDensity(Density(density = 1f, fontScale = 1f), VetraUiScale.LARGE)
        assertEquals(LARGE_SCALE, scaled.density, 0.001f)
        return viewportDp / scaled.density
    }

    private fun estimateMonoSingleLineWidthDp(
        formattedCode: String,
        fontSizeSp: Float,
        letterSpacingSp: Float,
        fontScale: Float = LARGE_SCALE,
    ): Float {
        if (formattedCode.isEmpty()) return 0f
        val glyphWidth = fontSizeSp * MONO_GLYPH_ADVANCE_RATIO * fontScale
        val spacingWidth = letterSpacingSp * fontScale * (formattedCode.length - 1).coerceAtLeast(0)
        return formattedCode.length * glyphWidth + spacingWidth
    }

    private fun resolveAdaptiveOtpFontSizeSp(
        formattedCode: String,
        availableWidthDp: Float,
        initialSp: Float = VetraSecretTypography.otpHero.fontSize.value,
        letterSpacingSp: Float = VetraSecretTypography.otpHero.letterSpacing.value,
        fontScale: Float = LARGE_SCALE,
    ): Float {
        var currentSp = initialSp
        while (
            currentSp > ADAPTIVE_OTP_MIN_SP &&
            estimateMonoSingleLineWidthDp(formattedCode, currentSp, letterSpacingSp, fontScale) > availableWidthDp
        ) {
            currentSp = (currentSp - ADAPTIVE_OTP_STEP_SP).coerceAtLeast(ADAPTIVE_OTP_MIN_SP)
        }
        return currentSp
    }

    @Test
    fun searchableTopBar_preservesAtLeast90dpTitleWidthAt360dpAnd110Percent() {
        val effectiveWidth = effectiveViewportDp()
        // Worst case: 3 trailing 48dp icons (e.g. Search + 1 action + Overflow) + 3 * 4dp gaps
        val trailingWidth = 3 * ICON_BUTTON_TOUCH_TARGET_DP + 3 * TOP_BAR_ITEM_GAP_DP
        val netTitleWidth = effectiveWidth - TOP_BAR_HORIZONTAL_PADDING_DP - trailingWidth
        assertTrue(
            "Expected >= ${MIN_TITLE_NET_WIDTH_DP}dp net title width at 360dp @ 110%, got ${netTitleWidth}dp",
            netTitleWidth >= MIN_TITLE_NET_WIDTH_DP,
        )
    }

    @Test
    fun simpleTopBar_withNavigationAndAction_preservesGenerousTitleWidthAt360dpAnd110Percent() {
        val effectiveWidth = effectiveViewportDp()
        val chromeWidth = TOP_BAR_HORIZONTAL_PADDING_DP + 2 * ICON_BUTTON_TOUCH_TARGET_DP + 2 * TOP_BAR_ITEM_GAP_DP
        val netTitleWidth = effectiveWidth - chromeWidth
        assertTrue(
            "Simple top bar title net width must remain >= 150dp at 360dp @ 110%, got ${netTitleWidth}dp",
            netTitleWidth >= 150f,
        )
    }

    @Test
    fun heroOtpCodes_6Digit_8Digit_and5CharSteam_fitSingleLineWithinAdaptiveFloorAt360dpAnd110Percent() {
        val effectiveWidth = effectiveViewportDp()
        // Screen padding (16dp * 2) + card internal padding (16dp * 2) + QR & Copy buttons (48dp * 2 + 4dp gap)
        val availableOtpWidth = effectiveWidth - 32f - 32f - (2 * ICON_BUTTON_TOUCH_TARGET_DP + 4f)
        assertTrue("Available hero OTP width must be positive: $availableOtpWidth", availableOtpWidth >= 160f)

        val samples = listOf(
            formatOtpCode("482910"),    // "482 910" (6-digit TOTP)
            formatOtpCode("12345678"),  // "1234 5678" (8-digit TOTP)
            formatOtpCode("R7X9K"),     // "R7X9K" (5-char Steam Guard)
        )
        samples.forEach { formatted ->
            val resolvedSp = resolveAdaptiveOtpFontSizeSp(formatted, availableOtpWidth)
            val renderedWidth = estimateMonoSingleLineWidthDp(
                formattedCode = formatted,
                fontSizeSp = resolvedSp,
                letterSpacingSp = VetraSecretTypography.otpHero.letterSpacing.value,
            )
            assertTrue("Resolved font size for '$formatted' fell below 18sp floor: $resolvedSp", resolvedSp >= ADAPTIVE_OTP_MIN_SP)
            assertTrue(
                "Formatted code '$formatted' (${renderedWidth}dp at ${resolvedSp}sp) overflows ${availableOtpWidth}dp",
                renderedWidth <= availableOtpWidth,
            )
        }
    }

    @Test
    fun inlineOtpCodes_fitSingleLineInCompact2ColumnTileAt360dpAnd110Percent() {
        val effectiveWidth = effectiveViewportDp()
        // 2-column grid: outer 16dp * 2 + 10dp column gap -> each tile minus 10dp * 2 internal padding
        val tileInnerWidth = (effectiveWidth - 32f - 10f) / 2f - 20f
        assertTrue("2-column tile inner width should be >= 115dp, got $tileInnerWidth", tileInnerWidth >= 115f)

        val inlineStyle = VetraSecretTypography.otpInline
        listOf(
            formatOtpCode("482910"),
            formatOtpCode("12345678"),
            formatOtpCode("R7X9K"),
        ).forEach { formatted ->
            val width = estimateMonoSingleLineWidthDp(
                formattedCode = formatted,
                fontSizeSp = inlineStyle.fontSize.value,
                letterSpacingSp = inlineStyle.letterSpacing.value,
            )
            assertTrue(
                "Inline OTP '$formatted' (${width}dp) overflows 2-col tile width (${tileInnerWidth}dp)",
                width <= tileInnerWidth,
            )
        }
    }

    @Test
    fun dockBottomClearance_remainsConsistentConstant() {
        assertEquals(104f, VetraDockContentBottomPadding.value, 0.001f)
    }
}
