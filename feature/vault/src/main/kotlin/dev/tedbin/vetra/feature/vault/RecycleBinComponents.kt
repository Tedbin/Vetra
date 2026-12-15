package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary

internal sealed interface RecycleBinConfirmDialog {
    data class DeleteSingle(val entry: EntrySummary) : RecycleBinConfirmDialog
    data class DeleteBatch(val uuids: List<String>) : RecycleBinConfirmDialog
    data class EmptyAll(val count: Int) : RecycleBinConfirmDialog
    data class RestoreBatch(val uuids: List<String>) : RecycleBinConfirmDialog
}

/**
 * Monica `TrashScreen` item card: `44.dp` colored type-icon box (swaps to Checkbox on long-press
 * selection mode), title/subtitle/deleted date/remaining pill, and single `36.dp` tonal Restore button.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun RecycleBinItemCard(
    entry: EntrySummary,
    remainingDays: Int,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isReadOnly: Boolean,
    isBusy: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onToggleSelect: (Boolean) -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberVetraHaptics()
    val isUrgent = remainingDays <= 3
    val (typeIcon, badgeBg, badgeFg) = when (entry.kind) {
        EntryKind.BankCard -> Triple(Icons.Default.CreditCard, scheme.tertiaryContainer, scheme.onTertiaryContainer)
        EntryKind.SecureNote -> Triple(Icons.Default.Description, scheme.secondaryContainer, scheme.onSecondaryContainer)
        EntryKind.IdentityDoc -> Triple(Icons.Default.Key, scheme.secondaryContainer, scheme.onSecondaryContainer)
        else -> Triple(Icons.Default.Lock, scheme.primaryContainer, scheme.onPrimaryContainer)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = monicaFrostedCardColors(isSelected = isSelected),
        border = monicaFrostedCardBorder(isSelected = isSelected),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onTap,
                onLongClick = {
                    if (!isReadOnly && !isBusy) {
                        haptics.segmentTick()
                        onLongPress()
                    }
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSelectionMode && !isReadOnly) {
                Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Checkbox(
                        checked = isSelected,
                        enabled = !isBusy,
                        onCheckedChange = onToggleSelect,
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = badgeBg,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = null,
                            tint = badgeFg,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.title.ifBlank { entry.uuid },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.subtitle.isNotBlank()) {
                    Text(
                        text = entry.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.recycle_bin_deleted_at, formatEpochTimestamp(entry.updatedAtEpochSec)),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum, zero",
                        ),
                        color = scheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isUrgent) scheme.errorContainer else scheme.secondaryContainer,
                    ) {
                        Text(
                            text = if (remainingDays <= 0) {
                                stringResource(R.string.recycle_bin_expiring_today)
                            } else {
                                stringResource(R.string.recycle_bin_remaining_days, remainingDays)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUrgent) scheme.onErrorContainer else scheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            if (!isReadOnly && !isSelectionMode) {
                FilledTonalIconButton(
                    enabled = !isBusy,
                    modifier = Modifier.size(36.dp),
                    onClick = {
                        haptics.confirm()
                        onRestore()
                    },
                ) {
                    Icon(
                        imageVector = VetraExtraIcons.History,
                        contentDescription = stringResource(R.string.recycle_bin_restore_action),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/**
 * Monica `TrashSettingsSheet` modal for configuring Recycle Bin retention days.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrashSettingsSheet(
    retentionDays: Int,
    enabled: Boolean,
    onSelectRetentionDays: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.recycle_bin_retention_label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RECYCLE_BIN_RETENTION_PRESETS.forEach { preset ->
                    FilterChip(
                        selected = retentionDays == preset,
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = 44.dp),
                        onClick = {
                            haptics.segmentTick()
                            onSelectRetentionDays(preset)
                        },
                        label = { Text(stringResource(R.string.recycle_bin_retention_days, preset)) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun RecycleBinDialogs(
    dialog: RecycleBinConfirmDialog?,
    onDismiss: () -> Unit,
    onConfirmRestore: (List<String>) -> Unit,
    onConfirmPermanentDelete: (List<String>) -> Unit,
    onConfirmEmptyAll: () -> Unit,
) {
    if (dialog == null) return
    val isRestore = dialog is RecycleBinConfirmDialog.RestoreBatch
    val title = stringResource(
        if (isRestore) R.string.recycle_bin_confirm_restore_title else R.string.recycle_bin_confirm_delete_title,
    )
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
                colors = if (isRestore) {
                    ButtonDefaults.buttonColors()
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                },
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
