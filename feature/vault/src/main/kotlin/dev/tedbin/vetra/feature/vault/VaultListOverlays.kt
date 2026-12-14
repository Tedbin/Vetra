package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraDockContentBottomPadding
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import java.net.URI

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
    pullToSearchConnection: NestedScrollConnection,
    groupMode: VaultGroupMode,
    groupedSections: List<Pair<EntryKind, List<EntrySummary>>>,
    smartStackedSlots: List<VaultListSlot>,
    alphabetLetters: List<Char>,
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
    onAlphabetLetterSelected: (Char) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = isVetraReducedMotionEnabled
    val endAvoidancePadding = resolveVaultListEndPaddingDp(alphabetLetters.size).dp
    Box(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(end = endAvoidancePadding),
            modifier = Modifier.fillMaxSize().nestedScroll(pullToSearchConnection),
            verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing),
        ) {
            if (groupMode == VaultGroupMode.BY_KIND) {
                groupedSections.forEach { (kind, groupEntries) ->
                    item(key = "hdr_${kind.name}") {
                        Text(
                            text = stringResource(entryKindLabelRes(kind)),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp, start = 4.dp),
                        )
                    }
                    itemsIndexed(groupEntries, key = { _, item -> item.uuid }) { idx, entry ->
                        VaultEntryRowItem(
                            entry = entry, index = idx, totalCount = groupEntries.size,
                            state = state, density = listDensity, isScreenRecordingActive = isScreenRecordingActive,
                            selectedUuids = selectedUuids, onToggleSelection = onToggleSelection,
                            onEntryClick = onEntryClick, onEvent = onEvent,
                            onRequestPermanentDelete = onRequestPermanentDelete,
                            onCopySensitive = onCopySensitive, onCopiedSnackbar = onCopiedSnackbar,
                        )
                    }
                }
            } else {
                smartStackedSlots.forEachIndexed { slotIdx, slot ->
                    when (slot) {
                        is VaultListSlot.Single -> item(key = slot.entry.uuid) {
                            VaultEntryRowItem(
                                entry = slot.entry, index = slotIdx, totalCount = smartStackedSlots.size,
                                state = state, density = listDensity, isScreenRecordingActive = isScreenRecordingActive,
                                selectedUuids = selectedUuids, onToggleSelection = onToggleSelection,
                                onEntryClick = onEntryClick, onEvent = onEvent,
                                onRequestPermanentDelete = onRequestPermanentDelete,
                                onCopySensitive = onCopySensitive, onCopiedSnackbar = onCopiedSnackbar,
                                cardModifier = if (reducedMotion) Modifier else Modifier.animateItem(placementSpec = VetraMotionTokens.bouncySpring()),
                            )
                        }
                        is VaultListSlot.DomainStack -> {
                            item(key = "stack_${slot.domain}") {
                                val headerPos = if (slot.isExpanded) {
                                    ConnectedCardPosition.First
                                } else {
                                    ConnectedCardPosition.fromIndex(slotIdx, smartStackedSlots.size)
                                }
                                VaultDomainStackHeaderCard(
                                    domain = slot.domain,
                                    entries = slot.entries,
                                    isExpanded = slot.isExpanded,
                                    position = headerPos,
                                    onToggleExpand = { onToggleDomainExpand(slot.domain) },
                                    modifier = if (reducedMotion) Modifier else Modifier.animateItem(placementSpec = VetraMotionTokens.bouncySpring()),
                                )
                            }
                            if (slot.isExpanded) {
                                itemsIndexed(slot.entries, key = { _, item -> item.uuid }) { childIdx, childEntry ->
                                    VaultEntryRowItem(
                                        entry = childEntry, index = childIdx + 1, totalCount = slot.entries.size + 1,
                                        state = state, density = listDensity, isScreenRecordingActive = isScreenRecordingActive,
                                        selectedUuids = selectedUuids, onToggleSelection = onToggleSelection,
                                        onEntryClick = onEntryClick, onEvent = onEvent,
                                        onRequestPermanentDelete = onRequestPermanentDelete,
                                        onCopySensitive = onCopySensitive, onCopiedSnackbar = onCopiedSnackbar,
                                        cardModifier = if (reducedMotion) Modifier else Modifier.animateItem(placementSpec = VetraMotionTokens.bouncySpring()),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.navigationBarsPadding().height(VetraDockContentBottomPadding + 16.dp)) }
        }

        if (alphabetLetters.size >= 2) {
            VaultAlphabetScrollbar(
                letters = alphabetLetters,
                onLetterSelected = onAlphabetLetterSelected,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .navigationBarsPadding()
                    .padding(end = 2.dp, top = 4.dp, bottom = 156.dp),
            )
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
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VetraFilterPill(
                label = stringResource(R.string.vault_kind_card),
                selected = walletSubFilter == VaultWalletSubFilter.BANK_CARD,
                onClick = {
                    haptics.segmentTick()
                    onWalletSubFilterChanged(if (walletSubFilter == VaultWalletSubFilter.BANK_CARD) VaultWalletSubFilter.ALL_WALLET else VaultWalletSubFilter.BANK_CARD)
                },
            )
            VetraFilterPill(
                label = stringResource(R.string.vault_kind_identity),
                selected = walletSubFilter == VaultWalletSubFilter.IDENTITY_DOC,
                onClick = {
                    haptics.segmentTick()
                    onWalletSubFilterChanged(if (walletSubFilter == VaultWalletSubFilter.IDENTITY_DOC) VaultWalletSubFilter.ALL_WALLET else VaultWalletSubFilter.IDENTITY_DOC)
                },
            )
        }
    }

    if (state.availableTags.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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
                    onClick = { haptics.segmentTick(); onEvent(VaultListEvent.SelectTag(if (state.selectedTag == tag) null else tag)) },
                )
            }
        }
    }
}
