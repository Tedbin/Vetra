package dev.tedbin.vetra.core.designsystem

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VetraDesignSystemM5Test {

    @Test
    fun amoledBlackPreservesThreeTierContainerHierarchy() {
        val amoled = VetraTealDarkScheme.withAmoledBlack()
        assertEquals(Color.Black, amoled.background)
        assertEquals(Color.Black, amoled.surface)
        assertNotEquals(Color.Black, amoled.surfaceContainerLow)
        assertNotEquals(amoled.surfaceContainerLow, amoled.surfaceContainer)
        assertNotEquals(amoled.surfaceContainer, amoled.surfaceContainerHigh)
    }

    @Test
    fun visualPolicyDegradesGlassWhenUserOrAccessibilityGuardsTrigger() {
        val allowed = VetraVisualPolicy(
            isPowerSaveMode = false,
            isCrossWindowBlurEnabled = true,
            isHighContrastEnabled = false,
            isReducedMotionEnabled = false,
            isUserGlassEnabled = true,
        )
        assertTrue(allowed.isGlassAllowed)
        // Cross-window blur must NOT gate in-app Haze blur (UI_DESIGN_SPEC §4.2).
        assertTrue(allowed.copy(isCrossWindowBlurEnabled = false).isGlassAllowed)
        assertFalse(allowed.copy(isHighContrastEnabled = true).isGlassAllowed)
        assertTrue(allowed.copy(isReducedMotionEnabled = true).isGlassAllowed)
        assertFalse(allowed.copy(isUserGlassEnabled = false).isGlassAllowed)
    }

    @Test
    fun formatOtpCodeGroupsSixEightAndSteamCodes() {
        assertEquals("123 456", formatOtpCode("123456"))
        assertEquals("1234 5678", formatOtpCode("12345678"))
        assertEquals("R7X9K", formatOtpCode("R7X9K"))
    }

    @Test
    fun segmentedItemShapeReturnsDistinctCornerRadii() {
        val single = segmentedItemShape(0, 1)
        val first = segmentedItemShape(0, 3)
        val middle = segmentedItemShape(1, 3)
        val last = segmentedItemShape(2, 3)
        assertNotEquals(first, middle)
        assertNotEquals(middle, last)
        assertNotEquals(first, last)
        assertNotEquals(single, middle)
    }
}
