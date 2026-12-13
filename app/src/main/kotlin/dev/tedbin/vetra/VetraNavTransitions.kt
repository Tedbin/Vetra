package dev.tedbin.vetra

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens

internal fun vetraForwardTransition(
    reducedMotion: Boolean,
    isTabSwitch: Boolean,
): ContentTransform = when {
    reducedMotion -> EnterTransition.None togetherWith ExitTransition.None
    isTabSwitch -> {
        fadeIn(tween(VetraMotionTokens.TAB_CROSSFADE_MS)) togetherWith
            fadeOut(tween(VetraMotionTokens.TAB_CROSSFADE_MS))
    }
    else -> {
        (slideInHorizontally(tween(VetraMotionTokens.SHARED_AXIS_DURATION_MS)) { it / 5 } +
            fadeIn(tween(VetraMotionTokens.SHARED_AXIS_DURATION_MS))) togetherWith
            (slideOutHorizontally(tween(VetraMotionTokens.SHARED_AXIS_DURATION_MS)) { -it / 6 } +
                fadeOut(tween(VetraMotionTokens.FAST_MICRO_MS)))
    }
}

internal fun vetraPopTransition(
    reducedMotion: Boolean,
): ContentTransform = if (reducedMotion) {
    EnterTransition.None togetherWith ExitTransition.None
} else {
    (slideInHorizontally(tween(VetraMotionTokens.SHARED_AXIS_DURATION_MS)) { -it / 6 } +
        fadeIn(tween(VetraMotionTokens.SHARED_AXIS_DURATION_MS))) togetherWith
        (slideOutHorizontally(tween(VetraMotionTokens.SHARED_AXIS_DURATION_MS)) { it / 5 } +
            fadeOut(tween(VetraMotionTokens.FAST_MICRO_MS)))
}
