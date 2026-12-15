package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import java.net.URI
import java.util.Locale

internal enum class VaultEmptyStateKind {
    EMPTY_VAULT,
    NO_SEARCH_OR_FILTER_MATCH,
    EMPTY_RECYCLE_BIN,
}

internal fun resolveVaultEmptyState(
    isRecycleBinSelected: Boolean,
    searchQuery: String,
    selectedKind: EntryKind?,
    selectedTag: String?,
    favoritesOnly: Boolean,
): VaultEmptyStateKind = when {
    isRecycleBinSelected -> VaultEmptyStateKind.EMPTY_RECYCLE_BIN
    searchQuery.isNotBlank() || selectedKind != null || selectedTag != null || favoritesOnly ->
        VaultEmptyStateKind.NO_SEARCH_OR_FILTER_MATCH
    else -> VaultEmptyStateKind.EMPTY_VAULT
}

internal object VaultListPrivacyFormatter {
    fun formatEntryListSubtitle(
        entry: EntrySummary,
        maskedNoteSummary: String,
    ): String {
        val raw = entry.subtitle.trim()
        return when (entry.kind) {
            EntryKind.BankCard -> maskBankCardLastFour(raw)
            EntryKind.SecureNote -> if (raw.isBlank()) "" else maskedNoteSummary
            else -> raw
        }
    }

    fun maskBankCardLastFour(rawSubtitle: String): String {
        val digits = rawSubtitle.filter { it.isDigit() }
        return if (digits.length >= 4) "•••• ${digits.takeLast(4)}" else "•••• ••••"
    }
}

/**
 * Physical pull-to-search damping, visual list displacement, and commit-on-release rules (§2.3).
 * Ensures the list displaces smoothly via `graphicsLayer { translationY = ... }` without
 * mid-scroll layout jumps or premature keyboard popups mid-drag.
 */
internal object PullToSearchPhysics {
    const val DAMPING_FACTOR = 0.55f
    const val MAX_PULL_RATIO = 1.35f

    fun applyDamping(currentPx: Float, deltaY: Float, thresholdPx: Float): Float {
        if (thresholdPx <= 0f) return 0f
        return (currentPx + deltaY * DAMPING_FACTOR).coerceIn(0f, thresholdPx * MAX_PULL_RATIO)
    }

    fun progress(currentPx: Float, thresholdPx: Float): Float {
        if (thresholdPx <= 0f) return 0f
        return (currentPx / thresholdPx).coerceIn(0f, 1f)
    }

    /**
     * Rubber-band visual translation (in px) for the displaced list content (`graphicsLayer`).
     * Linearly responsive before threshold and smoothly asymptotic past threshold.
     */
    fun visualDisplacementPx(currentPx: Float, thresholdPx: Float): Float {
        if (thresholdPx <= 0f || currentPx <= 0f) return 0f
        val clamped = currentPx.coerceIn(0f, thresholdPx * MAX_PULL_RATIO)
        return if (clamped <= thresholdPx) {
            clamped
        } else {
            val overflow = clamped - thresholdPx
            val maxExtra = thresholdPx * (MAX_PULL_RATIO - 1f)
            thresholdPx + maxExtra * (overflow / (overflow + thresholdPx))
        }
    }

    /**
     * Commit-on-release predicate (§2.3): search activates only when the user releases at or
     * past the pull threshold, never mid-drag.
     */
    fun shouldCommitOnRelease(currentPx: Float, thresholdPx: Float): Boolean =
        thresholdPx > 0f && currentPx >= thresholdPx

    /**
     * True on the exact drag step that crosses from below threshold to armed/ready state.
     */
    fun crossedThreshold(previousPx: Float, currentPx: Float, thresholdPx: Float): Boolean =
        thresholdPx > 0f && previousPx < thresholdPx && currentPx >= thresholdPx
}

internal fun normalizeEntryDomain(entry: EntrySummary): String? {
    val firstUrl = entry.urls.firstOrNull { it.isNotBlank() }?.trim() ?: return null
    val normalized = if ("://" in firstUrl) firstUrl else "https://$firstUrl"
    val host = runCatching { URI(normalized).host }.getOrNull()?.trim()?.lowercase(Locale.ROOT)
    if (host.isNullOrBlank()) return null
    return host.removePrefix("www.").removePrefix("m.").takeIf { it.isNotBlank() }
}

/**
 * Resolves a non-empty display title for list rows, avatars, sorting, and alphabet indexing:
 * `title -> username (subtitle) -> urlHost -> unnamedFallback`.
 */
internal fun resolveEntryDisplayTitle(
    entry: EntrySummary,
    unnamedFallback: String,
): String {
    val trimmedTitle = entry.title.trim()
    if (trimmedTitle.isNotEmpty()) return trimmedTitle
    val trimmedUsername = entry.subtitle.trim()
    if (trimmedUsername.isNotEmpty()) return trimmedUsername
    val host = normalizeEntryDomain(entry)
    if (!host.isNullOrBlank()) return host
    return unnamedFallback
}

internal fun resolveVaultListEndPaddingDp(alphabetLetterCount: Int): Int =
    if (alphabetLetterCount >= 2) 24 else 0

internal sealed interface VaultListSlot {
    data class Single(val entry: EntrySummary) : VaultListSlot
    data class DomainStack(
        val domain: String,
        val entries: List<EntrySummary>,
        val isExpanded: Boolean,
    ) : VaultListSlot
}

internal fun buildSmartStackedItems(
    entries: List<EntrySummary>,
    expandedDomains: Set<String>,
    enableStacking: Boolean,
): List<VaultListSlot> {
    if (!enableStacking || entries.size < 2) {
        return entries.map { VaultListSlot.Single(it) }
    }
    val countsByDomain = HashMap<String, Int>()
    val domainByUuid = HashMap<String, String?>()
    for (entry in entries) {
        val domain = if (entry.kind == EntryKind.Login) normalizeEntryDomain(entry) else null
        domainByUuid[entry.uuid] = domain
        if (domain != null) countsByDomain[domain] = (countsByDomain[domain] ?: 0) + 1
    }
    val slots = mutableListOf<VaultListSlot>()
    val emittedDomains = HashSet<String>()
    val entriesByDomain = entries
        .filter { domainByUuid[it.uuid] != null }
        .groupBy { domainByUuid[it.uuid]!! }

    for (entry in entries) {
        val domain = domainByUuid[entry.uuid]
        if (domain != null && (countsByDomain[domain] ?: 0) >= 2) {
            if (emittedDomains.add(domain)) {
                slots += VaultListSlot.DomainStack(
                    domain = domain,
                    entries = entriesByDomain[domain].orEmpty(),
                    isExpanded = domain in expandedDomains,
                )
            }
        } else {
            slots += VaultListSlot.Single(entry)
        }
    }
    return slots
}

internal fun entryAlphabetBucket(title: String): Char {
    val ch = title.trim().firstOrNull()?.uppercaseChar() ?: '#'
    return if (ch in 'A'..'Z') ch else '#'
}

internal fun resolveAlphabetTargetLazyIndex(
    slots: List<VaultListSlot>,
    targetLetter: Char,
    leadingItemOffset: Int = 0,
    unnamedFallback: String = "",
): Int {
    var cursor = leadingItemOffset
    for (slot in slots) {
        when (slot) {
            is VaultListSlot.Single -> {
                if (entryAlphabetBucket(resolveEntryDisplayTitle(slot.entry, unnamedFallback)) == targetLetter) return cursor
                cursor += 1
            }
            is VaultListSlot.DomainStack -> {
                val headerMatches = entryAlphabetBucket(slot.domain) == targetLetter ||
                    slot.entries.any { entryAlphabetBucket(resolveEntryDisplayTitle(it, unnamedFallback)) == targetLetter }
                if (!slot.isExpanded) {
                    if (headerMatches) return cursor
                    cursor += 1
                } else {
                    if (entryAlphabetBucket(slot.domain) == targetLetter) return cursor
                    val childIdx = slot.entries.indexOfFirst { entryAlphabetBucket(resolveEntryDisplayTitle(it, unnamedFallback)) == targetLetter }
                    if (childIdx >= 0) return cursor + 1 + childIdx
                    cursor += 1 + slot.entries.size
                }
            }
        }
    }
    return -1
}

internal fun resolveGroupedAlphabetLazyIndex(
    groupedSections: List<Pair<EntryKind, List<EntrySummary>>>,
    targetLetter: Char,
    leadingItemOffset: Int = 0,
    unnamedFallback: String = "",
): Int {
    var cursor = leadingItemOffset
    for ((_, groupEntries) in groupedSections) {
        cursor += 1
        val idx = groupEntries.indexOfFirst { entryAlphabetBucket(resolveEntryDisplayTitle(it, unnamedFallback)) == targetLetter }
        if (idx >= 0) return cursor + idx
        cursor += groupEntries.size
    }
    return -1
}
