package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSheet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface HistoryFilter {
    data object All : HistoryFilter
    data object CopiedOnly : HistoryFilter
    data class ByMode(val mode: GeneratorMode) : HistoryFilter
}

/**
 * Upgraded Monica-style session history sheet with mode/copied filter chips, formatted timestamps,
 * per-item action menu (Copy / View Full Value / Save to Vault / Delete), and Clear All confirmation.
 */
@Composable
internal fun GeneratorHistorySheet(
    history: List<GeneratorHistoryItem>,
    isScreenRecordingActive: Boolean,
    onCopyItem: (GeneratorHistoryItem) -> Unit,
    onSaveItemToVault: ((GeneratorHistoryItem) -> Unit)?,
    onDeleteItem: (GeneratorHistoryItem) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
) {
    var activeFilter by remember { mutableStateOf<HistoryFilter>(HistoryFilter.All) }
    var fullViewItem by remember { mutableStateOf<GeneratorHistoryItem?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }

    val filtered = remember(history, activeFilter) {
        when (val f = activeFilter) {
            HistoryFilter.All -> history
            HistoryFilter.CopiedOnly -> history.filter { it.wasCopied }
            is HistoryFilter.ByMode -> history.filter { it.mode == f.mode }
        }
    }

    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.generator_history_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                if (history.isNotEmpty()) {
                    TextButton(
                        onClick = { confirmClearAll = true },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(VetraActionIcons.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            text = stringResource(R.string.generator_history_clear),
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }

            if (history.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = activeFilter == HistoryFilter.All,
                        onClick = { activeFilter = HistoryFilter.All },
                        label = { Text(stringResource(R.string.gen_monica_history_filter_all)) },
                    )
                    FilterChip(
                        selected = activeFilter == HistoryFilter.CopiedOnly,
                        onClick = { activeFilter = HistoryFilter.CopiedOnly },
                        label = { Text(stringResource(R.string.gen_monica_history_filter_copied)) },
                    )
                    GeneratorMode.entries.forEach { mode ->
                        FilterChip(
                            selected = activeFilter == HistoryFilter.ByMode(mode),
                            onClick = { activeFilter = HistoryFilter.ByMode(mode) },
                            label = { Text(stringResource(mode.labelRes)) },
                        )
                    }
                }
            }

            when {
                history.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.generator_history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }

                filtered.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.gen_monica_history_empty_filter),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            HistoryItemRow(
                                item = item,
                                isScreenRecordingActive = isScreenRecordingActive,
                                onCopy = { onCopyItem(item) },
                                onViewFull = { fullViewItem = item },
                                onSaveToVault = onSaveItemToVault?.let { save -> { save(item) } },
                                onDelete = { onDeleteItem(item) },
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.group_done))
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    fullViewItem?.let { item ->
        VetraDialog(
            onDismissRequest = { fullViewItem = null },
            title = stringResource(R.string.gen_monica_history_full_value_title),
            confirmButton = {
                Button(
                    onClick = {
                        onCopyItem(item)
                        fullViewItem = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.detail_copy)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { fullViewItem = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.group_done)) }
            },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${stringResource(item.mode.labelRes)} · ${formatHistoryTimestamp(item.timestampEpochSec)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                VetraForceLtr {
                    Text(
                        text = if (isScreenRecordingActive) {
                            stringResource(R.string.gen_monica_masked_preview)
                        } else {
                            item.value
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
        }
    }

    if (confirmClearAll) {
        VetraDialog(
            onDismissRequest = { confirmClearAll = false },
            title = stringResource(R.string.gen_monica_history_clear_title),
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearAll = false
                        onClearHistory()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.gen_monica_history_clear_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmClearAll = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.edit_cancel)) }
            },
        ) {
            Text(
                text = stringResource(R.string.gen_monica_history_clear_message, history.size),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun HistoryItemRow(
    item: GeneratorHistoryItem,
    isScreenRecordingActive: Boolean,
    onCopy: () -> Unit,
    onViewFull: () -> Unit,
    onSaveToVault: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = scheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().clickable { menuOpen = true },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = generatorModeIcon(item.mode),
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(item.mode.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = formatHistoryTimestamp(item.timestampEpochSec),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                    if (item.wasCopied) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = scheme.tertiary, modifier = Modifier.size(12.dp))
                            Text(
                                text = stringResource(R.string.gen_monica_history_copied_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.tertiary,
                            )
                        }
                    }
                }
                VetraForceLtr {
                    Text(
                        text = if (isScreenRecordingActive) {
                            stringResource(R.string.gen_monica_masked_preview)
                        } else {
                            item.value
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = VetraIcons.MoreVert,
                        contentDescription = stringResource(R.string.gen_monica_history_item_actions),
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(VetraIcons.Copy, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        text = { Text(stringResource(R.string.detail_copy)) },
                        onClick = { menuOpen = false; onCopy() },
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        text = { Text(stringResource(R.string.gen_monica_history_view_full)) },
                        onClick = { menuOpen = false; onViewFull() },
                    )
                    if (onSaveToVault != null) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            text = { Text(stringResource(R.string.generator_save_to_vault)) },
                            onClick = { menuOpen = false; onSaveToVault() },
                        )
                    }
                    DropdownMenuItem(
                        leadingIcon = { Icon(VetraActionIcons.Delete, contentDescription = null, tint = scheme.error, modifier = Modifier.size(18.dp)) },
                        text = { Text(stringResource(R.string.gen_monica_history_delete_item), color = scheme.error) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
    }
}

private fun formatHistoryTimestamp(epochSec: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(epochSec * 1000L))
