package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import dev.tedbin.vetra.core.designsystem.VetraGroupedSection
import dev.tedbin.vetra.core.designsystem.VetraHairlineDivider
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraSeedColor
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
    onImportBitwardenJson: () -> Unit = {},
    onImportOtpauthMigrationUri: (String) -> Unit = {},
    onImportStratumJson: () -> Unit = {},
    onAutoBackupPolicyChanged: (AutoBackupSchedulePolicy) -> Unit = {},
    onRunAutoBackupNow: () -> Unit = {},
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
    onOpenSecurityCenter: (() -> Unit)? = null,
    onOpenHardwareKeys: (() -> Unit)? = null,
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

    val themeModeLabel = stringResource(
        when (state.themeMode) {
            VetraThemeMode.SYSTEM -> R.string.settings_theme_system
            VetraThemeMode.LIGHT -> R.string.settings_theme_light
            VetraThemeMode.DARK -> R.string.settings_theme_dark
        },
    )
    val paletteLabel = state.catppuccinFlavor?.let {
        when (it) {
            VetraCatppuccinFlavor.LATTE -> "Catppuccin Latte"
            VetraCatppuccinFlavor.FRAPPE -> "Catppuccin Frappé"
            VetraCatppuccinFlavor.MACCHIATO -> "Catppuccin Macchiato"
            VetraCatppuccinFlavor.MOCHA -> "Catppuccin Mocha"
        }
    } ?: stringResource(
        when (state.colorPalette) {
            VetraColorPalette.DYNAMIC_MONET -> R.string.settings_palette_monet
            VetraColorPalette.VETRA_TEAL -> R.string.settings_palette_teal
            VetraColorPalette.OBSIDIAN_INDIGO -> R.string.settings_palette_indigo
            VetraColorPalette.AMBER_VAULT -> R.string.settings_palette_amber
            VetraColorPalette.ROSE_QUARTZ -> R.string.settings_palette_rose
        },
    )

    val appearanceAction: () -> Unit = { onOpenAppearanceScreen?.invoke() ?: run { showAppearanceSheet = true } }
    val dockAction: () -> Unit = { onOpenDockCustomization?.invoke() ?: run { showDockSheet = true } }
    val searchIndex = buildList {
        add(SettingsSearchEntry("appearance", stringResource(R.string.settings_appearance_title), stringResource(R.string.settings_appearance_summary, themeModeLabel, paletteLabel), listOf("theme", "appearance", "color", "oled", "catppuccin", "contrast", "solid", "外观", "主题", "配色", "缩放", "触觉", "对比度", "纯色"), VetraIcons.Palette, appearanceAction))
        add(SettingsSearchEntry("dock", stringResource(R.string.m5_t4_settings_dock_title), stringResource(R.string.m5_t4_settings_dock_desc, state.dockTabIds.size), listOf("dock", "bottom", "navigation", "tabs", "底栏", "导航", "排序"), VetraActionIcons.Tune, dockAction))
        if (onOpenSecurityCenter != null) {
            add(SettingsSearchEntry("security_center", stringResource(R.string.m5_t4_dock_mod_tools), stringResource(R.string.m5_t4_dock_mod_tools_desc), listOf("security", "center", "audit", "watchtower", "安全中心", "体检"), VetraIcons.Security, onOpenSecurityCenter))
        }
        add(SettingsSearchEntry("dedup", stringResource(R.string.settings_dedup), stringResource(R.string.settings_dedup_desc), listOf("dedup", "duplicate", "去重"), VetraActionIcons.Sync, onOpenDedup))
        add(SettingsSearchEntry("recycle_bin", stringResource(R.string.m5_t4_settings_recycle_bin_title), stringResource(R.string.m5_t4_settings_recycle_bin_desc, state.recycleBinRetentionDays), listOf("recycle", "trash", "retention", "回收站", "保留"), VetraActionIcons.Delete, onOpenRecycleBin))
        if (onOpenHardwareKeys != null) {
            add(SettingsSearchEntry("hardware_keys", stringResource(R.string.settings_hardware_keys), stringResource(R.string.settings_passkeys_desc), listOf("hardware", "yubikey", "fido", "nfc", "usb", "硬件密钥"), VetraIcons.Key, onOpenHardwareKeys))
        }
        add(SettingsSearchEntry("permissions", stringResource(R.string.m5_t4_settings_permissions_title), stringResource(R.string.m5_t4_settings_permissions_desc), listOf("permission", "diagnostics", "battery", "nfc", "usb", "saf", "权限", "诊断", "电池", "通知"), VetraIcons.Security, onOpenPermissionDiagnostics))
        add(SettingsSearchEntry("autofill", stringResource(R.string.settings_autofill), stringResource(R.string.settings_autofill_desc), listOf("autofill", "自动填充"), VetraActionIcons.Tune, onOpenAutofillSettings))
        add(SettingsSearchEntry("passkey", stringResource(R.string.settings_passkeys), stringResource(R.string.settings_passkeys_desc), listOf("passkey", "credential", "webauthn", "通行密钥"), VetraIcons.Key, onOpenCredentialProviderSettings))
        add(SettingsSearchEntry("autofill_rules", stringResource(R.string.settings_autofill_rules_title), stringResource(R.string.settings_autofill_rules_sheet_desc), listOf("subdomain", "totp", "blacklist", "规则", "子域名"), VetraActionIcons.Tune) { showAutofillRulesSheet = true })
        add(SettingsSearchEntry("immediate_flush", stringResource(R.string.m5_t4_settings_immediate_flush_title), stringResource(R.string.m5_t4_settings_immediate_flush_desc), listOf("flush", "sync", "saf", "跨端", "立即刷盘", "同步"), VetraExtraIcons.FlashOn) { onImmediateFlushChanged(!state.immediateFlushEnabled) })
        add(SettingsSearchEntry("steam", stringResource(R.string.settings_steam_guard), stringResource(R.string.settings_steam_guard_desc), listOf("steam", "guard", "令牌"), VetraIcons.Authenticator, onOpenSteamGuard))
        add(SettingsSearchEntry("wal", stringResource(R.string.settings_wal_recovery), stringResource(R.string.settings_wal_recovery_desc), listOf("wal", "recovery", "恢复", "灾难"), VetraIcons.Security, onOpenWalRecovery))
        add(SettingsSearchEntry("export", stringResource(R.string.settings_export_kdbx), stringResource(R.string.settings_export_kdbx_desc), listOf("export", "kdbx", "backup", "导出", "备份"), VetraActionIcons.Upload, onExportStandardKdbx))
        add(SettingsSearchEntry("switch_vault", stringResource(R.string.settings_switch_vault), stringResource(R.string.settings_switch_vault_desc), listOf("vault", "switch", "切换", "密码库"), VetraIcons.Folder, onSwitchVaultFile))
        add(SettingsSearchEntry("csv_import", stringResource(R.string.settings_csv_import_title), stringResource(R.string.settings_lossless_import_desc), listOf("csv", "json", "bitwarden", "stratum", "otpauth", "import", "导入"), VetraActionIcons.Upload) { if (!state.isReadOnlyLegacyKdbx3 && !state.isBusy) showCsvImportSheet = true })
        add(SettingsSearchEntry("auto_backup", stringResource(R.string.settings_auto_backup_title), stringResource(R.string.settings_auto_backup_desc), listOf("backup", "schedule", "auto", "定时", "自动备份", "滚存"), VetraIcons.Security) { showAutoBackupSheet = true })
        add(SettingsSearchEntry("onboarding", stringResource(R.string.m5_t4_settings_rerun_onboarding_title), stringResource(R.string.m5_t4_settings_rerun_onboarding_desc), listOf("onboarding", "wizard", "preset", "向导", "初始化", "预设"), VetraExtraIcons.AutoAwesome, onRerunOnboarding))
        add(SettingsSearchEntry("diagnostics", stringResource(R.string.settings_diagnostics_title, diagnosticSizeLabel), stringResource(R.string.settings_about_line), listOf("log", "bug", "diagnostic", "日志", "诊断"), VetraActionIcons.BugReport) { showDiagnosticsSheet = true })
    }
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
                    // 1. Appearance & Navigation
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSectionLabel(stringResource(R.string.settings_section_appearance))
                        VetraGroupedSection {
                            SettingsGroupedRow(
                                icon = VetraIcons.Palette,
                                title = stringResource(R.string.settings_appearance_title),
                                trailingValue = themeModeLabel,
                                onClick = appearanceAction,
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraActionIcons.Tune,
                                title = stringResource(R.string.m5_t4_settings_dock_title),
                                trailingValue = state.dockTabIds.size.toString(),
                                onClick = dockAction,
                            )
                        }
                    }

                    // 2. Security & Unlock (Biometric + StrongBox, Screen Capture, Clipboard/Auto-Lock Pickers, Master Key)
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
                        onRunArgon2Benchmark = onRunArgon2Benchmark,
                        onGenerateXmlV2Keyx = onGenerateXmlV2Keyx,
                    )

                    // 3. Dedicated Vault Tools section (1-tap access under 4-tab Vault / Auth / Wallet / Settings dock)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSectionLabel(stringResource(R.string.settings_section_vault))
                        VetraGroupedSection {
                            var hasPrevTool = false
                            if (onOpenSecurityCenter != null) {
                                SettingsGroupedRow(
                                    icon = VetraIcons.Security,
                                    title = stringResource(R.string.m5_t4_dock_mod_tools),
                                    onClick = onOpenSecurityCenter,
                                )
                                hasPrevTool = true
                            }
                            if (hasPrevTool) VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraActionIcons.Sync,
                                title = stringResource(R.string.settings_dedup),
                                onClick = onOpenDedup,
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraActionIcons.Delete,
                                title = stringResource(R.string.m5_t4_settings_recycle_bin_title),
                                trailingValue = "${state.recycleBinRetentionDays}d",
                                onClick = onOpenRecycleBin,
                            )
                            if (onOpenHardwareKeys != null) {
                                VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                                SettingsGroupedRow(
                                    icon = VetraIcons.Key,
                                    title = stringResource(R.string.settings_hardware_keys),
                                    onClick = onOpenHardwareKeys,
                                )
                            }
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraIcons.Security,
                                title = stringResource(R.string.m5_t4_settings_permissions_title),
                                onClick = onOpenPermissionDiagnostics,
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraIcons.Authenticator,
                                title = stringResource(R.string.settings_steam_guard),
                                onClick = onOpenSteamGuard,
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraIcons.Security,
                                title = stringResource(R.string.settings_wal_recovery),
                                onClick = onOpenWalRecovery,
                            )
                        }
                    }

                    // 4. System Integration
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSectionLabel(stringResource(R.string.settings_section_system))
                        VetraGroupedSection {
                            SettingsGroupedRow(
                                icon = VetraActionIcons.Tune,
                                title = stringResource(R.string.settings_autofill),
                                onClick = onOpenAutofillSettings,
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraIcons.Key,
                                title = stringResource(R.string.settings_passkeys),
                                onClick = onOpenCredentialProviderSettings,
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraActionIcons.Tune,
                                title = stringResource(R.string.settings_autofill_rules_title),
                                onClick = { showAutofillRulesSheet = true },
                            )
                        }
                    }

                    // 5. Vault Storage & Backup
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.recentVaults.isNotEmpty()) {
                            SettingsRecentVaultsCard(
                                activeVaultId = state.activeVaultId,
                                recentVaults = state.recentVaults,
                                isSwitchingVault = state.isSwitchingVault,
                                onSelectRecentVault = onSelectRecentVault,
                            )
                        }
                        VetraGroupedSection {
                            SettingsGroupedRow(
                                icon = VetraIcons.Vault,
                                title = state.activeVaultName,
                                subtitle = readableSafBinding?.let { stringResource(R.string.settings_saf_binding, it) }
                                    ?: stringResource(R.string.settings_local_storage),
                                showChevron = false,
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedToggleRow(
                                icon = VetraExtraIcons.FlashOn,
                                title = stringResource(R.string.m5_t4_settings_immediate_flush_title),
                                subtitle = stringResource(R.string.m5_t4_settings_immediate_flush_desc),
                                checked = state.immediateFlushEnabled,
                                onCheckedChange = onImmediateFlushChanged,
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraIcons.Folder,
                                title = stringResource(R.string.settings_switch_vault),
                                onClick = onSwitchVaultFile,
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraActionIcons.Upload,
                                title = stringResource(R.string.settings_csv_import_title),
                                enabled = !state.isReadOnlyLegacyKdbx3 && !state.isBusy,
                                onClick = if (!state.isReadOnlyLegacyKdbx3 && !state.isBusy) ({ showCsvImportSheet = true }) else null,
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraActionIcons.Upload,
                                title = stringResource(R.string.settings_export_kdbx),
                                onClick = onExportStandardKdbx,
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraIcons.Security,
                                title = stringResource(R.string.settings_auto_backup_title),
                                onClick = { showAutoBackupSheet = true },
                            )
                        }
                    }

                    // 6. Diagnostics & About
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSectionLabel(stringResource(R.string.settings_section_diagnostics))
                        VetraGroupedSection {
                            SettingsGroupedRow(
                                icon = VetraActionIcons.BugReport,
                                title = stringResource(R.string.settings_diagnostics_title, diagnosticSizeLabel),
                                subtitle = stringResource(R.string.settings_about_line),
                                onClick = { showDiagnosticsSheet = true },
                            )
                            VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                            SettingsGroupedRow(
                                icon = VetraExtraIcons.AutoAwesome,
                                title = stringResource(R.string.m5_t4_settings_rerun_onboarding_title),
                                onClick = onRerunOnboarding,
                            )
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
    val cs = MaterialTheme.colorScheme
    if (results.isEmpty()) {
        VetraGroupedSection {
            Text(
                text = stringResource(R.string.m5_t4_settings_search_empty, highlightQuery.trim()),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        return
    }
    VetraGroupedSection {
        results.forEachIndexed { idx, item ->
            if (idx > 0) VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SETTINGS_ROW_MIN_HEIGHT)
                    .clickable(onClick = item.onClick)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(VetraIconSize.Action),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = buildHighlightedSettingsText(item.title, highlightQuery, highlightBg, highlightFg),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildHighlightedSettingsText(item.subtitle, highlightQuery, highlightBg, highlightFg),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = VetraIcons.ChevronRight,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
