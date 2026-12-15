package dev.tedbin.vetra.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeAndRtlM5T5Test {

    @Test
    fun catppuccinFlavorsCoverLightDarkAndOledPureBlack() {
        val latte = resolveCatppuccinColorScheme(VetraCatppuccinFlavor.LATTE, oledPureBlack = true)
        assertTrue(latte.background.luminance() > 0.7f)
        assertNotEquals(Color.Black, latte.background)

        listOf(
            VetraCatppuccinFlavor.FRAPPE,
            VetraCatppuccinFlavor.MACCHIATO,
            VetraCatppuccinFlavor.MOCHA,
        ).forEach { flavor ->
            val standard = resolveCatppuccinColorScheme(flavor, oledPureBlack = false)
            assertTrue(standard.background.luminance() < 0.15f)
            assertNotEquals(Color.Black, standard.background)

            val oled = resolveCatppuccinColorScheme(flavor, oledPureBlack = true)
            assertEquals(Color(0xFF000000), oled.background)
            assertEquals(Color(0xFF000000), oled.surface)
            assertTrue(oled.onSurface.luminance() > 0.55f)
        }
    }

    @Test
    fun fiveSeedColorsOverridePrimaryAcrossLightDarkAndOled() {
        assertEquals(5, VetraSeedColor.entries.size)
        VetraSeedColor.entries.forEach { seed ->
            val light = resolveVetraColorScheme(
                palette = VetraColorPalette.VETRA_TEAL,
                isDark = false,
                seedColor = seed,
            )
            assertEquals(seed.lightPrimary, light.primary)
            assertEquals(seed.lightPrimaryContainer, light.primaryContainer)

            val oledDark = resolveVetraColorScheme(
                palette = VetraColorPalette.OBSIDIAN_INDIGO,
                isDark = true,
                oledPureBlack = true,
                seedColor = seed,
            )
            assertEquals(seed.darkPrimary, oledDark.primary)
            assertEquals(Color(0xFF000000), oledDark.background)
        }
    }

    @Test
    fun uiScaleMaps90_100_110AndClampsSafeDensityBounds() {
        val base = Density(density = 3.0f, fontScale = 1.15f)
        val compact = resolveScaledDensity(base, VetraUiScale.COMPACT)
        val standard = resolveScaledDensity(base, VetraUiScale.STANDARD)
        val large = resolveScaledDensity(base, VetraUiScale.LARGE)

        assertEquals(2.70f, compact.density, 0.001f)
        assertEquals(3.00f, standard.density, 0.001f)
        assertEquals(3.30f, large.density, 0.001f)
        assertEquals(1.15f, compact.fontScale, 0.001f)
        assertEquals(1.15f, large.fontScale, 0.001f)

        val tooLow = resolveScaledDensity(Density(density = 0.5f, fontScale = 1f), VetraUiScale.COMPACT)
        val tooHigh = resolveScaledDensity(Density(density = 8.0f, fontScale = 1f), VetraUiScale.LARGE)
        assertEquals(VETRA_MIN_SAFE_DENSITY, tooLow.density, 0.001f)
        assertEquals(VETRA_MAX_SAFE_DENSITY, tooHigh.density, 0.001f)
    }

    @Test
    fun threeLevelHapticsResolvesOffLightAndStrong() {
        VetraHapticIntent.entries.forEach { intent ->
            assertNull(resolveHapticConstant(VetraHapticsLevel.OFF, intent, sdkInt = 34))
            assertNotNull(resolveHapticConstant(VetraHapticsLevel.LIGHT, intent, sdkInt = 34))
            assertNotNull(resolveHapticConstant(VetraHapticsLevel.STRONG, intent, sdkInt = 34))
        }
        assertNotEquals(
            resolveHapticConstant(VetraHapticsLevel.LIGHT, VetraHapticIntent.SEGMENT_TICK, sdkInt = 34),
            resolveHapticConstant(VetraHapticsLevel.STRONG, VetraHapticIntent.SEGMENT_TICK, sdkInt = 34),
        )
    }

    @Test
    fun reduceMotionFusesSystemAnimatorScaleAndAppToggle() {
        assertFalse(resolveEffectiveReduceMotion(systemAnimatorDurationScale = 1.0f, appReduceMotion = false))
        assertTrue(resolveEffectiveReduceMotion(systemAnimatorDurationScale = 0.0f, appReduceMotion = false))
        assertTrue(resolveEffectiveReduceMotion(systemAnimatorDurationScale = 1.0f, appReduceMotion = true))
        assertTrue(resolveEffectiveReduceMotion(systemAnimatorDurationScale = 0.0f, appReduceMotion = true))
    }

    @Test
    fun rtlSensitiveFieldsEnforceLtrPolicy() {
        assertTrue(isLtrSensitiveField(VetraLtrFieldKind.PASSWORD))
        assertTrue(isLtrSensitiveField(VetraLtrFieldKind.OTP))
        assertTrue(isLtrSensitiveField(VetraLtrFieldKind.RECOVERY_CODE))
        assertTrue(isLtrSensitiveField(VetraLtrFieldKind.URL))
        assertTrue(isLtrSensitiveField(VetraLtrFieldKind.LATIN_KEYBOARD))
        assertFalse(isLtrSensitiveField(VetraLtrFieldKind.GENERAL_TEXT))
    }
}
