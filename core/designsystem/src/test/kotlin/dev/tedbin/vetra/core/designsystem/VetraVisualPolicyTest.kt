package dev.tedbin.vetra.core.designsystem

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
            ).isGlassAllowed,
        )
        assertFalse(VetraVisualPolicy(isPowerSaveMode = true, isCrossWindowBlurEnabled = true).isGlassAllowed)
        assertFalse(VetraVisualPolicy(isCrossWindowBlurEnabled = false).isGlassAllowed)
        assertFalse(VetraVisualPolicy(isHighContrastEnabled = true, isCrossWindowBlurEnabled = true).isGlassAllowed)
        assertFalse(VetraVisualPolicy(isReducedMotionEnabled = true, isCrossWindowBlurEnabled = true).isGlassAllowed)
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
    fun glassSurfaceRoleDegradesAllRolesWhenPolicyDisallowsGlass() {
        val degradedPolicy = VetraVisualPolicy(
            isPowerSaveMode = true,
            isCrossWindowBlurEnabled = true,
        )
        assertFalse(degradedPolicy.isGlassAllowedFor(VetraGlassSurfaceRole.LOCK_AMBIENT))
        assertFalse(degradedPolicy.isGlassAllowedFor(VetraGlassSurfaceRole.FLOATING_CHROME))
        assertFalse(degradedPolicy.isGlassAllowedFor(VetraGlassSurfaceRole.BODY_CONTENT))
    }

    @Test
    fun oledPureBlackFlagDefaultsFalseAndPreservesExplicitState() {
        assertFalse(VetraVisualPolicy().isOledPureBlack)
        assertTrue(VetraVisualPolicy(isOledPureBlack = true).isOledPureBlack)
    }
}
