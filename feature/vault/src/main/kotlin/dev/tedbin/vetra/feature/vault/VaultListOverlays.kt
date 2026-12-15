package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.designsystem.vetraGlassScrollSource
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class VaultWalletSubFilter {
    ALL_WALLET,
    BANK_CARD,
    IDENTITY_DOC,
}

fun filterVaultEntriesForWallet(
    entries: List<EntrySummary>,
    walletFilterActive: Boolean,
    walletSubFilter: VaultWalletSubFilter,
): List<EntrySummary> {
    if (!walletFilterActive) return entries
    return when (walletSubFilter) {
        VaultWalletSubFilter.ALL_WALLET -> entries.filter {
            it.kind == EntryKind.BankCard || it.kind == EntryKind.IdentityDoc
        }
        VaultWalletSubFilter.BANK_CARD -> entries.filter { it.kind == EntryKind.BankCard }
        VaultWalletSubFilter.IDENTITY_DOC -> entries.filter { it.kind == EntryKind.IdentityDoc }
    }
}

/**
 * Section anchor for the floating overlay fast-scroll index rail across all sort & group modes.
 */
@Immutable
internal data class VaultFastScrollSection(
    val railLabel: String,
    val bubbleLabel: String,
    val targetLazyIndex: Int,
)

private val FAST_SCROLL_MONTH_FMT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM", Locale.getDefault())
private val FAST_SCROLL_MONTH_YEAR_FMT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM yy", Locale.getDefault())

internal fun buildVaultFastScrollSections(
    sortOrder: VaultSortOrder,
    groupMode: VaultGroupMode,
    groupedSections: List<Pair<EntryKind, List<EntrySummary>>>,
    smartStackedSlots: List<VaultListSlot>,
    leadingItemOffset: Int,
    untitledFallback: String,
    kindLabelProvider: (EntryKind) -> String,
): List<VaultFastScrollSection> {
    if (groupMode == VaultGroupMode.BY_KIND) {
        if (groupedSections.size < 2) return emptyList()
        val sections = mutableListOf<VaultFastScrollSection>()
        var cursor = leadingItemOffset
        for ((kind, entries) in groupedSections) {
            val fullLabel = kindLabelProvider(kind)
            val shortLabel = fullLabel.trim().take(1).uppercase(Locale.getDefault()).ifEmpty { "#" }
            sections += VaultFastScrollSection(
                railLabel = shortLabel,
                bubbleLabel = fullLabel,
                targetLazyIndex = cursor,
            )
            cursor += 1 + entries.size
        }
        return sections
    }

    val totalEntries = smartStackedSlots.sumOf { slot ->
        when (slot) {
            is VaultListSlot.Single -> 1
            is VaultListSlot.DomainStack -> slot.entries.size
        }
    }
    if (totalEntries < 8) return emptyList()

    val sections = mutableListOf<VaultFastScrollSection>()
    val seenKeys = HashSet<String>()
    var cursor = leadingItemOffset

    fun recordEntry(entry: EntrySummary, lazyIndex: Int) {
        val (key, rail, bubble) = resolveSectionLabelsForSort(
            entry = entry,
            sortOrder = sortOrder,
            untitledFallback = untitledFallback,
        )
        if (seenKeys.add(key)) {
            sections += VaultFastScrollSection(
                railLabel = rail,
                bubbleLabel = bubble,
                targetLazyIndex = lazyIndex,
            )
        }
    }

    // Each slot (Single or DomainStack, collapsed or expanded) occupies exactly 1 LazyColumn item.
    for (slot in smartStackedSlots) {
        when (slot) {
            is VaultListSlot.Single -> {
                recordEntry(slot.entry, cursor)
                cursor += 1
            }
            is VaultListSlot.DomainStack -> {
                slot.entries.firstOrNull()?.let { recordEntry(it, cursor) }
                if (slot.isExpanded) {
                    slot.entries.forEach { child -> recordEntry(child, cursor) }
                }
                cursor += 1
            }
        }
    }
    return if (sections.size >= 2) sections else emptyList()
}

private fun resolveSectionLabelsForSort(
    entry: EntrySummary,
    sortOrder: VaultSortOrder,
    untitledFallback: String,
): Triple<String, String, String> = when (sortOrder) {
    VaultSortOrder.TITLE_ASC,
    VaultSortOrder.TITLE_DESC,
    -> {
        val bucket = entryAlphabetBucket(resolveEntryDisplayTitle(entry, untitledFallback)).toString()
        Triple(bucket, bucket, bucket)
    }
    VaultSortOrder.DOMAIN -> {
        val bucket = entryAlphabetBucket(extractEntryDomain(entry)).toString()
        Triple(bucket, bucket, bucket)
    }
    VaultSortOrder.MODIFIED_NEWEST,
    VaultSortOrder.MODIFIED_OLDEST,
    -> {
        val epoch = entry.updatedAtEpochSec
        if (epoch <= 0L) {
            Triple("—", "—", "—")
        } else {
            val zoned = Instant.ofEpochSecond(epoch).atZone(ZoneId.systemDefault())
            val key = "${zoned.year}-${zoned.monthValue}"
            val rail = zoned.format(FAST_SCROLL_MONTH_FMT).take(1).uppercase(Locale.getDefault())
            val bubble = zoned.format(FAST_SCROLL_MONTH_YEAR_FMT)
            Triple(key, rail, bubble)
        }
    }
}

/**
 * Compact floating overlay fast-scroll index rail anchored at `Alignment.CenterEnd`.
 * Shown ONLY while actively scrolling (`isScrolling`) or dragging the rail; fades to `0f` alpha at rest
 * so resting vault screens stay completely clean.
 */
@Composable
internal fun VaultFloatingSectionIndexOverlay(
    sections: List<VaultFastScrollSection>,
    onSectionSelected: (VaultFastScrollSection) -> Unit,
    modifier: Modifier = Modifier,
    isScrolling: Boolean = false,
) {
    if (sections.size < 2) return
    val haptics = rememberVetraHaptics()
    val reducedMotion = isVetraReducedMotionEnabled
    var railHeightPx by remember { mutableIntStateOf(1) }
    var activeSection by remember { mutableStateOf<VaultFastScrollSection?>(null) }
    var lastSelectedIdx by remember { mutableIntStateOf(-1) }
    val isRailVisible = isScrolling || activeSection != null

    AnimatedVisibility(
        visible = isRailVisible,
        enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(120)),
        exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(260)),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(
                visible = activeSection != null,
                enter = if (reducedMotion) fadeIn() else fadeIn() + scaleIn(initialScale = 0.85f),
                exit = if (reducedMotion) fadeOut() else fadeOut() + scaleOut(targetScale = 0.85f),
            ) {
                val bubbleText = activeSection?.bubbleLabel.orEmpty()
                Surface(
                    shape = if (bubbleText.length <= 2) CircleShape else RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shadowElevation = 6.dp,
                    tonalElevation = 0.dp,
                    border = VetraM3eTokens.chromeBorderStroke(),
                    modifier = Modifier.sizeIn(minWidth = 56.dp, minHeight = 56.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = bubbleText,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
                border = VetraM3eTokens.chromeBorderStroke(),
                shadowElevation = if (activeSection != null) 4.dp else 0.dp,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .widthIn(max = 18.dp)
                    .onSizeChanged { railHeightPx = it.height.coerceAtLeast(1) }
                    .pointerInput(sections) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                val fraction = (offset.y / railHeightPx.toFloat()).coerceIn(0f, 0.999f)
                                val idx = (fraction * sections.size).toInt().coerceIn(0, sections.lastIndex)
                                lastSelectedIdx = idx
                                val section = sections[idx]
                                activeSection = section
                                haptics.segmentTick()
                                onSectionSelected(section)
                            },
                            onDragEnd = {
                                lastSelectedIdx = -1
                                activeSection = null
                            },
                            onDragCancel = {
                                lastSelectedIdx = -1
                                activeSection = null
                            },
                        ) { change, _ ->
                            change.consume()
                            val fraction = (change.position.y / railHeightPx.toFloat()).coerceIn(0f, 0.999f)
                            val idx = (fraction * sections.size).toInt().coerceIn(0, sections.lastIndex)
                            if (idx != lastSelectedIdx) {
                                lastSelectedIdx = idx
                                val section = sections[idx]
                                activeSection = section
                                haptics.segmentTick()
                                onSectionSelected(section)
                            }
                        }
                    },
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    sections.forEach { section ->
                        val isActive = activeSection == section
                        Box(
                            modifier = Modifier
                                .clickable {
                                    haptics.segmentTick()
                                    onSectionSelected(section)
                                }
                                .padding(horizontal = 1.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = section.railLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                ),
                                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun VaultBatchDialogs(
    showBatchMoveDialog: Boolean,
    showBatchTagDialog: Boolean,
    batchTagInput: String,
    onBatchTagInputChange: (String) -> Unit,
    groups: List<GroupSummary>,
    selectedUuids: Set<String>,
    onMoveToGroup: (groupUuid: String) -> Unit,
    onAddTag: (tag: String) -> Unit,
    onDismissMove: () -> Unit,
    onDismissTag: () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    if (showBatchMoveDialog) {
        VetraDialog(
            onDismissRequest = onDismissMove,
            title = stringResource(R.string.vault_batch_move),
            icon = VetraExtraIcons.MoveFolder,
            confirmButton = {
                TextButton(onClick = onDismissMove) { Text(stringResource(R.string.group_cancel)) }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.filter { !it.isRecycleBin }.forEach { grp ->
                    OutlinedButton(
                        onClick = { haptics.confirm(); onMoveToGroup(grp.uuid) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(grp.name) }
                }
            }
        }
    }

    if (showBatchTagDialog) {
        VetraDialog(
            onDismissRequest = onDismissTag,
            title = stringResource(R.string.vault_batch_tag),
            icon = VetraExtraIcons.Tag,
            confirmButton = {
                Button(
                    enabled = batchTagInput.isNotBlank() && selectedUuids.isNotEmpty(),
                    onClick = { haptics.confirm(); onAddTag(batchTagInput.trim()) },
                ) { Text(stringResource(R.string.group_save)) }
            },
            dismissButton = {
                TextButton(onClick = onDismissTag) { Text(stringResource(R.string.group_cancel)) }
            },
        ) {
            OutlinedTextField(
                value = batchTagInput,
                onValueChange = onBatchTagInputChange,
                label = { Text(stringResource(R.string.group_tag_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun VaultEntriesListBody(
    listState: LazyListState,
    glassState: VetraGlassState,
    contentPadding: PaddingValues,
    groupMode: VaultGroupMode,
    groupedSections: List<Pair<EntryKind, List<EntrySummary>>>,
    smartStackedSlots: List<VaultListSlot>,
    state: VaultListUiState,
    listDensity: VaultListDensity,
    isScreenRecordingActive: Boolean,
    selectedUuids: Set<String>,
    onToggleSelection: (String) -> Unit,
    onToggleDomainExpand: (String) -> Unit,
    onEntryClick: (String) -> Unit,
    onEvent: (VaultListEvent) -> Unit,
    onRequestPermanentDelete: (EntrySummary) -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
    onCopiedSnackbar: () -> Unit,
    leadingItems: LazyListScope.() -> Unit,
    emptyStateContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = isVetraReducedMotionEnabled
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier
            .fillMaxSize()
            .vetraGlassScrollSource(glassState),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        leadingItems()

        if (emptyStateContent != null) {
            item(key = "vault_empty_state") {
                Box(modifier = Modifier.padding(top = 4.dp)) {
                    emptyStateContent()
                }
            }
        } else if (groupMode == VaultGroupMode.BY_KIND) {
            groupedSections.forEachIndexed { sectionIdx, (kind, groupEntries) ->
                item(key = "hdr_${kind.name}") {
                    Text(
                        text = stringResource(entryKindLabelRes(kind)),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            top = if (sectionIdx == 0) 4.dp else 16.dp,
                            bottom = 6.dp,
                            start = 4.dp,
                        ),
                    )
                }
                itemsIndexed(groupEntries, key = { _, item -> item.uuid }) { idx, entry ->
                    VaultEntryRowItem(
                        entry = entry,
                        index = idx,
                        totalCount = groupEntries.size,
                        state = state,
                        density = listDensity,
                        isScreenRecordingActive = isScreenRecordingActive,
                        selectedUuids = selectedUuids,
                        onToggleSelection = onToggleSelection,
                        onEntryClick = onEntryClick,
                        onEvent = onEvent,
                        onRequestPermanentDelete = onRequestPermanentDelete,
                        onCopySensitive = onCopySensitive,
                        onCopiedSnackbar = onCopiedSnackbar,
                        showBottomDivider = idx < groupEntries.lastIndex,
                    )
                }
            }
        } else {
            val totalSlots = smartStackedSlots.size
            smartStackedSlots.forEachIndexed { slotIdx, slot ->
                val isFirstSlot = slotIdx == 0
                val isLastSlot = slotIdx == smartStackedSlots.lastIndex
                when (slot) {
                    is VaultListSlot.Single -> item(key = slot.entry.uuid) {
                        VaultEntryRowItem(
                            entry = slot.entry,
                            index = slotIdx,
                            totalCount = totalSlots,
                            state = state,
                            density = listDensity,
                            isScreenRecordingActive = isScreenRecordingActive,
                            selectedUuids = selectedUuids,
                            onToggleSelection = onToggleSelection,
                            onEntryClick = onEntryClick,
                            onEvent = onEvent,
                            onRequestPermanentDelete = onRequestPermanentDelete,
                            onCopySensitive = onCopySensitive,
                            onCopiedSnackbar = onCopiedSnackbar,
                            showBottomDivider = !isLastSlot,
                            cardModifier = if (reducedMotion) Modifier else Modifier.animateItem(placementSpec = VetraMotionTokens.bouncySpring()),
                        )
                    }
                    is VaultListSlot.DomainStack -> {
                        item(key = "stack_${slot.domain}") {
                            val itemAnimModifier = if (reducedMotion) {
                                Modifier
                            } else {
                                Modifier.animateItem(placementSpec = VetraMotionTokens.bouncySpring())
                            }
                            if (slot.isExpanded) {
                                Column(
                                    modifier = itemAnimModifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(0.dp),
                                ) {
                                    val headerPosition = if (isFirstSlot) {
                                        ConnectedCardPosition.First
                                    } else {
                                        ConnectedCardPosition.Middle
                                    }
                                    VaultDomainStackHeaderCard(
                                        domain = slot.domain,
                                        entries = slot.entries,
                                        isExpanded = true,
                                        position = headerPosition,
                                        showBottomDivider = true,
                                        onToggleExpand = { onToggleDomainExpand(slot.domain) },
                                    )
                                    slot.entries.forEachIndexed { childIdx, childEntry ->
                                        val isLastChild = childIdx == slot.entries.lastIndex
                                        val rowIdx = if (isLastChild && isLastSlot) 1 else 1
                                        val rowCount = if (isLastChild && isLastSlot) 2 else 3
                                        VaultEntryRowItem(
                                            entry = childEntry,
                                            index = rowIdx,
                                            totalCount = rowCount,
                                            state = state,
                                            density = listDensity,
                                            isScreenRecordingActive = isScreenRecordingActive,
                                            selectedUuids = selectedUuids,
                                            onToggleSelection = onToggleSelection,
                                            onEntryClick = onEntryClick,
                                            onEvent = onEvent,
                                            onRequestPermanentDelete = onRequestPermanentDelete,
                                            onCopySensitive = onCopySensitive,
                                            onCopiedSnackbar = onCopiedSnackbar,
                                            showBottomDivider = !(isLastChild && isLastSlot),
                                        )
                                    }
                                }
                            } else {
                                val collapsedPosition = ConnectedCardPosition.fromIndex(
                                    index = slotIdx,
                                    count = totalSlots,
                                )
                                VaultDomainStackHeaderCard(
                                    domain = slot.domain,
                                    entries = slot.entries,
                                    isExpanded = false,
                                    position = collapsedPosition,
                                    showBottomDivider = !isLastSlot,
                                    onToggleExpand = { onToggleDomainExpand(slot.domain) },
                                    modifier = itemAnimModifier,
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
internal fun VaultEntryRowItem(
    entry: EntrySummary,
    index: Int,
    totalCount: Int,
    state: VaultListUiState,
    density: VaultListDensity,
    isScreenRecordingActive: Boolean,
    selectedUuids: Set<String>,
    onToggleSelection: (String) -> Unit,
    onEntryClick: (String) -> Unit,
    onEvent: (VaultListEvent) -> Unit,
    onRequestPermanentDelete: (EntrySummary) -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
    onCopiedSnackbar: () -> Unit,
    showBottomDivider: Boolean = index < totalCount - 1,
    cardModifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    val isSelected = entry.uuid in selectedUuids
    val resolvedTitle = resolveEntryDisplayTitle(entry, stringResource(R.string.vault_entry_untitled))
    VaultEntryRow(
        entry = entry,
        index = index,
        totalCount = totalCount,
        otpSnapshot = state.otpByEntryUuid[entry.uuid],
        nextOtpCode = state.nextOtpByEntryUuid[entry.uuid]?.code,
        density = density,
        isScreenRecordingActive = isScreenRecordingActive,
        isSelected = isSelected,
        isMultiSelectActive = selectedUuids.isNotEmpty(),
        isRecycleBin = state.isRecycleBinSelected,
        isReadOnly = state.isReadOnlyLegacyKdbx3,
        onClick = { if (selectedUuids.isNotEmpty()) onToggleSelection(entry.uuid) else onEntryClick(entry.uuid) },
        onLongClick = {
            if (!state.isReadOnlyLegacyKdbx3) {
                haptics.longPress()
                onToggleSelection(entry.uuid)
            }
        },
        onQuickCopy = {
            onEvent(
                VaultListEvent.QuickCopyPassword(
                    entryUuid = entry.uuid,
                    entryTitle = resolvedTitle,
                    onSecretReady = { label, secret ->
                        haptics.confirm()
                        onCopySensitive(label, secret)
                        onCopiedSnackbar()
                    },
                ),
            )
        },
        onCopyOtp = { otpCode ->
            haptics.confirm()
            onCopySensitive("TOTP", otpCode)
            onCopiedSnackbar()
        },
        onToggleFavorite = { onEvent(VaultListEvent.ToggleFavorite(entry.uuid)) },
        onSwipeDelete = {
            if (state.isRecycleBinSelected) onRequestPermanentDelete(entry)
            else onEvent(VaultListEvent.SwipeTrashEntry(entry.uuid, resolvedTitle))
        },
        onRestoreClick = { onEvent(VaultListEvent.RestoreEntry(entry.uuid)) },
        showBottomDivider = showBottomDivider,
        cardModifier = cardModifier,
    )
}

internal fun extractEntryDomain(entry: EntrySummary): String {
    val firstUrl = entry.urls.firstOrNull { it.isNotBlank() } ?: return entry.title
    val normalized = if ("://" in firstUrl) firstUrl else "https://$firstUrl"
    return runCatching { URI(normalized).host?.removePrefix("www.") }.getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: entry.title
}

/**
 * Single crisp horizontal control row (1Password 8 spec):
 * `All (N)` / flat tonal [VetraFilterPill]s + inline Tag dropdown + `Sort ▾`.
 * Never spawns a 2nd chip row above the fold.
 */
@Composable
internal fun VaultFilterChipsSection(
    state: VaultListUiState,
    totalCount: Int = state.entries.size,
    walletFilterActive: Boolean = false,
    walletSubFilter: VaultWalletSubFilter = VaultWalletSubFilter.ALL_WALLET,
    onWalletFilterChanged: (Boolean) -> Unit = {},
    onWalletSubFilterChanged: (VaultWalletSubFilter) -> Unit = {},
    onOpenSortSheet: (() -> Unit)? = null,
    onEvent: (VaultListEvent) -> Unit,
) {
    val haptics = rememberVetraHaptics()
    var showTagMenu by remember { mutableStateOf(false) }
    var showWalletMenu by remember { mutableStateOf(false) }
    val allSelected = !state.favoritesOnly && state.selectedKind == null && !walletFilterActive && state.selectedTag == null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VetraFilterPill(
            label = if (totalCount > 0) "${stringResource(R.string.vault_filter_all)} ($totalCount)" else stringResource(R.string.vault_filter_all),
            selected = allSelected,
            onClick = {
                haptics.segmentTick()
                onWalletFilterChanged(false)
                if (state.favoritesOnly) onEvent(VaultListEvent.ToggleFavoritesOnly(false))
                if (state.selectedKind != null) onEvent(VaultListEvent.SelectKind(null))
                if (state.selectedTag != null) onEvent(VaultListEvent.SelectTag(null))
            },
        )
        VetraFilterPill(
            label = stringResource(R.string.vault_filter_favorites),
            selected = state.favoritesOnly,
            onClick = { haptics.segmentTick(); onEvent(VaultListEvent.ToggleFavoritesOnly(!state.favoritesOnly)) },
        )
        VetraFilterPill(
            label = stringResource(R.string.vault_kind_login),
            selected = !walletFilterActive && state.selectedKind == EntryKind.Login,
            onClick = {
                haptics.segmentTick()
                onWalletFilterChanged(false)
                onEvent(VaultListEvent.SelectKind(if (state.selectedKind == EntryKind.Login) null else EntryKind.Login))
            },
        )
        Box {
            val walletLabel = when {
                !walletFilterActive -> stringResource(R.string.vault_filter_wallet)
                walletSubFilter == VaultWalletSubFilter.BANK_CARD -> "${stringResource(R.string.vault_kind_card)} ▾"
                walletSubFilter == VaultWalletSubFilter.IDENTITY_DOC -> "${stringResource(R.string.vault_kind_identity)} ▾"
                else -> "${stringResource(R.string.vault_filter_wallet)} ▾"
            }
            VetraFilterPill(
                label = walletLabel,
                selected = walletFilterActive,
                onClick = {
                    haptics.segmentTick()
                    if (!walletFilterActive) {
                        onWalletFilterChanged(true)
                        onWalletSubFilterChanged(VaultWalletSubFilter.ALL_WALLET)
                        onEvent(VaultListEvent.SelectKind(null))
                    } else {
                        showWalletMenu = true
                    }
                },
            )
            DropdownMenu(
                expanded = showWalletMenu,
                onDismissRequest = { showWalletMenu = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vault_filter_wallet)) },
                    onClick = {
                        haptics.segmentTick()
                        onWalletSubFilterChanged(VaultWalletSubFilter.ALL_WALLET)
                        showWalletMenu = false
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vault_kind_card)) },
                    onClick = {
                        haptics.segmentTick()
                        onWalletSubFilterChanged(VaultWalletSubFilter.BANK_CARD)
                        showWalletMenu = false
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vault_kind_identity)) },
                    onClick = {
                        haptics.segmentTick()
                        onWalletSubFilterChanged(VaultWalletSubFilter.IDENTITY_DOC)
                        showWalletMenu = false
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vault_filter_all)) },
                    onClick = {
                        haptics.segmentTick()
                        onWalletFilterChanged(false)
                        showWalletMenu = false
                    },
                )
            }
        }
        VetraFilterPill(
            label = stringResource(R.string.vault_kind_note),
            selected = !walletFilterActive && state.selectedKind == EntryKind.SecureNote,
            onClick = {
                haptics.segmentTick()
                onWalletFilterChanged(false)
                onEvent(VaultListEvent.SelectKind(if (state.selectedKind == EntryKind.SecureNote) null else EntryKind.SecureNote))
            },
        )
        VetraFilterPill(
            label = stringResource(R.string.vault_kind_passkey),
            selected = !walletFilterActive && state.selectedKind == EntryKind.Passkey,
            onClick = {
                haptics.segmentTick()
                onWalletFilterChanged(false)
                onEvent(VaultListEvent.SelectKind(if (state.selectedKind == EntryKind.Passkey) null else EntryKind.Passkey))
            },
        )
        if (state.availableTags.isNotEmpty()) {
            Box {
                VetraFilterPill(
                    label = state.selectedTag?.let { "#$it ▾" } ?: "${stringResource(R.string.vault_tag_all)} ▾",
                    selected = state.selectedTag != null,
                    leadingIcon = VetraExtraIcons.Tag,
                    onClick = {
                        haptics.segmentTick()
                        showTagMenu = true
                    },
                )
                DropdownMenu(
                    expanded = showTagMenu,
                    onDismissRequest = { showTagMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.vault_tag_all)) },
                        onClick = {
                            haptics.segmentTick()
                            onEvent(VaultListEvent.SelectTag(null))
                            showTagMenu = false
                        },
                    )
                    state.availableTags.forEach { tag ->
                        DropdownMenuItem(
                            text = { Text("#$tag") },
                            onClick = {
                                haptics.segmentTick()
                                onEvent(VaultListEvent.SelectTag(if (state.selectedTag == tag) null else tag))
                                showTagMenu = false
                            },
                        )
                    }
                }
            }
        }
        if (onOpenSortSheet != null) {
            VetraFilterPill(
                label = "${stringResource(R.string.vault_sort_button)} ▾",
                selected = false,
                leadingIcon = VetraExtraIcons.Sort,
                onClick = {
                    haptics.segmentTick()
                    onOpenSortSheet()
                },
            )
        }
    }
}
