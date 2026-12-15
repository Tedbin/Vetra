package dev.tedbin.vetra.core.designsystem

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Motion timing, curves, and spring physics aligned with Material 3 Expressive & reduced-motion policy.
 *
 * Guidelines (UI Design Spec §5):
 * - Search capsule expansion, container morphs, card resizing, and shared-element transitions MUST use
 *   [containerMorphSpring], [expressiveSpring], or [emphasizedDecelerate] — never short linear `tween`s.
 * - Automatic 0ms [snap] fallback applies ONLY when reduced motion is enabled
 *   ([isVetraReducedMotionEnabled] == true).
 */
object VetraMotionTokens {
    const val TAB_CROSSFADE_MS = 180
    const val SHARED_AXIS_DURATION_MS = 260
    const val EMPHASIZED_DECELERATE_DURATION_MS = 260
    const val CONTAINER_MORPH_DAMPING_RATIO = 0.82f
    const val CONTAINER_MORPH_STIFFNESS = 360f

    /**
     * Reserved strictly for subtle micro-state tint/opacity fades.
     * Do NOT use for search capsule expansion, card resizing, container morphs, or shared elements.
     */
    const val FAST_MICRO_MS = 150

    /** Material 3 Emphasized Decelerate easing curve (`cubic-bezier(0.05, 0.7, 0.1, 1.0)`). */
    val EmphasizedDecelerateEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

    /** Zero-duration instant snap used exclusively when reduced motion is active. */
    fun <T> instantSnap(): FiniteAnimationSpec<T> = snap(delayMillis = 0)

    /**
     * Physics spring for search capsule expansion, card resizing, container morphs,
     * and shared-element bounds transitions (`dampingRatio = 0.82f, stiffness = 360f`).
     */
    fun <T> containerMorphSpring(): SpringSpec<T> = spring(
        dampingRatio = CONTAINER_MORPH_DAMPING_RATIO,
        stiffness = CONTAINER_MORPH_STIFFNESS,
    )

    /**
     * Reduced-motion-aware [containerMorphSpring] that snaps in 0ms ONLY when [reducedMotion] is true.
     */
    fun <T> containerMorphSpring(reducedMotion: Boolean): FiniteAnimationSpec<T> =
        if (reducedMotion) instantSnap() else containerMorphSpring()

    /** Smooth, critically-damped expressive spring for spatial layout changes and sheets. */
    fun <T> expressiveSpring(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    /**
     * Reduced-motion-aware [expressiveSpring] that snaps in 0ms ONLY when [reducedMotion] is true.
     */
    fun <T> expressiveSpring(reducedMotion: Boolean): FiniteAnimationSpec<T> =
        if (reducedMotion) instantSnap() else expressiveSpring()

    /** Playful spring reserved for micro-accent feedback (icons, badges, FAB toggles). */
    fun <T> bouncySpring(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium,
    )

    /**
     * Reduced-motion-aware [bouncySpring] that snaps in 0ms ONLY when [reducedMotion] is true.
     */
    fun <T> bouncySpring(reducedMotion: Boolean): FiniteAnimationSpec<T> =
        if (reducedMotion) instantSnap() else bouncySpring()

    /**
     * Emphasized decelerate curve (`260ms` default) for bar state transitions, crossfades,
     * and enter/exit animations where spring overshoot is undesirable.
     * Automatically snaps in 0ms ONLY when [reducedMotion] is true.
     */
    fun <T> emphasizedDecelerate(
        durationMillis: Int = EMPHASIZED_DECELERATE_DURATION_MS,
        reducedMotion: Boolean = false,
    ): FiniteAnimationSpec<T> = if (reducedMotion) {
        instantSnap()
    } else {
        tween(
            durationMillis = durationMillis.coerceAtLeast(200),
            easing = EmphasizedDecelerateEasing,
        )
    }
}

/**
 * Convenience accessor for reduced-motion state driven by [LocalVetraVisualPolicy]
 * and [LocalVetraReduceMotion].
 */
val isVetraReducedMotionEnabled: Boolean
    @Composable
    @ReadOnlyComposable
    get() = LocalVetraVisualPolicy.current.isReducedMotionEnabled || LocalVetraReduceMotion.current

/**
 * Composable helper returning [VetraMotionTokens.containerMorphSpring], automatically falling back
 * to a 0ms snap ONLY when [isVetraReducedMotionEnabled] is true.
 */
@Composable
fun <T> rememberContainerMorphSpring(): FiniteAnimationSpec<T> =
    VetraMotionTokens.containerMorphSpring(reducedMotion = isVetraReducedMotionEnabled)

/**
 * Composable helper returning [VetraMotionTokens.expressiveSpring], automatically falling back
 * to a 0ms snap ONLY when [isVetraReducedMotionEnabled] is true.
 */
@Composable
fun <T> rememberExpressiveSpring(): FiniteAnimationSpec<T> =
    VetraMotionTokens.expressiveSpring(reducedMotion = isVetraReducedMotionEnabled)

/**
 * Composable helper returning [VetraMotionTokens.emphasizedDecelerate], automatically falling back
 * to a 0ms snap ONLY when [isVetraReducedMotionEnabled] is true.
 */
@Composable
fun <T> rememberEmphasizedDecelerate(
    durationMillis: Int = VetraMotionTokens.EMPHASIZED_DECELERATE_DURATION_MS,
): FiniteAnimationSpec<T> = VetraMotionTokens.emphasizedDecelerate(
    durationMillis = durationMillis,
    reducedMotion = isVetraReducedMotionEnabled,
)

/**
 * Resolves a universal primary [HapticFeedbackConstants] value that avoids `CLOCK_TICK`
 * (which mainstream OEM HALs frequently drop silently).
 */
fun resolveReliableHapticConstant(
    level: VetraHapticsLevel,
    intent: VetraHapticIntent,
    sdkInt: Int = Build.VERSION.SDK_INT,
): Int? = when (level) {
    VetraHapticsLevel.OFF -> null
    VetraHapticsLevel.LIGHT -> when (intent) {
        VetraHapticIntent.SEGMENT_TICK ->
            if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.SEGMENT_TICK
            } else {
                HapticFeedbackConstants.TEXT_HANDLE_MOVE
            }
        VetraHapticIntent.CONFIRM ->
            if (sdkInt >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.CONTEXT_CLICK
            }
        VetraHapticIntent.REJECT ->
            if (sdkInt >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
        VetraHapticIntent.LONG_PRESS -> HapticFeedbackConstants.KEYBOARD_TAP
    }
    VetraHapticsLevel.STRONG -> when (intent) {
        VetraHapticIntent.SEGMENT_TICK -> HapticFeedbackConstants.CONTEXT_CLICK
        VetraHapticIntent.CONFIRM ->
            if (sdkInt >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.KEYBOARD_TAP
            }
        VetraHapticIntent.REJECT ->
            if (sdkInt >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
        VetraHapticIntent.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
    }
}

private fun resolveSecondaryHapticConstant(
    intent: VetraHapticIntent,
): Int = when (intent) {
    VetraHapticIntent.SEGMENT_TICK -> HapticFeedbackConstants.TEXT_HANDLE_MOVE
    VetraHapticIntent.CONFIRM -> HapticFeedbackConstants.CONTEXT_CLICK
    VetraHapticIntent.REJECT -> HapticFeedbackConstants.LONG_PRESS
    VetraHapticIntent.LONG_PRESS -> HapticFeedbackConstants.KEYBOARD_TAP
}

private fun resolvePredefinedVibrationEffectId(
    level: VetraHapticsLevel,
    intent: VetraHapticIntent,
): Int? = when (level) {
    VetraHapticsLevel.OFF -> null
    VetraHapticsLevel.LIGHT -> when (intent) {
        VetraHapticIntent.SEGMENT_TICK -> VibrationEffect.EFFECT_TICK
        VetraHapticIntent.CONFIRM -> VibrationEffect.EFFECT_CLICK
        VetraHapticIntent.REJECT -> VibrationEffect.EFFECT_DOUBLE_CLICK
        VetraHapticIntent.LONG_PRESS -> VibrationEffect.EFFECT_CLICK
    }
    VetraHapticsLevel.STRONG -> when (intent) {
        VetraHapticIntent.SEGMENT_TICK -> VibrationEffect.EFFECT_CLICK
        VetraHapticIntent.CONFIRM -> VibrationEffect.EFFECT_HEAVY_CLICK
        VetraHapticIntent.REJECT -> VibrationEffect.EFFECT_DOUBLE_CLICK
        VetraHapticIntent.LONG_PRESS -> VibrationEffect.EFFECT_HEAVY_CLICK
    }
}

private fun resolveDefaultVibrator(context: Context): Vibrator? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }
}.getOrNull()

/**
 * Reliable haptic dispatcher using universal [HapticFeedbackConstants] (`CONFIRM`, `CONTEXT_CLICK`,
 * `KEYBOARD_TAP`, `TEXT_HANDLE_MOVE`, `SEGMENT_TICK`, `REJECT`, `LONG_PRESS`) with a
 * [VibratorManager] / [Vibrator] `VibrationEffect.createPredefined(...)` fallback when view-level
 * haptic feedback is dropped by OEM HALs.
 */
fun performReliableVetraHaptic(
    view: View,
    level: VetraHapticsLevel,
    intent: VetraHapticIntent = VetraHapticIntent.SEGMENT_TICK,
): Boolean {
    if (level == VetraHapticsLevel.OFF) return false

    val primary = resolveReliableHapticConstant(level = level, intent = intent) ?: return false
    if (view.performHapticFeedback(primary)) {
        return true
    }

    val secondary = resolveSecondaryHapticConstant(intent)
    if (secondary != primary && view.performHapticFeedback(secondary)) {
        return true
    }

    if (view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)) {
        return true
    }

    val effectId = resolvePredefinedVibrationEffectId(level = level, intent = intent) ?: return false
    val vibrator = resolveDefaultVibrator(view.context) ?: return false
    if (!vibrator.hasVibrator()) return false

    return runCatching {
        vibrator.vibrate(VibrationEffect.createPredefined(effectId))
        true
    }.getOrDefault(false)
}

/**
 * Semantic haptic feedback wrapper routing all vault actions through [performReliableVetraHaptic]
 * so [VetraHapticsLevel.OFF] stays silent and LIGHT/STRONG deliver reliable tactile feedback
 * across OEM HALs without relying on `CLOCK_TICK`.
 */
class VetraHaptics internal constructor(
    private val view: View,
    private val level: VetraHapticsLevel = VetraHapticsLevel.LIGHT,
) {
    /** Copy secret, unlock vault, or save entry. */
    fun confirm() {
        performReliableVetraHaptic(view, level, VetraHapticIntent.CONFIRM)
    }

    /** Wrong password, validation error, or rejected action. */
    fun reject() {
        performReliableVetraHaptic(view, level, VetraHapticIntent.REJECT)
    }

    /** Password generator length slider ticks, tab switches, or segmented switch changes. */
    fun segmentTick() {
        performReliableVetraHaptic(view, level, VetraHapticIntent.SEGMENT_TICK)
    }

    /** Top-level tab switch or filter toggle. */
    fun tabSwitch() {
        performReliableVetraHaptic(view, level, VetraHapticIntent.SEGMENT_TICK)
    }

    /** Long-press multi-select activation. */
    fun longPress() {
        performReliableVetraHaptic(view, level, VetraHapticIntent.LONG_PRESS)
    }
}

@Composable
fun rememberVetraHaptics(): VetraHaptics {
    val view = LocalView.current
    val level = LocalVetraHapticsLevel.current
    return remember(view, level) { VetraHaptics(view, level) }
}
