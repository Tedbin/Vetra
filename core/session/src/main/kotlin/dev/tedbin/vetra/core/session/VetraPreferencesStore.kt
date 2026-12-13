package dev.tedbin.vetra.core.session

import android.content.Context
import android.content.SharedPreferences

/**
 * Non-secret application preferences for active Single-KDBX binding, appearance,
 * language, icon fetching, screen capture protection, Autofill rules, and security timers.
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
    val languageTag: String = "",
    val faviconFetchEnabled: Boolean = false,
    val autoPromptBiometricOnLaunch: Boolean = true,
    val autofillExcludedPackages: Set<String> = emptySet(),
    val autofillSubdomainMatch: Boolean = true,
    val autofillAutoCopyTotp: Boolean = true,
) {
    companion object {
        const val DEFAULT_VAULT_ID = "default"
    }
}

class VetraPreferencesStore(
    context: Context,
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(): VetraSecurityPreferences = VetraSecurityPreferences(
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
        languageTag = prefs.getString(KEY_LANGUAGE_TAG, "") ?: "",
        faviconFetchEnabled = prefs.getBoolean(KEY_FAVICON_ENABLED, false),
        autoPromptBiometricOnLaunch = prefs.getBoolean(KEY_AUTO_BIOMETRIC, true),
        autofillExcludedPackages = prefs.getStringSet(KEY_AUTOFILL_EXCLUDED, emptySet())
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet(),
        autofillSubdomainMatch = prefs.getBoolean(KEY_AUTOFILL_SUBDOMAIN, true),
        autofillAutoCopyTotp = prefs.getBoolean(KEY_AUTOFILL_AUTO_TOTP, true),
    )

    fun bindVault(vaultId: String, safUri: String?, displayName: String) {
        prefs.edit()
            .putString(KEY_VAULT_ID, vaultId)
            .putString(KEY_SAF_URI, safUri)
            .putString(KEY_VAULT_NAME, displayName)
            .remove(KEY_KEYFILE_URI)
            .remove(KEY_KEYFILE_NAME)
            .apply()
    }

    fun updateBoundKeyfile(uri: String?, displayName: String?) {
        prefs.edit()
            .putString(KEY_KEYFILE_URI, uri?.takeIf { it.isNotBlank() })
            .putString(KEY_KEYFILE_NAME, displayName?.takeIf { it.isNotBlank() })
            .apply()
    }

    fun updateClipboardClearDelaySec(seconds: Int) {
        prefs.edit().putInt(KEY_CLIPBOARD_DELAY_SEC, seconds.coerceIn(10, 120)).apply()
    }

    fun updateAutoLockBackgroundTimeoutSec(seconds: Int) {
        prefs.edit().putInt(KEY_AUTO_LOCK_SEC, seconds.coerceIn(0, 600)).apply()
    }

    fun updateScreenCaptureProtectionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SCREEN_CAPTURE_PROTECTION, enabled).apply()
    }

    fun updateAppearance(
        themeMode: String? = null,
        amoledBlack: Boolean? = null,
        colorPalette: String? = null,
        glassEffectEnabled: Boolean? = null,
        languageTag: String? = null,
    ) {
        prefs.edit().apply {
            if (themeMode != null) putString(KEY_THEME_MODE, themeMode)
            if (amoledBlack != null) putBoolean(KEY_AMOLED_BLACK, amoledBlack)
            if (colorPalette != null) putString(KEY_COLOR_PALETTE, colorPalette)
            if (glassEffectEnabled != null) putBoolean(KEY_GLASS_ENABLED, glassEffectEnabled)
            if (languageTag != null) putString(KEY_LANGUAGE_TAG, languageTag)
        }.apply()
    }

    fun updateFaviconFetchEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FAVICON_ENABLED, enabled).apply()
    }

    fun updateAutoPromptBiometricOnLaunch(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_BIOMETRIC, enabled).apply()
    }

    fun updateAutofillRules(
        excludedPackages: Set<String>? = null,
        subdomainMatch: Boolean? = null,
        autoCopyTotp: Boolean? = null,
    ) {
        prefs.edit().apply {
            if (excludedPackages != null) putStringSet(KEY_AUTOFILL_EXCLUDED, excludedPackages.toSet())
            if (subdomainMatch != null) putBoolean(KEY_AUTOFILL_SUBDOMAIN, subdomainMatch)
            if (autoCopyTotp != null) putBoolean(KEY_AUTOFILL_AUTO_TOTP, autoCopyTotp)
        }.apply()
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
        private const val KEY_LANGUAGE_TAG = "language_tag"
        private const val KEY_FAVICON_ENABLED = "favicon_fetch_enabled"
        private const val KEY_AUTO_BIOMETRIC = "auto_prompt_biometric"
        private const val KEY_AUTOFILL_EXCLUDED = "autofill_excluded_packages"
        private const val KEY_AUTOFILL_SUBDOMAIN = "autofill_subdomain_match"
        private const val KEY_AUTOFILL_AUTO_TOTP = "autofill_auto_copy_totp"
    }
}
