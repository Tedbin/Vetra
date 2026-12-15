package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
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
import dev.tedbin.vetra.core.designsystem.VetraSpacing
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
 * Compact floating overlay fast-scroll index rail anchored at `Alignment.CenterEnd` (UI_DESIGN_SPEC §2.3).
 * Tucked cleanly at the trailing edge (`<= 18.dp` visual width) so it never touches trailing TOTP pills,
 * works across all sort modes, and displays a magnified section bubble while dragging.
 */
@Composable
internal fun VaultFloatingSectionIndexOverlay(
    sections: List<VaultFastScrollSection>,
    onSectionSelected: (VaultFastScrollSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (sections.size < 2) return
    val haptics = rememberVetraHaptics()
    val reducedMotion = isVetraReducedMotionEnabled
    var railHeightPx by remember { mutableIntStateOf(1) }
    var activeSection by remember { mutableStateOf<VaultFastScrollSection?>(null) }
    var lastSelectedIdx by remember { mutableIntStateOf(-1) }

    Row(
        modifier = modifier,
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
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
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
        verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
    ) {
        leadingItems()

        if (emptyStateContent != null) {
            item(key = "vault_empty_state") {
                Box(modifier = Modifier.padding(top = 8.dp)) {
                    emptyStateContent()
                }
            }
        } else if (groupMode == VaultGroupMode.BY_KIND) {
            groupedSections.forEach { (kind, groupEntries) ->
                item(key = "hdr_${kind.name}") {
                    Text(
                        text = stringResource(entryKindLabelRes(kind)),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp),
                    )
                }
                itemsIndexed(groupEntries, key = { _, item -> item.uuid }) { _, entry ->
                    // Standalone card corners for independent entries (§2.2)
                    VaultEntryRowItem(
                        entry = entry,
                        index = 0,
                        totalCount = 1,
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
                    )
                }
            }
        } else {
            smartStackedSlots.forEach { slot ->
                when (slot) {
                    is VaultListSlot.Single -> item(key = slot.entry.uuid) {
                        // Standalone card corners for independent entries (§2.2)
                        VaultEntryRowItem(
                            entry = slot.entry,
                            index = 0,
                            totalCount = 1,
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
                            cardModifier = if (reducedMotion) Modifier else Modifier.animateItem(placementSpec = VetraMotionTokens.bouncySpring()),
                        )
                    }
                    is VaultListSlot.DomainStack -> {
                        // Render expanded same-domain stack as a single connected-card group (2dp seams, First/Middle/Last);
                        // collapsed stack uses standalone Single corners with 12dp list gap (§2.2).
                        item(key = "stack_${slot.domain}") {
                            val itemAnimModifier = if (reducedMotion) {
                                Modifier
                            } else {
                                Modifier.animateItem(placementSpec = VetraMotionTokens.bouncySpring())
                            }
                            if (slot.isExpanded) {
                                Column(
                                    modifier = itemAnimModifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing),
                                ) {
                                    VaultDomainStackHeaderCard(
                                        domain = slot.domain,
                                        entries = slot.entries,
                                        isExpanded = true,
                                        position = ConnectedCardPosition.First,
                                        onToggleExpand = { onToggleDomainExpand(slot.domain) },
                                    )
                                    slot.entries.forEachIndexed { childIdx, childEntry ->
                                        VaultEntryRowItem(
                                            entry = childEntry,
                                            index = childIdx + 1,
                                            totalCount = slot.entries.size + 1,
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
                                        )
                                    }
                                }
                            } else {
                                VaultDomainStackHeaderCard(
                                    domain = slot.domain,
                                    entries = slot.entries,
                                    isExpanded = false,
                                    position = ConnectedCardPosition.Single,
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

@Composable
internal fun VaultFilterChipsSection(
    state: VaultListUiState,
    walletFilterActive: Boolean = false,
    walletSubFilter: VaultWalletSubFilter = VaultWalletSubFilter.ALL_WALLET,
    onWalletFilterChanged: (Boolean) -> Unit = {},
    onWalletSubFilterChanged: (VaultWalletSubFilter) -> Unit = {},
    onEvent: (VaultListEvent) -> Unit,
) {
    val haptics = rememberVetraHaptics()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VetraFilterPill(
                label = stringResource(R.string.vault_filter_all),
                selected = !state.favoritesOnly && state.selectedKind == null && !walletFilterActive,
                onClick = {
                    haptics.segmentTick()
                    onWalletFilterChanged(false)
                    if (state.favoritesOnly) onEvent(VaultListEvent.ToggleFavoritesOnly(false))
                    if (state.selectedKind != null) onEvent(VaultListEvent.SelectKind(null))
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
            VetraFilterPill(
                label = stringResource(R.string.vault_filter_wallet),
                selected = walletFilterActive,
                onClick = {
                    haptics.segmentTick()
                    val nextWallet = !walletFilterActive
                    onWalletFilterChanged(nextWallet)
                    if (nextWallet) {
                        onWalletSubFilterChanged(VaultWalletSubFilter.ALL_WALLET)
                        onEvent(VaultListEvent.SelectKind(null))
                    }
                },
            )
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
        }

        if (walletFilterActive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VetraFilterPill(
                    label = stringResource(R.string.vault_kind_card),
                    selected = walletSubFilter == VaultWalletSubFilter.BANK_CARD,
                    onClick = {
                        haptics.segmentTick()
                        onWalletSubFilterChanged(
                            if (walletSubFilter == VaultWalletSubFilter.BANK_CARD) {
                                VaultWalletSubFilter.ALL_WALLET
                            } else {
                                VaultWalletSubFilter.BANK_CARD
                            },
                        )
                    },
                )
                VetraFilterPill(
                    label = stringResource(R.string.vault_kind_identity),
                    selected = walletSubFilter == VaultWalletSubFilter.IDENTITY_DOC,
                    onClick = {
                        haptics.segmentTick()
                        onWalletSubFilterChanged(
                            if (walletSubFilter == VaultWalletSubFilter.IDENTITY_DOC) {
                                VaultWalletSubFilter.ALL_WALLET
                            } else {
                                VaultWalletSubFilter.IDENTITY_DOC
                            },
                        )
                    },
                )
            }
        }

        if (state.availableTags.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VetraFilterPill(
                    label = stringResource(R.string.vault_tag_all),
                    selected = state.selectedTag == null,
                    leadingIcon = VetraExtraIcons.Tag,
                    onClick = { haptics.segmentTick(); onEvent(VaultListEvent.SelectTag(null)) },
                )
                state.availableTags.forEach { tag ->
                    VetraFilterPill(
                        label = "#$tag",
                        selected = state.selectedTag.equals(tag, ignoreCase = true),
                        onClick = {
                            haptics.segmentTick()
                            onEvent(VaultListEvent.SelectTag(if (state.selectedTag == tag) null else tag))
                        },
                    )
                }
            }
        }
    }
}
