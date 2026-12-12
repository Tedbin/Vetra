package dev.tedbin.vetra.core.session

import android.content.Context
import android.content.SharedPreferences

/**
 * Non-secret application preferences for active Single-KDBX binding and security timers.
 *
 * Security invariant: NEVER stores master passwords, keyfile bytes, composite keys,
 * TOTP secrets, or entry data. Excluded from cloud backup via `data_extraction_rules.xml`.
 */
data class VetraSecurityPreferences(
    val activeVaultId: String = DEFAULT_VAULT_ID,
    val boundSafUri: String? = null,
    val boundVaultDisplayName: String = "default.kdbx",
    val clipboardClearDelaySec: Int = 30,
    val autoLockBackgroundTimeoutSec: Int = 0,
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
        clipboardClearDelaySec = prefs.getInt(KEY_CLIPBOARD_DELAY_SEC, 30).coerceIn(10, 120),
        autoLockBackgroundTimeoutSec = prefs.getInt(KEY_AUTO_LOCK_SEC, 0).coerceIn(0, 600),
    )

    fun bindVault(vaultId: String, safUri: String?, displayName: String) {
        prefs.edit()
            .putString(KEY_VAULT_ID, vaultId)
            .putString(KEY_SAF_URI, safUri)
            .putString(KEY_VAULT_NAME, displayName)
            .apply()
    }

    fun updateClipboardClearDelaySec(seconds: Int) {
        prefs.edit().putInt(KEY_CLIPBOARD_DELAY_SEC, seconds.coerceIn(10, 120)).apply()
    }

    fun updateAutoLockBackgroundTimeoutSec(seconds: Int) {
        prefs.edit().putInt(KEY_AUTO_LOCK_SEC, seconds.coerceIn(0, 600)).apply()
    }

    companion object {
        const val PREFS_NAME = "vetra_prefs"
        private const val KEY_VAULT_ID = "active_vault_id"
        private const val KEY_SAF_URI = "bound_saf_uri"
        private const val KEY_VAULT_NAME = "bound_vault_display_name"
        private const val KEY_CLIPBOARD_DELAY_SEC = "clipboard_clear_delay_sec"
        private const val KEY_AUTO_LOCK_SEC = "auto_lock_background_timeout_sec"
    }
}
