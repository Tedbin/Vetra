package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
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
 * Reorderable, collapsible, and removable content blocks stream with long-press drag,
 * accessible up/down move buttons, and non-empty removal confirmation.
 */
@Composable
internal fun EntryEditReorderableBlocksList(
    visibleBlocks: List<EntryContentBlock>,
    enabled: Boolean,
    onReorderVisible: (fromVisibleIndex: Int, toVisibleIndex: Int) -> Unit,
    onMoveUp: (EntryContentBlock) -> Unit = {},
    onMoveDown: (EntryContentBlock) -> Unit = {},
    isBlockRemovable: (EntryContentBlock) -> Boolean = { false },
    isBlockNonEmpty: (EntryContentBlock) -> Boolean = { false },
    onRemoveBlock: (EntryContentBlock) -> Unit = {},
    blockContent: @Composable ColumnScope.(EntryContentBlock) -> Unit,
) {
    val haptics = rememberVetraHaptics()
    val reducedMotion = isVetraReducedMotionEnabled
    val animDuration = if (reducedMotion) 0 else 180
    val blockHeights = remember { mutableStateMapOf<EntryContentBlock, Float>() }
    val collapsedMap = remember { mutableStateMapOf<EntryContentBlock, Boolean>() }
    var draggingBlock by remember { mutableStateOf<EntryContentBlock?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var pendingRemoveBlock by remember { mutableStateOf<EntryContentBlock?>(null) }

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
                    text = stringResource(R.string.edit_drag_to_reorder),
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
                val isCollapsed = collapsedMap[block] == true
                val removable = isBlockRemovable(block)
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
                    monicaFrostedCardBorder() ?: VetraM3eTokens.cardBorderStroke()
                }

                Surface(
                    shape = cardShape,
                    color = if (isDragging) {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    } else {
                        monicaFrostedCardColors()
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
                            if (isDragging) translationY = dragOffsetY
                        }
                        .pointerInput(block) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    if (!currentEnabled || currentVisibleBlocks.size < 2) return@detectDragGesturesAfterLongPress
                                    draggingBlock = block
                                    dragOffsetY = 0f
                                    haptics.longPress()
                                },
                                onDragEnd = { draggingBlock = null; dragOffsetY = 0f },
                                onDragCancel = { draggingBlock = null; dragOffsetY = 0f },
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
                            .padding(PaddingValues(horizontal = 14.dp, vertical = 10.dp)),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EntryEditBlockHeader(
                            icon = entryContentBlockIcon(block),
                            title = stringResource(block.labelRes()),
                            enabled = enabled,
                            canMoveUp = canReorder && index > 0,
                            canMoveDown = canReorder && index < visibleBlocks.lastIndex,
                            showDragHandle = canReorder && enabled,
                            isDragging = isDragging,
                            isCollapsed = isCollapsed,
                            isRemovable = removable,
                            onMoveUp = { haptics.segmentTick(); onMoveUp(block) },
                            onMoveDown = { haptics.segmentTick(); onMoveDown(block) },
                            onToggleCollapse = { collapsedMap[block] = !isCollapsed },
                            onRemove = {
                                if (isBlockNonEmpty(block)) {
                                    pendingRemoveBlock = block
                                } else {
                                    onRemoveBlock(block)
                                }
                            },
                        )
                        AnimatedVisibility(
                            visible = !isCollapsed,
                            enter = expandVertically(tween(animDuration)) + fadeIn(tween(animDuration)),
                            exit = shrinkVertically(tween(animDuration)) + fadeOut(tween(animDuration)),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                blockContent(block)
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRemoveBlock?.let { blockToRemove ->
        VetraDialog(
            onDismissRequest = { pendingRemoveBlock = null },
            title = stringResource(R.string.edit_remove_block_confirm_title),
            icon = VetraActionIcons.Warning,
            confirmButton = {
                Button(
                    onClick = {
                        pendingRemoveBlock = null
                        onRemoveBlock(blockToRemove)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.edit_remove_block_confirm_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRemoveBlock = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.edit_cancel))
                }
            },
        ) {
            Text(
                text = stringResource(R.string.edit_remove_block_confirm_message),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun EntryEditBlockHeader(
    icon: ImageVector,
    title: String,
    enabled: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    showDragHandle: Boolean,
    isDragging: Boolean,
    isCollapsed: Boolean,
    isRemovable: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleCollapse: () -> Unit,
    onRemove: () -> Unit,
) {
    val dragDesc = stringResource(R.string.edit_drag_to_reorder)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 6.dp).size(18.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (canMoveUp) {
            IconButton(
                enabled = enabled,
                onClick = onMoveUp,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.edit_block_move_up),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (canMoveDown) {
            IconButton(
                enabled = enabled,
                onClick = onMoveDown,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.edit_block_move_down),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        IconButton(
            onClick = onToggleCollapse,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            Icon(
                imageVector = if (isCollapsed) VetraExtraIcons.ExpandMore else VetraExtraIcons.ExpandLess,
                contentDescription = stringResource(if (isCollapsed) R.string.edit_block_expand else R.string.edit_block_collapse),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        if (isRemovable) {
            IconButton(
                enabled = enabled,
                onClick = onRemove,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = VetraIcons.Close,
                    contentDescription = stringResource(R.string.edit_block_remove),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (showDragHandle) {
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 32.dp, minHeight = 48.dp)
                    .semantics { contentDescription = dragDesc },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VetraIcons.DragHandle,
                    contentDescription = null,
                    tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
