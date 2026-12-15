package dev.tedbin.vetra.core.designsystem

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class VetraM3eTokensTest {

    @Test
    fun connectedCardPositionResolvesSingleFirstMiddleAndLast() {
        assertEquals(ConnectedCardPosition.Single, ConnectedCardPosition.fromIndex(0, 1))
        assertEquals(ConnectedCardPosition.Single, ConnectedCardPosition.fromIndex(0, 0))
        assertEquals(ConnectedCardPosition.First, ConnectedCardPosition.fromIndex(0, 3))
        assertEquals(ConnectedCardPosition.Middle, ConnectedCardPosition.fromIndex(1, 3))
        assertEquals(ConnectedCardPosition.Last, ConnectedCardPosition.fromIndex(2, 3))
    }

    @Test
    fun connectedCardShapeUsesLargeOuterAndSmallInnerRadii() {
        assertEquals(
            RoundedCornerShape(24.dp),
            connectedCardShape(ConnectedCardPosition.Single),
        )
        assertEquals(
            RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
            connectedCardShape(ConnectedCardPosition.First),
        )
        assertEquals(
            RoundedCornerShape(4.dp),
            connectedCardShape(ConnectedCardPosition.Middle),
        )
        assertEquals(
            RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
            connectedCardShape(ConnectedCardPosition.Last),
        )
        assertEquals(
            connectedCardShape(index = 1, count = 4),
            segmentedItemShape(index = 1, count = 4),
        )
    }

    @Test
    fun m3eLayoutTokensMatchDesignSpec() {
        assertEquals(16.dp, VetraM3eTokens.ListHorizontalPadding)
        assertEquals(2.dp, VetraM3eTokens.ConnectedCardSpacing)
        assertEquals(24.dp, VetraM3eTokens.ConnectedCardOuterRadius)
        assertEquals(4.dp, VetraM3eTokens.ConnectedCardInnerRadius)
        assertEquals(28.dp, VetraM3eTokens.ModalSheetTopRadius)
        assertEquals(104.dp, VetraDockContentBottomPadding)
        assertEquals(0.dp, VetraCardElevationTokens.LightRestingShadowElevation)
    }

    @Test
    fun lightPalettesSeparateCoolMistCanvasFromPureWhiteCards() {
        val defaultLight = resolveVetraColorScheme(VetraColorPalette.DYNAMIC_MONET, isDark = false)
        assertEquals(Color(0xFF6650A4), defaultLight.primary)
        assertEquals(Color(0xFFFEF7FF), defaultLight.background)
        assertEquals(Color.White, defaultLight.surfaceContainerLowest)

        val defaultDark = resolveVetraColorScheme(VetraColorPalette.DYNAMIC_MONET, isDark = true)
        assertEquals(Color(0xFFD0BCFF), defaultDark.primary)
        assertEquals(Color(0xFF141218), defaultDark.background)

        VetraColorPalette.entries.forEach { palette ->
            val scheme = resolveVetraColorScheme(
                palette = palette,
                isDark = false,
                oledPureBlack = false,
            )
            assertEquals(Color.White, scheme.surfaceContainerLowest)
            assertTrue(
                "Expected non-inverted Light surface ladder in $palette",
                scheme.surfaceContainerLowest.luminance() > scheme.surfaceContainerLow.luminance() &&
                    scheme.surfaceContainerLow.luminance() > scheme.surfaceContainer.luminance() &&
                    scheme.surfaceContainer.luminance() > scheme.surfaceContainerHigh.luminance() &&
                    scheme.surfaceContainerHigh.luminance() > scheme.surfaceContainerHighest.luminance(),
            )
        }

        // Verify Monica Catppuccin hexes, neutral OLED inverseSurface, and M3 typography scale
        assertEquals(Color(0xFF7287FD), resolveCatppuccinColorScheme(VetraCatppuccinFlavor.LATTE).primary)
        assertEquals(Color(0xFFEEF1F8), resolveCatppuccinColorScheme(VetraCatppuccinFlavor.LATTE).background)
        assertEquals(Color(0xFFBABBF1), resolveCatppuccinColorScheme(VetraCatppuccinFlavor.FRAPPE).primary)
        assertEquals(Color(0xFF303446), resolveCatppuccinColorScheme(VetraCatppuccinFlavor.FRAPPE).background)
        assertEquals(Color(0xFFB7BDF8), resolveCatppuccinColorScheme(VetraCatppuccinFlavor.MACCHIATO).primary)
        assertEquals(Color(0xFF24273A), resolveCatppuccinColorScheme(VetraCatppuccinFlavor.MACCHIATO).background)
        assertEquals(Color(0xFFCBA6F7), resolveCatppuccinColorScheme(VetraCatppuccinFlavor.MOCHA).primary)
        assertEquals(Color(0xFF1E1E2E), resolveCatppuccinColorScheme(VetraCatppuccinFlavor.MOCHA).background)
        assertEquals(Color(0xFFF2F2F2), defaultDark.withOledPureBlack().inverseSurface)
        assertEquals(32.sp, VetraTypography.headlineLarge.fontSize)
        assertEquals(22.sp, VetraTypography.titleLarge.fontSize)
        assertEquals(0.5.sp, VetraTypography.bodyLarge.letterSpacing)
        assertEquals(RoundedCornerShape(percent = 6), MonicaBankCardShape)
    }

    @Test
    fun oledPureBlackAppliesTrueBlackCanvasAndMonotonicSurfaceTiersForAllPalettes() {
        VetraColorPalette.entries.forEach { palette ->
            val scheme = resolveVetraColorScheme(
                palette = palette,
                isDark = true,
                oledPureBlack = true,
            )
            assertEquals(Color.Black, scheme.background)
            assertEquals(Color.Black, scheme.surface)
            assertEquals(Color.Black, scheme.surfaceDim)
            assertEquals(Color.Black, scheme.scrim)
            assertTrue(scheme.surfaceContainerLow.luminance() > Color.Black.luminance())
            assertTrue(scheme.surfaceContainerHighest.luminance() < 0.08f)

            val tierLuminances = listOf(
                scheme.surfaceContainerLowest.luminance(),
                scheme.surfaceContainerLow.luminance(),
                scheme.surfaceContainer.luminance(),
                scheme.surfaceContainerHigh.luminance(),
                scheme.surfaceContainerHighest.luminance(),
            )
            for (index in 0 until tierLuminances.lastIndex) {
                assertTrue(
                    "Expected strictly increasing luminance for $palette tier $index: $tierLuminances",
                    tierLuminances[index] < tierLuminances[index + 1],
                )
            }

            val tokens = VetraM3eTokens.resolveSurfaceTokens(scheme)
            assertEquals(Color.Black, tokens.canvas)
            assertNotEquals(tokens.listCard, tokens.modalSurface)
            assertTrue(tokens.listCard.luminance() < tokens.modalSurface.luminance())
            assertTrue(tokens.modalSurface.luminance() < tokens.modalCard.luminance())
        }
    }

    @Test
    fun cardBordersApplyOnlyInOledAndHighContrastModes() {
        assertEquals(Color(0xFF222B2B), oledBorderLow)
        assertEquals(Color(0xFF2A3636), oledBorderHigh)
        assertEquals(1.dp, VetraOledTokens.oledBorderWidth)

        val highContrastStroke = VetraM3eTokens.resolveCardBorderStroke(
            highContrast = true,
            oledPureBlack = false,
            outlineColor = Color(0xFF7B8989),
        )
        assertEquals(BorderStroke(1.dp, Color(0xFF7B8989)), highContrastStroke)

        val oledStroke = VetraM3eTokens.resolveCardBorderStroke(
            highContrast = false,
            oledPureBlack = true,
            outlineColor = Color(0xFF7B8989),
        )
        assertEquals(BorderStroke(1.dp, Color(0xFF222B2B)), oledStroke)

        val lightStroke = VetraM3eTokens.resolveCardBorderStroke(
            highContrast = false,
            oledPureBlack = false,
            outlineColor = Color(0xFF7B8989),
            isLightSurface = true,
            lightBorderColor = Color(0xFFCFDAD8),
        )
        assertNull(lightStroke)

        val darkNormalStroke = VetraM3eTokens.resolveCardBorderStroke(
            highContrast = false,
            oledPureBlack = false,
            outlineColor = Color(0xFF7B8989),
            isLightSurface = false,
        )
        assertNull(darkNormalStroke)
    }

    @Test
    fun visualPolicyAndGlassContrastTokensAlignWithUnifiedInAppGlassGate() {
        val policyWithCrossWindowDisabled = VetraVisualPolicy(
            isCrossWindowBlurEnabled = false,
            isUserGlassEnabled = true,
            isHighContrastEnabled = false,
            isSolidHighContrastMode = false,
            isHardwareAccelerated = true,
            sdkInt = 31,
        )
        assertTrue(policyWithCrossWindowDisabled.isGlassAllowed)
        assertTrue(policyWithCrossWindowDisabled.isGlassAllowedFor(VetraGlassSurfaceRole.FLOATING_CHROME))
        assertTrue(policyWithCrossWindowDisabled.isGlassAllowedFor(VetraGlassSurfaceRole.LOCK_AMBIENT))
        assertFalse(policyWithCrossWindowDisabled.isGlassAllowedFor(VetraGlassSurfaceRole.BODY_CONTENT))

        assertFalse(policyWithCrossWindowDisabled.copy(isHardwareAccelerated = false).isGlassAllowed)
        assertFalse(policyWithCrossWindowDisabled.copy(sdkInt = 30).isGlassAllowed)
        assertFalse(policyWithCrossWindowDisabled.copy(isUserGlassEnabled = false).isGlassAllowed)
        assertFalse(policyWithCrossWindowDisabled.copy(isSolidHighContrastMode = true).isGlassAllowed)
        assertFalse(policyWithCrossWindowDisabled.copy(isHighContrastEnabled = true).isGlassAllowed)

        assertEquals(0.72f, VetraGlassContrastPolicy.LIGHT_GLASS_TINT_ALPHA, 0.001f)
        assertEquals(0.68f, VetraGlassContrastPolicy.DARK_GLASS_TINT_ALPHA, 0.001f)
        assertTrue(VetraGlassContrastPolicy.LIGHT_GLASS_TINT_ALPHA in VetraLiquidGlassTokens.LIGHT_TINT_ALPHA_RANGE)
        assertTrue(VetraGlassContrastPolicy.DARK_GLASS_TINT_ALPHA in VetraLiquidGlassTokens.DARK_TINT_ALPHA_RANGE)
        assertEquals(1.0f, VetraGlassContrastPolicy.glassTintAlpha(isDark = false, isSolidHighContrast = true), 0.001f)
        assertEquals(1.0f, VetraGlassContrastPolicy.glassTintAlpha(isDark = true, isSolidHighContrast = true), 0.001f)

        VetraHapticsLevel.entries.forEach { level ->
            VetraHapticIntent.entries.forEach { intent ->
                assertNotEquals(
                    HapticFeedbackConstants.CLOCK_TICK,
                    resolveHapticConstant(level = level, intent = intent, sdkInt = 34),
                )
            }
        }
    }

    @Test
    fun extendedColorsExposeDiffAndOledBorderTokensWithWcagAaContrast() {
        assertEquals(Color(0xFF146C2E), LightVetraExtendedColors.diffAdd)
        assertEquals(Color(0xFFBA1A1A), LightVetraExtendedColors.diffDelete)
        assertEquals(Color(0xFFB35C00), LightVetraExtendedColors.diffModify)
        assertEquals(Color(0xFF222B2B), LightVetraExtendedColors.oledCardBorder)
        assertEquals(Color(0xFF2A3636), LightVetraExtendedColors.oledChromeBorder)

        assertEquals(Color(0xFF6DD58C), DarkVetraExtendedColors.diffAdd)
        assertEquals(Color(0xFFFFB4AB), DarkVetraExtendedColors.diffDelete)
        assertEquals(Color(0xFFFFB74D), DarkVetraExtendedColors.diffModify)
        assertEquals(Color(0xFF222B2B), DarkVetraExtendedColors.oledCardBorder)
        assertEquals(Color(0xFF2A3636), DarkVetraExtendedColors.oledChromeBorder)

        val lightSurface = VetraTealLightScheme.surfaceContainerLow
        val lightLowest = VetraTealLightScheme.surfaceContainerLowest
        listOf(
            LightVetraExtendedColors.passwordLetter,
            LightVetraExtendedColors.passwordDigit,
            LightVetraExtendedColors.passwordSymbol,
            LightVetraExtendedColors.strengthWeak,
            LightVetraExtendedColors.strengthGood,
            LightVetraExtendedColors.strengthStrong,
            LightVetraExtendedColors.diffAdd,
            LightVetraExtendedColors.diffDelete,
        ).forEach { fg ->
            assertTrue("Expected Light WCAG AA >= 4.5 for $fg", contrastRatio(fg, lightSurface) >= 4.5)
        }
        assertTrue(contrastRatio(LightVetraExtendedColors.diffModify, lightLowest) >= 4.5)
        assertTrue(contrastRatio(LightVetraExtendedColors.otpWarning, lightSurface) >= 4.0)
        assertTrue(
            contrastRatio(
                LightVetraExtendedColors.hardwareBadgeContent,
                LightVetraExtendedColors.hardwareBadgeContainer,
            ) >= 4.5,
        )

        val oledSurface = VetraTealDarkScheme.withOledPureBlack().surfaceContainerLow
        listOf(
            DarkVetraExtendedColors.passwordLetter,
            DarkVetraExtendedColors.passwordDigit,
            DarkVetraExtendedColors.passwordSymbol,
            DarkVetraExtendedColors.strengthWeak,
            DarkVetraExtendedColors.strengthFair,
            DarkVetraExtendedColors.strengthGood,
            DarkVetraExtendedColors.strengthStrong,
            DarkVetraExtendedColors.otpWarning,
            DarkVetraExtendedColors.diffAdd,
            DarkVetraExtendedColors.diffDelete,
            DarkVetraExtendedColors.diffModify,
        ).forEach { fg ->
            assertTrue("Expected Dark/OLED WCAG AA >= 4.5 for $fg", contrastRatio(fg, oledSurface) >= 4.5)
        }
        assertTrue(
            contrastRatio(
                DarkVetraExtendedColors.hardwareBadgeContent,
                DarkVetraExtendedColors.hardwareBadgeContainer,
            ) >= 4.5,
        )
    }

    @Test
    fun groupedHighlightedPasswordAddsVisualFourCharGapsWithoutMutatingText() {
        val raw = "Ab12!cD34@Ef"
        val annotated = buildGroupedHighlightedPassword(raw, DarkVetraExtendedColors)
        assertEquals(raw, annotated.text)
        assertEquals(raw.length, annotated.spanStyles.size)

        assertEquals(4.sp, annotated.spanStyles[3].item.letterSpacing)
        assertEquals(4.sp, annotated.spanStyles[7].item.letterSpacing)
        assertNotEquals(4.sp, annotated.spanStyles[11].item.letterSpacing)

        assertEquals(DarkVetraExtendedColors.passwordLetter, annotated.spanStyles[0].item.color)
        assertEquals(DarkVetraExtendedColors.passwordDigit, annotated.spanStyles[2].item.color)
        assertEquals(DarkVetraExtendedColors.passwordSymbol, annotated.spanStyles[4].item.color)

        assertEquals("tnum, zero", VetraSecretTypography.otpHero.fontFeatureSettings)
        assertEquals("tnum, zero", VetraSecretTypography.otpInline.fontFeatureSettings)
        assertEquals("tnum, zero", VetraSecretTypography.passwordMono.fontFeatureSettings)
        assertEquals("tnum, zero", VetraSecretTypography.cardNumberMono.fontFeatureSettings)
    }

    @Test
    fun oledPureBlackDoesNotMutateLightTheme() {
        VetraColorPalette.entries.forEach { palette ->
            val normalLight = resolveVetraColorScheme(
                palette = palette,
                isDark = false,
                oledPureBlack = false,
            )
            val oledFlagLight = resolveVetraColorScheme(
                palette = palette,
                isDark = false,
                oledPureBlack = true,
            )
            assertEquals(normalLight.background, oledFlagLight.background)
            assertNotEquals(Color.Black, oledFlagLight.background)
            assertTrue(oledFlagLight.background.luminance() > 0.7f)
        }
    }

    @Test
    fun previewSwatchesReflectOledPureBlackCanvasInDarkMode() {
        val preview = VetraColorPalette.OBSIDIAN_INDIGO.previewSwatches(
            isDark = true,
            oledPureBlack = true,
        )
        assertEquals(Color.Black, preview.background)
        assertTrue(preview.surfaceContainerHigh.luminance() > preview.background.luminance())
    }

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = max(fg.luminance().toDouble(), bg.luminance().toDouble())
        val l2 = min(fg.luminance().toDouble(), bg.luminance().toDouble())
        return (l1 + 0.05) / (l2 + 0.05)
    }
}
