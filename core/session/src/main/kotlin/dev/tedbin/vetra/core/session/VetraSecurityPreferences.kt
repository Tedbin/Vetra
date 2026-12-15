package dev.tedbin.vetra.core.session

/**
 * Non-secret application preferences for active Single-KDBX binding, appearance,
 * language, icon fetching, screen capture protection, Autofill rules, security timers,
 * customizable dock, onboarding wizard, and M5 linked display/storage settings.
 *
 * Security invariant: NEVER stores master passwords, keyfile bytes, composite keys,
 * TOTP secrets, or entry data. Excluded from cloud backup via `data_extraction_rules.xml`.
 */
data class VetraSecurityPreferences(
    val activeVaultId: String = DEFAULT_VAULT_ID,
    val boundSafUri: String? = null,
    val boundVaultDisplayName: String = "default.kdbx",
    val boundKeyfileUri: String? = null,
    val boundKeyfileDisplayName: String? = null,
    val clipboardClearDelaySec: Int = 30,
    val autoLockBackgroundTimeoutSec: Int = 0,
    val screenCaptureProtectionEnabled: Boolean = true,
    val themeMode: String = "SYSTEM",
    val amoledBlack: Boolean = false,
    val colorPalette: String = "DYNAMIC_MONET",
    val glassEffectEnabled: Boolean = true,
    val solidHighContrastMode: Boolean = false,
    val languageTag: String = "",
    val faviconFetchEnabled: Boolean = false,
    val autoPromptBiometricOnLaunch: Boolean = true,
    val autofillExcludedPackages: Set<String> = emptySet(),
    val autofillSubdomainMatch: Boolean = true,
    val autofillAutoCopyTotp: Boolean = true,
    val vaultSortOrder: String = DEFAULT_VAULT_SORT_ORDER,
    val vaultGroupMode: String = DEFAULT_VAULT_GROUP_MODE,
    val vaultListDensity: String = DEFAULT_VAULT_LIST_DENSITY,
    val dockTabIds: List<String> = DEFAULT_DOCK_TAB_IDS,
    val onboardingCompleted: Boolean = false,
    val layoutPreset: String = DEFAULT_LAYOUT_PRESET,
    val recycleBinRetentionDays: Int = DEFAULT_RECYCLE_BIN_RETENTION_DAYS,
    val immediateFlushEnabled: Boolean = false,
    val authenticatorTwoColumn: Boolean = false,
    val authenticatorLiveNotificationEnabled: Boolean = false,
    val uiScalePercent: Int = DEFAULT_UI_SCALE_PERCENT,
    val hapticsLevelName: String = DEFAULT_HAPTICS_LEVEL,
    val reduceMotionEnabled: Boolean = false,
    val catppuccinFlavorName: String? = null,
    val seedColorName: String? = null,
    val appLocaleTag: String = "",
    val autoBackupEnabled: Boolean = false,
    val autoBackupIntervalDays: Int = 1,
    val autoBackupMaxRetainedCount: Int = 7,
    val autoBackupRequireCharging: Boolean = true,
    val showListQuickCopy: Boolean = true,
    val allowOnlineFaviconFetch: Boolean = false,
    val vaultCardContentMode: String = DEFAULT_CARD_CONTENT_MODE,
    val authenticatorUnifiedProgressBar: Boolean = false,
) {
    companion object {
        const val DEFAULT_VAULT_ID = "default"
        const val DEFAULT_VAULT_SORT_ORDER = "UPDATED_DESC"
        const val DEFAULT_VAULT_GROUP_MODE = "ALL"
        const val DEFAULT_VAULT_LIST_DENSITY = "COMFORTABLE"
        const val DEFAULT_LAYOUT_PRESET = "STANDARD"
        const val DEFAULT_RECYCLE_BIN_RETENTION_DAYS = 30
        const val MIN_RECYCLE_BIN_RETENTION_DAYS = 7
        const val MAX_RECYCLE_BIN_RETENTION_DAYS = 90
        const val DEFAULT_UI_SCALE_PERCENT = 100
        const val DEFAULT_HAPTICS_LEVEL = "LIGHT"
        const val MIN_DOCK_TABS = 2
        const val MAX_DOCK_TABS = 6

        const val CARD_CONTENT_SHOW_ALL = "SHOW_ALL"
        const val CARD_CONTENT_TITLE_USERNAME = "TITLE_USERNAME"
        const val CARD_CONTENT_TITLE_ONLY = "TITLE_ONLY"
        const val DEFAULT_CARD_CONTENT_MODE = CARD_CONTENT_SHOW_ALL

        const val DOCK_VAULT = "VAULT"
        const val DOCK_AUTHENTICATOR = "AUTHENTICATOR"
        const val DOCK_WALLET = "WALLET"
        const val DOCK_NOTES = "NOTES"
        const val DOCK_STEAM = "STEAM"
        const val DOCK_GENERATOR = "GENERATOR"
        const val DOCK_SETTINGS = "SETTINGS"

        // Retained strictly for compile compatibility; dropped cleanly by sanitizeDockTabIds.
        const val DOCK_PASSKEY = "PASSKEY"
        const val DOCK_TOOLS = "TOOLS"

        val SUPPORTED_DOCK_TAB_IDS: List<String> = listOf(
            DOCK_VAULT,
            DOCK_AUTHENTICATOR,
            DOCK_WALLET,
            DOCK_NOTES,
            DOCK_STEAM,
            DOCK_GENERATOR,
            DOCK_SETTINGS,
        )

        val REQUIRED_DOCK_TAB_IDS: Set<String> = setOf(DOCK_VAULT, DOCK_SETTINGS)

        val DEFAULT_DOCK_TAB_IDS: List<String> = listOf(
            DOCK_VAULT,
            DOCK_AUTHENTICATOR,
            DOCK_WALLET,
            DOCK_NOTES,
            DOCK_SETTINGS,
        )

        fun isValidDockTabCount(count: Int): Boolean = count in MIN_DOCK_TABS..MAX_DOCK_TABS

        fun sanitizeDockTabIds(raw: List<String>): List<String> {
            val cleaned = LinkedHashSet<String>()
            for (token in raw) {
                val normalized = token.trim().uppercase()
                if (normalized in SUPPORTED_DOCK_TAB_IDS) {
                    cleaned.add(normalized)
                }
            }
            val result = cleaned.toMutableList()
            if (DOCK_VAULT !in result) {
                result.add(0, DOCK_VAULT)
            }
            if (DOCK_SETTINGS !in result) {
                result.add(DOCK_SETTINGS)
            }
            while (result.size > MAX_DOCK_TABS) {
                val removableIdx = result.indexOfLast { it !in REQUIRED_DOCK_TAB_IDS }
                if (removableIdx < 0) break
                result.removeAt(removableIdx)
            }
            for (fallback in DEFAULT_DOCK_TAB_IDS) {
                if (result.size >= MIN_DOCK_TABS) break
                if (fallback !in result) {
                    val settingsIdx = result.indexOf(DOCK_SETTINGS)
                    if (settingsIdx >= 0) result.add(settingsIdx, fallback) else result.add(fallback)
                }
            }
            return result.toList()
        }

        fun normalizeCardContentMode(mode: String?): String = when (mode?.trim()?.uppercase()) {
            CARD_CONTENT_TITLE_USERNAME -> CARD_CONTENT_TITLE_USERNAME
            CARD_CONTENT_TITLE_ONLY -> CARD_CONTENT_TITLE_ONLY
            else -> CARD_CONTENT_SHOW_ALL
        }

        fun normalizeUiScalePercent(percent: Int): Int = when {
            percent <= 95 -> 90
            percent >= 105 -> 110
            else -> 100
        }

        fun normalizeHapticsLevel(level: String?): String = when (level?.trim()?.uppercase()) {
            "OFF" -> "OFF"
            "STRONG" -> "STRONG"
            else -> DEFAULT_HAPTICS_LEVEL
        }
    }
}
