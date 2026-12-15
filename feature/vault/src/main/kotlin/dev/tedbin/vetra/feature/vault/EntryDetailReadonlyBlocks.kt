package dev.tedbin.vetra.feature.vault

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryKind

internal const val BLOCK_ORDER_FIELD_KEY = "VETRA_BLOCK_ORDER"

internal enum class EntryDetailBlockId(val wireId: String) {
    CREDENTIALS("credentials"),
    TOTP("totp"),
    URLS("urls"),
    NOTES("notes"),
    CUSTOM_FIELDS("custom_fields"),
    SPECIAL_DATA("special_data"),
}

internal fun defaultDetailBlockOrder(kind: EntryKind): List<EntryDetailBlockId> = when (kind) {
    EntryKind.SecureNote -> listOf(
        EntryDetailBlockId.NOTES,
        EntryDetailBlockId.CREDENTIALS,
        EntryDetailBlockId.TOTP,
        EntryDetailBlockId.URLS,
        EntryDetailBlockId.CUSTOM_FIELDS,
        EntryDetailBlockId.SPECIAL_DATA,
    )
    else -> listOf(
        EntryDetailBlockId.CREDENTIALS,
        EntryDetailBlockId.TOTP,
        EntryDetailBlockId.URLS,
        EntryDetailBlockId.NOTES,
        EntryDetailBlockId.CUSTOM_FIELDS,
        EntryDetailBlockId.SPECIAL_DATA,
    )
}

internal fun parseBlockOrder(
    customFields: List<CustomFieldMeta>,
    kind: EntryKind = EntryKind.Login,
): List<EntryDetailBlockId> {
    val defaultOrder = defaultDetailBlockOrder(kind)
    val raw = customFields
        .firstOrNull { it.key == BLOCK_ORDER_FIELD_KEY }
        ?.plainValue
        ?.trim()
        .orEmpty()
    if (raw.isEmpty()) return defaultOrder

    val byWireId = EntryDetailBlockId.entries.associateBy { it.wireId }
    val parsed = raw.split(',')
        .mapNotNull { token -> byWireId[token.trim().lowercase()] }
        .distinct()
    return (parsed + defaultOrder).distinct()
}

/**
 * Splits multi-line URLs strictly on line breaks so URLs containing commas remain intact.
 */
internal fun splitMultiLineUrls(rawUrls: List<String>): List<String> = rawUrls
    .flatMap { raw -> raw.split('\n', '\r') }
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .distinct()

private val EXPLICIT_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

/**
 * Validates and normalizes a URL for external browser launch, blocking non-http(s) schemes
 * such as `javascript:`, `file:`, `intent:`, `content:`, and `data:`.
 */
internal fun normalizeLaunchableHttpUrl(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
    val lower = trimmed.lowercase()
    return when {
        lower.startsWith("https://") || lower.startsWith("http://") -> {
            val hostPart = trimmed.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
            if (hostPart.isBlank()) null else trimmed
        }
        EXPLICIT_SCHEME_REGEX.containsMatchIn(trimmed) -> null
        trimmed.startsWith("//") -> null
        else -> "https://$trimmed"
    }
}

internal enum class SpecialReadonlyKind {
    WIFI,
    SSH,
    GPG,
    AI_KEY,
    BARCODE,
    STRUCTURED_JSON,
}

@Immutable
internal data class SpecialReadonlyField(
    val label: String,
    val value: String?,
    val isSensitive: Boolean,
    val protectedVaultKey: String? = null,
)

@Immutable
internal data class SpecialReadonlyBlock(
    val kind: SpecialReadonlyKind,
    val sourceKey: String,
    val fields: List<SpecialReadonlyField>,
)

private val SENSITIVE_KEY_TOKENS = listOf(
    "password", "passphrase", "private", "secret", "token", "api_key", "apikey", "psk", "pin", "cvv",
)

private fun isSensitiveKeyName(key: String): Boolean {
    val lower = key.lowercase()
    return SENSITIVE_KEY_TOKENS.any { lower.contains(it) }
}

private fun classifySpecialKey(key: String, plainValue: String?): SpecialReadonlyKind? {
    val lower = key.lowercase()
    return when {
        lower == "monica_wifi_data" || lower.contains("wifi_data") -> SpecialReadonlyKind.WIFI
        lower == "monica_ssh_private_key" || lower.contains("ssh_private") || lower.contains("ssh_key") -> SpecialReadonlyKind.SSH
        lower.startsWith("monica_gpg") || lower.contains("gpg_key") || lower.contains("pgp_private") -> SpecialReadonlyKind.GPG
        lower.startsWith("monica_ai") || lower.contains("openai_api") || lower.contains("anthropic_api") || lower.contains("gemini_api") -> SpecialReadonlyKind.AI_KEY
        lower.startsWith("monica_barcode") || lower == "barcode_data" -> SpecialReadonlyKind.BARCODE
        plainValue != null && plainValue.trim().let { it.startsWith("{") && it.endsWith("}") } -> SpecialReadonlyKind.STRUCTURED_JSON
        else -> null
    }
}

private class SimpleJsonParser(private val s: String) {
    private var i = 0
    private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
    fun parseObject(): Map<String, Any?>? {
        ws(); if (i >= s.length || s[i] != '{') return null
        i++; val map = LinkedHashMap<String, Any?>(); ws()
        if (i < s.length && s[i] == '}') { i++; return map }
        while (i < s.length) {
            ws(); val k = parseString() ?: return null
            ws(); if (i >= s.length || s[i] != ':') return null; i++
            map[k] = parseValue()
            ws(); if (i >= s.length) return null
            if (s[i] == '}') { i++; return map }
            if (s[i] != ',') return null; i++
        }
        return null
    }
    private fun parseArray(): List<Any?>? {
        i++; val list = mutableListOf<Any?>(); ws()
        if (i < s.length && s[i] == ']') { i++; return list }
        while (i < s.length) {
            list += parseValue(); ws(); if (i >= s.length) return null
            if (s[i] == ']') { i++; return list }
            if (s[i] != ',') return null; i++
        }
        return null
    }
    private fun parseValue(): Any? {
        ws(); if (i >= s.length) return null
        return when (s[i]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            else -> {
                val start = i
                while (i < s.length && s[i] !in ",}]" && !s[i].isWhitespace()) i++
                val tok = s.substring(start, i)
                if (tok == "null") null else tok
            }
        }
    }
    private fun parseString(): String? {
        if (i >= s.length || s[i] != '"') return null; i++
        val sb = StringBuilder()
        while (i < s.length) {
            val c = s[i++]
            if (c == '"') return sb.toString()
            if (c == '\\' && i < s.length) {
                when (val e = s[i++]) {
                    'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                    'u' -> if (i + 4 <= s.length) {
                        s.substring(i, i + 4).toIntOrNull(16)?.let { sb.append(it.toChar()) }; i += 4
                    }
                    else -> sb.append(e)
                }
            } else sb.append(c)
        }
        return null
    }
}

private fun flattenJsonMap(prefix: String, map: Map<String, Any?>, out: MutableList<SpecialReadonlyField>) {
    for ((k, raw) in map) {
        val label = if (prefix.isEmpty()) k else "$prefix.$k"
        when (raw) {
            null -> Unit
            is Map<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                flattenJsonMap(label, raw as Map<String, Any?>, out)
            }
            is List<*> -> {
                val joined = raw.mapNotNull { it?.toString() }.joinToString(", ")
                if (joined.isNotBlank()) out += SpecialReadonlyField(label, joined, isSensitiveKeyName(k))
            }
            else -> {
                val txt = raw.toString()
                if (txt.isNotBlank()) out += SpecialReadonlyField(label, txt, isSensitiveKeyName(k))
            }
        }
    }
}

internal fun extractSpecialReadonlyBlocks(
    customFields: List<CustomFieldMeta>,
    reservedKeys: Set<String>,
): Pair<List<SpecialReadonlyBlock>, Set<String>> {
    val blocks = mutableListOf<SpecialReadonlyBlock>()
    val consumedKeys = mutableSetOf<String>()

    customFields.forEach { field ->
        if (field.key == BLOCK_ORDER_FIELD_KEY || field.key in reservedKeys || isPasskeyUnderlyingFieldKey(field.key)) return@forEach
        val kind = classifySpecialKey(field.key, field.plainValue) ?: return@forEach

        val parsedFields = mutableListOf<SpecialReadonlyField>()
        val trimmed = field.plainValue?.trim()
        if (!field.isProtected && trimmed != null && trimmed.startsWith("{") && trimmed.endsWith("}")) {
            val parsedObj = SimpleJsonParser(trimmed).parseObject()
            if (parsedObj != null) {
                flattenJsonMap("", parsedObj, parsedFields)
            }
        }
        if (parsedFields.isEmpty()) {
            parsedFields += SpecialReadonlyField(
                label = field.key,
                value = field.plainValue,
                isSensitive = field.isProtected || isSensitiveKeyName(field.key) ||
                    kind == SpecialReadonlyKind.SSH || kind == SpecialReadonlyKind.GPG || kind == SpecialReadonlyKind.AI_KEY,
                protectedVaultKey = if (field.isProtected) field.key else null,
            )
        }

        blocks += SpecialReadonlyBlock(
            kind = kind,
            sourceKey = field.key,
            fields = parsedFields,
        )
        consumedKeys += field.key
    }

    return blocks to consumedKeys
}

internal val DetailVisibilityOffIcon: ImageVector
    get() = VetraIcons.VisibilityOff
