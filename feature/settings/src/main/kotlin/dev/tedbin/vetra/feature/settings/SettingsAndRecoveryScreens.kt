package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.model.CsvImportFormat
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.HardwareKeystoreTier

@Immutable
data class SettingsUiState(
    val hardwareKeystoreTier: HardwareKeystoreTier = HardwareKeystoreTier.UNAVAILABLE,
    val hasBiometricEnrolled: Boolean = false,
    val isReadOnlyLegacyKdbx3: Boolean = false,
    val isScreenRecordingActive: Boolean = false,
    val clipboardClearDelaySec: Int = 30,
    val autoLockBackgroundTimeoutSec: Int = 0,
    val activeVaultName: String = "Default Vault",
    val boundSafUriDisplay: String? = null,
    val selectedRekeyKeyfileName: String? = null,
    val themeMode: VetraThemeMode = VetraThemeMode.SYSTEM,
    val amoledBlack: Boolean = false,
    val colorPalette: VetraColorPalette = VetraColorPalette.DYNAMIC_MONET,
    val glassEffectEnabled: Boolean = true,
    val languageTag: String = "",
    val faviconFetchEnabled: Boolean = false,
    val autofillSubdomainMatch: Boolean = true,
    val autofillAutoCopyTotp: Boolean = true,
    val autofillExcludedPackages: Set<String> = emptySet(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val diagnosticSizeBytes: Int = 0,
    val diagnosticPreviewText: String = "",
)

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onEnrollBiometric: () -> Unit,
    onDisableBiometric: () -> Unit,
    onRekeyMasterPassword: (newPasswordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
    onPickRekeyKeyfile: () -> Unit = {},
    onClearRekeyKeyfile: () -> Unit = {},
    onClipboardDelayChanged: (Int) -> Unit,
    onAutoLockTimeoutChanged: (Int) -> Unit,
    onThemeModeChanged: (VetraThemeMode) -> Unit = {},
    onAmoledBlackChanged: (Boolean) -> Unit = {},
    onColorPaletteChanged: (VetraColorPalette) -> Unit = {},
    onGlassEffectChanged: (Boolean) -> Unit = {},
    onLanguageTagChanged: (String) -> Unit = {},
    onFaviconFetchChanged: (Boolean) -> Unit = {},
    onAutofillSubdomainMatchChanged: (Boolean) -> Unit = {},
    onAutofillAutoCopyTotpChanged: (Boolean) -> Unit = {},
    onAddExcludedAutofillPackage: (String) -> Unit = {},
    onRemoveExcludedAutofillPackage: (String) -> Unit = {},
    onOpenAutofillSettings: () -> Unit,
    onOpenCredentialProviderSettings: () -> Unit,
    onOpenSteamGuard: () -> Unit,
    onOpenDedup: () -> Unit,
    onOpenWalRecovery: () -> Unit,
    onImportCsv: (CsvImportFormat) -> Unit = {},
    onExportStandardKdbx: () -> Unit,
    onSwitchVaultFile: () -> Unit,
    onExportDiagnosticLog: () -> Unit = {},
    onClearDiagnosticLog: () -> Unit,
    onBackClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }

    val themeModeLabel = stringResource(
        when (state.themeMode) {
            VetraThemeMode.SYSTEM -> R.string.settings_theme_system
            VetraThemeMode.LIGHT -> R.string.settings_theme_light
            VetraThemeMode.DARK -> R.string.settings_theme_dark
        },
    )
    val paletteLabel = stringResource(
        when (state.colorPalette) {
            VetraColorPalette.DYNAMIC_MONET -> R.string.settings_palette_monet
            VetraColorPalette.VETRA_TEAL -> R.string.settings_palette_teal
            VetraColorPalette.OBSIDIAN_INDIGO -> R.string.settings_palette_indigo
            VetraColorPalette.AMBER_VAULT -> R.string.settings_palette_amber
            VetraColorPalette.ROSE_QUARTZ -> R.string.settings_palette_rose
        },
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (onBackClick != null) {
                OutlinedButton(onClick = onBackClick) {
                    Icon(VetraIcons.Back, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
        }

        state.statusMessage?.let { msg ->
            Text(text = msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
        state.errorMessage?.let { err ->
            Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        SettingsSectionHeader(stringResource(R.string.settings_section_appearance))
        SettingsSegmentedCard(index = 0, count = 1, onClick = { showAppearanceSheet = true }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(VetraIcons.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(stringResource(R.string.settings_appearance_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(R.string.settings_appearance_summary, themeModeLabel, paletteLabel),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(VetraIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        SettingsSecuritySection(
            state = state,
            onEnrollBiometric = onEnrollBiometric,
            onDisableBiometric = onDisableBiometric,
            onRekeyMasterPassword = onRekeyMasterPassword,
            onPickRekeyKeyfile = onPickRekeyKeyfile,
            onClearRekeyKeyfile = onClearRekeyKeyfile,
            onClipboardDelayChanged = onClipboardDelayChanged,
            onAutoLockTimeoutChanged = onAutoLockTimeoutChanged,
        )

        SettingsSectionHeader(stringResource(R.string.settings_section_system))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SettingsSegmentedCard(index = 0, count = 3) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = onOpenAutofillSettings) { Text(stringResource(R.string.settings_autofill)) }
                    OutlinedButton(onClick = onOpenCredentialProviderSettings) { Text(stringResource(R.string.settings_passkeys)) }
                }
            }
            SettingsSegmentedCard(index = 1, count = 3) {
                SettingsAutofillRulesCard(
                    subdomainMatch = state.autofillSubdomainMatch,
                    autoCopyTotp = state.autofillAutoCopyTotp,
                    excludedPackages = state.autofillExcludedPackages,
                    onSubdomainMatchChanged = onAutofillSubdomainMatchChanged,
                    onAutoCopyTotpChanged = onAutofillAutoCopyTotpChanged,
                    onAddExcludedPackage = onAddExcludedAutofillPackage,
                    onRemoveExcludedPackage = onRemoveExcludedAutofillPackage,
                )
            }
            SettingsSegmentedCard(index = 2, count = 3) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.settings_section_vault), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = state.boundSafUriDisplay?.let {
                            stringResource(R.string.settings_saf_binding, it)
                        } ?: stringResource(R.string.settings_local_storage),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(onClick = onOpenSteamGuard) { Text(stringResource(R.string.settings_steam_guard)) }
                        Button(onClick = onOpenDedup) { Text(stringResource(R.string.settings_dedup)) }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = onOpenWalRecovery) { Text(stringResource(R.string.settings_wal_recovery)) }
                        OutlinedButton(onClick = onExportStandardKdbx) { Text(stringResource(R.string.settings_export_kdbx)) }
                    }
                    OutlinedButton(onClick = onSwitchVaultFile) { Text(stringResource(R.string.settings_switch_vault)) }
                    HorizontalDivider()
                    SettingsCsvImportRow(
                        enabled = !state.isReadOnlyLegacyKdbx3 && !state.isBusy,
                        onImportCsv = onImportCsv,
                    )
                }
            }
        }

        SettingsSectionHeader(stringResource(R.string.settings_section_diagnostics))
        SettingsSegmentedCard(index = 0, count = 1) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_diagnostics_title, state.diagnosticSizeBytes),
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = { showDiagnostics = !showDiagnostics }) {
                        Text(
                            stringResource(
                                if (showDiagnostics) R.string.settings_hide_preview else R.string.settings_preview_log,
                            ),
                        )
                    }
                    OutlinedButton(onClick = onExportDiagnosticLog) {
                        Text(stringResource(R.string.settings_export_diagnostics))
                    }
                    OutlinedButton(onClick = onClearDiagnosticLog) { Text(stringResource(R.string.settings_clear)) }
                }
                if (showDiagnostics) {
                    Text(
                        text = state.diagnosticPreviewText.ifBlank { stringResource(R.string.settings_diagnostics_empty) },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                HorizontalDivider()
                Text(
                    text = stringResource(R.string.settings_about_line),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(84.dp))
    }

    if (showAppearanceSheet) {
        AppearanceSettingsSheet(
            themeMode = state.themeMode,
            amoledBlack = state.amoledBlack,
            colorPalette = state.colorPalette,
            glassEffectEnabled = state.glassEffectEnabled,
            languageTag = state.languageTag,
            faviconFetchEnabled = state.faviconFetchEnabled,
            onThemeModeChanged = onThemeModeChanged,
            onAmoledBlackChanged = onAmoledBlackChanged,
            onColorPaletteChanged = onColorPaletteChanged,
            onGlassEffectChanged = onGlassEffectChanged,
            onLanguageTagChanged = onLanguageTagChanged,
            onFaviconFetchChanged = onFaviconFetchChanged,
            onDismiss = { showAppearanceSheet = false },
        )
    }
}
