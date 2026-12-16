package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSettingsActionRow
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.session.VetraSecurityPreferences

@Composable
internal fun SettingsPageCustomizationSheet(
    cardContentMode: String,
    unifiedProgressBar: Boolean,
    showQuickCopy: Boolean,
    onCardContentModeChanged: (String) -> Unit,
    onUnifiedProgressBarChanged: (Boolean) -> Unit,
    onShowQuickCopyChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val cardModes = listOf(
        Triple(VetraSecurityPreferences.CARD_CONTENT_SHOW_ALL, R.string.settings_card_mode_show_all, R.string.settings_card_mode_show_all_desc),
        Triple(VetraSecurityPreferences.CARD_CONTENT_TITLE_USERNAME, R.string.settings_card_mode_title_username, R.string.settings_card_mode_title_username_desc),
        Triple(VetraSecurityPreferences.CARD_CONTENT_TITLE_ONLY, R.string.settings_card_mode_title_only, R.string.settings_card_mode_title_only_desc),
    )

    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_page_customization_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            SettingsSectionHeader(stringResource(R.string.settings_page_customization_card_mode_title))
            Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                cardModes.forEachIndexed { idx, (mode, titleRes, descRes) ->
                    val selected = cardContentMode.equals(mode, ignoreCase = true)
                    VetraSegmentedCard(index = idx, count = cardModes.size, onClick = { onCardContentModeChanged(mode) }) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(stringResource(titleRes), style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                                Text(stringResource(descRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            RadioButton(selected = selected, onClick = { onCardContentModeChanged(mode) })
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                VetraSegmentedCard(index = 0, count = 2) {
                    VetraSettingsActionRow(
                        icon = VetraIcons.Authenticator,
                        title = stringResource(R.string.settings_unified_progress_title),
                        subtitle = stringResource(R.string.settings_unified_progress_desc),
                        trailing = { Switch(checked = unifiedProgressBar, onCheckedChange = onUnifiedProgressBarChanged) },
                    )
                }
                VetraSegmentedCard(index = 1, count = 2) {
                    VetraSettingsActionRow(
                        icon = VetraIcons.Copy,
                        title = stringResource(R.string.settings_quick_copy_title),
                        subtitle = stringResource(R.string.settings_quick_copy_desc),
                        trailing = { Switch(checked = showQuickCopy, onCheckedChange = onShowQuickCopyChanged) },
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            PresetCustomFieldTemplatesSection()
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.settings_done)) }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrashSettingsSheet(
    initialRetentionDays: Int,
    onRecycleBinEnabledChanged: (Boolean) -> Unit,
    onRetentionDaysChanged: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var enabled by remember(context) { mutableStateOf(SettingsSubpagePreferences.loadRecycleBinEnabled(context)) }
    var retentionDays by remember(context, initialRetentionDays) {
        mutableIntStateOf(SettingsSubpagePreferences.loadRecycleBinRetentionDays(context, initialRetentionDays))
    }

    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_trash_settings_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            VetraSegmentedCard(
                index = 0,
                count = 1,
                onClick = {
                    val next = !enabled
                    enabled = next
                    SettingsSubpagePreferences.saveRecycleBinEnabled(context, next)
                    onRecycleBinEnabledChanged(next)
                },
            ) {
                VetraSettingsActionRow(
                    icon = VetraActionIcons.Delete,
                    title = stringResource(R.string.settings_trash_enable_title),
                    subtitle = stringResource(R.string.settings_trash_enable_desc),
                    trailing = {
                        Switch(
                            checked = enabled,
                            onCheckedChange = {
                                enabled = it
                                SettingsSubpagePreferences.saveRecycleBinEnabled(context, it)
                                onRecycleBinEnabledChanged(it)
                            },
                        )
                    },
                )
            }
            if (enabled) {
                SettingsSectionHeader(stringResource(R.string.settings_trash_retention_title))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SettingsSubpagePreferences.TRASH_RETENTION_PRESETS.forEach { days ->
                        FilterChip(
                            selected = retentionDays == days,
                            onClick = {
                                retentionDays = days
                                SettingsSubpagePreferences.saveRecycleBinRetentionDays(context, days)
                                onRetentionDaysChanged(days)
                            },
                            label = {
                                Text(
                                    if (days == 0) stringResource(R.string.settings_trash_retention_day_zero)
                                    else stringResource(R.string.settings_trash_retention_days, days),
                                )
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.settings_trash_retention_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_done))
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private enum class DiagnosticsPendingAction {
    PREVIEW,
    EXPORT,
}

@Composable
internal fun SettingsDiagnosticsSheet(
    diagnosticSizeLabel: String,
    diagnosticPreviewText: String,
    onExportDiagnosticLog: () -> Unit,
    onClearDiagnosticLog: () -> Unit,
    onDismiss: () -> Unit,
) {
    var isDiagnosticsUnlocked by remember { mutableStateOf(false) }
    var showPreview by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<DiagnosticsPendingAction?>(null) }

    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.settings_diagnostics_title, diagnosticSizeLabel),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (isDiagnosticsUnlocked) {
                    VetraStatusPill(
                        text = stringResource(R.string.settings_diag_unlocked_badge),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            if (!isDiagnosticsUnlocked) {
                Text(
                    text = stringResource(R.string.settings_diag_locked_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (isDiagnosticsUnlocked) {
                            showPreview = !showPreview
                        } else {
                            pendingAction = DiagnosticsPendingAction.PREVIEW
                        }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(stringResource(if (showPreview) R.string.settings_hide_preview else R.string.settings_preview_log), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        if (isDiagnosticsUnlocked) {
                            onExportDiagnosticLog()
                        } else {
                            pendingAction = DiagnosticsPendingAction.EXPORT
                        }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.settings_export_diagnostics), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onClearDiagnosticLog,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.settings_clear), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
            if (isDiagnosticsUnlocked && showPreview) {
                Text(diagnosticPreviewText.ifBlank { stringResource(R.string.settings_diagnostics_empty) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    val requestedAction = pendingAction
    if (requestedAction != null) {
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(stringResource(R.string.settings_diag_auth_title)) },
            text = { Text(stringResource(R.string.settings_diag_auth_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        isDiagnosticsUnlocked = true
                        pendingAction = null
                        when (requestedAction) {
                            DiagnosticsPendingAction.PREVIEW -> showPreview = true
                            DiagnosticsPendingAction.EXPORT -> onExportDiagnosticLog()
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.settings_diag_auth_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingAction = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.settings_diag_auth_cancel))
                }
            },
        )
    }
}
