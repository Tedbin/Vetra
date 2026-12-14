package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.EntryKind

const val VETRA_BLOCK_ORDER_KEY: String = "VETRA_BLOCK_ORDER"

enum class EntryContentBlock(val wireId: String) {
    CREDENTIALS("credentials"),
    TOTP("totp"),
    URLS("urls"),
    NOTES("notes"),
    CUSTOM_FIELDS("custom_fields"),
    ;

    companion object {
        fun fromWireId(raw: String): EntryContentBlock? =
            entries.firstOrNull { it.wireId.equals(raw.trim(), ignoreCase = true) }
    }
}

fun defaultEntryBlockOrder(kind: EntryKind): List<EntryContentBlock> = when (kind) {
    EntryKind.SecureNote -> listOf(
        EntryContentBlock.NOTES,
        EntryContentBlock.CUSTOM_FIELDS,
        EntryContentBlock.URLS,
        EntryContentBlock.CREDENTIALS,
        EntryContentBlock.TOTP,
    )
    EntryKind.BankCard, EntryKind.IdentityDoc -> listOf(
        EntryContentBlock.CREDENTIALS,
        EntryContentBlock.NOTES,
        EntryContentBlock.CUSTOM_FIELDS,
        EntryContentBlock.URLS,
        EntryContentBlock.TOTP,
    )
    EntryKind.TotpOnly, EntryKind.SteamGuard -> listOf(
        EntryContentBlock.TOTP,
        EntryContentBlock.CREDENTIALS,
        EntryContentBlock.URLS,
        EntryContentBlock.NOTES,
        EntryContentBlock.CUSTOM_FIELDS,
    )
    else -> listOf(
        EntryContentBlock.CREDENTIALS,
        EntryContentBlock.TOTP,
        EntryContentBlock.URLS,
        EntryContentBlock.NOTES,
        EntryContentBlock.CUSTOM_FIELDS,
    )
}

fun parseEntryBlockOrder(rawValue: String?, kind: EntryKind): List<EntryContentBlock> {
    val fallback = defaultEntryBlockOrder(kind)
    if (rawValue.isNullOrBlank()) return fallback
    val parsed = LinkedHashSet<EntryContentBlock>()
    rawValue.split(',').forEach { token ->
        EntryContentBlock.fromWireId(token)?.let { parsed.add(it) }
    }
    fallback.forEach { parsed.add(it) }
    return parsed.toList()
}

fun serializeEntryBlockOrder(order: List<EntryContentBlock>, kind: EntryKind): String? {
    val normalized = LinkedHashSet<EntryContentBlock>().apply {
        addAll(order)
        addAll(defaultEntryBlockOrder(kind))
    }.toList()
    if (normalized == defaultEntryBlockOrder(kind)) return null
    return normalized.joinToString(",") { it.wireId }
}

fun reorderEntryBlocks(
    order: List<EntryContentBlock>,
    fromIndex: Int,
    toIndex: Int,
): List<EntryContentBlock> {
    if (fromIndex == toIndex || fromIndex !in order.indices || toIndex !in order.indices) return order
    val mutable = order.toMutableList()
    val moved = mutable.removeAt(fromIndex)
    mutable.add(toIndex, moved)
    return mutable.toList()
}

fun moveEntryBlockUp(order: List<EntryContentBlock>, block: EntryContentBlock): List<EntryContentBlock> {
    val idx = order.indexOf(block)
    return if (idx > 0) reorderEntryBlocks(order, idx, idx - 1) else order
}

fun moveEntryBlockDown(order: List<EntryContentBlock>, block: EntryContentBlock): List<EntryContentBlock> {
    val idx = order.indexOf(block)
    return if (idx in 0 until order.lastIndex) reorderEntryBlocks(order, idx, idx + 1) else order
}

fun reorderVisibleBlocksInFullOrder(
    fullOrder: List<EntryContentBlock>,
    visibleBlocks: List<EntryContentBlock>,
    fromVisibleIndex: Int,
    toVisibleIndex: Int,
): List<EntryContentBlock> {
    if (fromVisibleIndex == toVisibleIndex ||
        fromVisibleIndex !in visibleBlocks.indices ||
        toVisibleIndex !in visibleBlocks.indices
    ) return fullOrder
    val fromBlock = visibleBlocks[fromVisibleIndex]
    val toBlock = visibleBlocks[toVisibleIndex]
    val fullFrom = fullOrder.indexOf(fromBlock)
    val fullTo = fullOrder.indexOf(toBlock)
    return reorderEntryBlocks(fullOrder, fullFrom, fullTo)
}

enum class EntryTitleError { REQUIRED }
enum class EntryTotpError { INVALID_FORMAT }
enum class CustomFieldKeyError { EMPTY, DUPLICATE, RESERVED }

data class EntryEditValidationResult(
    val titleError: EntryTitleError?,
    val totpError: EntryTotpError?,
) {
    val isValid: Boolean get() = titleError == null && totpError == null
}

fun validateEntryTitle(title: String): EntryTitleError? =
    if (title.isBlank()) EntryTitleError.REQUIRED else null

/**
 * Zero-String CharSequence validator for TOTP input (`otpauth://...` URI or raw Base32 secret).
 * Avoids `.toString()` / `.substring()` allocations so secret buffers are never copied onto JVM String heap.
 */
fun validateTotpUriOrSecret(
    raw: CharSequence,
    clearExistingTotp: Boolean = false,
): EntryTotpError? {
    if (clearExistingTotp) return null
    val len = raw.length
    var start = 0
    while (start < len && raw[start].isWhitespace()) start += 1
    var end = len
    while (end > start && raw[end - 1].isWhitespace()) end -= 1
    if (start >= end) return null

    return if (startsWithIgnoreCase(raw, start, end, "otpauth://")) {
        if (isValidOtpAuthUri(raw, start, end)) null else EntryTotpError.INVALID_FORMAT
    } else {
        if (isValidBase32Range(raw, start, end, allowSeparators = true)) null else EntryTotpError.INVALID_FORMAT
    }
}

fun validateCustomFieldKey(
    rawKey: String,
    kind: EntryKind,
    existingPlainKeys: Collection<String>,
    existingProtectedKeys: Collection<String>,
): CustomFieldKeyError? {
    val trimmed = rawKey.trim()
    if (trimmed.isEmpty()) return CustomFieldKeyError.EMPTY
    if (trimmed in reservedCustomFieldKeysFor(kind)) return CustomFieldKeyError.RESERVED
    val exists = existingPlainKeys.any { it.equals(trimmed, ignoreCase = true) } ||
        existingProtectedKeys.any { it.equals(trimmed, ignoreCase = true) }
    return if (exists) CustomFieldKeyError.DUPLICATE else null
}

fun validateEntryEditForm(
    title: String,
    totpInput: CharSequence,
    clearExistingTotp: Boolean,
): EntryEditValidationResult = EntryEditValidationResult(
    titleError = validateEntryTitle(title),
    totpError = validateTotpUriOrSecret(totpInput, clearExistingTotp),
)

private fun startsWithIgnoreCase(seq: CharSequence, start: Int, end: Int, prefix: String): Boolean {
    if (end - start < prefix.length) return false
    for (i in prefix.indices) {
        if (seq[start + i].lowercaseChar() != prefix[i].lowercaseChar()) return false
    }
    return true
}

private fun isValidOtpAuthUri(seq: CharSequence, start: Int, end: Int): Boolean {
    val afterScheme = start + "otpauth://".length
    val hasValidType = startsWithIgnoreCase(seq, afterScheme, end, "totp/") ||
        startsWithIgnoreCase(seq, afterScheme, end, "hotp/") ||
        startsWithIgnoreCase(seq, afterScheme, end, "steam/")
    if (!hasValidType) return false

    var queryStart = -1
    for (i in afterScheme until end) {
        if (seq[i].isWhitespace()) return false
        if (seq[i] == '?') {
            queryStart = i + 1
            break
        }
    }
    if (queryStart < 0 || queryStart >= end) return false

    var paramStart = queryStart
    while (paramStart < end) {
        var paramEnd = paramStart
        while (paramEnd < end && seq[paramEnd] != '&') paramEnd += 1
        var eqIdx = -1
        for (i in paramStart until paramEnd) {
            if (seq[i] == '=') {
                eqIdx = i
                break
            }
        }
        if (eqIdx > paramStart && eqIdx - paramStart == 6 && startsWithIgnoreCase(seq, paramStart, eqIdx, "secret")) {
            val valStart = eqIdx + 1
            if (valStart < paramEnd && isValidBase32Range(seq, valStart, paramEnd, allowSeparators = false)) {
                return true
            }
            return false
        }
        paramStart = paramEnd + 1
    }
    return false
}

private fun isValidBase32Range(
    seq: CharSequence,
    start: Int,
    end: Int,
    allowSeparators: Boolean,
): Boolean {
    var payloadChars = 0
    var seenPadding = false
    var i = start
    while (i < end) {
        val c = seq[i]
        when {
            allowSeparators && (c == ' ' || c == '-') -> i += 1
            c == '=' -> {
                seenPadding = true
                i += 1
            }
            !allowSeparators && c == '%' && i + 2 < end && seq[i + 1] == '3' && seq[i + 2].uppercaseChar() == 'D' -> {
                seenPadding = true
                i += 3
            }
            !seenPadding && (c in 'A'..'Z' || c in 'a'..'z' || c in '2'..'7') -> {
                payloadChars += 1
                i += 1
            }
            else -> return false
        }
    }
    return payloadChars >= 8
}

internal fun supportedEntryBlocksFor(kind: EntryKind): Set<EntryContentBlock> = when (kind) {
    EntryKind.SecureNote -> setOf(EntryContentBlock.NOTES, EntryContentBlock.CUSTOM_FIELDS)
    EntryKind.BankCard, EntryKind.IdentityDoc -> setOf(
        EntryContentBlock.CREDENTIALS,
        EntryContentBlock.NOTES,
        EntryContentBlock.CUSTOM_FIELDS,
    )
    else -> EntryContentBlock.entries.toSet()
}

internal fun resolveVisibleEntryBlocks(
    blockOrder: List<EntryContentBlock>,
    kind: EntryKind,
    hasExistingTotp: Boolean,
    hasTotpInput: Boolean,
    hasUrls: Boolean,
    hasNotes: Boolean,
    hasCustomFields: Boolean,
    explicitlyShown: Set<EntryContentBlock>,
): List<EntryContentBlock> {
    val supported = supportedEntryBlocksFor(kind)
    return blockOrder.filter { block ->
        if (block !in supported) return@filter false
        when (block) {
            EntryContentBlock.CREDENTIALS -> kind != EntryKind.SecureNote
            EntryContentBlock.TOTP -> kind == EntryKind.TotpOnly ||
                kind == EntryKind.SteamGuard ||
                hasExistingTotp ||
                hasTotpInput ||
                block in explicitlyShown
            EntryContentBlock.URLS -> kind == EntryKind.Login || hasUrls || block in explicitlyShown
            EntryContentBlock.NOTES -> kind == EntryKind.SecureNote || hasNotes || block in explicitlyShown
            EntryContentBlock.CUSTOM_FIELDS -> hasCustomFields || block in explicitlyShown
        }
    }
}
