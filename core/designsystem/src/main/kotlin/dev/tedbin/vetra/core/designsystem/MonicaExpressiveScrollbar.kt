package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlin.math.abs
import kotlin.math.roundToInt

private data class ScrollbarTarget(val index: Int, val offset: Int)
private data class ScrollbarMetrics(val progress: Float, val travelPx: Float)

private class ScrollbarDragAxis(
    private val starts: DoubleArray,
    private val maxScrollPx: Double,
    private val lastItemSizePx: Double,
) {
    val itemCount: Int get() = starts.size

    fun target(progress: Float, tracker: ScrollbarAxisTracker): ScrollbarTarget {
        if (starts.isEmpty() || progress <= 0f) return ScrollbarTarget(0, 0)
        val distance = progress.coerceIn(0f, 1f) * maxScrollPx
        if (progress >= 1f) {
            return ScrollbarTarget(starts.lastIndex, (distance - starts.last()).coerceAtLeast(0.0).roundToInt())
        }
        var low = 0
        var high = starts.lastIndex
        while (low < high) {
            val mid = (low + high + 1) ushr 1
            if (starts[mid] <= distance) low = mid else high = mid - 1
        }
        val estStride = if (low < starts.lastIndex) starts[low + 1] - starts[low] else lastItemSizePx
        val actStride = tracker.measuredStride(low)?.toDouble() ?: estStride
        val frac = (distance - starts[low]).coerceAtLeast(0.0) / estStride.coerceAtLeast(1.0)
        return ScrollbarTarget(low, (frac * actStride).roundToInt())
    }
}

private class ScrollbarAxisTracker {
    private var spacingPx = Int.MIN_VALUE
    private var strides = FloatArray(0)
    private var sizes = FloatArray(0)
    private var sums = DoubleArray(1)
    private var counts = IntArray(1)
    private var strideSum = 0.0
    private var strideCount = 0
    private var sizeSum = 0.0
    private var sizeCount = 0

    fun observe(layout: LazyListLayoutInfo) {
        val total = layout.totalItemsCount
        if (strides.size != total || spacingPx != layout.mainAxisItemSpacing) {
            spacingPx = layout.mainAxisItemSpacing
            strides = FloatArray(total) { Float.NaN }
            sizes = FloatArray(total) { Float.NaN }
            sums = DoubleArray(total + 1)
            counts = IntArray(total + 1)
            strideSum = 0.0; strideCount = 0; sizeSum = 0.0; sizeCount = 0
        }
        val visible = layout.visibleItemsInfo
        for (pos in visible.indices) {
            val item = visible[pos]
            if (item.index !in sizes.indices) continue
            val sz = item.size.toFloat()
            val prevSz = sizes[item.index]
            if (prevSz.isNaN()) { sizeCount++; sizeSum += sz } else { sizeSum += sz - prevSz }
            sizes[item.index] = sz
            if (pos == visible.lastIndex) continue
            val next = visible[pos + 1]
            val st = (next.offset - item.offset).toFloat()
            if (next.index != item.index + 1 || st <= 0f || strides[item.index] == st) continue
            val isNew = strides[item.index].isNaN()
            val delta = if (isNew) st.toDouble() else (st - strides[item.index]).toDouble()
            strides[item.index] = st
            strideSum += delta
            if (isNew) strideCount++
            var i = item.index + 1
            while (i < sums.size) {
                sums[i] += delta
                if (isNew) counts[i]++
                i += i and -i
            }
        }
    }

    fun distanceBefore(index: Int): Float {
        val clamped = index.coerceIn(0, strides.size)
        var cur = clamped; var sum = 0.0; var cnt = 0
        while (cur > 0) { sum += sums[cur]; cnt += counts[cur]; cur -= cur and -cur }
        return (sum + (clamped - cnt) * stride().toDouble()).toFloat()
    }

    fun itemSize(index: Int): Float = sizes.getOrNull(index)?.takeUnless { it.isNaN() }
        ?: if (sizeCount == 0) 1f else (sizeSum / sizeCount).toFloat().coerceAtLeast(1f)

    fun measuredStride(index: Int): Float? = strides.getOrNull(index)?.takeUnless { it.isNaN() }
        ?: sizes.getOrNull(index)?.takeUnless { it.isNaN() }?.let { it + if (index == sizes.lastIndex) 0 else spacingPx.coerceAtLeast(0) }

    private fun stride(): Float = if (strideCount == 0) {
        (itemSize(-1) + spacingPx.coerceAtLeast(0)).coerceAtLeast(1f)
    } else {
        (strideSum / strideCount).toFloat().coerceAtLeast(1f)
    }

    fun dragAxis(layout: LazyListLayoutInfo): ScrollbarDragAxis {
        observe(layout)
        val avg = stride().toDouble()
        var dist = 0.0
        val starts = DoubleArray(strides.size) { i ->
            val start = dist
            dist += if (strides[i].isNaN()) avg else strides[i].toDouble()
            start
        }
        val viewport = layout.viewportEndOffset - layout.viewportStartOffset
        val total = if (starts.isEmpty()) 0.0 else starts.last() + itemSize(starts.lastIndex)
        val scrollable = (total + layout.beforeContentPadding + layout.afterContentPadding - viewport).coerceAtLeast(0.0)
        return ScrollbarDragAxis(starts, scrollable, itemSize(starts.lastIndex).toDouble())
    }
}

private fun computeScrollbarMetrics(
    listState: LazyListState,
    tracker: ScrollbarAxisTracker,
    availableHeightPx: Float,
    handleHeightPx: Float,
): ScrollbarMetrics {
    val layout = listState.layoutInfo
    val totalItems = layout.totalItemsCount
    val travelPx = (availableHeightPx - handleHeightPx).coerceAtLeast(1f)
    if (layout.visibleItemsInfo.isEmpty() || totalItems == 0) return ScrollbarMetrics(0f, travelPx)
    tracker.observe(layout)
    val viewportPx = (layout.viewportEndOffset - layout.viewportStartOffset).toFloat().coerceAtLeast(1f)
    val currentPx = tracker.distanceBefore(listState.firstVisibleItemIndex) + listState.firstVisibleItemScrollOffset
    val lastIdx = totalItems - 1
    val totalPx = (layout.beforeContentPadding + layout.afterContentPadding +
        tracker.distanceBefore(lastIdx) + tracker.itemSize(lastIdx) - viewportPx).coerceAtLeast(1f)
    val progress = when {
        !listState.canScrollBackward -> 0f
        !listState.canScrollForward -> 1f
        else -> (currentPx / totalPx).coerceIn(0f, 1f)
    }
    return ScrollbarMetrics(progress, travelPx)
}

/**
 * Monica-style expressive overlay fast-scrollbar for [LazyListState].
 *
 * Overlays cleanly on the end edge without shrinking card widths, expands from `7.dp` to `28.dp`
 * on press/drag with a `24.dp` [Icons.Rounded.UnfoldMore] glyph, and displays a floating magnified
 * section bubble (`>= 44.dp`, `secondaryContainer`) in all sort modes via [sectionLabelForIndex].
 */
@Composable
fun MonicaExpressiveLazyListScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    sectionLabelForIndex: (Int) -> String? = { null },
    onInteractionChange: (Boolean) -> Unit = {},
    interactionEnabled: Boolean = true,
) {
    val canScroll by remember(listState) {
        derivedStateOf { listState.canScrollBackward || listState.canScrollForward }
    }
    if (!canScroll) return

    val density = LocalDensity.current
    val view = LocalView.current
    val hapticsLevel = LocalVetraHapticsLevel.current
    val reducedMotion = isVetraReducedMotionEnabled
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val collapsedWidth = 7.dp
    val expandedWidth = 28.dp
    val handleHeight = 52.dp
    val endPadding = 4.dp
    val interactionWidth = expandedWidth + endPadding

    var isPressed by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }
    var dragTargetIndex by remember { mutableIntStateOf(-1) }
    var pendingTarget by remember(listState) { mutableStateOf<ScrollbarTarget?>(null) }
    var retainedLabel by remember { mutableStateOf<String?>(null) }
    val tracker = remember(listState) { ScrollbarAxisTracker() }
    val displayedProgress = remember(listState) { Animatable(0f) }
    var hasSynced by remember(listState) { mutableStateOf(false) }
    val interactionCallback by rememberUpdatedState(onInteractionChange)
    val currentLabelForIndex by rememberUpdatedState(sectionLabelForIndex)
    val currentEnabled by rememberUpdatedState(interactionEnabled)

    LaunchedEffect(interactionEnabled) {
        if (!interactionEnabled) {
            pendingTarget = null; isPressed = false; isDragging = false; retainedLabel = null
        }
    }
    LaunchedEffect(isPressed, isDragging) { interactionCallback(isPressed || isDragging) }
    DisposableEffect(Unit) { onDispose { interactionCallback(false) } }

    val displayedWidth by animateDpAsState(
        targetValue = if (isPressed || isDragging) expandedWidth else collapsedWidth,
        animationSpec = if (reducedMotion) snap() else tween(180, easing = FastOutSlowInEasing),
        label = "monicaScrollbarWidth",
    )
    val handleIconAlpha by animateFloatAsState(
        targetValue = if (isPressed || isDragging) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(160),
        label = "monicaScrollbarIconAlpha",
    )
    val activeLabel by remember {
        derivedStateOf { if (isDragging && dragTargetIndex >= 0) currentLabelForIndex(dragTargetIndex) else null }
    }
    LaunchedEffect(activeLabel) {
        if (!activeLabel.isNullOrBlank()) {
            if (retainedLabel != activeLabel && isDragging) {
                performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
            }
            retainedLabel = activeLabel
        }
    }
    val labelAlpha by animateFloatAsState(
        targetValue = if (isDragging && !activeLabel.isNullOrBlank()) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(150, easing = FastOutSlowInEasing),
        label = "monicaScrollbarLabelAlpha",
    )
    val labelScale by animateFloatAsState(
        targetValue = if (isDragging && !activeLabel.isNullOrBlank()) 1f else 0.84f,
        animationSpec = if (reducedMotion) snap() else tween(150, easing = FastOutSlowInEasing),
        label = "monicaScrollbarLabelScale",
    )

    LaunchedEffect(listState, interactionEnabled) {
        if (!interactionEnabled) return@LaunchedEffect
        snapshotFlow { pendingTarget }.filterNotNull().collect {
            withFrameNanos { }
            val target = pendingTarget ?: return@collect
            pendingTarget = null
            if (currentEnabled) listState.requestScrollToItem(target.index, target.offset)
        }
    }

    val smoothJumpMinPx = with(density) { 10.dp.toPx() }
    BoxWithConstraints(modifier = modifier.fillMaxHeight().width(interactionWidth)) {
        val heightPx = with(density) { maxHeight.toPx() }
        val handleHeightPx = with(density) { handleHeight.toPx() }
        val travelPx = (heightPx - handleHeightPx).coerceAtLeast(1f)

        LaunchedEffect(listState, tracker, heightPx, handleHeightPx, isDragging) {
            if (isDragging) return@LaunchedEffect
            snapshotFlow { computeScrollbarMetrics(listState, tracker, heightPx, handleHeightPx) }
                .distinctUntilChanged()
                .collectLatest { metrics ->
                    if (!hasSynced) {
                        displayedProgress.snapTo(metrics.progress)
                        hasSynced = true
                    } else {
                        val deltaPx = abs(metrics.progress - displayedProgress.value) * metrics.travelPx
                        if (!listState.isScrollInProgress && !reducedMotion && deltaPx >= smoothJumpMinPx) {
                            displayedProgress.animateTo(metrics.progress, tween(70, easing = FastOutSlowInEasing))
                        } else {
                            displayedProgress.snapTo(metrics.progress)
                        }
                    }
                }
        }
        LaunchedEffect(isDragging) {
            if (isDragging) {
                hasSynced = true
                snapshotFlow { dragProgress }.collect { displayedProgress.snapTo(it) }
            }
        }

        fun updateFromTouch(touchY: Float, grabOffset: Float, axis: ScrollbarDragAxis) {
            val next = ((touchY - grabOffset) / travelPx).coerceIn(0f, 1f)
            dragProgress = next
            tracker.observe(listState.layoutInfo)
            val target = axis.target(next, tracker)
            dragTargetIndex = target.index
            pendingTarget = target
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(interactionEnabled) {
                    if (!interactionEnabled) return@pointerInput
                    detectTapGestures(onPress = {
                        isPressed = true
                        try { awaitRelease() } finally { isPressed = false }
                    })
                }
                .pointerInput(listState, heightPx, handleHeightPx, interactionEnabled) {
                    if (!interactionEnabled) return@pointerInput
                    var grabOffset = handleHeightPx / 2f
                    var dragAxis: ScrollbarDragAxis? = null
                    detectDragGestures(
                        onDragStart = { position ->
                            isDragging = true
                            performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
                            dragProgress = displayedProgress.value
                            val currentTop = displayedProgress.value * travelPx
                            grabOffset = if (position.y in currentTop..(currentTop + handleHeightPx)) {
                                position.y - currentTop
                            } else {
                                handleHeightPx / 2f
                            }
                            dragAxis = tracker.dragAxis(listState.layoutInfo)
                            updateFromTouch(position.y, grabOffset, dragAxis!!)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val axis = dragAxis?.takeIf { it.itemCount == listState.layoutInfo.totalItemsCount }
                                ?: tracker.dragAxis(listState.layoutInfo).also { dragAxis = it }
                            updateFromTouch(change.position.y, grabOffset, axis)
                        },
                        onDragEnd = { isDragging = false; dragAxis = null },
                        onDragCancel = { isDragging = false; dragAxis = null; pendingTarget = null },
                    )
                },
        ) {
            val indicatorPath = remember { Path() }
            val trackColor = MaterialTheme.colorScheme.secondaryContainer
            val indicatorColor = MaterialTheme.colorScheme.primary
            Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = if (rtl) -1f else 1f }) {
                val endPaddingPx = endPadding.toPx()
                val collapsedWidthPx = collapsedWidth.toPx()
                val indicatorWidthPx = displayedWidth.toPx()
                val handleTop = (if (isDragging) dragProgress else displayedProgress.value) * travelPx
                val anchorX = size.width - endPaddingPx
                val trackX = anchorX - collapsedWidthPx / 2f
                val gapPx = 7.dp.toPx()
                if (handleTop > gapPx) {
                    drawLine(trackColor, Offset(trackX, 0f), Offset(trackX, handleTop - gapPx), collapsedWidthPx, StrokeCap.Round)
                }
                if (handleTop + handleHeightPx + gapPx < size.height) {
                    drawLine(trackColor, Offset(trackX, handleTop + handleHeightPx + gapPx), Offset(trackX, size.height), collapsedWidthPx, StrokeCap.Round)
                }
                val leftRadius = indicatorWidthPx / 2f
                val rightRadius = 6.dp.toPx().coerceAtMost(leftRadius)
                indicatorPath.reset()
                indicatorPath.addRoundRect(
                    RoundRect(
                        rect = Rect(Offset(anchorX - indicatorWidthPx, handleTop), Size(indicatorWidthPx, handleHeightPx)),
                        topLeft = CornerRadius(leftRadius, leftRadius),
                        bottomLeft = CornerRadius(leftRadius, leftRadius),
                        topRight = CornerRadius(rightRadius, rightRadius),
                        bottomRight = CornerRadius(rightRadius, rightRadius),
                    ),
                )
                drawPath(indicatorPath, indicatorColor)
            }

            if (handleIconAlpha > 0f) {
                Icon(
                    imageVector = Icons.Rounded.UnfoldMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset {
                            val widthPx = with(density) { displayedWidth.toPx() }
                            val iconPx = with(density) { 24.dp.toPx() }
                            IntOffset(
                                x = -with(density) { endPadding.toPx() }.roundToInt() - ((widthPx - iconPx) / 2f).roundToInt(),
                                y = ((if (isDragging) dragProgress else displayedProgress.value) * travelPx + (handleHeightPx - iconPx) / 2f).roundToInt(),
                            )
                        }
                        .size(24.dp)
                        .graphicsLayer { alpha = handleIconAlpha; scaleX = handleIconAlpha; scaleY = handleIconAlpha },
                )
            }

            val label = activeLabel ?: retainedLabel
            if (labelAlpha > 0f && !label.isNullOrBlank()) {
                val labelStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                val textMeasurer = rememberTextMeasurer()
                val textSize = remember(label, labelStyle, textMeasurer) { textMeasurer.measure(label, labelStyle, maxLines = 1).size }
                val labelWidth = with(density) { textSize.width.toDp() + 24.dp }.coerceAtLeast(44.dp)
                val labelHeight = with(density) { textSize.height.toDp() + 12.dp }.coerceAtLeast(44.dp)
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset {
                            val labelHeightPx = with(density) { labelHeight.toPx() }
                            IntOffset(
                                x = -with(density) { (interactionWidth + 10.dp).toPx() }.roundToInt(),
                                y = ((if (isDragging) dragProgress else displayedProgress.value) * travelPx + (handleHeightPx - labelHeightPx) / 2f)
                                    .coerceIn(0f, (heightPx - labelHeightPx).coerceAtLeast(0f))
                                    .roundToInt(),
                            )
                        }
                        .wrapContentSize(Alignment.TopEnd, unbounded = true)
                        .size(labelWidth, labelHeight)
                        .testTag("monica_scrollbar_label")
                        .graphicsLayer { alpha = labelAlpha; scaleX = labelScale; scaleY = labelScale },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    tonalElevation = 4.dp,
                    shadowElevation = 2.dp,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(text = label, style = labelStyle, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
