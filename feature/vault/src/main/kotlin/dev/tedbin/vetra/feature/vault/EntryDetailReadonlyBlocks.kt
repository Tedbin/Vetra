package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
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

internal val DetailVisibilityOffIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "DetailVisibilityOff",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 7f)
            curveTo(14.76f, 7f, 17f, 9.24f, 17f, 12f)
            curveTo(17f, 12.65f, 16.87f, 13.26f, 16.64f, 13.83f)
            lineTo(19.56f, 16.75f)
            curveTo(21.07f, 15.49f, 22.26f, 13.86f, 22.99f, 12f)
            curveTo(21.26f, 7.61f, 16.99f, 4.5f, 11.99f, 4.5f)
            curveTo(10.59f, 4.5f, 9.25f, 4.75f, 8.01f, 5.2f)
            lineTo(10.17f, 7.36f)
            curveTo(10.74f, 7.13f, 11.35f, 7f, 12f, 7f)
            close()
            moveTo(2f, 4.27f)
            lineTo(4.28f, 6.55f)
            lineTo(4.74f, 7.01f)
            curveTo(3.08f, 8.3f, 1.78f, 10.02f, 1f, 12f)
            curveTo(2.73f, 16.39f, 7f, 19.5f, 12f, 19.5f)
            curveTo(13.55f, 19.5f, 15.03f, 19.2f, 16.38f, 18.66f)
            lineTo(16.8f, 19.08f)
            lineTo(19.73f, 22f)
            lineTo(21f, 20.73f)
            lineTo(3.27f, 3f)
            lineTo(2f, 4.27f)
            close()
            moveTo(7.53f, 9.8f)
            lineTo(9.08f, 11.35f)
            curveTo(9.03f, 11.56f, 9f, 11.78f, 9f, 12f)
            curveTo(9f, 13.66f, 10.34f, 15f, 12f, 15f)
            curveTo(12.22f, 15f, 12.44f, 14.97f, 12.65f, 14.92f)
            lineTo(14.2f, 16.47f)
            curveTo(13.53f, 16.8f, 12.79f, 17f, 12f, 17f)
            curveTo(9.24f, 17f, 7f, 14.76f, 7f, 12f)
            curveTo(7f, 11.21f, 7.2f, 10.47f, 7.53f, 9.8f)
            close()
        }
    }.build()
}

@Composable
internal fun EntryDetailSpecialBlocksSection(
    blocks: List<SpecialReadonlyBlock>,
    revealedProtectedFields: Map<String, String>,
    isScreenRecordingActive: Boolean,
    onToggleRevealProtectedField: (String) -> Unit,
    onQuickCopyProtectedField: (String) -> Unit,
    onCopyPlain: (label: String, value: String) -> Unit,
    onShowQr: (DetailQrPayload) -> Unit,
) {
    if (blocks.isEmpty()) return
    var localRevealedKeys by remember(blocks) { mutableStateOf<Set<String>>(emptySet()) }

    blocks.forEach { block ->
        val headerTitle = when (block.kind) {
            SpecialReadonlyKind.WIFI -> stringResource(R.string.detail_special_wifi)
            SpecialReadonlyKind.SSH -> stringResource(R.string.detail_special_ssh)
            SpecialReadonlyKind.GPG -> stringResource(R.string.detail_special_gpg)
            SpecialReadonlyKind.AI_KEY -> stringResource(R.string.detail_special_ai_key)
            SpecialReadonlyKind.BARCODE -> stringResource(R.string.detail_special_barcode)
            SpecialReadonlyKind.STRUCTURED_JSON -> "${stringResource(R.string.detail_special_structured_json)} · ${block.sourceKey}"
        }
        val preferredFormat = if (block.kind == SpecialReadonlyKind.BARCODE) {
            DetailCodeFormat.Code128
        } else {
            DetailCodeFormat.QrCode
        }
        VetraConnectedCardGroup(
            title = headerTitle,
            headerTrailing = {
                Text(
                    text = stringResource(R.string.detail_special_readonly_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        ) {
            block.fields.forEachIndexed { index, field ->
                val protectedKey = field.protectedVaultKey
                val localKey = "${block.sourceKey}::${field.label}"
                val isRevealed = when {
                    isScreenRecordingActive -> false
                    protectedKey != null -> revealedProtectedFields.containsKey(protectedKey)
                    field.isSensitive -> localKey in localRevealedKeys
                    else -> true
                }
                val displayValue = when {
                    !isRevealed -> "••••••••••••"
                    protectedKey != null -> revealedProtectedFields[protectedKey].orEmpty()
                    else -> field.value.orEmpty()
                }
                VetraConnectedCard(index = index, count = block.fields.size) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = field.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (isRevealed) {
                                SelectionContainer {
                                    Text(
                                        text = displayValue,
                                        style = if (field.isSensitive) VetraSecretTypography.passwordMono else MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            } else {
                                Text(text = displayValue, style = VetraSecretTypography.passwordMono)
                            }
                        }
                        if (field.isSensitive) {
                            FilledTonalIconButton(
                                enabled = !isScreenRecordingActive,
                                onClick = {
                                    if (protectedKey != null) {
                                        onToggleRevealProtectedField(protectedKey)
                                    } else {
                                        localRevealedKeys = if (localKey in localRevealedKeys) {
                                            localRevealedKeys - localKey
                                        } else {
                                            localRevealedKeys + localKey
                                        }
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = if (isRevealed) DetailVisibilityOffIcon else VetraActionIcons.Visibility,
                                    contentDescription = stringResource(if (isRevealed) R.string.detail_hide else R.string.detail_reveal),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (!isScreenRecordingActive && isRevealed && displayValue.isNotBlank()) {
                            FilledTonalIconButton(
                                onClick = { onShowQr(DetailQrPayload(field.label, displayValue, preferredFormat)) },
                            ) {
                                Icon(VetraIcons.QrCode, contentDescription = stringResource(R.string.detail_show_qr), modifier = Modifier.size(18.dp))
                            }
                        }
                        FilledTonalIconButton(
                            onClick = {
                                if (protectedKey != null) {
                                    onQuickCopyProtectedField(protectedKey)
                                } else if (!field.value.isNullOrBlank()) {
                                    onCopyPlain(field.label, field.value)
                                }
                            },
                        ) {
                            Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy_field, field.label), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
