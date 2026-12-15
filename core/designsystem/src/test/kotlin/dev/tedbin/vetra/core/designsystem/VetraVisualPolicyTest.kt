package dev.tedbin.vetra.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VetraVisualPolicyTest {

    @Test
    fun glassAllowedIndependentlyOfCrossWindowBlurAndDegradesOnUserGuards() {
        assertTrue(
            VetraVisualPolicy(
                isPowerSaveMode = false,
                isCrossWindowBlurEnabled = true,
                isHighContrastEnabled = false,
                isReducedMotionEnabled = false,
                isSolidHighContrastMode = false,
            ).isGlassAllowed,
        )
        // Cross-window blur must NOT disable in-app Haze blur (UI_DESIGN_SPEC §4.2).
        assertTrue(VetraVisualPolicy(isCrossWindowBlurEnabled = false).isGlassAllowed)
        assertFalse(VetraVisualPolicy(isHighContrastEnabled = true).isGlassAllowed)
        assertTrue(VetraVisualPolicy(isReducedMotionEnabled = true).isGlassAllowed)
        assertFalse(VetraVisualPolicy(isSolidHighContrastMode = true).isGlassAllowed)
        assertFalse(VetraVisualPolicy(isUserGlassEnabled = false).isGlassAllowed)
    }

    @Test
    fun glassSurfaceRoleBlocksBodyContentEvenWhenBlurEnabled() {
        val activePolicy = VetraVisualPolicy(
            isPowerSaveMode = false,
            isCrossWindowBlurEnabled = false,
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
    fun darkAndLightGlassTintAlphasStayTranslucentAndSolidModeForcesOpaque() {
        val darkAlpha = VetraGlassContrastPolicy.glassTintAlpha(isDark = true, isSolidHighContrast = false)
        val lightAlpha = VetraGlassContrastPolicy.glassTintAlpha(isDark = false, isSolidHighContrast = false)
        assertTrue("Dark glass tint must be in 0.62..0.72, was $darkAlpha", darkAlpha in 0.62f..0.72f)
        assertTrue("Light glass tint must be in 0.68..0.76, was $lightAlpha", lightAlpha in 0.68f..0.76f)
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
