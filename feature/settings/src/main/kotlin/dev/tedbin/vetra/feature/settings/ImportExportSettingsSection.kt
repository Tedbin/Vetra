package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraHairlineDivider
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.model.CsvImportFormat

/**
 * Modular System Integration (Autofill rules), CSV & Lossless JSON/OTP Migration Import,
 * and Local Encrypted Scheduled Auto-Backup sections for [SettingsScreen].
 */
@Composable
internal fun SettingsAutofillRulesCard(
    subdomainMatch: Boolean,
    autoCopyTotp: Boolean,
    excludedPackages: Set<String>,
    onSubdomainMatchChanged: (Boolean) -> Unit,
    onAutoCopyTotpChanged: (Boolean) -> Unit,
    onAddExcludedPackage: (String) -> Unit,
    onRemoveExcludedPackage: (String) -> Unit,
) {
    var packageInput by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_autofill_subdomain), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.settings_autofill_subdomain_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = subdomainMatch, onCheckedChange = onSubdomainMatchChanged)
        }
        VetraHairlineDivider(startIndent = 0.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_autofill_auto_totp), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.settings_autofill_auto_totp_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = autoCopyTotp, onCheckedChange = onAutoCopyTotpChanged)
        }
        VetraHairlineDivider(startIndent = 0.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = packageInput,
                onValueChange = { packageInput = it },
                label = { Text(stringResource(R.string.settings_autofill_exclude_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = {
                    val trimmed = packageInput.trim()
                    if (trimmed.isNotEmpty()) {
                        onAddExcludedPackage(trimmed)
                        packageInput = ""
                    }
                },
            ) {
                Text(stringResource(R.string.settings_autofill_exclude_add))
            }
        }
        if (excludedPackages.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                excludedPackages.sorted().forEach { pkg ->
                    FilterChip(
                        selected = true,
                        onClick = { onRemoveExcludedPackage(pkg) },
                        label = { Text("$pkg ×") },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsCsvImportRow(
    enabled: Boolean,
    onImportCsv: (CsvImportFormat) -> Unit,
) {
    var selectedFormat by remember { mutableStateOf(CsvImportFormat.Chrome) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_import_csv_title), style = MaterialTheme.typography.titleSmall)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CsvImportFormat.entries.forEach { fmt ->
                FilterChip(
                    selected = selectedFormat == fmt,
                    onClick = { selectedFormat = fmt },
                    label = { Text(csvFormatDisplayName(fmt)) },
                )
            }
        }
        Button(
            enabled = enabled,
            onClick = { onImportCsv(selectedFormat) },
        ) {
            Text(stringResource(R.string.settings_import_csv_action, csvFormatDisplayName(selectedFormat)))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsLosslessImportSection(
    enabled: Boolean,
    onImportBitwardenJson: () -> Unit,
    onImportGoogleAuthenticator: () -> Unit,
    onImportStratumJson: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_lossless_import_title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.settings_lossless_import_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(enabled = enabled, onClick = onImportBitwardenJson) {
                Text(stringResource(R.string.settings_import_bitwarden_json))
            }
            OutlinedButton(enabled = enabled, onClick = onImportGoogleAuthenticator) {
                Text(stringResource(R.string.settings_import_ga_migration))
            }
            OutlinedButton(enabled = enabled, onClick = onImportStratumJson) {
                Text(stringResource(R.string.settings_import_stratum_json))
            }
        }
    }
}

@Composable
internal fun SettingsImportCenterSheet(
    enabled: Boolean,
    onImportCsv: (CsvImportFormat) -> Unit,
    onImportBitwardenJson: () -> Unit,
    onImportOtpauthMigrationUri: (String) -> Unit,
    onImportStratumJson: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showGaUriDialog by remember { mutableStateOf(false) }
    var gaUriText by remember { mutableStateOf("") }

    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsCsvImportRow(enabled = enabled) { fmt ->
                onDismiss()
                onImportCsv(fmt)
            }
            VetraHairlineDivider(startIndent = 0.dp)
            SettingsLosslessImportSection(
                enabled = enabled,
                onImportBitwardenJson = {
                    onDismiss()
                    onImportBitwardenJson()
                },
                onImportGoogleAuthenticator = { showGaUriDialog = true },
                onImportStratumJson = {
                    onDismiss()
                    onImportStratumJson()
                },
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showGaUriDialog) {
        AlertDialog(
            onDismissRequest = { showGaUriDialog = false },
            title = { Text(stringResource(R.string.settings_import_ga_migration)) },
            text = {
                OutlinedTextField(
                    value = gaUriText,
                    onValueChange = { gaUriText = it },
                    placeholder = { Text("otpauth-migration://offline?data=...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = gaUriText.trim().startsWith("otpauth-migration://"),
                    onClick = {
                        val uri = gaUriText.trim()
                        gaUriText = ""
                        showGaUriDialog = false
                        onDismiss()
                        onImportOtpauthMigrationUri(uri)
                    },
                ) {
                    Text(stringResource(R.string.settings_done))
                }
            },
            dismissButton = {
                TextButton(onClick = { showGaUriDialog = false }) {
                    Text(stringResource(R.string.settings_back))
                }
            },
        )
    }
}

@Composable
internal fun SettingsAutoBackupSheet(
    policy: AutoBackupSchedulePolicy,
    enabled: Boolean,
    onPolicyChanged: (AutoBackupSchedulePolicy) -> Unit,
    onRunBackupNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsAutoBackupSection(
                policy = policy,
                enabled = enabled,
                onPolicyChanged = onPolicyChanged,
                onRunBackupNow = onRunBackupNow,
            )
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.settings_done))
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsAutoBackupSection(
    policy: AutoBackupSchedulePolicy,
    enabled: Boolean,
    onPolicyChanged: (AutoBackupSchedulePolicy) -> Unit,
    onRunBackupNow: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_auto_backup_title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.settings_auto_backup_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AutoBackupCadence.entries.forEach { cadence ->
                FilterChip(
                    selected = policy.cadence == cadence,
                    enabled = enabled,
                    onClick = { onPolicyChanged(policy.copy(cadence = cadence).normalized()) },
                    label = { Text(cadenceLabel(cadence)) },
                )
            }
        }
        if (policy.isEnabled) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AutoBackupSchedulePolicy.RETENTION_PRESETS.forEach { keep ->
                    FilterChip(
                        selected = policy.maxRetainedCount == keep,
                        enabled = enabled,
                        onClick = { onPolicyChanged(policy.copy(maxRetainedCount = keep).normalized()) },
                        label = { Text(stringResource(R.string.settings_auto_backup_keep_n, keep)) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.settings_auto_backup_charging_only),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = policy.requireCharging,
                    enabled = enabled,
                    onCheckedChange = { onPolicyChanged(policy.copy(requireCharging = it)) },
                )
            }
        }
        OutlinedButton(enabled = enabled, onClick = onRunBackupNow) {
            Text(stringResource(R.string.settings_auto_backup_run_now))
        }
    }
}

@Composable
private fun cadenceLabel(cadence: AutoBackupCadence): String = when (cadence) {
    AutoBackupCadence.OFF -> stringResource(R.string.settings_auto_backup_off)
    AutoBackupCadence.DAILY -> stringResource(R.string.settings_auto_backup_daily)
    AutoBackupCadence.EVERY_3_DAYS -> stringResource(R.string.settings_auto_backup_3days)
    AutoBackupCadence.WEEKLY -> stringResource(R.string.settings_auto_backup_weekly)
}

@Composable
private fun csvFormatDisplayName(format: CsvImportFormat): String = when (format) {
    CsvImportFormat.Generic -> stringResource(R.string.settings_csv_format_generic)
    CsvImportFormat.Chrome -> "Chrome"
    CsvImportFormat.Bitwarden -> "Bitwarden"
    CsvImportFormat.OnePassword -> "1Password"
    CsvImportFormat.KeePass -> "KeePass"
}
