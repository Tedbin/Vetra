package dev.tedbin.vetra.feature.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import dev.tedbin.vetra.core.designsystem.VetraUiScale
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

enum class PresetCustomFieldType(@param:StringRes val labelRes: Int) {
    TEXT(R.string.settings_custom_field_type_text),
    HIDDEN(R.string.settings_custom_field_type_hidden),
    EMAIL(R.string.settings_custom_field_type_email),
    PHONE(R.string.settings_custom_field_type_phone),
    DATE(R.string.settings_custom_field_type_date),
    ;

    companion object {
        fun fromName(raw: String?): PresetCustomFieldType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: TEXT
    }
}

@Immutable
data class PresetCustomFieldTemplate(
    val id: String,
    val name: String,
    val type: PresetCustomFieldType = PresetCustomFieldType.TEXT,
    val defaultMasked: Boolean = type == PresetCustomFieldType.HIDDEN,
)

/**
 * Local SharedPreferences store for non-secret Settings sub-page preferences and
 * reusable custom field templates (consumed by Settings and entry editors).
 */
object SettingsSubpagePreferences {
    const val PREFS_NAME: String = "vetra_settings_subpage_prefs"
    const val KEY_CUSTOM_FIELD_TEMPLATES: String = "preset_custom_field_templates_json"
    const val KEY_AUTOFILL_STRICT_MATCH: String = "autofill_strict_domain_match"
    const val KEY_AUTOFILL_PREFILL_AUTH: String = "autofill_prefill_auth"
    const val KEY_AUTOFILL_SAVE_PROMPT: String = "autofill_save_prompt"
    const val KEY_PASSKEY_STRICT_UV: String = "passkey_strict_user_verification"
    const val KEY_RECYCLE_BIN_ENABLED: String = "recycle_bin_enabled"
    const val KEY_RECYCLE_BIN_RETENTION_DAYS: String = "recycle_bin_retention_days"
    const val KEY_DOCK_AUTO_HIDE_SINGLE_TAB: String = "dock_auto_hide_single_tab"
    const val KEY_INTERFACE_SCALE_PERCENT: String = "interface_scale_percent"

    const val MIN_SCALE_PERCENT: Int = 85
    const val MAX_SCALE_PERCENT: Int = 115
    const val DEFAULT_SCALE_PERCENT: Int = 100

    val TRASH_RETENTION_PRESETS: List<Int> = listOf(0, 7, 15, 30, 60, 90)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadCustomFieldTemplates(context: Context): List<PresetCustomFieldTemplate> =
        deserializeTemplates(prefs(context).getString(KEY_CUSTOM_FIELD_TEMPLATES, null))

    fun saveCustomFieldTemplates(context: Context, templates: List<PresetCustomFieldTemplate>) {
        prefs(context).edit()
            .putString(KEY_CUSTOM_FIELD_TEMPLATES, serializeTemplates(templates))
            .apply()
    }

    fun serializeTemplates(templates: List<PresetCustomFieldTemplate>): String {
        val array = JSONArray()
        templates.forEach { item ->
            val obj = JSONObject()
                .put("id", item.id)
                .put("name", item.name)
                .put("type", item.type.name)
                .put("defaultMasked", item.defaultMasked)
            array.put(obj)
        }
        return array.toString()
    }

    fun deserializeTemplates(raw: String?): List<PresetCustomFieldTemplate> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    if (id.isNotEmpty() && name.isNotEmpty()) {
                        val type = PresetCustomFieldType.fromName(obj.optString("type"))
                        val masked = obj.optBoolean("defaultMasked", type == PresetCustomFieldType.HIDDEN)
                        add(PresetCustomFieldTemplate(id = id, name = name, type = type, defaultMasked = masked))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun loadAutofillStrictMatch(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTOFILL_STRICT_MATCH, false)

    fun saveAutofillStrictMatch(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTOFILL_STRICT_MATCH, enabled).apply()
    }

    fun loadAutofillPreFillAuth(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTOFILL_PREFILL_AUTH, true)

    fun saveAutofillPreFillAuth(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTOFILL_PREFILL_AUTH, enabled).apply()
    }

    fun loadAutofillSavePrompt(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTOFILL_SAVE_PROMPT, true)

    fun saveAutofillSavePrompt(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTOFILL_SAVE_PROMPT, enabled).apply()
    }

    fun loadPasskeyStrictUv(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PASSKEY_STRICT_UV, true)

    fun savePasskeyStrictUv(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PASSKEY_STRICT_UV, enabled).apply()
    }

    fun loadRecycleBinEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_RECYCLE_BIN_ENABLED, true)

    fun saveRecycleBinEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_RECYCLE_BIN_ENABLED, enabled).apply()
    }

    fun loadRecycleBinRetentionDays(context: Context, fallback: Int): Int {
        val p = prefs(context)
        return if (p.contains(KEY_RECYCLE_BIN_RETENTION_DAYS)) {
            p.getInt(KEY_RECYCLE_BIN_RETENTION_DAYS, fallback)
        } else {
            fallback
        }
    }

    fun saveRecycleBinRetentionDays(context: Context, days: Int) {
        prefs(context).edit().putInt(KEY_RECYCLE_BIN_RETENTION_DAYS, days.coerceIn(0, 90)).apply()
    }

    fun loadDockAutoHideSingleTab(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DOCK_AUTO_HIDE_SINGLE_TAB, false)

    fun saveDockAutoHideSingleTab(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DOCK_AUTO_HIDE_SINGLE_TAB, enabled).apply()
    }

    fun loadInterfaceScalePercent(context: Context, fallbackUiScale: VetraUiScale): Int {
        val p = prefs(context)
        val fallback = (fallbackUiScale.scaleFactor * 100f).roundToInt()
        return p.getInt(KEY_INTERFACE_SCALE_PERCENT, fallback).coerceIn(MIN_SCALE_PERCENT, MAX_SCALE_PERCENT)
    }

    fun saveInterfaceScalePercent(context: Context, percent: Int) {
        prefs(context).edit()
            .putInt(KEY_INTERFACE_SCALE_PERCENT, percent.coerceIn(MIN_SCALE_PERCENT, MAX_SCALE_PERCENT))
            .apply()
    }

    fun mapPercentToUiScale(percent: Int): VetraUiScale = when {
        percent <= 95 -> VetraUiScale.COMPACT
        percent >= 105 -> VetraUiScale.LARGE
        else -> VetraUiScale.STANDARD
    }

    fun computeEquivalentDpi(baseDpi: Int, percent: Int): Int {
        val safeBase = baseDpi.coerceAtLeast(120)
        val safePercent = percent.coerceIn(MIN_SCALE_PERCENT, MAX_SCALE_PERCENT)
        return ((safeBase * safePercent) / 100f).roundToInt()
    }
}
