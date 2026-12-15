package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraCatppuccinFlavor
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraSectionHeader
import dev.tedbin.vetra.core.designsystem.VetraSeedColor
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSettingsActionRow
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.vetraGlassScrollSource
import dev.tedbin.vetra.core.model.CsvImportFormat
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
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
    val solidHighContrastMode: Boolean = false,
    val languageTag: String = "",
    val faviconFetchEnabled: Boolean = false,
    val autofillSubdomainMatch: Boolean = true,
    val autofillAutoCopyTotp: Boolean = true,
    val autofillExcludedPackages: Set<String> = emptySet(),
    val immediateFlushEnabled: Boolean = false,
    val recycleBinRetentionDays: Int = VetraSecurityPreferences.DEFAULT_RECYCLE_BIN_RETENTION_DAYS,
    val autoBackupPolicy: AutoBackupSchedulePolicy = AutoBackupSchedulePolicy(),
    val dockTabIds: List<String> = VetraSecurityPreferences.DEFAULT_DOCK_TAB_IDS,
    val catppuccinFlavor: VetraCatppuccinFlavor? = null,
    val seedColor: VetraSeedColor? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val feedbackNonce: Int = 0,
    val diagnosticSizeBytes: Int = 0,
    val diagnosticPreviewText: String = "",
)

@Immutable
data class SettingsSearchEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val keywords: List<String>,
    val icon: ImageVector = VetraIcons.Settings,
    val onClick: () -> Unit = {},
)

fun filterSettingsSearchEntries(entries: List<SettingsSearchEntry>, query: String): List<SettingsSearchEntry> {
    val needle = query.trim().lowercase()
    if (needle.isEmpty()) return entries
    return entries.filter { item ->
        item.title.lowercase().contains(needle) ||
            item.subtitle.lowercase().contains(needle) ||
            item.keywords.any { it.lowercase().contains(needle) }
    }
}

fun buildHighlightedSettingsText(
    text: String,
    highlightQuery: String,
    highlightBackground: Color,
    highlightTextColor: Color,
): AnnotatedString {
    val needle = highlightQuery.trim()
    if (needle.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        var start = text.indexOf(needle, 0, ignoreCase = true)
        while (start >= 0) {
            addStyle(SpanStyle(background = highlightBackground, color = highlightTextColor, fontWeight = FontWeight.SemiBold), start, start + needle.length)
            start = text.indexOf(needle, start + needle.length, ignoreCase = true)
        }
    }
}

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
    onSolidHighContrastModeChanged: (Boolean) -> Unit = {},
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
    onImportBitwardenJson: () -> Unit = {}, onImportOtpauthMigrationUri: (String) -> Unit = {}, onImportStratumJson: () -> Unit = {},
    onAutoBackupPolicyChanged: (AutoBackupSchedulePolicy) -> Unit = {}, onRunAutoBackupNow: () -> Unit = {},
    onExportStandardKdbx: () -> Unit,
    onSwitchVaultFile: () -> Unit,
    onSelectRecentVault: (String) -> Unit = {},
    onExportDiagnosticLog: () -> Unit = {},
    onClearDiagnosticLog: () -> Unit,
    onOpenAppearanceScreen: (() -> Unit)? = null,
    onOpenDockCustomization: (() -> Unit)? = null,
    onDockTabIdsChanged: (List<String>) -> Unit = {},
    onOpenPermissionDiagnostics: () -> Unit = {},
    onOpenRecycleBin: () -> Unit = {},
    onImmediateFlushChanged: (Boolean) -> Unit = {},
    onRerunOnboarding: () -> Unit = {},
    onRunArgon2Benchmark: (suspend (memoryMiB: Int, parallelism: Int, targetMs: Long) -> Argon2BenchmarkResult)? = null,
    onGenerateXmlV2Keyx: (() -> Unit)? = null,
    onBackClick: (() -> Unit)? = null,
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showDockSheet by remember { mutableStateOf(false) }
    var showAutofillRulesSheet by remember { mutableStateOf(false) }
    var showCsvImportSheet by remember { mutableStateOf(false) }
    var showAutoBackupSheet by remember { mutableStateOf(false) }
    var showDiagnosticsSheet by remember { mutableStateOf(false) }
    var showDiagnosticPreview by remember { mutableStateOf(false) }
    val diagnosticSizeLabel = remember(state.diagnosticSizeBytes) { formatDiagnosticSizeSummary(state.diagnosticSizeBytes) }
    val primaryStorageLabel = stringResource(R.string.settings_saf_primary_storage)
    val downloadsStorageLabel = stringResource(R.string.settings_saf_downloads_storage)
    val readableSafBinding = remember(state.boundSafUriDisplay, primaryStorageLabel, downloadsStorageLabel) {
        formatReadableSafUri(state.boundSafUriDisplay, primaryStorageLabel, downloadsStorageLabel)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clearedMsg = stringResource(R.string.settings_diagnostics_cleared)
    val density = LocalDensity.current
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    val navBarBottom = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val bottomContentClearance = maxOf(LocalVetraBottomDockClearance.current, navBarBottom) + 16.dp
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeightDp = if (measuredTopBarHeightPx > 0) {
        with(density) { measuredTopBarHeightPx.toDp() }
    } else {
        statusBarTop + VetraTopBarTokens.ContentHeight
    }

    LaunchedEffect(state.feedbackNonce, state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank() && state.feedbackNonce > 0) snackbarHostState.showSnackbar(msg)
    }

    val themeModeLabel = stringResource(when (state.themeMode) {
        VetraThemeMode.SYSTEM -> R.string.settings_theme_system
        VetraThemeMode.LIGHT -> R.string.settings_theme_light
        VetraThemeMode.DARK -> R.string.settings_theme_dark
    })
    val paletteLabel = state.catppuccinFlavor?.let {
        when (it) {
            VetraCatppuccinFlavor.LATTE -> "Catppuccin Latte"
            VetraCatppuccinFlavor.FRAPPE -> "Catppuccin Frappé"
            VetraCatppuccinFlavor.MACCHIATO -> "Catppuccin Macchiato"
            VetraCatppuccinFlavor.MOCHA -> "Catppuccin Mocha"
        }
    } ?: stringResource(when (state.colorPalette) {
        VetraColorPalette.DYNAMIC_MONET -> R.string.settings_palette_monet
        VetraColorPalette.VETRA_TEAL -> R.string.settings_palette_teal
        VetraColorPalette.OBSIDIAN_INDIGO -> R.string.settings_palette_indigo
        VetraColorPalette.AMBER_VAULT -> R.string.settings_palette_amber
        VetraColorPalette.ROSE_QUARTZ -> R.string.settings_palette_rose
    })

    val appearanceAction: () -> Unit = { onOpenAppearanceScreen?.invoke() ?: run { showAppearanceSheet = true } }
    val dockAction: () -> Unit = { onOpenDockCustomization?.invoke() ?: run { showDockSheet = true } }
    val searchIndex = listOf(
        SettingsSearchEntry("appearance", stringResource(R.string.settings_appearance_title), stringResource(R.string.settings_appearance_summary, themeModeLabel, paletteLabel), listOf("theme", "appearance", "color", "oled", "catppuccin", "contrast", "solid", "外观", "主题", "配色", "缩放", "触觉", "对比度", "纯色"), VetraIcons.Palette, appearanceAction),
        SettingsSearchEntry("dock", stringResource(R.string.m5_t4_settings_dock_title), stringResource(R.string.m5_t4_settings_dock_desc, state.dockTabIds.size), listOf("dock", "bottom", "navigation", "tabs", "底栏", "导航", "排序"), VetraActionIcons.Tune, dockAction),
        SettingsSearchEntry("autofill", stringResource(R.string.settings_autofill), stringResource(R.string.settings_autofill_desc), listOf("autofill", "自动填充"), VetraActionIcons.Tune, onOpenAutofillSettings),
        SettingsSearchEntry("passkey", stringResource(R.string.settings_passkeys), stringResource(R.string.settings_passkeys_desc), listOf("passkey", "credential", "webauthn", "通行密钥"), VetraIcons.Key, onOpenCredentialProviderSettings),
        SettingsSearchEntry("autofill_rules", stringResource(R.string.settings_autofill_rules_title), stringResource(R.string.settings_autofill_rules_sheet_desc), listOf("subdomain", "totp", "blacklist", "规则", "子域名"), VetraActionIcons.Tune) { showAutofillRulesSheet = true },
        SettingsSearchEntry("permissions", stringResource(R.string.m5_t4_settings_permissions_title), stringResource(R.string.m5_t4_settings_permissions_desc), listOf("permission", "diagnostics", "battery", "nfc", "usb", "saf", "权限", "诊断", "电池", "通知"), VetraIcons.Security, onOpenPermissionDiagnostics),
        SettingsSearchEntry("recycle_bin", stringResource(R.string.m5_t4_settings_recycle_bin_title), stringResource(R.string.m5_t4_settings_recycle_bin_desc, state.recycleBinRetentionDays), listOf("recycle", "trash", "retention", "回收站", "保留"), VetraActionIcons.Delete, onOpenRecycleBin),
        SettingsSearchEntry("immediate_flush", stringResource(R.string.m5_t4_settings_immediate_flush_title), stringResource(R.string.m5_t4_settings_immediate_flush_desc), listOf("flush", "sync", "saf", "跨端", "立即刷盘", "同步"), VetraExtraIcons.FlashOn) { onImmediateFlushChanged(!state.immediateFlushEnabled) },
        SettingsSearchEntry("steam", stringResource(R.string.settings_steam_guard), stringResource(R.string.settings_steam_guard_desc), listOf("steam", "guard", "令牌"), VetraIcons.Authenticator, onOpenSteamGuard),
        SettingsSearchEntry("dedup", stringResource(R.string.settings_dedup), stringResource(R.string.settings_dedup_desc), listOf("dedup", "duplicate", "去重"), VetraActionIcons.Sync, onOpenDedup),
        SettingsSearchEntry("wal", stringResource(R.string.settings_wal_recovery), stringResource(R.string.settings_wal_recovery_desc), listOf("wal", "recovery", "恢复", "灾难"), VetraIcons.Security, onOpenWalRecovery),
        SettingsSearchEntry("export", stringResource(R.string.settings_export_kdbx), stringResource(R.string.settings_export_kdbx_desc), listOf("export", "kdbx", "backup", "导出", "备份"), VetraActionIcons.Upload, onExportStandardKdbx),
        SettingsSearchEntry("switch_vault", stringResource(R.string.settings_switch_vault), stringResource(R.string.settings_switch_vault_desc), listOf("vault", "switch", "切换", "密码库"), VetraIcons.Folder, onSwitchVaultFile),
        SettingsSearchEntry("csv_import", stringResource(R.string.settings_csv_import_title), stringResource(R.string.settings_lossless_import_desc), listOf("csv", "json", "bitwarden", "stratum", "otpauth", "import", "导入"), VetraActionIcons.Upload) { if (!state.isReadOnlyLegacyKdbx3 && !state.isBusy) showCsvImportSheet = true },
        SettingsSearchEntry("auto_backup", stringResource(R.string.settings_auto_backup_title), stringResource(R.string.settings_auto_backup_desc), listOf("backup", "schedule", "auto", "定时", "自动备份", "滚存"), VetraIcons.Security) { showAutoBackupSheet = true },
        SettingsSearchEntry("onboarding", stringResource(R.string.m5_t4_settings_rerun_onboarding_title), stringResource(R.string.m5_t4_settings_rerun_onboarding_desc), listOf("onboarding", "wizard", "preset", "向导", "初始化", "预设"), VetraExtraIcons.AutoAwesome, onRerunOnboarding),
        SettingsSearchEntry("diagnostics", stringResource(R.string.settings_diagnostics_title, diagnosticSizeLabel), stringResource(R.string.settings_about_line), listOf("log", "bug", "diagnostic", "日志", "诊断"), VetraActionIcons.BugReport) { showDiagnosticsSheet = true },
    )
    val filteredSearch = remember(searchIndex, searchQuery) { filterSettingsSearchEntries(searchIndex, searchQuery) }

    SettingsVaultSwitchOverlayHost(
        isSwitchingVault = state.isSwitchingVault,
        targetVaultName = state.switchingTargetVaultName,
        modifier = modifier.fillMaxSize(),
    ) {
        val scrollState = rememberScrollState()
        Box(modifier = Modifier.fillMaxSize()) {
            // Scrollable body is the SOLE Haze sampling source; glass top bar sits as an overlay above.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassScrollSource(glassState)
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
            ) {
                Spacer(modifier = Modifier.height(topBarHeightDp + 4.dp))
                if (searchQuery.isNotBlank()) {
                    SettingsSearchResultsSection(results = filteredSearch, highlightQuery = searchQuery)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        VetraSectionHeader(stringResource(R.string.settings_section_appearance))
                        Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                            VetraSegmentedCard(index = 0, count = 2, onClick = appearanceAction) {
                                VetraSettingsActionRow(VetraIcons.Palette, stringResource(R.string.settings_appearance_title), stringResource(R.string.settings_appearance_summary, themeModeLabel, paletteLabel))
                            }
                            VetraSegmentedCard(index = 1, count = 2, onClick = dockAction) {
                                VetraSettingsActionRow(VetraActionIcons.Tune, stringResource(R.string.m5_t4_settings_dock_title), stringResource(R.string.m5_t4_settings_dock_desc, state.dockTabIds.size))
                            }
                        }
                    }

                    SettingsSecuritySection(state, onEnrollBiometric, onDisableBiometric, onRekeyMasterPassword, onScreenCaptureProtectionChanged, onPickRekeyKeyfile, onClearRekeyKeyfile, onClipboardDelayChanged, onAutoLockTimeoutChanged, onRunArgon2Benchmark, onGenerateXmlV2Keyx)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        VetraSectionHeader(stringResource(R.string.settings_section_system))
                        Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                            VetraSegmentedCard(0, 4, onClick = onOpenAutofillSettings) { VetraSettingsActionRow(VetraActionIcons.Tune, stringResource(R.string.settings_autofill), stringResource(R.string.settings_autofill_desc)) }
                            VetraSegmentedCard(1, 4, onClick = onOpenCredentialProviderSettings) { VetraSettingsActionRow(VetraIcons.Key, stringResource(R.string.settings_passkeys), stringResource(R.string.settings_passkeys_desc)) }
                            VetraSegmentedCard(2, 4, onClick = { showAutofillRulesSheet = true }) { VetraSettingsActionRow(VetraActionIcons.Tune, stringResource(R.string.settings_autofill_rules_title), stringResource(R.string.settings_autofill_rules_sheet_desc)) }
                            VetraSegmentedCard(3, 4, onClick = onOpenPermissionDiagnostics) { VetraSettingsActionRow(VetraIcons.Security, stringResource(R.string.m5_t4_settings_permissions_title), stringResource(R.string.m5_t4_settings_permissions_desc)) }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        VetraSectionHeader(stringResource(R.string.settings_section_vault))
                        if (state.recentVaults.isNotEmpty()) {
                            SettingsRecentVaultsCard(
                                activeVaultId = state.activeVaultId,
                                recentVaults = state.recentVaults,
                                isSwitchingVault = state.isSwitchingVault,
                                onSelectRecentVault = onSelectRecentVault,
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                            VetraSegmentedCard(0, 10) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    VetraIconBadge(icon = VetraIcons.Vault)
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(state.activeVaultName, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = readableSafBinding?.let { stringResource(R.string.settings_saf_binding, it) } ?: stringResource(R.string.settings_local_storage),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            VetraSegmentedCard(1, 10, onClick = onOpenRecycleBin) { VetraSettingsActionRow(VetraActionIcons.Delete, stringResource(R.string.m5_t4_settings_recycle_bin_title), stringResource(R.string.m5_t4_settings_recycle_bin_desc, state.recycleBinRetentionDays)) }
                            VetraSegmentedCard(2, 10) {
                                VetraSettingsActionRow(VetraExtraIcons.FlashOn, stringResource(R.string.m5_t4_settings_immediate_flush_title), stringResource(R.string.m5_t4_settings_immediate_flush_desc), trailing = { Switch(checked = state.immediateFlushEnabled, onCheckedChange = onImmediateFlushChanged) })
                            }
                            VetraSegmentedCard(3, 10, onClick = onOpenSteamGuard) { VetraSettingsActionRow(VetraIcons.Authenticator, stringResource(R.string.settings_steam_guard), stringResource(R.string.settings_steam_guard_desc)) }
                            VetraSegmentedCard(4, 10, onClick = onOpenDedup) { VetraSettingsActionRow(VetraActionIcons.Sync, stringResource(R.string.settings_dedup), stringResource(R.string.settings_dedup_desc)) }
                            VetraSegmentedCard(5, 10, onClick = onOpenWalRecovery) { VetraSettingsActionRow(VetraIcons.Security, stringResource(R.string.settings_wal_recovery), stringResource(R.string.settings_wal_recovery_desc)) }
                            VetraSegmentedCard(6, 10, onClick = onExportStandardKdbx) { VetraSettingsActionRow(VetraActionIcons.Upload, stringResource(R.string.settings_export_kdbx), stringResource(R.string.settings_export_kdbx_desc)) }
                            VetraSegmentedCard(7, 10, onClick = onSwitchVaultFile) { VetraSettingsActionRow(VetraIcons.Folder, stringResource(R.string.settings_switch_vault), stringResource(R.string.settings_switch_vault_desc)) }
                            VetraSegmentedCard(8, 10, onClick = if (!state.isReadOnlyLegacyKdbx3 && !state.isBusy) ({ showCsvImportSheet = true }) else null) {
                                VetraSettingsActionRow(VetraActionIcons.Upload, stringResource(R.string.settings_csv_import_title), stringResource(R.string.settings_csv_import_sheet_desc))
                            }
                            VetraSegmentedCard(9, 10, onClick = { showAutoBackupSheet = true }) { VetraSettingsActionRow(VetraIcons.Security, stringResource(R.string.settings_auto_backup_title), stringResource(R.string.settings_auto_backup_desc)) }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        VetraSectionHeader(stringResource(R.string.settings_section_diagnostics))
                        Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                            VetraSegmentedCard(0, 2, onClick = { showDiagnosticsSheet = true }) { VetraSettingsActionRow(VetraActionIcons.BugReport, stringResource(R.string.settings_diagnostics_title, diagnosticSizeLabel), stringResource(R.string.settings_about_line)) }
                            VetraSegmentedCard(1, 2, onClick = onRerunOnboarding) { VetraSettingsActionRow(VetraExtraIcons.AutoAwesome, stringResource(R.string.m5_t4_settings_rerun_onboarding_title), stringResource(R.string.m5_t4_settings_rerun_onboarding_desc)) }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(bottomContentClearance))
            }

            VetraSearchableGlassTopBar(
                glassState = glassState,
                title = stringResource(R.string.settings_title),
                searchQuery = searchQuery,
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                onSearchQueryChange = { searchQuery = it },
                searchPlaceholder = stringResource(R.string.m5_t4_settings_search_hint),
                searchContentDescription = stringResource(R.string.settings_search_action),
                clearSearchContentDescription = stringResource(R.string.m5_t4_settings_search_clear),
                scrolled = scrollState.value > 0,
                navigationIcon = onBackClick?.let { back ->
                    { IconButton(onClick = back) { Icon(VetraIcons.Back, stringResource(R.string.settings_back), modifier = Modifier.size(20.dp)) } }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { measuredTopBarHeightPx = it.height },
            )

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomContentClearance, start = 16.dp, end = 16.dp),
            )
        }
    }

    if (showAppearanceSheet) {
        AppearanceSettingsSheet(themeMode = state.themeMode, amoledBlack = state.amoledBlack, colorPalette = state.colorPalette, glassEffectEnabled = state.glassEffectEnabled, solidHighContrastMode = state.solidHighContrastMode, languageTag = state.languageTag, faviconFetchEnabled = state.faviconFetchEnabled, onThemeModeChanged = onThemeModeChanged, onAmoledBlackChanged = onAmoledBlackChanged, onColorPaletteChanged = onColorPaletteChanged, onGlassEffectChanged = onGlassEffectChanged, onSolidHighContrastModeChanged = onSolidHighContrastModeChanged, onLanguageTagChanged = onLanguageTagChanged, onFaviconFetchChanged = onFaviconFetchChanged, onDismiss = { showAppearanceSheet = false })
    }
    if (showDockSheet) {
        DockCustomizationSheet(state.dockTabIds, onDockTabIdsChanged) { showDockSheet = false }
    }
    if (showAutofillRulesSheet) {
        VetraSheet(onDismissRequest = { showAutofillRulesSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsAutofillRulesCard(state.autofillSubdomainMatch, state.autofillAutoCopyTotp, state.autofillExcludedPackages, onAutofillSubdomainMatchChanged, onAutofillAutoCopyTotpChanged, onAddExcludedAutofillPackage, onRemoveExcludedAutofillPackage)
                Button(onClick = { showAutofillRulesSheet = false }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_done)) }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
    if (showCsvImportSheet) {
        SettingsImportCenterSheet(!state.isReadOnlyLegacyKdbx3 && !state.isBusy, onImportCsv, onImportBitwardenJson, onImportOtpauthMigrationUri, onImportStratumJson) { showCsvImportSheet = false }
    }
    if (showAutoBackupSheet) {
        SettingsAutoBackupSheet(state.autoBackupPolicy, !state.isBusy, onAutoBackupPolicyChanged, onRunAutoBackupNow) { showAutoBackupSheet = false }
    }
    if (showDiagnosticsSheet) {
        VetraSheet(onDismissRequest = { showDiagnosticsSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_diagnostics_title, diagnosticSizeLabel), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showDiagnosticPreview = !showDiagnosticPreview }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(if (showDiagnosticPreview) R.string.settings_hide_preview else R.string.settings_preview_log), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(onClick = onExportDiagnosticLog, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_export_diagnostics), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(onClick = { onClearDiagnosticLog(); scope.launch { snackbarHostState.showSnackbar(clearedMsg) } }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_clear), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (showDiagnosticPreview) {
                    Text(state.diagnosticPreviewText.ifBlank { stringResource(R.string.settings_diagnostics_empty) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun SettingsSearchResultsSection(results: List<SettingsSearchEntry>, highlightQuery: String) {
    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
    if (results.isEmpty()) {
        VetraSegmentedCard(index = 0, count = 1) {
            Text(stringResource(R.string.m5_t4_settings_search_empty, highlightQuery.trim()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
        results.forEachIndexed { idx, item ->
            VetraSegmentedCard(index = idx, count = results.size, onClick = item.onClick) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    VetraIconBadge(icon = item.icon)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(buildHighlightedSettingsText(item.title, highlightQuery, highlightBg, highlightFg), style = MaterialTheme.typography.titleSmall)
                        Text(buildHighlightedSettingsText(item.subtitle, highlightQuery, highlightBg, highlightFg), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(VetraIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
