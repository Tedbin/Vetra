package dev.tedbin.vetra.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraCatppuccinFlavor
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSeedColor
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSettingsActionRow
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.monicaPullToSearch
import dev.tedbin.vetra.core.designsystem.rememberMonicaPullToSearchState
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
    val vaultCardContentMode: String = VetraSecurityPreferences.DEFAULT_CARD_CONTENT_MODE,
    val authenticatorUnifiedProgressBar: Boolean = false,
    val showListQuickCopy: Boolean = true,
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
    onOpenSecurityCenter: (() -> Unit)? = null,
    onVaultCardContentModeChanged: (String) -> Unit = {},
    onAuthenticatorUnifiedProgressBarChanged: (Boolean) -> Unit = {},
    onShowListQuickCopyChanged: (Boolean) -> Unit = {},
    onBackClick: (() -> Unit)? = null,
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
    savedPasskeyCount: Int = 0,
    onRecycleBinEnabledChanged: (Boolean) -> Unit = {},
    onRecycleBinRetentionDaysChanged: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var activeSubpage by remember { mutableStateOf<SettingsSubpage?>(null) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showDockSheet by remember { mutableStateOf(false) }
    var showPageCustomizationSheet by remember { mutableStateOf(false) }
    var showTrashSettingsSheet by remember { mutableStateOf(false) }
    var showCsvImportSheet by remember { mutableStateOf(false) }
    var showAutoBackupSheet by remember { mutableStateOf(false) }
    var showDiagnosticsSheet by remember { mutableStateOf(false) }
    var localRecycleBinEnabled by remember(context) { mutableStateOf(SettingsSubpagePreferences.loadRecycleBinEnabled(context)) }
    var localRecycleBinDays by remember(context, state.recycleBinRetentionDays) {
        mutableIntStateOf(SettingsSubpagePreferences.loadRecycleBinRetentionDays(context, state.recycleBinRetentionDays))
    }

    val searchActive = isSearchExpanded || searchQuery.isNotBlank()
    BackHandler(enabled = searchActive && activeSubpage == null) {
        isSearchExpanded = false
        searchQuery = ""
    }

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
    val dockClearanceBase = maxOf(LocalVetraBottomDockClearance.current, navBarBottom)
    val bottomContentClearance = dockClearanceBase + 84.dp
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeightDp = if (measuredTopBarHeightPx > 0) with(density) { measuredTopBarHeightPx.toDp() } else statusBarTop + VetraTopBarTokens.ContentHeight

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
    } ?: stringResource(paletteDisplayNameRes(state.colorPalette))

    val secAppearance = stringResource(R.string.settings_section_appearance)
    val secSystem = stringResource(R.string.settings_section_system)
    val secVault = stringResource(R.string.settings_section_vault)
    val secDiag = stringResource(R.string.settings_section_diagnostics)
    val appearanceAction: () -> Unit = { onOpenAppearanceScreen?.invoke() ?: run { showAppearanceSheet = true } }
    val dockAction: () -> Unit = { onOpenDockCustomization?.invoke() ?: run { showDockSheet = true } }
    val trashSettingsSubtitle = if (localRecycleBinEnabled) {
        stringResource(R.string.settings_trash_settings_desc, localRecycleBinDays)
    } else {
        stringResource(R.string.settings_trash_settings_desc_disabled)
    }
    val searchIndex = buildSettingsSearchIndex(
        state = state,
        themeModeLabel = themeModeLabel,
        paletteLabel = paletteLabel,
        secAppearance = secAppearance,
        secSystem = secSystem,
        secVault = secVault,
        secDiag = secDiag,
        localRecycleBinDays = localRecycleBinDays,
        trashSettingsSubtitle = trashSettingsSubtitle,
        diagnosticSizeLabel = diagnosticSizeLabel,
        onAppearance = appearanceAction,
        onDock = dockAction,
        onPageCustomization = { showPageCustomizationSheet = true },
        onOpenSubpage = { activeSubpage = it },
        onOpenPermissionDiagnostics = onOpenPermissionDiagnostics,
        onOpenRecycleBin = onOpenRecycleBin,
        onOpenTrashSettings = { showTrashSettingsSheet = true },
        onToggleImmediateFlush = { onImmediateFlushChanged(!state.immediateFlushEnabled) },
        onOpenSteamGuard = onOpenSteamGuard,
        onOpenDedup = onOpenDedup,
        onOpenWalRecovery = onOpenWalRecovery,
        onExportStandardKdbx = onExportStandardKdbx,
        onSwitchVaultFile = onSwitchVaultFile,
        onOpenCsvImport = { if (!state.isReadOnlyLegacyKdbx3 && !state.isBusy) showCsvImportSheet = true },
        onOpenAutoBackup = { showAutoBackupSheet = true },
        onRerunOnboarding = onRerunOnboarding,
        onOpenDiagnostics = { showDiagnosticsSheet = true },
    )
    val filteredSearch = remember(searchIndex, searchQuery) { filterSettingsSearchEntries(searchIndex, searchQuery) }

    SettingsVaultSwitchOverlayHost(
        isSwitchingVault = state.isSwitchingVault,
        targetVaultName = state.switchingTargetVaultName,
        modifier = modifier.fillMaxSize(),
    ) {
        val scrollState = rememberScrollState()
        val pullToSecurityState = rememberMonicaPullToSearchState(
            isSearchExpanded = isSearchExpanded || searchQuery.isNotBlank() || onOpenSecurityCenter == null || activeSubpage != null,
            onSearchTriggered = { onOpenSecurityCenter?.invoke() },
            searchTriggerDistance = 72.dp,
            maxDragDistance = 112.dp,
        )
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassScrollSource(glassState)
                    .monicaPullToSearch(pullToSecurityState, applyContentOffset = false)
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
            ) {
                Spacer(modifier = Modifier.height(topBarHeightDp + 4.dp))
                if (searchQuery.isNotBlank()) {
                    SettingsSearchResultsSection(results = filteredSearch, highlightQuery = searchQuery)
                } else {
                    if (onOpenSecurityCenter != null) {
                        SettingsSecurityHeroCard(
                            onClick = onOpenSecurityCenter,
                            pullOffset = pullToSecurityState.contentPullOffsetPx,
                            triggerDistance = pullToSecurityState.triggerDistancePx,
                            isArmed = pullToSecurityState.isReadyToTrigger,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSectionHeader(secAppearance)
                        Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                            VetraSegmentedCard(index = 0, count = 3, onClick = appearanceAction) {
                                VetraSettingsActionRow(VetraIcons.Palette, stringResource(R.string.settings_appearance_title), stringResource(R.string.settings_appearance_summary, themeModeLabel, paletteLabel))
                            }
                            VetraSegmentedCard(index = 1, count = 3, onClick = dockAction) {
                                VetraSettingsActionRow(VetraActionIcons.Tune, stringResource(R.string.m5_t4_settings_dock_title), stringResource(R.string.m5_t4_settings_dock_desc, state.dockTabIds.size))
                            }
                            VetraSegmentedCard(index = 2, count = 3, onClick = { showPageCustomizationSheet = true }) {
                                VetraSettingsActionRow(VetraExtraIcons.AutoAwesome, stringResource(R.string.settings_page_customization_title), stringResource(R.string.settings_page_customization_desc))
                            }
                        }
                    }

                    SettingsSecuritySection(state, onEnrollBiometric, onDisableBiometric, onRekeyMasterPassword, onScreenCaptureProtectionChanged, onPickRekeyKeyfile, onClearRekeyKeyfile, onClipboardDelayChanged, onAutoLockTimeoutChanged, onRunArgon2Benchmark, onGenerateXmlV2Keyx)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSectionHeader(secSystem)
                        Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                            VetraSegmentedCard(0, 4, onClick = { activeSubpage = SettingsSubpage.AUTOFILL }) { VetraSettingsActionRow(VetraActionIcons.Tune, stringResource(R.string.settings_autofill), stringResource(R.string.settings_autofill_desc)) }
                            VetraSegmentedCard(1, 4, onClick = { activeSubpage = SettingsSubpage.PASSKEY }) { VetraSettingsActionRow(VetraIcons.Key, stringResource(R.string.settings_passkeys), stringResource(R.string.settings_passkeys_desc)) }
                            VetraSegmentedCard(2, 4, onClick = { activeSubpage = SettingsSubpage.AUTOFILL }) { VetraSettingsActionRow(VetraActionIcons.Tune, stringResource(R.string.settings_autofill_rules_title), stringResource(R.string.settings_autofill_rules_sheet_desc)) }
                            VetraSegmentedCard(3, 4, onClick = onOpenPermissionDiagnostics) { VetraSettingsActionRow(VetraIcons.Security, stringResource(R.string.m5_t4_settings_permissions_title), stringResource(R.string.m5_t4_settings_permissions_desc)) }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsSectionHeader(secVault)
                        if (state.recentVaults.isNotEmpty()) {
                            SettingsRecentVaultsCard(state.activeVaultId, state.recentVaults, state.isSwitchingVault, onSelectRecentVault)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                            VetraSegmentedCard(0, 11) {
                                VetraSettingsActionRow(
                                    icon = VetraIcons.Vault,
                                    title = state.activeVaultName,
                                    subtitle = readableSafBinding?.let { stringResource(R.string.settings_saf_binding, it) } ?: stringResource(R.string.settings_local_storage),
                                    trailing = {},
                                )
                            }
                            VetraSegmentedCard(1, 11, onClick = onOpenRecycleBin) { VetraSettingsActionRow(VetraActionIcons.Delete, stringResource(R.string.m5_t4_settings_recycle_bin_title), stringResource(R.string.m5_t4_settings_recycle_bin_desc, localRecycleBinDays)) }
                            VetraSegmentedCard(2, 11, onClick = { showTrashSettingsSheet = true }) { VetraSettingsActionRow(VetraActionIcons.Tune, stringResource(R.string.settings_trash_settings_title), trashSettingsSubtitle) }
                            VetraSegmentedCard(3, 11) {
                                VetraSettingsActionRow(VetraExtraIcons.FlashOn, stringResource(R.string.m5_t4_settings_immediate_flush_title), stringResource(R.string.m5_t4_settings_immediate_flush_desc), trailing = { Switch(checked = state.immediateFlushEnabled, onCheckedChange = onImmediateFlushChanged) })
                            }
                            VetraSegmentedCard(4, 11, onClick = onOpenSteamGuard) { VetraSettingsActionRow(VetraExtraIcons.SteamDock, stringResource(R.string.settings_steam_guard), stringResource(R.string.settings_steam_guard_desc)) }
                            VetraSegmentedCard(5, 11, onClick = onOpenDedup) { VetraSettingsActionRow(VetraActionIcons.Sync, stringResource(R.string.settings_dedup), stringResource(R.string.settings_dedup_desc)) }
                            VetraSegmentedCard(6, 11, onClick = onOpenWalRecovery) { VetraSettingsActionRow(VetraIcons.Security, stringResource(R.string.settings_wal_recovery), stringResource(R.string.settings_wal_recovery_desc)) }
                            VetraSegmentedCard(7, 11, onClick = onExportStandardKdbx) { VetraSettingsActionRow(VetraActionIcons.Upload, stringResource(R.string.settings_export_kdbx), stringResource(R.string.settings_export_kdbx_desc)) }
                            VetraSegmentedCard(8, 11, onClick = onSwitchVaultFile) { VetraSettingsActionRow(VetraIcons.Folder, stringResource(R.string.settings_switch_vault), stringResource(R.string.settings_switch_vault_desc)) }
                            VetraSegmentedCard(9, 11, onClick = if (!state.isReadOnlyLegacyKdbx3 && !state.isBusy) ({ showCsvImportSheet = true }) else null) {
                                VetraSettingsActionRow(VetraActionIcons.Upload, stringResource(R.string.settings_csv_import_title), stringResource(R.string.settings_csv_import_sheet_desc))
                            }
                            VetraSegmentedCard(10, 11, onClick = { showAutoBackupSheet = true }) { VetraSettingsActionRow(VetraIcons.Security, stringResource(R.string.settings_auto_backup_title), stringResource(R.string.settings_auto_backup_desc)) }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSectionHeader(secDiag)
                        Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                            VetraSegmentedCard(0, 3, onClick = { showDiagnosticsSheet = true }) { VetraSettingsActionRow(VetraActionIcons.BugReport, stringResource(R.string.settings_diagnostics_title, diagnosticSizeLabel), stringResource(R.string.settings_about_line)) }
                            VetraSegmentedCard(1, 3, onClick = { activeSubpage = SettingsSubpage.OPEN_SOURCE_LICENSES }) { VetraSettingsActionRow(VetraActionIcons.Description, stringResource(R.string.settings_oss_licenses_title), stringResource(R.string.settings_oss_licenses_desc)) }
                            VetraSegmentedCard(2, 3, onClick = onRerunOnboarding) { VetraSettingsActionRow(VetraExtraIcons.AutoAwesome, stringResource(R.string.m5_t4_settings_rerun_onboarding_title), stringResource(R.string.m5_t4_settings_rerun_onboarding_desc)) }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(bottomContentClearance))
            }

            VetraSimpleGlassTopBar(
                glassState = glassState,
                title = stringResource(R.string.settings_title),
                scrolled = scrollState.value > 0,
                navigationIcon = onBackClick?.let { back ->
                    { IconButton(onClick = back) { Icon(VetraIcons.Back, stringResource(R.string.settings_back), modifier = Modifier.size(VetraIconSize.Action)) } }
                },
                actions = {
                    if (onOpenSecurityCenter != null) {
                        IconButton(onClick = onOpenSecurityCenter) {
                            Icon(
                                imageVector = VetraIcons.Security,
                                contentDescription = stringResource(R.string.settings_security_analysis_action),
                                modifier = Modifier.size(VetraIconSize.Action),
                            )
                        }
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { measuredTopBarHeightPx = it.height },
            )

            SettingsFloatingSearchDock(
                searchOpen = isSearchExpanded,
                query = searchQuery,
                onOpenSearch = { isSearchExpanded = true },
                onQueryChange = { searchQuery = it },
                onCloseSearch = {
                    isSearchExpanded = false
                    searchQuery = ""
                },
                modifier = Modifier.align(Alignment.BottomCenter).imePadding().padding(bottom = dockClearanceBase + 12.dp),
            )

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomContentClearance, start = 16.dp, end = 16.dp),
            )

            SettingsSubpageOverlay(
                activeSubpage = activeSubpage,
                state = state,
                savedPasskeyCount = savedPasskeyCount,
                onAutofillSubdomainMatchChanged = onAutofillSubdomainMatchChanged,
                onAutofillAutoCopyTotpChanged = onAutofillAutoCopyTotpChanged,
                onAddExcludedAutofillPackage = onAddExcludedAutofillPackage,
                onRemoveExcludedAutofillPackage = onRemoveExcludedAutofillPackage,
                onOpenAutofillSettings = onOpenAutofillSettings,
                onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
                onCloseSubpage = { activeSubpage = null },
            )
        }
    }

    SettingsSheetsOverlay(
        state, diagnosticSizeLabel, localRecycleBinDays,
        showAppearanceSheet, showDockSheet, showPageCustomizationSheet, showTrashSettingsSheet, showCsvImportSheet, showAutoBackupSheet, showDiagnosticsSheet,
        { showAppearanceSheet = false }, { showDockSheet = false }, { showPageCustomizationSheet = false }, { showTrashSettingsSheet = false }, { showCsvImportSheet = false }, { showAutoBackupSheet = false }, { showDiagnosticsSheet = false },
        onThemeModeChanged, onAmoledBlackChanged, onColorPaletteChanged, onGlassEffectChanged, onSolidHighContrastModeChanged, onLanguageTagChanged, onFaviconFetchChanged,
        onDockTabIdsChanged, onVaultCardContentModeChanged, onAuthenticatorUnifiedProgressBarChanged, onShowListQuickCopyChanged,
        { localRecycleBinEnabled = it; onRecycleBinEnabledChanged(it) }, { localRecycleBinDays = it; onRecycleBinRetentionDaysChanged(it) },
        onImportCsv, onImportBitwardenJson, onImportOtpauthMigrationUri, onImportStratumJson,
        onAutoBackupPolicyChanged, onRunAutoBackupNow, onExportDiagnosticLog,
        { onClearDiagnosticLog(); scope.launch { snackbarHostState.showSnackbar(clearedMsg) } },
    )
}
