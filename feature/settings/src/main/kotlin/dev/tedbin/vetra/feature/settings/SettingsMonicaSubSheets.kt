package dev.tedbin.vetra.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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

private data class OssLicenseNotice(
    @param:StringRes val nameRes: Int,
    @param:StringRes val licenseRes: Int,
)

private val VETRA_OSS_LICENSES = listOf(
    OssLicenseNotice(R.string.settings_oss_lib_kotlin, R.string.settings_oss_license_apache2),
    OssLicenseNotice(R.string.settings_oss_lib_compose, R.string.settings_oss_license_apache2),
    OssLicenseNotice(R.string.settings_oss_lib_androidx, R.string.settings_oss_license_apache2),
    OssLicenseNotice(R.string.settings_oss_lib_bouncycastle, R.string.settings_oss_license_mit),
    OssLicenseNotice(R.string.settings_oss_lib_zxing, R.string.settings_oss_license_apache2),
    OssLicenseNotice(R.string.settings_oss_lib_monica, R.string.settings_oss_license_gpl3),
)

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
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_done)) }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun SettingsOpenSourceLicensesSheet(onDismiss: () -> Unit) {
    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_oss_licenses_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.settings_oss_licenses_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                VETRA_OSS_LICENSES.forEachIndexed { idx, notice ->
                    VetraSegmentedCard(index = idx, count = VETRA_OSS_LICENSES.size) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(notice.nameRes), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            VetraStatusPill(
                                text = stringResource(notice.licenseRes),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_done)) }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun SettingsDiagnosticsSheet(
    diagnosticSizeLabel: String,
    diagnosticPreviewText: String,
    onExportDiagnosticLog: () -> Unit,
    onClearDiagnosticLog: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showPreview by remember { mutableStateOf(false) }
    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_diagnostics_title, diagnosticSizeLabel), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showPreview = !showPreview }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(if (showPreview) R.string.settings_hide_preview else R.string.settings_preview_log), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = onExportDiagnosticLog, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_export_diagnostics), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = onClearDiagnosticLog, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_clear), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
            if (showPreview) {
                Text(diagnosticPreviewText.ifBlank { stringResource(R.string.settings_diagnostics_empty) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
