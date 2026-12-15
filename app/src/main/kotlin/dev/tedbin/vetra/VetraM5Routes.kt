package dev.tedbin.vetra

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.EntryProviderScope
import dev.tedbin.vetra.core.designsystem.VetraCatppuccinFlavor
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.VetraSeedColor
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.VetraUiScale
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.navigation.AppearanceKey
import dev.tedbin.vetra.core.navigation.EntryDetailKey
import dev.tedbin.vetra.core.navigation.OnboardingKey
import dev.tedbin.vetra.core.navigation.PermissionDiagnosticsKey
import dev.tedbin.vetra.core.navigation.RecycleBinKey
import dev.tedbin.vetra.core.navigation.ScannerKey
import dev.tedbin.vetra.core.navigation.UnlockKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.VetraRoute
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.settings.AppearanceSettingsScreen
import dev.tedbin.vetra.feature.settings.OnboardingLayoutPreset
import dev.tedbin.vetra.feature.settings.OnboardingResult
import dev.tedbin.vetra.feature.settings.OnboardingWizardScreen
import dev.tedbin.vetra.feature.settings.PermissionDiagnosticsScreen
import dev.tedbin.vetra.feature.vault.OfflineQrScannerScreen
import dev.tedbin.vetra.feature.vault.RecycleBinScreen
import dev.tedbin.vetra.feature.vault.findExpiredRecycleBinEntries
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bundled M5 preference & workflow callbacks to keep MainActivity and VetraNavHost concise.
 */
data class VetraM5Callbacks(
    val onThemeModeChanged: (VetraThemeMode) -> Unit,
    val onAmoledBlackChanged: (Boolean) -> Unit,
    val onColorPaletteChanged: (VetraColorPalette) -> Unit,
    val onGlassEffectChanged: (Boolean) -> Unit,
    val onLanguageTagChanged: (String) -> Unit,
    val onFaviconFetchChanged: (Boolean) -> Unit,
    val onSeedColorChanged: (VetraSeedColor?) -> Unit,
    val onCatppuccinFlavorChanged: (VetraCatppuccinFlavor?) -> Unit,
    val onUiScaleChanged: (VetraUiScale) -> Unit,
    val onHapticsLevelChanged: (VetraHapticsLevel) -> Unit,
    val onReduceMotionChanged: (Boolean) -> Unit,
    val onSolidHighContrastModeChanged: (Boolean) -> Unit = {},
    val onDockTabIdsChanged: (List<String>) -> Unit,
    val onVaultListPrefsChanged: (sortOrder: String?, groupMode: String?, listDensity: String?) -> Unit,
    val onRecycleBinRetentionDaysChanged: (Int) -> Unit,
    val onImmediateFlushChanged: (Boolean) -> Unit,
    val onAuthenticatorTwoColumnChanged: (Boolean) -> Unit,
    val onAuthenticatorLiveNotificationChanged: (Boolean) -> Unit,
    val onVaultCardContentModeChanged: (String) -> Unit = {},
    val onAuthenticatorUnifiedProgressBarChanged: (Boolean) -> Unit = {},
    val onShowListQuickCopyChanged: (Boolean) -> Unit = {},
    val onCompleteOnboarding: (OnboardingResult) -> Unit,
    val onSkipFirstLaunchOnboarding: () -> Unit = {},
)

/**
 * Auto-purges Recycle Bin entries whose retention window has expired.
 * Safe no-op on locked vaults or read-only KDBX3 vaults.
 */
internal suspend fun purgeExpiredRecycleBinEntries(
    handle: VaultHandle,
    retentionDays: Int,
    persistMutation: suspend () -> Unit,
    nowEpochMillis: Long = System.currentTimeMillis(),
): Int {
    if (handle.isLocked() || handle.isReadOnlyLegacyKdbx3()) return 0
    val expiredUuids = withContext(Dispatchers.IO) {
        val binGroupUuids = runCatching {
            handle.listGroups().filter { it.isRecycleBin }.map { it.uuid }.toSet()
        }.getOrDefault(emptySet())
        if (binGroupUuids.isEmpty()) return@withContext emptyList<String>()
        val binEntries = runCatching {
            handle.listEntries(includeRecycleBin = true).filter { it.groupUuid in binGroupUuids }
        }.getOrDefault(emptyList())
        findExpiredRecycleBinEntries(binEntries, retentionDays, nowEpochMillis).map { it.uuid }
    }
    if (expiredUuids.isEmpty()) return 0
    withContext(Dispatchers.IO) {
        handle.batchDeleteEntries(expiredUuids, permanent = true)
    }
    persistMutation()
    return expiredUuids.size
}

/**
 * Navigation 3 entries for M5 screens: Appearance, Onboarding Wizard,
 * Permission Diagnostics, Dedicated Recycle Bin, and Offline QR Scanner.
 */
internal fun EntryProviderScope<VetraRoute>.registerVetraM5Routes(
    liveState: State<VetraNavLiveState>,
    backStack: MutableList<VetraRoute>,
    glassState: VetraGlassState,
    scope: CoroutineScope,
    persistMutation: suspend () -> Unit,
    m5Callbacks: VetraM5Callbacks,
    onOpenAutofillSettings: () -> Unit,
    onOpenCredentialProviderSettings: () -> Unit,
    onPickExternalKdbx: () -> Unit,
) {
    entry<AppearanceKey> {
        val prefs = liveState.value.prefs
        val themeMode = VetraThemeMode.fromStored(prefs.themeMode)
        val colorPalette = VetraColorPalette.fromStored(prefs.colorPalette)
        val seedColor = VetraSeedColor.fromStored(prefs.seedColorName)
        val catppuccinFlavor = VetraCatppuccinFlavor.fromStored(prefs.catppuccinFlavorName)
        val uiScale = VetraUiScale.fromStored("${prefs.uiScalePercent}%")
        val hapticsLevel = VetraHapticsLevel.fromStored(prefs.hapticsLevelName)

        AppearanceSettingsScreen(
            themeMode = themeMode,
            amoledBlack = prefs.amoledBlack,
            colorPalette = colorPalette,
            glassEffectEnabled = prefs.glassEffectEnabled,
            languageTag = prefs.languageTag,
            faviconFetchEnabled = prefs.faviconFetchEnabled,
            onThemeModeChanged = m5Callbacks.onThemeModeChanged,
            onAmoledBlackChanged = m5Callbacks.onAmoledBlackChanged,
            onColorPaletteChanged = m5Callbacks.onColorPaletteChanged,
            onGlassEffectChanged = m5Callbacks.onGlassEffectChanged,
            onLanguageTagChanged = m5Callbacks.onLanguageTagChanged,
            onFaviconFetchChanged = m5Callbacks.onFaviconFetchChanged,
            onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
            seedColor = seedColor,
            onSeedColorChanged = m5Callbacks.onSeedColorChanged,
            catppuccinFlavor = catppuccinFlavor,
            onCatppuccinFlavorChanged = m5Callbacks.onCatppuccinFlavorChanged,
            uiScale = uiScale,
            onUiScaleChanged = m5Callbacks.onUiScaleChanged,
            hapticsLevel = hapticsLevel,
            onHapticsLevelChanged = m5Callbacks.onHapticsLevelChanged,
            reduceMotion = prefs.reduceMotionEnabled,
            onReduceMotionChanged = m5Callbacks.onReduceMotionChanged,
            solidHighContrastMode = prefs.solidHighContrastMode,
            onSolidHighContrastModeChanged = m5Callbacks.onSolidHighContrastModeChanged,
            glassState = glassState,
        )
    }

    entry<OnboardingKey> {
        val live = liveState.value
        val prefs = live.prefs
        val isUnlocked = live.unlockedHandle != null && !live.unlockedHandle.isLocked()
        fun leaveOnboarding() {
            if (backStack.size > 1) {
                backStack.removeAt(backStack.lastIndex)
            } else {
                backStack.clear()
                backStack.add(if (isUnlocked) VaultListKey else UnlockKey())
            }
        }
        OnboardingWizardScreen(
            initialPreset = OnboardingLayoutPreset.fromStored(prefs.layoutPreset),
            initialThemeMode = VetraThemeMode.fromStored(prefs.themeMode),
            initialHapticsLevel = VetraHapticsLevel.fromStored(prefs.hapticsLevelName),
            initialReduceMotion = prefs.reduceMotionEnabled,
            initialAutoPromptBiometric = prefs.autoPromptBiometricOnLaunch,
            initialDockTabIds = prefs.dockTabIds,
            onOpenAutofillSettings = onOpenAutofillSettings,
            onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
            onSkip = { _ ->
                if (!prefs.onboardingCompleted) m5Callbacks.onSkipFirstLaunchOnboarding()
                leaveOnboarding()
            },
            onComplete = { result ->
                m5Callbacks.onCompleteOnboarding(result)
                leaveOnboarding()
            },
        )
    }

    entry<PermissionDiagnosticsKey> {
        val prefs = liveState.value.prefs
        PermissionDiagnosticsScreen(
            boundSafUri = prefs.boundSafUri,
            onOpenAutofillSettings = onOpenAutofillSettings,
            onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
            onRebindSafVault = onPickExternalKdbx,
            onNavigateBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
        )
    }

    entry<ScannerKey> {
        val live = liveState.value
        val handle = live.unlockedHandle
        val defaultTotpTitle = stringResource(R.string.authenticator_default_totp_title)
        val unsupportedQrError = stringResource(R.string.authenticator_unsupported_uri)
        var isBusy by remember { mutableStateOf(false) }
        var scanError by remember { mutableStateOf<String?>(null) }

        OfflineQrScannerScreen(
            isScreenRecordingActive = live.isScreenRecordingActive,
            statusMessage = null,
            errorMessage = scanError,
            isBusy = isBusy,
            onSubmitUri = { chars ->
                if (handle == null || handle.isLocked() || handle.isReadOnlyLegacyKdbx3() || isBusy) {
                    chars.fill('\u0000')
                    return@OfflineQrScannerScreen
                }
                scope.launch {
                    isBusy = true
                    scanError = null
                    val uriBytes = try {
                        chars.toZeroizableUtf8Bytes()
                    } finally {
                        chars.fill('\u0000')
                    }
                    try {
                        val imported = withContext(Dispatchers.IO) {
                            val rootGroup = handle.listGroups().firstOrNull { !it.isRecycleBin }?.uuid.orEmpty()
                            handle.createEntry(
                                EntryDraft(
                                    groupUuid = rootGroup,
                                    kind = EntryKind.TotpOnly,
                                    title = defaultTotpTitle,
                                    username = "",
                                    totpUriUtf8 = uriBytes,
                                ),
                            )
                        }
                        if (imported.isNotBlank()) {
                            persistMutation()
                            if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (err: Exception) {
                        scanError = err.message ?: unsupportedQrError
                    } finally {
                        uriBytes.fill(0)
                        isBusy = false
                    }
                }
            },
            onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
        )
    }

    entry<RecycleBinKey> {
        val live = liveState.value
        val handle = live.unlockedHandle ?: return@entry
        val prefs = live.prefs
        val isReadOnly = remember(handle) { runCatching { handle.isReadOnlyLegacyKdbx3() }.getOrDefault(false) }
        var binEntries by remember(handle) { mutableStateOf<List<EntrySummary>>(emptyList()) }
        var isBusy by remember { mutableStateOf(false) }
        var reloadTick by remember { mutableIntStateOf(0) }

        LaunchedEffect(handle, reloadTick) {
            binEntries = withContext(Dispatchers.IO) {
                try {
                    val binGroupUuids = handle.listGroups()
                        .filter { it.isRecycleBin }
                        .map { it.uuid }
                        .toSet()
                    if (binGroupUuids.isEmpty()) {
                        emptyList()
                    } else {
                        handle.listEntries(includeRecycleBin = true)
                            .filter { it.groupUuid in binGroupUuids }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }

        fun runBinMutation(block: suspend () -> Unit) {
            if (isReadOnly || isBusy) return
            scope.launch {
                isBusy = true
                try {
                    withContext(Dispatchers.IO) { block() }
                    persistMutation()
                    reloadTick += 1
                } finally {
                    isBusy = false
                }
            }
        }

        RecycleBinScreen(
            entries = binEntries,
            retentionDays = prefs.recycleBinRetentionDays,
            isReadOnly = isReadOnly,
            isBusy = isBusy,
            onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
            onEntryClick = { uuid -> backStack.add(EntryDetailKey(uuid)) },
            onRestoreEntries = { uuids ->
                runBinMutation { uuids.forEach { handle.restoreEntry(it) } }
            },
            onPermanentDeleteEntries = { uuids ->
                runBinMutation { handle.batchDeleteEntries(uuids, permanent = true) }
            },
            onEmptyRecycleBin = {
                runBinMutation { handle.emptyRecycleBin() }
            },
            onChangeRetentionDays = { days ->
                m5Callbacks.onRecycleBinRetentionDaysChanged(days)
                scope.launch {
                    val purged = runCatching {
                        purgeExpiredRecycleBinEntries(handle, days, persistMutation)
                    }.getOrDefault(0)
                    if (purged > 0) reloadTick += 1
                }
            },
        )
    }
}

internal fun createVetraM5Callbacks(
    controller: VetraVaultController,
    onRefreshPrefs: () -> Unit,
    onApplyAppLanguage: (String) -> Unit,
): VetraM5Callbacks = VetraM5Callbacks(
    onThemeModeChanged = { mode -> controller.prefsStore.updateAppearance(themeMode = mode.name); onRefreshPrefs() },
    onAmoledBlackChanged = { enabled -> controller.prefsStore.updateAppearance(amoledBlack = enabled); onRefreshPrefs() },
    onColorPaletteChanged = { palette -> controller.prefsStore.updateAppearance(colorPalette = palette.name); onRefreshPrefs() },
    onGlassEffectChanged = { enabled -> controller.prefsStore.updateAppearance(glassEffectEnabled = enabled); onRefreshPrefs() },
    onLanguageTagChanged = onApplyAppLanguage,
    onFaviconFetchChanged = { enabled -> controller.prefsStore.updateFaviconFetchEnabled(enabled); onRefreshPrefs() },
    onSeedColorChanged = { seed ->
        controller.prefsStore.updateDisplayAndMotion(seedColorName = seed?.name, clearSeedColor = seed == null)
        onRefreshPrefs()
    },
    onCatppuccinFlavorChanged = { flavor ->
        controller.prefsStore.updateDisplayAndMotion(catppuccinFlavorName = flavor?.name, clearCatppuccinFlavor = flavor == null)
        onRefreshPrefs()
    },
    onUiScaleChanged = { scale ->
        controller.prefsStore.updateDisplayAndMotion(uiScalePercent = (scale.scaleFactor * 100f).toInt())
        onRefreshPrefs()
    },
    onHapticsLevelChanged = { level ->
        controller.prefsStore.updateDisplayAndMotion(hapticsLevelName = level.name)
        onRefreshPrefs()
    },
    onReduceMotionChanged = { enabled ->
        controller.prefsStore.updateDisplayAndMotion(reduceMotionEnabled = enabled)
        onRefreshPrefs()
    },
    onSolidHighContrastModeChanged = { enabled ->
        controller.prefsStore.updateSolidHighContrastMode(enabled)
        onRefreshPrefs()
    },
    onDockTabIdsChanged = { tabIds ->
        controller.prefsStore.updateDockTabIds(tabIds)
        onRefreshPrefs()
    },
    onVaultListPrefsChanged = { sortOrder, groupMode, listDensity ->
        controller.prefsStore.updateVaultListPreferences(sortOrder = sortOrder, groupMode = groupMode, listDensity = listDensity)
        onRefreshPrefs()
    },
    onRecycleBinRetentionDaysChanged = { days ->
        controller.prefsStore.updateRecycleBinRetentionDays(days)
        onRefreshPrefs()
    },
    onImmediateFlushChanged = { enabled ->
        controller.prefsStore.updateImmediateFlushEnabled(enabled)
        controller.syncCoordinator.setImmediateFlushMode(enabled)
        onRefreshPrefs()
    },
    onAuthenticatorTwoColumnChanged = { twoCol ->
        controller.prefsStore.updateAuthenticatorPreferences(twoColumn = twoCol)
        onRefreshPrefs()
    },
    onAuthenticatorLiveNotificationChanged = { enabled ->
        controller.prefsStore.updateAuthenticatorPreferences(liveNotificationEnabled = enabled)
        onRefreshPrefs()
    },
    onVaultCardContentModeChanged = { mode ->
        controller.prefsStore.updateVaultDisplayFlags(cardContentMode = mode)
        onRefreshPrefs()
    },
    onAuthenticatorUnifiedProgressBarChanged = { enabled ->
        controller.prefsStore.updateAuthenticatorPreferences(unifiedProgressBar = enabled)
        onRefreshPrefs()
    },
    onShowListQuickCopyChanged = { enabled ->
        controller.prefsStore.updateVaultDisplayFlags(showListQuickCopy = enabled)
        onRefreshPrefs()
    },
    onCompleteOnboarding = { result ->
        controller.prefsStore.updateOnboarding(completed = true, layoutPreset = result.layoutPreset.id)
        controller.prefsStore.updateDockTabIds(result.dockTabIds)
        controller.prefsStore.updateVaultListPreferences(
            groupMode = result.vaultGroupMode,
            listDensity = result.vaultListDensity,
        )
        controller.prefsStore.updateAppearance(themeMode = result.themeMode.name)
        controller.prefsStore.updateDisplayAndMotion(
            hapticsLevelName = result.hapticsLevel.name,
            reduceMotionEnabled = result.reduceMotionEnabled,
        )
        controller.prefsStore.updateAutoPromptBiometricOnLaunch(result.autoPromptBiometric)
        onRefreshPrefs()
    },
    onSkipFirstLaunchOnboarding = {
        controller.prefsStore.updateOnboarding(completed = true)
        onRefreshPrefs()
    },
)
