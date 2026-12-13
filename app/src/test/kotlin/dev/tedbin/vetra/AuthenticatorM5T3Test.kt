package dev.tedbin.vetra

import dev.tedbin.vetra.core.designsystem.computeInterpolatedSecondProgress
import dev.tedbin.vetra.core.designsystem.computeSmoothOtpProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthenticatorM5T3Test {

    @Test
    fun navTransitionDurationsStayWithin150To170MsAndZeroWhenReducedMotion() {
        assertTrue(VetraNavTransitionConfig.PAGE_TRANSITION_DURATION_MS in 150..170)
        assertTrue(VetraNavTransitionConfig.TAB_CROSSFADE_DURATION_MS in 150..170)
        assertTrue(VetraNavTransitionConfig.SHARED_BOUNDS_DURATION_MS in 150..170)
        assertEquals(
            160,
            VetraNavTransitionConfig.effectiveDurationMs(
                VetraNavTransitionConfig.PAGE_TRANSITION_DURATION_MS,
                reducedMotion = false,
            ),
        )
        assertEquals(
            0,
            VetraNavTransitionConfig.effectiveDurationMs(
                VetraNavTransitionConfig.PAGE_TRANSITION_DURATION_MS,
                reducedMotion = true,
            ),
        )
    }

    @Test
    fun smoothOtpProgressInterpolatesSubSecondFramesAndClampsBounds() {
        assertEquals(0.5f, computeSmoothOtpProgress(15_000L, 30), 0.0001f)
        assertEquals(0.0f, computeSmoothOtpProgress(-500L, 30), 0.0001f)
        assertEquals(1.0f, computeSmoothOtpProgress(45_000L, 30), 0.0001f)

        val startOfSecond = computeInterpolatedSecondProgress(remainingSeconds = 10, periodSeconds = 30, elapsedInSecondMillis = 0L)
        val midSecond = computeInterpolatedSecondProgress(remainingSeconds = 10, periodSeconds = 30, elapsedInSecondMillis = 500L)
        val endOfSecond = computeInterpolatedSecondProgress(remainingSeconds = 10, periodSeconds = 30, elapsedInSecondMillis = 1_000L)
        assertTrue(startOfSecond > midSecond)
        assertTrue(midSecond > endOfSecond)
        assertEquals(9.5f / 30f, midSecond, 0.0001f)
    }

    @Test
    fun resolveCopyableOtpCodeSwitchesToNextCycleUnderFiveSeconds() {
        val next = resolveCopyableOtpCode(
            currentCode = "111222",
            nextCode = "333444",
            remainingSeconds = 4,
        )
        assertEquals("333444", next.code)
        assertTrue(next.copiedNextCycle)

        val currentSafe = resolveCopyableOtpCode(
            currentCode = "111222",
            nextCode = "333444",
            remainingSeconds = 6,
        )
        assertEquals("111222", currentSafe.code)
        assertFalse(currentSafe.copiedNextCycle)

        val missingNext = resolveCopyableOtpCode(
            currentCode = "111222",
            nextCode = null,
            remainingSeconds = 3,
        )
        assertEquals("111222", missingNext.code)
        assertFalse(missingNext.copiedNextCycle)
    }

    @Test
    fun vibrationGuardPreventsOverlappingTriggersAcrossCardsAndAllowsNextCycle() {
        val guard = OtpExpiringVibrationGuard(minIntervalMs = 4_000L)
        assertTrue(guard.shouldTrigger("30s_100", elapsedRealtimeMs = 10_000L))
        assertFalse(guard.shouldTrigger("30s_100", elapsedRealtimeMs = 10_050L))
        assertFalse(guard.shouldTrigger("30s_101", elapsedRealtimeMs = 12_000L))
        assertTrue(guard.shouldTrigger("30s_101", elapsedRealtimeMs = 15_000L))
    }

    @Test
    fun liveNotificationProgressHandlesNormalWarningAndInvalidPeriod() {
        val normal = buildLiveNotificationProgress(remainingSeconds = 18, periodSeconds = 30)
        assertEquals(30, normal.max)
        assertEquals(18, normal.progress)
        assertFalse(normal.isExpiringSoon)

        val warning = buildLiveNotificationProgress(remainingSeconds = 5, periodSeconds = 30)
        assertTrue(warning.isExpiringSoon)

        val clamped = buildLiveNotificationProgress(remainingSeconds = -3, periodSeconds = 0)
        assertEquals(1, clamped.max)
        assertEquals(0, clamped.progress)
        assertFalse(clamped.isExpiringSoon)
    }
}
