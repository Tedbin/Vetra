package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSpacing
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

private sealed interface RecycleBinConfirmDialog {
    data class DeleteSingle(val entry: EntrySummary) : RecycleBinConfirmDialog
    data class DeleteBatch(val uuids: List<String>) : RecycleBinConfirmDialog
    data class EmptyAll(val count: Int) : RecycleBinConfirmDialog
    data class RestoreBatch(val uuids: List<String>) : RecycleBinConfirmDialog
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    val clampedRetention = clampRecycleBinRetentionDays(retentionDays)
    var selectedUuids by remember(entries) { mutableStateOf(emptySet<String>()) }
    var activeDialog by remember { mutableStateOf<RecycleBinConfirmDialog?>(null) }
    val allSelected = entries.isNotEmpty() && selectedUuids.size == entries.size
    val showSelectionBottomBar = !isReadOnly && selectedUuids.isNotEmpty()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listBottomPadding = if (showSelectionBottomBar) {
        16.dp
    } else {
        maxOf(LocalVetraBottomDockClearance.current, navBarBottom) + 16.dp
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                navigationIcon = {
                    IconButton(onClick = onBackClick, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                        Icon(
                            imageVector = VetraIcons.Back,
                            contentDescription = stringResource(R.string.detail_back),
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                },
                title = {
                    Text(
                        text = if (selectedUuids.isNotEmpty()) {
                            stringResource(R.string.recycle_bin_selected_count, selectedUuids.size)
                        } else {
                            "${stringResource(R.string.recycle_bin_title)} (${entries.size})"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    if (!isReadOnly && entries.isNotEmpty()) {
                        TextButton(
                            enabled = !isBusy,
                            modifier = Modifier.heightIn(min = 48.dp),
                            onClick = {
                                haptics.segmentTick()
                                selectedUuids = if (allSelected) emptySet() else entries.mapTo(LinkedHashSet()) { it.uuid }
                            },
                        ) {
                            Text(stringResource(if (allSelected) R.string.recycle_bin_clear_selection else R.string.recycle_bin_select_all))
                        }
                        if (selectedUuids.isEmpty()) {
                            TextButton(
                                enabled = !isBusy,
                                modifier = Modifier.heightIn(min = 48.dp),
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                onClick = { haptics.reject(); activeDialog = RecycleBinConfirmDialog.EmptyAll(entries.size) },
                            ) { Text(stringResource(R.string.recycle_bin_empty_all)) }
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (showSelectionBottomBar) {
                Surface(
                    tonalElevation = 0.dp,
                    shadowElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = VetraM3eTokens.chromeBorderStroke(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = { activeDialog = RecycleBinConfirmDialog.RestoreBatch(selectedUuids.toList()) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.recycle_bin_restore_selected, selectedUuids.size)) }
                        Button(
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            onClick = { haptics.reject(); activeDialog = RecycleBinConfirmDialog.DeleteBatch(selectedUuids.toList()) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.recycle_bin_delete_selected, selectedUuids.size)) }
                    }
                }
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

            item(key = "retention_selector") {
                VetraConnectedCard(position = ConnectedCardPosition.Single) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.recycle_bin_retention_label), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            RECYCLE_BIN_RETENTION_PRESETS.forEach { preset ->
                                FilterChip(
                                    selected = clampedRetention == preset,
                                    enabled = !isReadOnly && !isBusy,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    onClick = { haptics.segmentTick(); onChangeRetentionDays(preset) },
                                    label = { Text(stringResource(R.string.recycle_bin_retention_days, preset)) },
                                )
                            }
                        }
                    }
                }
            }

            if (entries.isEmpty()) {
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
                items(entries, key = { it.uuid }) { entry ->
                    val remainingDays = computeRemainingRetentionDays(entry.updatedAtEpochSec, clampedRetention, nowEpochMillis)
                    val isUrgent = remainingDays <= 3
                    val isChecked = entry.uuid in selectedUuids

                    VetraConnectedCard(
                        position = ConnectedCardPosition.Single,
                        onClick = {
                            if (!isReadOnly && selectedUuids.isNotEmpty()) {
                                selectedUuids = if (isChecked) selectedUuids - entry.uuid else selectedUuids + entry.uuid
                            } else {
                                onEntryClick(entry.uuid)
                            }
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!isReadOnly) {
                                Checkbox(
                                    checked = isChecked,
                                    enabled = !isBusy,
                                    onCheckedChange = { c -> selectedUuids = if (c) selectedUuids + entry.uuid else selectedUuids - entry.uuid },
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(entry.title.ifBlank { entry.uuid }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (entry.subtitle.isNotBlank()) {
                                    Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = stringResource(R.string.recycle_bin_deleted_at, formatEpochTimestamp(entry.updatedAtEpochSec)),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum, zero"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isUrgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Text(
                                            text = if (remainingDays <= 0) stringResource(R.string.recycle_bin_expiring_today) else stringResource(R.string.recycle_bin_remaining_days, remainingDays),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isUrgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            if (!isReadOnly && selectedUuids.isEmpty()) {
                                FilledTonalIconButton(
                                    enabled = !isBusy,
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                    onClick = { haptics.confirm(); onRestoreEntries(listOf(entry.uuid)) },
                                ) {
                                    Icon(
                                        imageVector = VetraExtraIcons.History,
                                        contentDescription = stringResource(R.string.recycle_bin_restore_action),
                                        modifier = Modifier.size(VetraIconSize.Action),
                                    )
                                }
                                FilledTonalIconButton(
                                    enabled = !isBusy,
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    ),
                                    onClick = { haptics.reject(); activeDialog = RecycleBinConfirmDialog.DeleteSingle(entry) },
                                ) {
                                    Icon(
                                        imageVector = VetraActionIcons.Delete,
                                        contentDescription = stringResource(R.string.detail_delete),
                                        modifier = Modifier.size(VetraIconSize.Action),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    RecycleBinDialogs(
        dialog = activeDialog,
        onDismiss = { activeDialog = null },
        onConfirmRestore = { uuids -> selectedUuids = emptySet(); onRestoreEntries(uuids) },
        onConfirmPermanentDelete = { uuids -> selectedUuids = emptySet(); onPermanentDeleteEntries(uuids) },
        onConfirmEmptyAll = { selectedUuids = emptySet(); onEmptyRecycleBin() },
    )
}

@Composable
private fun RecycleBinDialogs(
    dialog: RecycleBinConfirmDialog?,
    onDismiss: () -> Unit,
    onConfirmRestore: (List<String>) -> Unit,
    onConfirmPermanentDelete: (List<String>) -> Unit,
    onConfirmEmptyAll: () -> Unit,
) {
    if (dialog == null) return
    val isRestore = dialog is RecycleBinConfirmDialog.RestoreBatch
    val title = stringResource(if (isRestore) R.string.recycle_bin_confirm_restore_title else R.string.recycle_bin_confirm_delete_title)
    val body = when (dialog) {
        is RecycleBinConfirmDialog.DeleteSingle -> stringResource(R.string.recycle_bin_confirm_delete_single, dialog.entry.title)
        is RecycleBinConfirmDialog.DeleteBatch -> stringResource(R.string.recycle_bin_confirm_delete_batch, dialog.uuids.size)
        is RecycleBinConfirmDialog.EmptyAll -> stringResource(R.string.recycle_bin_confirm_empty_all, dialog.count)
        is RecycleBinConfirmDialog.RestoreBatch -> stringResource(R.string.recycle_bin_confirm_restore_batch, dialog.uuids.size)
    }
    val confirmLabel = when (dialog) {
        is RecycleBinConfirmDialog.RestoreBatch -> stringResource(R.string.recycle_bin_restore_action)
        is RecycleBinConfirmDialog.EmptyAll -> stringResource(R.string.recycle_bin_empty_all)
        else -> stringResource(R.string.detail_delete)
    }

    VetraDialog(
        onDismissRequest = onDismiss,
        title = title,
        icon = if (isRestore) VetraIcons.Vault else VetraActionIcons.Delete,
        isDestructive = !isRestore,
        confirmButton = {
            Button(
                modifier = Modifier.heightIn(min = 48.dp),
                colors = if (isRestore) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                onClick = {
                    onDismiss()
                    when (dialog) {
                        is RecycleBinConfirmDialog.DeleteSingle -> onConfirmPermanentDelete(listOf(dialog.entry.uuid))
                        is RecycleBinConfirmDialog.DeleteBatch -> onConfirmPermanentDelete(dialog.uuids)
                        is RecycleBinConfirmDialog.EmptyAll -> onConfirmEmptyAll()
                        is RecycleBinConfirmDialog.RestoreBatch -> onConfirmRestore(dialog.uuids)
                    }
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onDismiss) {
                Text(stringResource(R.string.edit_cancel))
            }
        },
    ) { Text(body) }
}
