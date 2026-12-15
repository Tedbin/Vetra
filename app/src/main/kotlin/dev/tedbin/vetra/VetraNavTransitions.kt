package dev.tedbin.vetra

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled

/**
 * Navigation transition configuration.
 *
 * Active transitions use [VetraMotionTokens.expressiveSpring], [VetraMotionTokens.containerMorphSpring],
 * and [VetraMotionTokens.emphasizedDecelerate] (UI Design Spec §5.1), degrading to 0ms instant snap
 * ONLY when `isReducedMotionEnabled == true`. Legacy duration constants are retained for unit-test
 * compatibility.
 */
object VetraNavTransitionConfig {
    const val PAGE_TRANSITION_DURATION_MS: Int = 160
    const val TAB_CROSSFADE_DURATION_MS: Int = 155
    const val SHARED_BOUNDS_DURATION_MS: Int = 160

    fun effectiveDurationMs(baseDurationMs: Int, reducedMotion: Boolean): Int =
        if (reducedMotion) 0 else baseDurationMs
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalVetraSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalVetraAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Root container providing [LocalVetraSharedTransitionScope] for seamless list-to-detail
 * shared bounds transitions.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun VetraSharedTransitionContainer(
    modifier: Modifier = Modifier,
    content: @Composable SharedTransitionScope.() -> Unit,
) {
    SharedTransitionLayout(modifier = modifier) {
        CompositionLocalProvider(LocalVetraSharedTransitionScope provides this) {
            content()
        }
    }
}

/**
 * Null-safe shared-bounds modifier for vault / authenticator entry cards and detail headers.
 * Uses [VetraMotionTokens.containerMorphSpring] physics and falls back cleanly to a no-op
 * when either scope is absent or Reduce Motion is enabled.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.vetraSharedEntryBounds(
    entryKey: String,
    reducedMotion: Boolean = isVetraReducedMotionEnabled,
): Modifier {
    val sharedScope = LocalVetraSharedTransitionScope.current
    val animatedScope = LocalVetraAnimatedVisibilityScope.current
    if (reducedMotion || sharedScope == null || animatedScope == null || entryKey.isBlank()) {
        return this
    }
    return with(sharedScope) {
        this@vetraSharedEntryBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = "vetra_entry_$entryKey"),
            animatedVisibilityScope = animatedScope,
            boundsTransform = { _, _ ->
                VetraMotionTokens.containerMorphSpring<Rect>(reducedMotion = false)
            },
        )
    }
}

internal fun vetraForwardTransition(
    reducedMotion: Boolean,
    isTabSwitch: Boolean,
): ContentTransform = when {
    reducedMotion -> EnterTransition.None togetherWith ExitTransition.None
    isTabSwitch -> {
        val fadeSpec = VetraMotionTokens.emphasizedDecelerate<Float>(
            durationMillis = VetraMotionTokens.EMPHASIZED_DECELERATE_DURATION_MS,
            reducedMotion = false,
        )
        fadeIn(animationSpec = fadeSpec) togetherWith fadeOut(animationSpec = fadeSpec)
    }
    else -> {
        val slideSpec = VetraMotionTokens.expressiveSpring<IntOffset>(reducedMotion = false)
        val fadeSpec = VetraMotionTokens.emphasizedDecelerate<Float>(
            durationMillis = VetraMotionTokens.SHARED_AXIS_DURATION_MS,
            reducedMotion = false,
        )
        (slideInHorizontally(animationSpec = slideSpec) { it / 5 } + fadeIn(animationSpec = fadeSpec)) togetherWith
            (slideOutHorizontally(animationSpec = slideSpec) { -it / 6 } + fadeOut(animationSpec = fadeSpec))
    }
}

internal fun vetraPopTransition(
    reducedMotion: Boolean,
): ContentTransform = if (reducedMotion) {
    EnterTransition.None togetherWith ExitTransition.None
} else {
    val slideSpec = VetraMotionTokens.expressiveSpring<IntOffset>(reducedMotion = false)
    val fadeSpec = VetraMotionTokens.emphasizedDecelerate<Float>(
        durationMillis = VetraMotionTokens.SHARED_AXIS_DURATION_MS,
        reducedMotion = false,
    )
    (slideInHorizontally(animationSpec = slideSpec) { -it / 6 } + fadeIn(animationSpec = fadeSpec)) togetherWith
        (slideOutHorizontally(animationSpec = slideSpec) { it / 5 } + fadeOut(animationSpec = fadeSpec))
}
