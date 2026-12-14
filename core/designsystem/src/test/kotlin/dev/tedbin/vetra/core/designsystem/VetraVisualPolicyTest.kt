package dev.tedbin.vetra.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VetraVisualPolicyTest {

    @Test
    fun glassAllowedOnlyWhenAllDegradationFlagsAreClear() {
        assertTrue(
            VetraVisualPolicy(
                isPowerSaveMode = false,
                isCrossWindowBlurEnabled = true,
                isHighContrastEnabled = false,
                isReducedMotionEnabled = false,
                isSolidHighContrastMode = false,
            ).isGlassAllowed,
        )
        assertFalse(VetraVisualPolicy(isPowerSaveMode = true, isCrossWindowBlurEnabled = true).isGlassAllowed)
        assertFalse(VetraVisualPolicy(isCrossWindowBlurEnabled = false).isGlassAllowed)
        assertFalse(VetraVisualPolicy(isHighContrastEnabled = true, isCrossWindowBlurEnabled = true).isGlassAllowed)
        assertFalse(VetraVisualPolicy(isReducedMotionEnabled = true, isCrossWindowBlurEnabled = true).isGlassAllowed)
        assertFalse(VetraVisualPolicy(isSolidHighContrastMode = true, isCrossWindowBlurEnabled = true).isGlassAllowed)
    }

    @Test
    fun glassSurfaceRoleBlocksBodyContentEvenWhenBlurEnabled() {
        val activePolicy = VetraVisualPolicy(
            isPowerSaveMode = false,
            isCrossWindowBlurEnabled = true,
            isHighContrastEnabled = false,
            isReducedMotionEnabled = false,
        )
        assertTrue(activePolicy.isGlassAllowedFor(VetraGlassSurfaceRole.LOCK_AMBIENT))
        assertTrue(activePolicy.isGlassAllowedFor(VetraGlassSurfaceRole.FLOATING_CHROME))
        assertFalse(activePolicy.isGlassAllowedFor(VetraGlassSurfaceRole.BODY_CONTENT))
    }

    @Test
    fun solidHighContrastModeForcesOpaqueSurfacesAcrossAllRoles() {
        val solidPolicy = VetraVisualPolicy(
            isCrossWindowBlurEnabled = true,
            isUserGlassEnabled = true,
            isSolidHighContrastMode = true,
        )
        assertTrue(solidPolicy.isSolidSurfaceForced)
        assertFalse(solidPolicy.isGlassAllowed)
        assertFalse(solidPolicy.isGlassAllowedFor(VetraGlassSurfaceRole.LOCK_AMBIENT))
        assertFalse(solidPolicy.isGlassAllowedFor(VetraGlassSurfaceRole.FLOATING_CHROME))
        assertFalse(solidPolicy.isGlassAllowedFor(VetraGlassSurfaceRole.BODY_CONTENT))
    }

    @Test
    fun darkAndLightGlassContrastAndSheetScrimMeetHighOpacityFloors() {
        assertTrue(VetraGlassContrastPolicy.glassTintAlpha(isDark = true, isSolidHighContrast = false) >= 0.80f)
        assertEquals(0.92f, VetraGlassContrastPolicy.LIGHT_GLASS_TINT_ALPHA, 0.001f)
        assertEquals(0.92f, VetraGlassContrastPolicy.glassTintAlpha(isDark = false, isSolidHighContrast = false), 0.001f)
        assertEquals(1.0f, VetraGlassContrastPolicy.glassTintAlpha(isDark = true, isSolidHighContrast = true), 0.001f)
        assertEquals(1.0f, VetraGlassContrastPolicy.glassTintAlpha(isDark = false, isSolidHighContrast = true), 0.001f)
        assertTrue(VetraGlassContrastPolicy.sheetScrimAlpha(isDark = true, isSolidHighContrast = false) >= 0.75f)
        assertTrue(VetraGlassContrastPolicy.sheetScrimAlpha(isDark = true, isSolidHighContrast = true) >= 0.80f)
    }

    @Test
    fun oledPureBlackFlagDefaultsFalseAndPreservesExplicitState() {
        assertFalse(VetraVisualPolicy().isOledPureBlack)
        assertTrue(VetraVisualPolicy(isOledPureBlack = true).isOledPureBlack)
    }
}
