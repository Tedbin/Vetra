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
}
