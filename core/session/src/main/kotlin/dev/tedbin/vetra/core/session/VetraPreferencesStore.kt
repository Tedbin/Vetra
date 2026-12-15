package dev.tedbin.vetra.core.session

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class VetraPreferencesStore internal constructor(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    private val _preferences = MutableStateFlow(read())
    val preferences: StateFlow<VetraSecurityPreferences> = _preferences.asStateFlow()

    fun read(): VetraSecurityPreferences {
        val rawLocale = prefs.getString(KEY_APP_LOCALE_TAG, null)
            ?: prefs.getString(KEY_LANGUAGE_TAG, "")
            ?: ""
        val rawDock = prefs.getString(KEY_DOCK_TAB_IDS, null)
        val dockTabs = if (rawDock.isNullOrBlank()) {
            VetraSecurityPreferences.DEFAULT_DOCK_TAB_IDS
        } else {
            VetraSecurityPreferences.sanitizeDockTabIds(rawDock.split(","))
        }
        return VetraSecurityPreferences(
            activeVaultId = prefs.getString(KEY_VAULT_ID, VetraSecurityPreferences.DEFAULT_VAULT_ID)
                ?.takeIf { it.isNotBlank() }
                ?: VetraSecurityPreferences.DEFAULT_VAULT_ID,
            boundSafUri = prefs.getString(KEY_SAF_URI, null)?.takeIf { it.isNotBlank() },
            boundVaultDisplayName = prefs.getString(KEY_VAULT_NAME, "default.kdbx")
                ?.takeIf { it.isNotBlank() }
                ?: "default.kdbx",
            boundKeyfileUri = prefs.getString(KEY_KEYFILE_URI, null)?.takeIf { it.isNotBlank() },
            boundKeyfileDisplayName = prefs.getString(KEY_KEYFILE_NAME, null)?.takeIf { it.isNotBlank() },
            clipboardClearDelaySec = prefs.getInt(KEY_CLIPBOARD_DELAY_SEC, 30).coerceIn(10, 120),
            autoLockBackgroundTimeoutSec = prefs.getInt(KEY_AUTO_LOCK_SEC, 0).coerceIn(0, 600),
            screenCaptureProtectionEnabled = prefs.getBoolean(KEY_SCREEN_CAPTURE_PROTECTION, true),
            themeMode = prefs.getString(KEY_THEME_MODE, "SYSTEM") ?: "SYSTEM",
            amoledBlack = prefs.getBoolean(KEY_AMOLED_BLACK, false),
            colorPalette = prefs.getString(KEY_COLOR_PALETTE, "DYNAMIC_MONET") ?: "DYNAMIC_MONET",
            glassEffectEnabled = prefs.getBoolean(KEY_GLASS_ENABLED, true),
            solidHighContrastMode = prefs.getBoolean(KEY_SOLID_HIGH_CONTRAST_MODE, false),
            languageTag = rawLocale,
            faviconFetchEnabled = prefs.getBoolean(KEY_FAVICON_ENABLED, false),
            autoPromptBiometricOnLaunch = prefs.getBoolean(KEY_AUTO_BIOMETRIC, true),
            autofillExcludedPackages = prefs.getStringSet(KEY_AUTOFILL_EXCLUDED, emptySet())
                ?.filter { it.isNotBlank() }
                ?.toSet()
                ?: emptySet(),
            autofillSubdomainMatch = prefs.getBoolean(KEY_AUTOFILL_SUBDOMAIN, true),
            autofillAutoCopyTotp = prefs.getBoolean(KEY_AUTOFILL_AUTO_TOTP, true),
            vaultSortOrder = prefs.getString(KEY_VAULT_SORT_ORDER, VetraSecurityPreferences.DEFAULT_VAULT_SORT_ORDER)
                ?.takeIf { it.isNotBlank() }
                ?: VetraSecurityPreferences.DEFAULT_VAULT_SORT_ORDER,
            vaultGroupMode = prefs.getString(KEY_VAULT_GROUP_MODE, VetraSecurityPreferences.DEFAULT_VAULT_GROUP_MODE)
                ?.takeIf { it.isNotBlank() }
                ?: VetraSecurityPreferences.DEFAULT_VAULT_GROUP_MODE,
            vaultListDensity = prefs.getString(KEY_VAULT_LIST_DENSITY, VetraSecurityPreferences.DEFAULT_VAULT_LIST_DENSITY)
                ?.takeIf { it.isNotBlank() }
                ?: VetraSecurityPreferences.DEFAULT_VAULT_LIST_DENSITY,
            dockTabIds = dockTabs,
            onboardingCompleted = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false),
            layoutPreset = prefs.getString(KEY_LAYOUT_PRESET, VetraSecurityPreferences.DEFAULT_LAYOUT_PRESET)
                ?.takeIf { it.isNotBlank() }
                ?: VetraSecurityPreferences.DEFAULT_LAYOUT_PRESET,
            recycleBinRetentionDays = prefs.getInt(
                KEY_RECYCLE_BIN_RETENTION_DAYS,
                VetraSecurityPreferences.DEFAULT_RECYCLE_BIN_RETENTION_DAYS,
            ).coerceIn(
                VetraSecurityPreferences.MIN_RECYCLE_BIN_RETENTION_DAYS,
                VetraSecurityPreferences.MAX_RECYCLE_BIN_RETENTION_DAYS,
            ),
            immediateFlushEnabled = prefs.getBoolean(KEY_IMMEDIATE_FLUSH_ENABLED, false),
            authenticatorTwoColumn = prefs.getBoolean(KEY_AUTH_TWO_COLUMN, false),
            authenticatorLiveNotificationEnabled = prefs.getBoolean(KEY_AUTH_LIVE_NOTIFICATION, false),
            uiScalePercent = VetraSecurityPreferences.normalizeUiScalePercent(
                prefs.getInt(KEY_UI_SCALE_PERCENT, VetraSecurityPreferences.DEFAULT_UI_SCALE_PERCENT),
            ),
            hapticsLevelName = VetraSecurityPreferences.normalizeHapticsLevel(
                prefs.getString(KEY_HAPTICS_LEVEL_NAME, VetraSecurityPreferences.DEFAULT_HAPTICS_LEVEL),
            ),
            reduceMotionEnabled = prefs.getBoolean(KEY_REDUCE_MOTION_ENABLED, false),
            catppuccinFlavorName = prefs.getString(KEY_CATPPUCCIN_FLAVOR_NAME, null)?.takeIf { it.isNotBlank() },
            seedColorName = prefs.getString(KEY_SEED_COLOR_NAME, null)?.takeIf { it.isNotBlank() },
            appLocaleTag = rawLocale,
            autoBackupEnabled = prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, false),
            autoBackupIntervalDays = prefs.getInt(KEY_AUTO_BACKUP_INTERVAL_DAYS, 1).coerceIn(1, 30),
            autoBackupMaxRetainedCount = prefs.getInt(KEY_AUTO_BACKUP_MAX_RETAINED, 7).coerceIn(1, 30),
            autoBackupRequireCharging = prefs.getBoolean(KEY_AUTO_BACKUP_REQUIRE_CHARGING, true),
            showListQuickCopy = prefs.getBoolean(KEY_SHOW_LIST_QUICK_COPY, true),
            allowOnlineFaviconFetch = prefs.getBoolean(KEY_ALLOW_ONLINE_FAVICON_FETCH, false),
            vaultCardContentMode = VetraSecurityPreferences.normalizeCardContentMode(
                prefs.getString(KEY_VAULT_CARD_CONTENT_MODE, VetraSecurityPreferences.DEFAULT_CARD_CONTENT_MODE),
            ),
            authenticatorUnifiedProgressBar = prefs.getBoolean(KEY_AUTH_UNIFIED_PROGRESS_BAR, false),
        )
    }

    private inline fun commitAndRefresh(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
        _preferences.value = read()
    }

    fun bindVault(vaultId: String, safUri: String?, displayName: String) = commitAndRefresh {
        putString(KEY_VAULT_ID, vaultId)
        putString(KEY_SAF_URI, safUri)
        putString(KEY_VAULT_NAME, displayName)
        remove(KEY_KEYFILE_URI)
        remove(KEY_KEYFILE_NAME)
    }

    fun updateBoundKeyfile(uri: String?, displayName: String?) = commitAndRefresh {
        putString(KEY_KEYFILE_URI, uri?.takeIf { it.isNotBlank() })
        putString(KEY_KEYFILE_NAME, displayName?.takeIf { it.isNotBlank() })
    }

    fun updateClipboardClearDelaySec(seconds: Int) = commitAndRefresh {
        putInt(KEY_CLIPBOARD_DELAY_SEC, seconds.coerceIn(10, 120))
    }

    fun updateAutoLockBackgroundTimeoutSec(seconds: Int) = commitAndRefresh {
        putInt(KEY_AUTO_LOCK_SEC, seconds.coerceIn(0, 600))
    }

    fun updateScreenCaptureProtectionEnabled(enabled: Boolean) = commitAndRefresh {
        putBoolean(KEY_SCREEN_CAPTURE_PROTECTION, enabled)
    }

    fun updateAppearance(
        themeMode: String? = null,
        amoledBlack: Boolean? = null,
        colorPalette: String? = null,
        glassEffectEnabled: Boolean? = null,
        languageTag: String? = null,
        solidHighContrastMode: Boolean? = null,
    ) = commitAndRefresh {
        if (themeMode != null) putString(KEY_THEME_MODE, themeMode)
        if (amoledBlack != null) putBoolean(KEY_AMOLED_BLACK, amoledBlack)
        if (colorPalette != null) putString(KEY_COLOR_PALETTE, colorPalette)
        if (glassEffectEnabled != null) putBoolean(KEY_GLASS_ENABLED, glassEffectEnabled)
        if (solidHighContrastMode != null) putBoolean(KEY_SOLID_HIGH_CONTRAST_MODE, solidHighContrastMode)
        if (languageTag != null) {
            putString(KEY_LANGUAGE_TAG, languageTag)
            putString(KEY_APP_LOCALE_TAG, languageTag)
        }
    }

    fun updateSolidHighContrastMode(enabled: Boolean) = commitAndRefresh {
        putBoolean(KEY_SOLID_HIGH_CONTRAST_MODE, enabled)
    }

    fun updateFaviconFetchEnabled(enabled: Boolean) = commitAndRefresh {
        putBoolean(KEY_FAVICON_ENABLED, enabled)
    }

    fun updateAutoPromptBiometricOnLaunch(enabled: Boolean) = commitAndRefresh {
        putBoolean(KEY_AUTO_BIOMETRIC, enabled)
    }

    fun updateAutofillRules(
        excludedPackages: Set<String>? = null,
        subdomainMatch: Boolean? = null,
        autoCopyTotp: Boolean? = null,
    ) = commitAndRefresh {
        if (excludedPackages != null) putStringSet(KEY_AUTOFILL_EXCLUDED, excludedPackages.toSet())
        if (subdomainMatch != null) putBoolean(KEY_AUTOFILL_SUBDOMAIN, subdomainMatch)
        if (autoCopyTotp != null) putBoolean(KEY_AUTOFILL_AUTO_TOTP, autoCopyTotp)
    }

    fun updateVaultListPreferences(
        sortOrder: String? = null,
        groupMode: String? = null,
        listDensity: String? = null,
    ) = commitAndRefresh {
        if (!sortOrder.isNullOrBlank()) putString(KEY_VAULT_SORT_ORDER, sortOrder.trim())
        if (!groupMode.isNullOrBlank()) putString(KEY_VAULT_GROUP_MODE, groupMode.trim())
        if (!listDensity.isNullOrBlank()) putString(KEY_VAULT_LIST_DENSITY, listDensity.trim())
    }

    fun updateDockTabIds(tabIds: List<String>) = commitAndRefresh {
        val sanitized = VetraSecurityPreferences.sanitizeDockTabIds(tabIds)
        putString(KEY_DOCK_TAB_IDS, sanitized.joinToString(","))
    }

    fun updateOnboarding(
        completed: Boolean? = null,
        layoutPreset: String? = null,
    ) = commitAndRefresh {
        if (completed != null) putBoolean(KEY_ONBOARDING_COMPLETED, completed)
        if (!layoutPreset.isNullOrBlank()) putString(KEY_LAYOUT_PRESET, layoutPreset.trim())
    }

    fun updateRecycleBinRetentionDays(days: Int) = commitAndRefresh {
        val clamped = days.coerceIn(
            VetraSecurityPreferences.MIN_RECYCLE_BIN_RETENTION_DAYS,
            VetraSecurityPreferences.MAX_RECYCLE_BIN_RETENTION_DAYS,
        )
        putInt(KEY_RECYCLE_BIN_RETENTION_DAYS, clamped)
    }

    fun updateImmediateFlushEnabled(enabled: Boolean) = commitAndRefresh {
        putBoolean(KEY_IMMEDIATE_FLUSH_ENABLED, enabled)
    }

    fun updateAuthenticatorPreferences(
        twoColumn: Boolean? = null,
        liveNotificationEnabled: Boolean? = null,
        unifiedProgressBar: Boolean? = null,
    ) = commitAndRefresh {
        if (twoColumn != null) putBoolean(KEY_AUTH_TWO_COLUMN, twoColumn)
        if (liveNotificationEnabled != null) putBoolean(KEY_AUTH_LIVE_NOTIFICATION, liveNotificationEnabled)
        if (unifiedProgressBar != null) putBoolean(KEY_AUTH_UNIFIED_PROGRESS_BAR, unifiedProgressBar)
    }

    fun updateDisplayAndMotion(
        uiScalePercent: Int? = null,
        hapticsLevelName: String? = null,
        reduceMotionEnabled: Boolean? = null,
        catppuccinFlavorName: String? = null,
        clearCatppuccinFlavor: Boolean = false,
        seedColorName: String? = null,
        clearSeedColor: Boolean = false,
        appLocaleTag: String? = null,
        solidHighContrastMode: Boolean? = null,
    ) = commitAndRefresh {
        if (uiScalePercent != null) {
            putInt(KEY_UI_SCALE_PERCENT, VetraSecurityPreferences.normalizeUiScalePercent(uiScalePercent))
        }
        if (hapticsLevelName != null) {
            putString(KEY_HAPTICS_LEVEL_NAME, VetraSecurityPreferences.normalizeHapticsLevel(hapticsLevelName))
        }
        if (reduceMotionEnabled != null) putBoolean(KEY_REDUCE_MOTION_ENABLED, reduceMotionEnabled)
        if (solidHighContrastMode != null) putBoolean(KEY_SOLID_HIGH_CONTRAST_MODE, solidHighContrastMode)
        if (clearCatppuccinFlavor) {
            remove(KEY_CATPPUCCIN_FLAVOR_NAME)
        } else if (catppuccinFlavorName != null) {
            putString(KEY_CATPPUCCIN_FLAVOR_NAME, catppuccinFlavorName.trim().ifBlank { null })
        }
        if (clearSeedColor) {
            remove(KEY_SEED_COLOR_NAME)
        } else if (seedColorName != null) {
            putString(KEY_SEED_COLOR_NAME, seedColorName.trim().ifBlank { null })
        }
        if (appLocaleTag != null) {
            putString(KEY_APP_LOCALE_TAG, appLocaleTag)
            putString(KEY_LANGUAGE_TAG, appLocaleTag)
        }
    }

    fun updateAutoBackup(
        enabled: Boolean? = null,
        intervalDays: Int? = null,
        maxRetainedCount: Int? = null,
        requireCharging: Boolean? = null,
    ) = commitAndRefresh {
        if (enabled != null) putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled)
        if (intervalDays != null) putInt(KEY_AUTO_BACKUP_INTERVAL_DAYS, intervalDays.coerceIn(1, 30))
        if (maxRetainedCount != null) putInt(KEY_AUTO_BACKUP_MAX_RETAINED, maxRetainedCount.coerceIn(1, 30))
        if (requireCharging != null) putBoolean(KEY_AUTO_BACKUP_REQUIRE_CHARGING, requireCharging)
    }

    fun updateVaultDisplayFlags(
        showListQuickCopy: Boolean? = null,
        allowOnlineFaviconFetch: Boolean? = null,
        cardContentMode: String? = null,
    ) = commitAndRefresh {
        if (showListQuickCopy != null) putBoolean(KEY_SHOW_LIST_QUICK_COPY, showListQuickCopy)
        if (allowOnlineFaviconFetch != null) putBoolean(KEY_ALLOW_ONLINE_FAVICON_FETCH, allowOnlineFaviconFetch)
        if (cardContentMode != null) {
            putString(KEY_VAULT_CARD_CONTENT_MODE, VetraSecurityPreferences.normalizeCardContentMode(cardContentMode))
        }
    }

    companion object {
        const val PREFS_NAME = "vetra_prefs"
        private const val KEY_VAULT_ID = "active_vault_id"
        private const val KEY_SAF_URI = "bound_saf_uri"
        private const val KEY_VAULT_NAME = "bound_vault_display_name"
        private const val KEY_KEYFILE_URI = "bound_keyfile_uri"
        private const val KEY_KEYFILE_NAME = "bound_keyfile_display_name"
        private const val KEY_CLIPBOARD_DELAY_SEC = "clipboard_clear_delay_sec"
        private const val KEY_AUTO_LOCK_SEC = "auto_lock_background_timeout_sec"
        private const val KEY_SCREEN_CAPTURE_PROTECTION = "screen_capture_protection_enabled"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_AMOLED_BLACK = "amoled_black"
        private const val KEY_COLOR_PALETTE = "color_palette"
        private const val KEY_GLASS_ENABLED = "glass_effect_enabled"
        private const val KEY_SOLID_HIGH_CONTRAST_MODE = "solid_high_contrast_mode"
        private const val KEY_LANGUAGE_TAG = "language_tag"
        private const val KEY_FAVICON_ENABLED = "favicon_fetch_enabled"
        private const val KEY_AUTO_BIOMETRIC = "auto_prompt_biometric"
        private const val KEY_AUTOFILL_EXCLUDED = "autofill_excluded_packages"
        private const val KEY_AUTOFILL_SUBDOMAIN = "autofill_subdomain_match"
        private const val KEY_AUTOFILL_AUTO_TOTP = "autofill_auto_copy_totp"
        private const val KEY_VAULT_SORT_ORDER = "vault_sort_order"
        private const val KEY_VAULT_GROUP_MODE = "vault_group_mode"
        private const val KEY_VAULT_LIST_DENSITY = "vault_list_density"
        private const val KEY_DOCK_TAB_IDS = "dock_tab_ids"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        private const val KEY_LAYOUT_PRESET = "layout_preset"
        private const val KEY_RECYCLE_BIN_RETENTION_DAYS = "recycle_bin_retention_days"
        private const val KEY_IMMEDIATE_FLUSH_ENABLED = "immediate_flush_enabled"
        private const val KEY_AUTH_TWO_COLUMN = "authenticator_two_column"
        private const val KEY_AUTH_LIVE_NOTIFICATION = "authenticator_live_notification_enabled"
        private const val KEY_AUTH_UNIFIED_PROGRESS_BAR = "authenticator_unified_progress_bar"
        private const val KEY_UI_SCALE_PERCENT = "ui_scale_percent"
        private const val KEY_HAPTICS_LEVEL_NAME = "haptics_level_name"
        private const val KEY_REDUCE_MOTION_ENABLED = "reduce_motion_enabled"
        private const val KEY_CATPPUCCIN_FLAVOR_NAME = "catppuccin_flavor_name"
        private const val KEY_SEED_COLOR_NAME = "seed_color_name"
        private const val KEY_APP_LOCALE_TAG = "app_locale_tag"
        private const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
        private const val KEY_AUTO_BACKUP_INTERVAL_DAYS = "auto_backup_interval_days"
        private const val KEY_AUTO_BACKUP_MAX_RETAINED = "auto_backup_max_retained"
        private const val KEY_AUTO_BACKUP_REQUIRE_CHARGING = "auto_backup_require_charging"
        private const val KEY_SHOW_LIST_QUICK_COPY = "show_list_quick_copy"
        private const val KEY_ALLOW_ONLINE_FAVICON_FETCH = "allow_online_favicon_fetch"
        private const val KEY_VAULT_CARD_CONTENT_MODE = "vault_card_content_mode"
    }
}
