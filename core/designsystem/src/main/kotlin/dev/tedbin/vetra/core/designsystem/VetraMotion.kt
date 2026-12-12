package dev.tedbin.vetra.core.designsystem

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Semantic haptic feedback wrapper mapping high-frequency vault actions to
 * Android 15+ standard [HapticFeedbackConstants].
 */
class VetraHaptics internal constructor(
    private val view: View,
) {
    /** Copy secret, unlock vault, or save entry. */
    fun confirm() {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }

    /** Wrong password, validation error, or rejected action. */
    fun reject() {
        view.performHapticFeedback(HapticFeedbackConstants.REJECT)
    }

    /** Password generator length slider ticks or segmented switch changes. */
    fun segmentTick() {
        view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
    }

    /** Long-press multi-select activation. */
    fun longPress() {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
}

@Composable
fun rememberVetraHaptics(): VetraHaptics {
    val view = LocalView.current
    return remember(view) { VetraHaptics(view) }
}
