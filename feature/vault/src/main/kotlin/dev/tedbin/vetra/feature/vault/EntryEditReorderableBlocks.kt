package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val DRAG_UNIFIED_CORNER_RADIUS = 20.dp
private const val NON_DRAGGING_DIM_ALPHA = 0.78f

/**
 * Automatically brings focused form inputs into view above the software keyboard.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.bringIntoViewOnFocus(): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    this
        .bringIntoViewRequester(requester)
        .onFocusEvent { state ->
            if (state.isFocused) {
                scope.launch {
                    delay(120L)
                    requester.bringIntoView()
                }
            }
        }
}

internal fun EntryContentBlock.labelRes(): Int = when (this) {
    EntryContentBlock.CREDENTIALS -> R.string.edit_block_credentials
    EntryContentBlock.TOTP -> R.string.edit_block_totp
    EntryContentBlock.URLS -> R.string.edit_block_urls
    EntryContentBlock.NOTES -> R.string.edit_block_notes
    EntryContentBlock.CUSTOM_FIELDS -> R.string.edit_block_custom_fields
}

/**
 * M3E connected card stream with continuous multi-slot long-press drag reordering
 * (`key(block)` + `rememberUpdatedState` + `.pointerInput(block)`), animated 20dp
 * unified drag corners, non-dragging dim focus (`0.78f`), drag handle, and >=48dp a11y controls.
 */
@Composable
internal fun EntryEditReorderableBlocksList(
    visibleBlocks: List<EntryContentBlock>,
    enabled: Boolean,
    onReorderVisible: (fromVisibleIndex: Int, toVisibleIndex: Int) -> Unit,
    onMoveUp: (EntryContentBlock) -> Unit,
    onMoveDown: (EntryContentBlock) -> Unit,
    blockContent: @Composable ColumnScope.(EntryContentBlock) -> Unit,
) {
    val haptics = rememberVetraHaptics()
    val reducedMotion = isVetraReducedMotionEnabled
    val animDuration = if (reducedMotion) 0 else 180
    val blockHeights = remember { mutableStateMapOf<EntryContentBlock, Float>() }
    var draggingBlock by remember { mutableStateOf<EntryContentBlock?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val currentVisibleBlocks by rememberUpdatedState(visibleBlocks)
    val currentOnReorderVisible by rememberUpdatedState(onReorderVisible)
    val currentEnabled by rememberUpdatedState(enabled)
    val isAnyDragging = draggingBlock != null
    val canReorder = visibleBlocks.size > 1

    VetraConnectedCardGroup(
        title = stringResource(R.string.edit_blocks_section_title),
        headerTrailing = {
            if (canReorder) {
                Text(
                    text = stringResource(R.string.edit_blocks_reorder_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        horizontalPadding = 0.dp,
        itemSpacing = VetraM3eTokens.ConnectedCardSpacing,
    ) {
        visibleBlocks.forEachIndexed { index, block ->
            key(block) {
                val isDragging = draggingBlock == block
                val cardPosition = ConnectedCardPosition.fromIndex(index = index, count = visibleBlocks.size)
                val targetTopRadius = when {
                    isDragging -> DRAG_UNIFIED_CORNER_RADIUS
                    cardPosition == ConnectedCardPosition.Single || cardPosition == ConnectedCardPosition.First ->
                        VetraM3eTokens.ConnectedCardOuterRadius
                    else -> VetraM3eTokens.ConnectedCardInnerRadius
                }
                val targetBottomRadius = when {
                    isDragging -> DRAG_UNIFIED_CORNER_RADIUS
                    cardPosition == ConnectedCardPosition.Single || cardPosition == ConnectedCardPosition.Last ->
                        VetraM3eTokens.ConnectedCardOuterRadius
                    else -> VetraM3eTokens.ConnectedCardInnerRadius
                }
                val topRadius by animateDpAsState(targetTopRadius, tween(animDuration), label = "dragTopRadius")
                val bottomRadius by animateDpAsState(targetBottomRadius, tween(animDuration), label = "dragBottomRadius")
                val cardAlpha by animateFloatAsState(
                    targetValue = if (isAnyDragging && !isDragging) NON_DRAGGING_DIM_ALPHA else 1f,
                    animationSpec = tween(animDuration),
                    label = "dragDimAlpha",
                )
                val dragScale by animateFloatAsState(
                    targetValue = if (isDragging && !reducedMotion) 1.015f else 1f,
                    animationSpec = tween(animDuration),
                    label = "dragScale",
                )
                val dragElevation by animateDpAsState(
                    targetValue = if (isDragging) 14.dp else 0.dp,
                    animationSpec = tween(animDuration),
                    label = "dragElevation",
                )
                val cardShape = RoundedCornerShape(
                    topStart = topRadius,
                    topEnd = topRadius,
                    bottomStart = bottomRadius,
                    bottomEnd = bottomRadius,
                )
                val cardBorder = if (isDragging) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                } else {
                    VetraM3eTokens.cardBorderStroke()
                }

                Surface(
                    shape = cardShape,
                    color = if (isDragging) {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    } else {
                        VetraM3eTokens.listCardContainerColor()
                    },
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 0.dp,
                    shadowElevation = dragElevation,
                    border = cardBorder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 1f else 0f)
                        .onSizeChanged { size -> blockHeights[block] = size.height.toFloat() }
                        .graphicsLayer {
                            alpha = cardAlpha
                            scaleX = dragScale
                            scaleY = dragScale
                            if (isDragging) {
                                translationY = dragOffsetY
                            }
                        }
                        .pointerInput(block) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    if (!currentEnabled || currentVisibleBlocks.size < 2) return@detectDragGesturesAfterLongPress
                                    draggingBlock = block
                                    dragOffsetY = 0f
                                    haptics.longPress()
                                },
                                onDragEnd = {
                                    draggingBlock = null
                                    dragOffsetY = 0f
                                },
                                onDragCancel = {
                                    draggingBlock = null
                                    dragOffsetY = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    if (draggingBlock != block) return@detectDragGesturesAfterLongPress
                                    change.consume()
                                    dragOffsetY += dragAmount.y
                                    val list = currentVisibleBlocks
                                    val curIdx = list.indexOf(block)
                                    if (curIdx < 0) return@detectDragGesturesAfterLongPress

                                    if (dragOffsetY > 0f && curIdx < list.lastIndex) {
                                        val nextBlock = list[curIdx + 1]
                                        val threshold = (blockHeights[nextBlock] ?: 160f) * 0.5f
                                        if (dragOffsetY >= threshold) {
                                            currentOnReorderVisible(curIdx, curIdx + 1)
                                            dragOffsetY -= (blockHeights[nextBlock] ?: 160f)
                                            haptics.segmentTick()
                                        }
                                    } else if (dragOffsetY < 0f && curIdx > 0) {
                                        val prevBlock = list[curIdx - 1]
                                        val threshold = (blockHeights[prevBlock] ?: 160f) * 0.5f
                                        if (-dragOffsetY >= threshold) {
                                            currentOnReorderVisible(curIdx, curIdx - 1)
                                            dragOffsetY += (blockHeights[prevBlock] ?: 160f)
                                            haptics.segmentTick()
                                        }
                                    }
                                },
                            )
                        },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(PaddingValues(14.dp)),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        EntryEditBlockHeader(
                            title = stringResource(block.labelRes()),
                            showDragHandle = canReorder && enabled,
                            isDragging = isDragging,
                            canMoveUp = enabled && index > 0,
                            canMoveDown = enabled && index < visibleBlocks.lastIndex,
                            onMoveUp = {
                                haptics.segmentTick()
                                onMoveUp(block)
                            },
                            onMoveDown = {
                                haptics.segmentTick()
                                onMoveDown(block)
                            },
                        )
                        blockContent(block)
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryEditBlockHeader(
    title: String,
    showDragHandle: Boolean,
    isDragging: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showDragHandle) {
            EntryBlockDragHandle(
                tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                contentDescription = stringResource(R.string.edit_blocks_reorder_hint),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
            ) {
                Icon(
                    imageVector = VetraExtraIcons.ExpandLess,
                    contentDescription = stringResource(R.string.edit_block_move_up),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
            ) {
                Icon(
                    imageVector = VetraExtraIcons.ExpandMore,
                    contentDescription = stringResource(R.string.edit_block_move_down),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun EntryBlockDragHandle(
    tint: Color,
    contentDescription: String,
) {
    Canvas(
        modifier = Modifier
            .size(width = 16.dp, height = 20.dp)
            .semantics { this.contentDescription = contentDescription },
    ) {
        val radius = 1.6.dp.toPx()
        val colLeft = size.width * 0.32f
        val colRight = size.width * 0.68f
        val rows = floatArrayOf(size.height * 0.2f, size.height * 0.5f, size.height * 0.8f)
        rows.forEach { y ->
            drawCircle(color = tint, radius = radius, center = Offset(colLeft, y))
            drawCircle(color = tint, radius = radius, center = Offset(colRight, y))
        }
    }
}
