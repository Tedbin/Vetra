package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
 * (`key(block)` + `rememberUpdatedState` + `.pointerInput(block)`) and a11y move up/down buttons.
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
    val blockHeights = remember { mutableStateMapOf<EntryContentBlock, Float>() }
    var draggingBlock by remember { mutableStateOf<EntryContentBlock?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val currentVisibleBlocks by rememberUpdatedState(visibleBlocks)
    val currentOnReorderVisible by rememberUpdatedState(onReorderVisible)
    val currentEnabled by rememberUpdatedState(enabled)

    VetraConnectedCardGroup(
        title = stringResource(R.string.edit_blocks_section_title),
        headerTrailing = {
            if (visibleBlocks.size > 1) {
                Text(
                    text = stringResource(R.string.edit_blocks_reorder_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        horizontalPadding = 0.dp,
    ) {
        visibleBlocks.forEachIndexed { index, block ->
            key(block) {
                val isDragging = draggingBlock == block
                val cardPosition = if (isDragging) {
                    ConnectedCardPosition.Single
                } else {
                    ConnectedCardPosition.fromIndex(index = index, count = visibleBlocks.size)
                }

                VetraConnectedCard(
                    position = cardPosition,
                    containerColor = if (isDragging) {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    } else {
                        VetraM3eTokens.listCardContainerColor()
                    },
                    modifier = Modifier
                        .zIndex(if (isDragging) 1f else 0f)
                        .onSizeChanged { size -> blockHeights[block] = size.height.toFloat() }
                        .graphicsLayer {
                            if (isDragging) {
                                translationY = dragOffsetY
                                scaleX = 1.015f
                                scaleY = 1.015f
                                shadowElevation = 12.dp.toPx()
                            }
                        }
                        .pointerInput(block) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    if (!currentEnabled || currentVisibleBlocks.size < 2) return@detectDragGesturesAfterLongPress
                                    draggingBlock = block
                                    dragOffsetY = 0f
                                    haptics.segmentTick()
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
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        EntryEditBlockHeader(
                            title = stringResource(block.labelRes()),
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
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = VetraExtraIcons.ExpandLess,
                    contentDescription = stringResource(R.string.edit_block_move_up),
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = VetraExtraIcons.ExpandMore,
                    contentDescription = stringResource(R.string.edit_block_move_down),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun EntryEditAddContentBar(
    hasAddableBlocks: Boolean,
    enabled: Boolean,
    onClickAddContent: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            FilledTonalButton(
                enabled = enabled && hasAddableBlocks,
                onClick = onClickAddContent,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = VetraIcons.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(
                        if (hasAddableBlocks) R.string.edit_add_content_action else R.string.edit_add_content_all_added,
                    ),
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryEditAddContentSheet(
    addableBlocks: List<EntryContentBlock>,
    onSelectBlock: (EntryContentBlock) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.edit_add_content_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            if (addableBlocks.isEmpty()) {
                Text(
                    text = stringResource(R.string.edit_add_content_all_added),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            } else {
                VetraConnectedCardGroup(horizontalPadding = 0.dp) {
                    addableBlocks.forEachIndexed { idx, block ->
                        VetraConnectedCard(
                            index = idx,
                            count = addableBlocks.size,
                            onClick = {
                                onSelectBlock(block)
                                onDismiss()
                            },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(block.labelRes()),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Icon(
                                    imageVector = VetraIcons.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EntryTotpQrInputRow(
    totpState: TextFieldState,
    errorText: String? = null,
    enabled: Boolean,
    isScreenRecordingActive: Boolean,
    onOpenScanner: () -> Unit,
) {
    val focus = LocalFocusManager.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        VetraSecurePasswordField(
            state = totpState,
            label = stringResource(R.string.edit_totp_label),
            errorText = errorText,
            enabled = enabled,
            isScreenRecordingActive = isScreenRecordingActive,
            imeAction = ImeAction.Next,
            onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
            revealLabel = stringResource(R.string.detail_reveal),
            hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
        )
        FilledTonalIconButton(enabled = enabled, onClick = onOpenScanner) {
            Icon(
                imageVector = VetraIcons.QrCode,
                contentDescription = stringResource(R.string.edit_scan_qr),
            )
        }
    }
}

@Composable
internal fun EntryEditTopBar(
    isEditing: Boolean,
    isSaving: Boolean,
    isLoadingExisting: Boolean,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(enabled = !isSaving, onClick = onCancel) {
                Icon(VetraIcons.Close, contentDescription = stringResource(R.string.edit_cancel))
            }
            Text(
                text = stringResource(if (isEditing) R.string.edit_edit_entry else R.string.edit_new_entry),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Button(enabled = !isSaving && !isLoadingExisting, onClick = onSave) {
                Text(stringResource(R.string.edit_save))
            }
        }
    }
}
