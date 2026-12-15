package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.sqrt

private const val MONICA_MIN_PULL_RESISTANCE = 0.12f
private const val MONICA_MAX_PULL_RESISTANCE = 0.46f

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction.coerceIn(0f, 1f)

/**
 * Progressive rubber-band damping ported from Monica `PullSearchPhysics`:
 * resistance smoothly tightens from `0.46f` down to `0.12f` along `progress * 0.4f + sqrt(progress) * 0.6f`.
 */
fun calculateMonicaDampedPullOffset(
    currentOffset: Float,
    dragDelta: Float,
    maxDragDistance: Float,
): Float {
    if (dragDelta <= 0f) return currentOffset.coerceAtLeast(0f)
    val progress = if (maxDragDistance <= 0f) 0f else (currentOffset / maxDragDistance).coerceIn(0f, 1f)
    val easedProgress = (progress * 0.4f + sqrt(progress) * 0.6f).coerceIn(0f, 1f)
    val resistance = lerpFloat(MONICA_MAX_PULL_RESISTANCE, MONICA_MIN_PULL_RESISTANCE, easedProgress)
    return (currentOffset + dragDelta * resistance).coerceAtMost(maxDragDistance)
}

internal fun calculateMonicaSearchPullOffset(
    currentOffset: Float,
    dragDelta: Float,
    maxDragDistance: Float,
): Float = calculateMonicaDampedPullOffset(
    currentOffset = currentOffset,
    dragDelta = dragDelta * 0.9f,
    maxDragDistance = maxDragDistance,
)

/**
 * Logarithmic visual progress (`log10(rawProgress * 10 + 1)`) so the floating indicator
 * responds immediately on initial pull while saturating smoothly near the release threshold.
 */
fun calculateMonicaPullVisualProgress(rawProgress: Float): Float {
    if (rawProgress <= 0f) return 0f
    return log10(rawProgress.coerceAtLeast(0f) * 10f + 1f).coerceIn(0f, 1f)
}

/** Tracks one uninterrupted pull at the top of a scrollable list; commits search strictly on finger release. */
internal class MonicaPullSearchGestureState(
    private val canTriggerSearch: () -> Boolean,
    private val onSearchThresholdReached: () -> Unit,
    private val onSearchTriggered: () -> Unit,
) {
    var isGestureActive: Boolean = false
        private set
    private var scrolledContent = false
    private var releasePending = false
    private var searchReady = false

    val canPull: Boolean get() = isGestureActive && !scrolledContent
    val canRelease: Boolean get() = (isGestureActive || releasePending) && !scrolledContent

    fun beginGesture() {
        isGestureActive = true
        scrolledContent = false
        releasePending = false
        searchReady = false
    }

    fun onScroll(contentConsumed: Boolean) {
        if (!isGestureActive) return
        if (contentConsumed) {
            scrolledContent = true
            searchReady = false
        }
    }

    fun updatePull(inSearchRange: Boolean) {
        val wasReady = searchReady
        searchReady = inSearchRange && canPull && canTriggerSearch()
        if (searchReady && !wasReady) onSearchThresholdReached()
    }

    fun endTouch() {
        releasePending = canPull
        isGestureActive = false
    }

    fun releaseSearch() {
        val shouldOpen = canRelease && searchReady && canTriggerSearch()
        cancelGesture()
        if (shouldOpen) onSearchTriggered()
    }

    fun cancelGesture() {
        isGestureActive = false
        releasePending = false
        searchReady = false
    }
}

private fun Modifier.observeMonicaPullGesture(gesture: MonicaPullSearchGestureState): Modifier =
    pointerInput(gesture) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            gesture.beginGesture()
            var released = false
            try {
                var event: PointerEvent
                do {
                    event = awaitPointerEvent(PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
                released = event.changes.any { it.changedToUp() }
            } finally {
                if (released) gesture.endTouch() else gesture.cancelGesture()
            }
        }
    }

/**
 * State holder for Monica-style rubber-band pull-to-search with physical list displacement
 * ([contentPullOffsetPx]) and release-committed search activation.
 */
@Stable
data class MonicaPullToSearchState(
    val contentPullOffsetPx: Float,
    val triggerDistancePx: Float,
    val maxDragDistancePx: Float,
    val nestedScrollConnection: NestedScrollConnection,
    val gestureModifier: Modifier,
    val onVerticalDrag: (Float) -> Unit,
    val onDragEnd: () -> Unit,
    val onDragCancel: () -> Unit,
) {
    val rawProgress: Float
        get() = if (triggerDistancePx <= 0f) 0f else (contentPullOffsetPx / triggerDistancePx).coerceIn(0f, 1f)

    val visualProgress: Float
        get() = calculateMonicaPullVisualProgress(rawProgress)

    val isReadyToTrigger: Boolean
        get() = triggerDistancePx > 0f && contentPullOffsetPx >= triggerDistancePx
}

@Composable
fun rememberMonicaPullToSearchState(
    isSearchExpanded: Boolean,
    onSearchTriggered: () -> Unit,
    searchTriggerDistance: Dp = 76.dp,
    maxDragDistance: Dp = 152.dp,
): MonicaPullToSearchState {
    val density = LocalDensity.current
    val triggerDistancePx = with(density) { searchTriggerDistance.toPx() }
    val maxDragDistancePx = with(density) { maxDragDistance.toPx().coerceAtLeast(triggerDistancePx) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val hapticsLevel = LocalVetraHapticsLevel.current
    val reducedMotion = isVetraReducedMotionEnabled
    val onSearchTriggeredState by rememberUpdatedState(onSearchTriggered)
    val searchExpandedState by rememberUpdatedState(isSearchExpanded)
    var contentPullOffsetPx by remember { mutableFloatStateOf(0f) }
    val collapseAnimatable = remember { Animatable(0f) }

    val gesture = remember {
        MonicaPullSearchGestureState(
            canTriggerSearch = { !searchExpandedState },
            onSearchThresholdReached = {
                performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
            },
            onSearchTriggered = { onSearchTriggeredState() },
        )
    }

    fun updateOffset(nextOffset: Float) {
        contentPullOffsetPx = nextOffset
        gesture.updatePull(contentPullOffsetPx >= triggerDistancePx)
    }

    fun interruptCollapse() {
        if (!collapseAnimatable.isRunning) return
        scope.launch {
            collapseAnimatable.stop()
            collapseAnimatable.snapTo(contentPullOffsetPx)
        }
    }

    suspend fun collapseSmoothly() {
        if (contentPullOffsetPx <= 0.5f || reducedMotion) {
            contentPullOffsetPx = 0f
            collapseAnimatable.snapTo(0f)
            return
        }
        if (collapseAnimatable.isRunning) return
        collapseAnimatable.snapTo(contentPullOffsetPx)
        try {
            collapseAnimatable.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 140, easing = FastOutLinearInEasing),
            ) {
                contentPullOffsetPx = value
            }
        } finally {
            contentPullOffsetPx = 0f
            collapseAnimatable.snapTo(0f)
        }
    }

    fun onVerticalDrag(dragAmount: Float) {
        if (searchExpandedState) return
        if (!gesture.isGestureActive) gesture.beginGesture()
        if (!gesture.canPull) return
        interruptCollapse()
        if (dragAmount < 0f) {
            updateOffset((contentPullOffsetPx + dragAmount).coerceAtLeast(0f))
            return
        }
        if (dragAmount == 0f) return
        updateOffset(calculateMonicaSearchPullOffset(contentPullOffsetPx, dragAmount, maxDragDistancePx))
    }

    val onDragEnd: () -> Unit = {
        gesture.releaseSearch()
        scope.launch { collapseSmoothly() }
    }
    val onDragCancel: () -> Unit = {
        gesture.cancelGesture()
        scope.launch { collapseSmoothly() }
    }

    LaunchedEffect(isSearchExpanded) {
        if (isSearchExpanded) {
            gesture.cancelGesture()
            collapseSmoothly()
        }
    }

    val nestedScrollConnection = remember(triggerDistancePx, maxDragDistancePx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (contentPullOffsetPx > 0f && available.y < 0f) {
                    interruptCollapse()
                    val nextOffset = (contentPullOffsetPx + available.y).coerceAtLeast(0f)
                    val consumed = contentPullOffsetPx - nextOffset
                    updateOffset(nextOffset)
                    return Offset(0f, -consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || searchExpandedState) return Offset.Zero
                gesture.onScroll(contentConsumed = consumed.y != 0f)
                if (available.y > 0f && gesture.canPull) {
                    interruptCollapse()
                    updateOffset(calculateMonicaSearchPullOffset(contentPullOffsetPx, available.y, maxDragDistancePx))
                    return available
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                gesture.releaseSearch()
                collapseSmoothly()
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!gesture.isGestureActive && contentPullOffsetPx > 0f) collapseSmoothly()
                return Velocity.Zero
            }
        }
    }

    return MonicaPullToSearchState(
        contentPullOffsetPx = contentPullOffsetPx,
        triggerDistancePx = triggerDistancePx,
        maxDragDistancePx = maxDragDistancePx,
        nestedScrollConnection = nestedScrollConnection,
        gestureModifier = Modifier.observeMonicaPullGesture(gesture).nestedScroll(nestedScrollConnection),
        onVerticalDrag = ::onVerticalDrag,
        onDragEnd = onDragEnd,
        onDragCancel = onDragCancel,
    )
}

/**
 * Connects a scrollable container to [MonicaPullToSearchState] and physically translates
 * list content on the GPU layer while pulling down.
 */
fun Modifier.monicaPullToSearch(
    state: MonicaPullToSearchState,
    applyContentOffset: Boolean = true,
): Modifier = this
    .then(state.gestureModifier)
    .then(
        if (applyContentOffset) {
            Modifier.graphicsLayer { translationY = state.contentPullOffsetPx }
        } else {
            Modifier
        },
    )

/**
 * Floating Monica pull-to-search pill (`RoundedCornerShape(24.dp)`, `4.dp` tonal / `6.dp` shadow)
 * with spring-animated scale/alpha that overlays above the list without causing layout jumps.
 */
@Composable
fun MonicaPullSearchIndicator(
    state: MonicaPullToSearchState,
    pullPromptText: String = "Pull to search",
    releasePromptText: String = "Release to search",
    modifier: Modifier = Modifier,
) {
    val visualProgress = state.visualProgress
    if (visualProgress <= 0.01f) return

    val reducedMotion = isVetraReducedMotionEnabled
    val animatedAlpha by animateFloatAsState(
        targetValue = visualProgress.coerceIn(0f, 1f),
        animationSpec = VetraMotionTokens.containerMorphSpring(reducedMotion = reducedMotion),
        label = "monicaPullIndicatorAlpha",
    )
    val animatedScale by animateFloatAsState(
        targetValue = if (state.isReadyToTrigger) 1.03f else visualProgress.coerceIn(0.18f, 1f),
        animationSpec = VetraMotionTokens.containerMorphSpring(reducedMotion = reducedMotion),
        label = "monicaPullIndicatorScale",
    )
    val scheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (state.isReadyToTrigger) scheme.secondaryContainer else scheme.surfaceContainerHigh,
        animationSpec = VetraMotionTokens.emphasizedDecelerate(reducedMotion = reducedMotion),
        label = "monicaPullIndicatorContainer",
    )
    val contentColor = if (state.isReadyToTrigger) scheme.onSecondaryContainer else scheme.onSurface

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        modifier = modifier.graphicsLayer {
            alpha = animatedAlpha.coerceIn(0f, 1f)
            scaleX = animatedScale
            scaleY = animatedScale
            translationY = (visualProgress - 1f) * 18f * density
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = scheme.primary.copy(alpha = 0.18f),
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Text(
                text = if (state.isReadyToTrigger) releasePromptText else pullPromptText,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
