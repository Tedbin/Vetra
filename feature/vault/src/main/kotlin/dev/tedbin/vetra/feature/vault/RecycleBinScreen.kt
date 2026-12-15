package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.MonicaActionStrip
import dev.tedbin.vetra.core.designsystem.MonicaActionStripItem
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntrySummary

const val MIN_RECYCLE_BIN_RETENTION_DAYS = 7
const val MAX_RECYCLE_BIN_RETENTION_DAYS = 90
const val DEFAULT_RECYCLE_BIN_RETENTION_DAYS = 30
val RECYCLE_BIN_RETENTION_PRESETS = listOf(7, 14, 30, 60, 90)
private const val MILLIS_PER_DAY = 86_400_000L

fun clampRecycleBinRetentionDays(days: Int): Int =
    days.coerceIn(MIN_RECYCLE_BIN_RETENTION_DAYS, MAX_RECYCLE_BIN_RETENTION_DAYS)

fun computeRemainingRetentionDays(
    deletedAtEpochSec: Long,
    retentionDays: Int,
    nowEpochMillis: Long,
): Int {
    val clamped = clampRecycleBinRetentionDays(retentionDays)
    val elapsedMillis = (nowEpochMillis - deletedAtEpochSec * 1000L).coerceAtLeast(0L)
    val remainingMillis = clamped.toLong() * MILLIS_PER_DAY - elapsedMillis
    if (remainingMillis <= 0L) return 0
    return ((remainingMillis + MILLIS_PER_DAY - 1L) / MILLIS_PER_DAY).toInt().coerceAtMost(clamped)
}

fun findExpiredRecycleBinEntries(
    entries: List<EntrySummary>,
    retentionDays: Int,
    nowEpochMillis: Long,
): List<EntrySummary> {
    val clamped = clampRecycleBinRetentionDays(retentionDays)
    return entries.filter { computeRemainingRetentionDays(it.updatedAtEpochSec, clamped, nowEpochMillis) <= 0 }
}

@Composable
fun RecycleBinScreen(
    entries: List<EntrySummary>,
    retentionDays: Int = DEFAULT_RECYCLE_BIN_RETENTION_DAYS,
    isReadOnly: Boolean = false,
    isBusy: Boolean = false,
    nowEpochMillis: Long = System.currentTimeMillis(),
    onBackClick: () -> Unit,
    onEntryClick: (String) -> Unit,
    onRestoreEntries: (List<String>) -> Unit,
    onPermanentDeleteEntries: (List<String>) -> Unit,
    onEmptyRecycleBin: () -> Unit,
    onChangeRetentionDays: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    val glassState = rememberVetraGlassState()
    val clampedRetention = clampRecycleBinRetentionDays(retentionDays)
    var searchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var selectedUuids by remember(entries) { mutableStateOf(emptySet<String>()) }
    var activeDialog by remember { mutableStateOf<RecycleBinConfirmDialog?>(null) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    val filteredEntries = remember(entries, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) entries else entries.filter {
            it.title.contains(q, ignoreCase = true) || it.subtitle.contains(q, ignoreCase = true)
        }
    }
    val isSelectionMode = !isReadOnly && selectedUuids.isNotEmpty()
    val allSelected = filteredEntries.isNotEmpty() && selectedUuids.size == filteredEntries.size
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listBottomPadding = if (isSelectionMode) {
        96.dp + navBarBottom
    } else {
        maxOf(LocalVetraBottomDockClearance.current, navBarBottom) + 16.dp
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            VetraSearchableGlassTopBar(
                glassState = glassState,
                title = if (isSelectionMode) {
                    stringResource(R.string.recycle_bin_selected_count, selectedUuids.size)
                } else {
                    stringResource(R.string.recycle_bin_title)
                },
                badgeCount = if (isSelectionMode) null else entries.size,
                searchQuery = searchQuery,
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                onSearchQueryChange = { searchQuery = it },
                searchPlaceholder = stringResource(R.string.vault_search_hint),
                searchContentDescription = stringResource(R.string.vault_search_hint),
                clearSearchContentDescription = stringResource(R.string.vault_clear_search),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (isSelectionMode) selectedUuids = emptySet() else onBackClick()
                        },
                        modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = if (isSelectionMode) Icons.Default.Close else VetraIcons.Back,
                            contentDescription = stringResource(R.string.detail_back),
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                },
                overflowMenuContent = { dismiss ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                "${stringResource(R.string.recycle_bin_retention_label)} (${stringResource(R.string.recycle_bin_retention_days, clampedRetention)})",
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null) },
                        onClick = { dismiss(); showSettingsSheet = true },
                    )
                    if (!isReadOnly && filteredEntries.isNotEmpty()) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (allSelected) R.string.recycle_bin_clear_selection else R.string.recycle_bin_select_all,
                                    ),
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.DoneAll, contentDescription = null) },
                            enabled = !isBusy,
                            onClick = {
                                dismiss()
                                haptics.segmentTick()
                                selectedUuids = if (allSelected) emptySet() else filteredEntries.mapTo(LinkedHashSet()) { it.uuid }
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.recycle_bin_empty_all),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            leadingIcon = {
                                Icon(VetraActionIcons.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            },
                            enabled = !isBusy,
                            onClick = {
                                dismiss()
                                haptics.reject()
                                activeDialog = RecycleBinConfirmDialog.EmptyAll(entries.size)
                            },
                        )
                    }
                },
            )
        },
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            if (isSelectionMode) {
                MonicaActionStrip(
                    modifier = Modifier.navigationBarsPadding(),
                    actions = listOf(
                        MonicaActionStripItem(
                            icon = Icons.Default.DoneAll,
                            contentDescription = stringResource(
                                if (allSelected) R.string.recycle_bin_clear_selection else R.string.recycle_bin_select_all,
                            ),
                            enabled = !isBusy,
                            onClick = {
                                selectedUuids = if (allSelected) emptySet() else filteredEntries.mapTo(LinkedHashSet()) { it.uuid }
                            },
                        ),
                        MonicaActionStripItem(
                            icon = VetraExtraIcons.History,
                            contentDescription = stringResource(R.string.recycle_bin_restore_selected, selectedUuids.size),
                            enabled = !isBusy,
                            tint = MaterialTheme.colorScheme.primary,
                            onClick = { activeDialog = RecycleBinConfirmDialog.RestoreBatch(selectedUuids.toList()) },
                        ),
                        MonicaActionStripItem(
                            icon = VetraActionIcons.Delete,
                            contentDescription = stringResource(R.string.recycle_bin_delete_selected, selectedUuids.size),
                            enabled = !isBusy,
                            tint = MaterialTheme.colorScheme.error,
                            onClick = {
                                haptics.reject()
                                activeDialog = RecycleBinConfirmDialog.DeleteBatch(selectedUuids.toList())
                            },
                        ),
                    ),
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(
                start = VetraM3eTokens.ListHorizontalPadding,
                end = VetraM3eTokens.ListHorizontalPadding,
                top = 8.dp,
                bottom = listBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
        ) {
            if (isReadOnly) {
                item(key = "readonly_notice") {
                    VaultBannerCard(
                        text = stringResource(R.string.recycle_bin_readonly_notice),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }

            if (filteredEntries.isEmpty()) {
                item(key = "empty_state") {
                    VetraConnectedCard(
                        position = ConnectedCardPosition.Single,
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 32.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            VetraEmptyIllustration(kind = VetraEmptyIllustrationKind.EMPTY_RECYCLE_BIN, size = 88.dp)
                            Text(
                                text = stringResource(R.string.recycle_bin_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(R.string.recycle_bin_empty_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                items(filteredEntries, key = { it.uuid }) { entry ->
                    val remainingDays = computeRemainingRetentionDays(entry.updatedAtEpochSec, clampedRetention, nowEpochMillis)
                    val isChecked = entry.uuid in selectedUuids
                    RecycleBinItemCard(
                        entry = entry,
                        remainingDays = remainingDays,
                        isSelected = isChecked,
                        isSelectionMode = isSelectionMode,
                        isReadOnly = isReadOnly,
                        isBusy = isBusy,
                        onTap = {
                            if (isSelectionMode) {
                                selectedUuids = if (isChecked) selectedUuids - entry.uuid else selectedUuids + entry.uuid
                            } else {
                                onEntryClick(entry.uuid)
                            }
                        },
                        onLongPress = {
                            selectedUuids = if (isChecked) selectedUuids - entry.uuid else selectedUuids + entry.uuid
                        },
                        onToggleSelect = { checked ->
                            selectedUuids = if (checked) selectedUuids + entry.uuid else selectedUuids - entry.uuid
                        },
                        onRestore = { onRestoreEntries(listOf(entry.uuid)) },
                    )
                }
            }
        }
    }

    if (showSettingsSheet) {
        TrashSettingsSheet(
            retentionDays = clampedRetention,
            enabled = !isReadOnly && !isBusy,
            onSelectRetentionDays = { preset ->
                onChangeRetentionDays(preset)
                showSettingsSheet = false
            },
            onDismiss = { showSettingsSheet = false },
        )
    }

    RecycleBinDialogs(
        dialog = activeDialog,
        onDismiss = { activeDialog = null },
        onConfirmRestore = { uuids -> selectedUuids = emptySet(); onRestoreEntries(uuids) },
        onConfirmPermanentDelete = { uuids -> selectedUuids = emptySet(); onPermanentDeleteEntries(uuids) },
        onConfirmEmptyAll = { selectedUuids = emptySet(); onEmptyRecycleBin() },
    )
}
