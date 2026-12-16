package dev.tedbin.vetra.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.model.CsvImportFormat

internal enum class SettingsSubpage {
    AUTOFILL,
    PASSKEY,
    OPEN_SOURCE_LICENSES,
}

@Composable
internal fun buildSettingsSearchIndex(
    state: SettingsUiState,
    themeModeLabel: String,
    paletteLabel: String,
    secAppearance: String,
    secSystem: String,
    secVault: String,
    secDiag: String,
    localRecycleBinDays: Int,
    trashSettingsSubtitle: String,
    diagnosticSizeLabel: String,
    onAppearance: () -> Unit,
    onDock: () -> Unit,
    onPageCustomization: () -> Unit,
    onOpenSubpage: (SettingsSubpage) -> Unit,
    onOpenPermissionDiagnostics: () -> Unit,
    onOpenRecycleBin: () -> Unit,
    onOpenTrashSettings: () -> Unit,
    onToggleImmediateFlush: () -> Unit,
    onOpenSteamGuard: () -> Unit,
    onOpenDedup: () -> Unit,
    onOpenWalRecovery: () -> Unit,
    onExportStandardKdbx: () -> Unit,
    onSwitchVaultFile: () -> Unit,
    onOpenCsvImport: () -> Unit,
    onOpenAutoBackup: () -> Unit,
    onRerunOnboarding: () -> Unit,
    onOpenDiagnostics: () -> Unit,
): List<SettingsSearchEntry> = listOf(
    SettingsSearchEntry("appearance", stringResource(R.string.settings_appearance_title), stringResource(R.string.settings_appearance_summary, themeModeLabel, paletteLabel), listOf("theme", "appearance", "color", "oled", "catppuccin", "contrast", "solid", "外观", "主题", "配色", "缩放", "触觉", "对比度", "纯色"), VetraIcons.Palette, secAppearance, onAppearance),
    SettingsSearchEntry("dock", stringResource(R.string.m5_t4_settings_dock_title), stringResource(R.string.m5_t4_settings_dock_desc, state.dockTabIds.size), listOf("dock", "bottom", "navigation", "tabs", "底栏", "导航", "排序"), VetraActionIcons.Tune, secAppearance, onDock),
    SettingsSearchEntry("page_custom", stringResource(R.string.settings_page_customization_title), stringResource(R.string.settings_page_customization_desc), listOf("card", "density", "progress", "quick copy", "page", "field", "template", "卡片", "进度条", "快捷复制", "自定义", "模板"), VetraActionIcons.Tune, secAppearance, onPageCustomization),
    SettingsSearchEntry("autofill", stringResource(R.string.settings_autofill), stringResource(R.string.settings_autofill_desc), listOf("autofill", "自动填充"), VetraActionIcons.Tune, secSystem) { onOpenSubpage(SettingsSubpage.AUTOFILL) },
    SettingsSearchEntry("passkey", stringResource(R.string.settings_passkeys), stringResource(R.string.settings_passkeys_desc), listOf("passkey", "credential", "webauthn", "通行密钥"), VetraIcons.Key, secSystem) { onOpenSubpage(SettingsSubpage.PASSKEY) },
    SettingsSearchEntry("autofill_rules", stringResource(R.string.settings_autofill_rules_title), stringResource(R.string.settings_autofill_rules_sheet_desc), listOf("subdomain", "totp", "blacklist", "规则", "子域名", "排除"), VetraActionIcons.Tune, secSystem) { onOpenSubpage(SettingsSubpage.AUTOFILL) },
    SettingsSearchEntry("permissions", stringResource(R.string.m5_t4_settings_permissions_title), stringResource(R.string.m5_t4_settings_permissions_desc), listOf("permission", "diagnostics", "battery", "nfc", "usb", "saf", "权限", "诊断", "电池", "通知"), VetraIcons.Security, secSystem, onOpenPermissionDiagnostics),
    SettingsSearchEntry("recycle_bin", stringResource(R.string.m5_t4_settings_recycle_bin_title), stringResource(R.string.m5_t4_settings_recycle_bin_desc, localRecycleBinDays), listOf("recycle", "trash", "回收站"), VetraActionIcons.Delete, secVault, onOpenRecycleBin),
    SettingsSearchEntry("trash_settings", stringResource(R.string.settings_trash_settings_title), trashSettingsSubtitle, listOf("trash", "recycle", "retention", "purge", "回收站设置", "保留期"), VetraActionIcons.Tune, secVault, onOpenTrashSettings),
    SettingsSearchEntry("immediate_flush", stringResource(R.string.m5_t4_settings_immediate_flush_title), stringResource(R.string.m5_t4_settings_immediate_flush_desc), listOf("flush", "sync", "saf", "跨端", "立即刷盘", "同步"), VetraExtraIcons.FlashOn, secVault, onToggleImmediateFlush),
    SettingsSearchEntry("steam", stringResource(R.string.settings_steam_guard), stringResource(R.string.settings_steam_guard_desc), listOf("steam", "guard", "令牌"), VetraExtraIcons.SteamDock, secVault, onOpenSteamGuard),
    SettingsSearchEntry("dedup", stringResource(R.string.settings_dedup), stringResource(R.string.settings_dedup_desc), listOf("dedup", "duplicate", "去重"), VetraActionIcons.Sync, secVault, onOpenDedup),
    SettingsSearchEntry("wal", stringResource(R.string.settings_wal_recovery), stringResource(R.string.settings_wal_recovery_desc), listOf("wal", "recovery", "恢复", "灾难"), VetraIcons.Security, secVault, onOpenWalRecovery),
    SettingsSearchEntry("export", stringResource(R.string.settings_export_kdbx), stringResource(R.string.settings_export_kdbx_desc), listOf("export", "kdbx", "backup", "导出", "备份"), VetraActionIcons.Upload, secVault, onExportStandardKdbx),
    SettingsSearchEntry("switch_vault", stringResource(R.string.settings_switch_vault), stringResource(R.string.settings_switch_vault_desc), listOf("vault", "switch", "切换", "密码库"), VetraIcons.Folder, secVault, onSwitchVaultFile),
    SettingsSearchEntry("csv_import", stringResource(R.string.settings_csv_import_title), stringResource(R.string.settings_lossless_import_desc), listOf("csv", "json", "bitwarden", "stratum", "otpauth", "import", "导入"), VetraActionIcons.Upload, secVault, onOpenCsvImport),
    SettingsSearchEntry("auto_backup", stringResource(R.string.settings_auto_backup_title), stringResource(R.string.settings_auto_backup_desc), listOf("backup", "schedule", "auto", "定时", "自动备份", "滚存"), VetraIcons.Security, secVault, onOpenAutoBackup),
    SettingsSearchEntry("onboarding", stringResource(R.string.m5_t4_settings_rerun_onboarding_title), stringResource(R.string.m5_t4_settings_rerun_onboarding_desc), listOf("onboarding", "wizard", "preset", "向导", "初始化", "预设"), VetraExtraIcons.AutoAwesome, secDiag, onRerunOnboarding),
    SettingsSearchEntry("diagnostics", stringResource(R.string.settings_diagnostics_title, diagnosticSizeLabel), stringResource(R.string.settings_about_line), listOf("log", "bug", "diagnostic", "日志", "诊断"), VetraActionIcons.BugReport, secDiag, onOpenDiagnostics),
    SettingsSearchEntry("oss_licenses", stringResource(R.string.settings_oss_licenses_title), stringResource(R.string.settings_oss_licenses_desc), listOf("open source", "license", "about", "notices", "开源", "许可", "关于"), VetraActionIcons.Description, secDiag) { onOpenSubpage(SettingsSubpage.OPEN_SOURCE_LICENSES) },
)

@Composable
internal fun SettingsSubpageOverlay(
    activeSubpage: SettingsSubpage?,
    state: SettingsUiState,
    savedPasskeyCount: Int,
    onAutofillSubdomainMatchChanged: (Boolean) -> Unit,
    onAutofillAutoCopyTotpChanged: (Boolean) -> Unit,
    onAddExcludedAutofillPackage: (String) -> Unit,
    onRemoveExcludedAutofillPackage: (String) -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenCredentialProviderSettings: () -> Unit,
    onCloseSubpage: () -> Unit,
) {
    when (activeSubpage) {
        SettingsSubpage.AUTOFILL -> AutofillSettingsSubpage(
            subdomainMatch = state.autofillSubdomainMatch,
            autoCopyTotp = state.autofillAutoCopyTotp,
            excludedPackages = state.autofillExcludedPackages,
            onSubdomainMatchChanged = onAutofillSubdomainMatchChanged,
            onAutoCopyTotpChanged = onAutofillAutoCopyTotpChanged,
            onAddExcludedPackage = onAddExcludedAutofillPackage,
            onRemoveExcludedPackage = onRemoveExcludedAutofillPackage,
            onOpenSystemAutofillSettings = onOpenAutofillSettings,
            onBackClick = onCloseSubpage,
        )
        SettingsSubpage.PASSKEY -> PasskeySettingsSubpage(
            savedPasskeyCount = savedPasskeyCount,
            onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
            onBackClick = onCloseSubpage,
        )
        SettingsSubpage.OPEN_SOURCE_LICENSES -> OpenSourceLicensesSubpage(
            onBackClick = onCloseSubpage,
        )
        null -> Unit
    }
}

@Composable
internal fun SettingsSheetsOverlay(
    state: SettingsUiState,
    diagnosticSizeLabel: String,
    localRecycleBinDays: Int,
    showAppearanceSheet: Boolean,
    showDockSheet: Boolean,
    showPageCustomizationSheet: Boolean,
    showTrashSettingsSheet: Boolean,
    showCsvImportSheet: Boolean,
    showAutoBackupSheet: Boolean,
    showDiagnosticsSheet: Boolean,
    onDismissAppearanceSheet: () -> Unit,
    onDismissDockSheet: () -> Unit,
    onDismissPageCustomizationSheet: () -> Unit,
    onDismissTrashSettingsSheet: () -> Unit,
    onDismissCsvImportSheet: () -> Unit,
    onDismissAutoBackupSheet: () -> Unit,
    onDismissDiagnosticsSheet: () -> Unit,
    onThemeModeChanged: (VetraThemeMode) -> Unit,
    onAmoledBlackChanged: (Boolean) -> Unit,
    onColorPaletteChanged: (VetraColorPalette) -> Unit,
    onGlassEffectChanged: (Boolean) -> Unit,
    onSolidHighContrastModeChanged: (Boolean) -> Unit,
    onLanguageTagChanged: (String) -> Unit,
    onFaviconFetchChanged: (Boolean) -> Unit,
    onDockTabIdsChanged: (List<String>) -> Unit,
    onVaultCardContentModeChanged: (String) -> Unit,
    onAuthenticatorUnifiedProgressBarChanged: (Boolean) -> Unit,
    onShowListQuickCopyChanged: (Boolean) -> Unit,
    onRecycleBinEnabledChanged: (Boolean) -> Unit,
    onRecycleBinRetentionDaysChanged: (Int) -> Unit,
    onImportCsv: (CsvImportFormat) -> Unit,
    onImportBitwardenJson: () -> Unit,
    onImportOtpauthMigrationUri: (String) -> Unit,
    onImportStratumJson: () -> Unit,
    onAutoBackupPolicyChanged: (AutoBackupSchedulePolicy) -> Unit,
    onRunAutoBackupNow: () -> Unit,
    onExportDiagnosticLog: () -> Unit,
    onClearDiagnosticLogWithFeedback: () -> Unit,
) {
    if (showAppearanceSheet) {
        AppearanceSettingsSheet(
            themeMode = state.themeMode,
            amoledBlack = state.amoledBlack,
            colorPalette = state.colorPalette,
            glassEffectEnabled = state.glassEffectEnabled,
            solidHighContrastMode = state.solidHighContrastMode,
            languageTag = state.languageTag,
            faviconFetchEnabled = state.faviconFetchEnabled,
            onThemeModeChanged = onThemeModeChanged,
            onAmoledBlackChanged = onAmoledBlackChanged,
            onColorPaletteChanged = onColorPaletteChanged,
            onGlassEffectChanged = onGlassEffectChanged,
            onSolidHighContrastModeChanged = onSolidHighContrastModeChanged,
            onLanguageTagChanged = onLanguageTagChanged,
            onFaviconFetchChanged = onFaviconFetchChanged,
            onDismiss = onDismissAppearanceSheet,
        )
    }
    if (showDockSheet) DockCustomizationSheet(state.dockTabIds, onDockTabIdsChanged, onDismissDockSheet)
    if (showPageCustomizationSheet) {
        SettingsPageCustomizationSheet(
            cardContentMode = state.vaultCardContentMode,
            unifiedProgressBar = state.authenticatorUnifiedProgressBar,
            showQuickCopy = state.showListQuickCopy,
            onCardContentModeChanged = onVaultCardContentModeChanged,
            onUnifiedProgressBarChanged = onAuthenticatorUnifiedProgressBarChanged,
            onShowQuickCopyChanged = onShowListQuickCopyChanged,
            onDismiss = onDismissPageCustomizationSheet,
        )
    }
    if (showTrashSettingsSheet) {
        TrashSettingsSheet(
            initialRetentionDays = localRecycleBinDays,
            onRecycleBinEnabledChanged = onRecycleBinEnabledChanged,
            onRetentionDaysChanged = onRecycleBinRetentionDaysChanged,
            onDismiss = onDismissTrashSettingsSheet,
        )
    }
    if (showCsvImportSheet) {
        SettingsImportCenterSheet(
            enabled = !state.isReadOnlyLegacyKdbx3 && !state.isBusy,
            onImportCsv = onImportCsv,
            onImportBitwardenJson = onImportBitwardenJson,
            onImportOtpauthMigrationUri = onImportOtpauthMigrationUri,
            onImportStratumJson = onImportStratumJson,
            onDismiss = onDismissCsvImportSheet,
        )
    }
    if (showAutoBackupSheet) {
        SettingsAutoBackupSheet(
            policy = state.autoBackupPolicy,
            enabled = !state.isBusy,
            onPolicyChanged = onAutoBackupPolicyChanged,
            onRunBackupNow = onRunAutoBackupNow,
            onDismiss = onDismissAutoBackupSheet,
        )
    }
    if (showDiagnosticsSheet) {
        SettingsDiagnosticsSheet(
            diagnosticSizeLabel = diagnosticSizeLabel,
            diagnosticPreviewText = state.diagnosticPreviewText,
            onExportDiagnosticLog = onExportDiagnosticLog,
            onClearDiagnosticLog = onClearDiagnosticLogWithFeedback,
            onDismiss = onDismissDiagnosticsSheet,
        )
    }
}
