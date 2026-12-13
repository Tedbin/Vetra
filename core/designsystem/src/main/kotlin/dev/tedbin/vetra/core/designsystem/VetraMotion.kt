package dev.tedbin.vetra.core.designsystem

import android.view.View
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Motion timing and spring constants aligned with Material 3 Expressive & reduced-motion policy.
 */
object VetraMotionTokens {
    const val TAB_CROSSFADE_MS = 180
    const val SHARED_AXIS_DURATION_MS = 260
    const val FAST_MICRO_MS = 150

    fun <T> expressiveSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun <T> bouncySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium,
    )
}

/**
 * Convenience accessor for reduced-motion state driven by [LocalVetraVisualPolicy].
 */
val isVetraReducedMotionEnabled: Boolean
    @Composable
    @ReadOnlyComposable
    get() = LocalVetraVisualPolicy.current.isReducedMotionEnabled

/**
 * Semantic haptic feedback wrapper routing all vault actions through [performVetraHaptic]
 * so [VetraHapticsLevel.OFF] stays silent and LIGHT/STRONG apply tiered intensity globally.
 */
class VetraHaptics internal constructor(
    private val view: View,
    private val level: VetraHapticsLevel = VetraHapticsLevel.LIGHT,
) {
    /** Copy secret, unlock vault, or save entry. */
    fun confirm() {
        performVetraHaptic(view, level, VetraHapticIntent.CONFIRM)
    }

    /** Wrong password, validation error, or rejected action. */
    fun reject() {
        performVetraHaptic(view, level, VetraHapticIntent.REJECT)
    }

    /** Password generator length slider ticks, tab switches, or segmented switch changes. */
    fun segmentTick() {
        performVetraHaptic(view, level, VetraHapticIntent.SEGMENT_TICK)
    }

    /** Top-level tab switch or filter toggle. */
    fun tabSwitch() {
        performVetraHaptic(view, level, VetraHapticIntent.SEGMENT_TICK)
    }

    /** Long-press multi-select activation. */
    fun longPress() {
        performVetraHaptic(view, level, VetraHapticIntent.LONG_PRESS)
    }
}

@Composable
fun rememberVetraHaptics(): VetraHaptics {
    val view = LocalView.current
    val level = LocalVetraHapticsLevel.current
    return remember(view, level) { VetraHaptics(view, level) }
}
