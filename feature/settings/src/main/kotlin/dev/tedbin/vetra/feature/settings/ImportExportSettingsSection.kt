package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.model.CsvImportFormat

/**
 * Modular System Integration (Autofill rules), CSV Migration Import, and Diagnostics Export
 * sections for [SettingsScreen], keeping each settings UI file concise and well below 450 lines.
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

@Composable
private fun csvFormatDisplayName(format: CsvImportFormat): String = when (format) {
    CsvImportFormat.Generic -> stringResource(R.string.settings_csv_format_generic)
    CsvImportFormat.Chrome -> "Chrome"
    CsvImportFormat.Bitwarden -> "Bitwarden"
    CsvImportFormat.OnePassword -> "1Password"
    CsvImportFormat.KeePass -> "KeePass"
}
