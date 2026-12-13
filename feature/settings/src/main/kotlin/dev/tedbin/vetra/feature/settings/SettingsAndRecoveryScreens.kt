package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSectionHeader
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSettingsActionRow
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.model.CsvImportFormat
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import kotlinx.coroutines.launch

@Immutable
data class SettingsUiState(
    val hardwareKeystoreTier: HardwareKeystoreTier = HardwareKeystoreTier.UNAVAILABLE,
    val biometricHardwareAvailable: Boolean = true,
    val biometricSystemEnrolled: Boolean = true,
    val hasBiometricEnrolled: Boolean = false,
    val isReadOnlyLegacyKdbx3: Boolean = false,
    val screenCaptureProtectionEnabled: Boolean = true,
    val isScreenRecordingActive: Boolean = false,
    val clipboardClearDelaySec: Int = 30,
    val autoLockBackgroundTimeoutSec: Int = 0,
    val activeVaultId: String? = null,
    val activeVaultName: String = "Default Vault",
    val boundSafUriDisplay: String? = null,
    val recentVaults: List<SettingsRecentVaultItem> = emptyList(),
    val isSwitchingVault: Boolean = false,
    val switchingTargetVaultName: String? = null,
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
    val feedbackNonce: Int = 0,
    val diagnosticSizeBytes: Int = 0,
    val diagnosticPreviewText: String = "",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onEnrollBiometric: () -> Unit,
    onDisableBiometric: () -> Unit,
    onRekeyMasterPassword: (newPasswordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
    onScreenCaptureProtectionChanged: (Boolean) -> Unit = {},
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
    onSelectRecentVault: (String) -> Unit = {},
    onExportDiagnosticLog: () -> Unit = {},
    onClearDiagnosticLog: () -> Unit,
    onBackClick: (() -> Unit)? = null,
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
) {
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showAutofillRulesSheet by remember { mutableStateOf(false) }
    var showCsvImportSheet by remember { mutableStateOf(false) }
    var showDiagnosticsSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clearedMsg = stringResource(R.string.settings_diagnostics_cleared)

    LaunchedEffect(state.feedbackNonce, state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank() && state.feedbackNonce > 0) snackbarHostState.showSnackbar(msg)
    }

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

    SettingsVaultSwitchOverlayHost(
        isSwitchingVault = state.isSwitchingVault,
        targetVaultName = state.switchingTargetVaultName,
        modifier = modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VetraSimpleGlassTopBar(
                    glassState = glassState,
                    title = stringResource(R.string.settings_title),
                    navigationIcon = onBackClick?.let { back ->
                        {
                            IconButton(onClick = back) {
                                Icon(
                                    imageVector = VetraIcons.Back,
                                    contentDescription = stringResource(R.string.settings_back),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    },
                )

                VetraSectionHeader(stringResource(R.string.settings_section_appearance))
                VetraSegmentedCard(index = 0, count = 1, onClick = { showAppearanceSheet = true }) {
                    VetraSettingsActionRow(
                        icon = VetraIcons.Palette,
                        title = stringResource(R.string.settings_appearance_title),
                        subtitle = stringResource(R.string.settings_appearance_summary, themeModeLabel, paletteLabel),
                    )
                }

                SettingsSecuritySection(
                    state = state,
                    onEnrollBiometric = onEnrollBiometric,
                    onDisableBiometric = onDisableBiometric,
                    onRekeyMasterPassword = onRekeyMasterPassword,
                    onScreenCaptureProtectionChanged = onScreenCaptureProtectionChanged,
                    onPickRekeyKeyfile = onPickRekeyKeyfile,
                    onClearRekeyKeyfile = onClearRekeyKeyfile,
                    onClipboardDelayChanged = onClipboardDelayChanged,
                    onAutoLockTimeoutChanged = onAutoLockTimeoutChanged,
                )

                VetraSectionHeader(stringResource(R.string.settings_section_system))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    VetraSegmentedCard(index = 0, count = 3, onClick = onOpenAutofillSettings) {
                        VetraSettingsActionRow(
                            icon = VetraActionIcons.Tune,
                            title = stringResource(R.string.settings_autofill),
                            subtitle = stringResource(R.string.settings_autofill_desc),
                        )
                    }
                    VetraSegmentedCard(index = 1, count = 3, onClick = onOpenCredentialProviderSettings) {
                        VetraSettingsActionRow(
                            icon = VetraIcons.Key,
                            title = stringResource(R.string.settings_passkeys),
                            subtitle = stringResource(R.string.settings_passkeys_desc),
                        )
                    }
                    VetraSegmentedCard(index = 2, count = 3, onClick = { showAutofillRulesSheet = true }) {
                        VetraSettingsActionRow(
                            icon = VetraActionIcons.Tune,
                            title = stringResource(R.string.settings_autofill_rules_title),
                            subtitle = stringResource(R.string.settings_autofill_rules_sheet_desc),
                        )
                    }
                }

                VetraSectionHeader(stringResource(R.string.settings_section_vault))
                if (state.recentVaults.isNotEmpty()) {
                    SettingsRecentVaultsCard(
                        activeVaultId = state.activeVaultId,
                        recentVaults = state.recentVaults,
                        isSwitchingVault = state.isSwitchingVault,
                        onSelectRecentVault = onSelectRecentVault,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    VetraSegmentedCard(index = 0, count = 7) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            VetraIconBadge(icon = VetraIcons.Vault)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(text = state.activeVaultName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = state.boundSafUriDisplay?.let {
                                        stringResource(R.string.settings_saf_binding, it)
                                    } ?: stringResource(R.string.settings_local_storage),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    VetraSegmentedCard(index = 1, count = 7, onClick = onOpenSteamGuard) {
                        VetraSettingsActionRow(
                            icon = VetraIcons.Authenticator,
                            title = stringResource(R.string.settings_steam_guard),
                            subtitle = stringResource(R.string.settings_steam_guard_desc),
                        )
                    }
                    VetraSegmentedCard(index = 2, count = 7, onClick = onOpenDedup) {
                        VetraSettingsActionRow(
                            icon = VetraActionIcons.Sync,
                            title = stringResource(R.string.settings_dedup),
                            subtitle = stringResource(R.string.settings_dedup_desc),
                        )
                    }
                    VetraSegmentedCard(index = 3, count = 7, onClick = onOpenWalRecovery) {
                        VetraSettingsActionRow(
                            icon = VetraIcons.Security,
                            title = stringResource(R.string.settings_wal_recovery),
                            subtitle = stringResource(R.string.settings_wal_recovery_desc),
                        )
                    }
                    VetraSegmentedCard(index = 4, count = 7, onClick = onExportStandardKdbx) {
                        VetraSettingsActionRow(
                            icon = VetraActionIcons.Upload,
                            title = stringResource(R.string.settings_export_kdbx),
                            subtitle = stringResource(R.string.settings_export_kdbx_desc),
                        )
                    }
                    VetraSegmentedCard(index = 5, count = 7, onClick = onSwitchVaultFile) {
                        VetraSettingsActionRow(
                            icon = VetraIcons.Folder,
                            title = stringResource(R.string.settings_switch_vault),
                            subtitle = stringResource(R.string.settings_switch_vault_desc),
                        )
                    }
                    VetraSegmentedCard(
                        index = 6,
                        count = 7,
                        onClick = if (!state.isReadOnlyLegacyKdbx3 && !state.isBusy) ({ showCsvImportSheet = true }) else null,
                    ) {
                        VetraSettingsActionRow(
                            icon = VetraActionIcons.Upload,
                            title = stringResource(R.string.settings_csv_import_title),
                            subtitle = stringResource(R.string.settings_csv_import_sheet_desc),
                        )
                    }
                }

                VetraSectionHeader(stringResource(R.string.settings_section_diagnostics))
                VetraSegmentedCard(index = 0, count = 1, onClick = { showDiagnosticsSheet = true }) {
                    VetraSettingsActionRow(
                        icon = VetraActionIcons.BugReport,
                        title = stringResource(R.string.settings_diagnostics_title, state.diagnosticSizeBytes),
                        subtitle = stringResource(R.string.settings_about_line),
                    )
                }

                Spacer(modifier = Modifier.navigationBarsPadding().height(104.dp))
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp, start = 16.dp, end = 16.dp),
            )
        }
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

    if (showAutofillRulesSheet) {
        VetraSheet(onDismissRequest = { showAutofillRulesSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsAutofillRulesCard(
                    subdomainMatch = state.autofillSubdomainMatch,
                    autoCopyTotp = state.autofillAutoCopyTotp,
                    excludedPackages = state.autofillExcludedPackages,
                    onSubdomainMatchChanged = onAutofillSubdomainMatchChanged,
                    onAutoCopyTotpChanged = onAutofillAutoCopyTotpChanged,
                    onAddExcludedPackage = onAddExcludedAutofillPackage,
                    onRemoveExcludedPackage = onRemoveExcludedAutofillPackage,
                )
                Button(onClick = { showAutofillRulesSheet = false }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_done))
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (showCsvImportSheet) {
        VetraSheet(onDismissRequest = { showCsvImportSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsCsvImportRow(
                    enabled = !state.isReadOnlyLegacyKdbx3 && !state.isBusy,
                    onImportCsv = { fmt -> showCsvImportSheet = false; onImportCsv(fmt) },
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (showDiagnosticsSheet) {
        VetraSheet(onDismissRequest = { showDiagnosticsSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_diagnostics_title, state.diagnosticSizeBytes),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = onExportDiagnosticLog) { Text(stringResource(R.string.settings_export_diagnostics)) }
                    OutlinedButton(
                        onClick = { onClearDiagnosticLog(); scope.launch { snackbarHostState.showSnackbar(clearedMsg) } },
                    ) { Text(stringResource(R.string.settings_clear)) }
                }
                Text(
                    text = state.diagnosticPreviewText.ifBlank { stringResource(R.string.settings_diagnostics_empty) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}
