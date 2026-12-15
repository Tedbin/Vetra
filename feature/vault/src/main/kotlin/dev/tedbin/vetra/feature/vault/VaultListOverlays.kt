package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.designsystem.vetraGlassScrollSource
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary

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
                Box(modifier = Modifier.padding(top = 4.dp)) { emptyStateContent() }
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
                    is VaultListSlot.DomainStack -> item(key = "stack_${slot.domain}") {
                        val itemAnimModifier = if (reducedMotion) {
                            Modifier
                        } else {
                            Modifier.animateItem(placementSpec = VetraMotionTokens.bouncySpring())
                        }
                        if (slot.isExpanded) {
                            Column(
                                modifier = itemAnimModifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                VaultDomainStackHeaderCard(
                                    domain = slot.domain,
                                    entries = slot.entries,
                                    isExpanded = true,
                                    position = ConnectedCardPosition.First,
                                    onToggleExpand = { onToggleDomainExpand(slot.domain) },
                                )
                                VaultExpandedStackChildrenContainer {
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
            leadingIcon = Icons.Default.Favorite,
            onClick = { haptics.segmentTick(); onEvent(VaultListEvent.ToggleFavoritesOnly(!state.favoritesOnly)) },
        )
        VetraFilterPill(
            label = stringResource(R.string.vault_kind_login),
            selected = !walletFilterActive && state.selectedKind == EntryKind.Login,
            leadingIcon = Icons.Default.Lock,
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
                leadingIcon = Icons.Default.CreditCard,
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
            DropdownMenu(expanded = showWalletMenu, onDismissRequest = { showWalletMenu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vault_filter_wallet)) },
                    onClick = { haptics.segmentTick(); onWalletSubFilterChanged(VaultWalletSubFilter.ALL_WALLET); showWalletMenu = false },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vault_kind_card)) },
                    onClick = { haptics.segmentTick(); onWalletSubFilterChanged(VaultWalletSubFilter.BANK_CARD); showWalletMenu = false },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vault_kind_identity)) },
                    onClick = { haptics.segmentTick(); onWalletSubFilterChanged(VaultWalletSubFilter.IDENTITY_DOC); showWalletMenu = false },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vault_filter_all)) },
                    onClick = { haptics.segmentTick(); onWalletFilterChanged(false); showWalletMenu = false },
                )
            }
        }
        VetraFilterPill(
            label = stringResource(R.string.vault_kind_note),
            selected = !walletFilterActive && state.selectedKind == EntryKind.SecureNote,
            leadingIcon = Icons.Default.Description,
            onClick = {
                haptics.segmentTick()
                onWalletFilterChanged(false)
                onEvent(VaultListEvent.SelectKind(if (state.selectedKind == EntryKind.SecureNote) null else EntryKind.SecureNote))
            },
        )
        VetraFilterPill(
            label = stringResource(R.string.vault_kind_passkey),
            selected = !walletFilterActive && state.selectedKind == EntryKind.Passkey,
            leadingIcon = Icons.Default.Key,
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
                    onClick = { haptics.segmentTick(); showTagMenu = true },
                )
                DropdownMenu(expanded = showTagMenu, onDismissRequest = { showTagMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.vault_tag_all)) },
                        onClick = { haptics.segmentTick(); onEvent(VaultListEvent.SelectTag(null)); showTagMenu = false },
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
                onClick = { haptics.segmentTick(); onOpenSortSheet() },
            )
        }
    }
}
