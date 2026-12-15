package dev.tedbin.vetra

import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import java.util.Locale

/**
 * Unified Authenticator dataset synchronizing P08 (`AuthenticatorKey`) with P09 (`SteamKey`).
 *
 * Rust's `listSteamAccounts()` scans all non-recycle-bin entries for Steam secrets regardless of
 * `EntryKind` (`SteamGuard`, `Login`, or `TotpOnly`). Merging `listEntries` with
 * `listSteamAccounts()` guarantees 100% parity in Steam membership, counts, and filtering across
 * both pages.
 */
internal data class UnifiedAuthenticatorData(
    val entries: List<EntrySummary>,
    val steamEntryUuids: Set<String>,
)

internal fun unifyAuthenticatorEntries(
    allEntries: List<EntrySummary>,
    steamAccounts: List<SteamGuardMetadata>,
): UnifiedAuthenticatorData {
    val steamUuids = buildSet {
        steamAccounts.forEach { add(it.entryUuid) }
        allEntries.forEach { entry ->
            if (entry.kind == EntryKind.SteamGuard) add(entry.uuid)
        }
    }
    val matchedEntries = allEntries.filterTo(mutableListOf()) { entry ->
        entry.hasTotp || entry.uuid in steamUuids
    }
    val existingUuids = matchedEntries.mapTo(mutableSetOf()) { it.uuid }
    steamAccounts.forEach { account ->
        if (account.entryUuid !in existingUuids) {
            matchedEntries += EntrySummary(
                uuid = account.entryUuid,
                groupUuid = "",
                kind = EntryKind.SteamGuard,
                title = account.accountName.ifBlank { account.steamId.ifBlank { "Steam Guard" } },
                subtitle = account.steamId,
                urls = emptyList(),
                tags = emptyList(),
                isFavorite = false,
                hasTotp = true,
                hasPasskey = false,
                hasAttachments = false,
                iconKey = null,
                updatedAtEpochSec = 0L,
            )
            existingUuids += account.entryUuid
        }
    }
    return UnifiedAuthenticatorData(
        entries = matchedEntries,
        steamEntryUuids = steamUuids,
    )
}

internal fun isSteamAuthenticatorEntry(
    entry: EntrySummary,
    steamEntryUuids: Set<String>,
): Boolean = entry.uuid in steamEntryUuids || entry.kind == EntryKind.SteamGuard

internal fun countAuthenticatorSegments(
    entries: List<EntrySummary>,
    steamEntryUuids: Set<String>,
): Pair<Int, Int> {
    val steamCount = entries.count { isSteamAuthenticatorEntry(it, steamEntryUuids) }
    val totpCount = entries.size - steamCount
    return totpCount to steamCount
}

internal fun filterAuthenticatorEntries(
    entries: List<EntrySummary>,
    steamEntryUuids: Set<String>,
    filter: String,
    query: String,
): List<EntrySummary> {
    val byKind = when (filter) {
        "TOTP" -> entries.filter { !isSteamAuthenticatorEntry(it, steamEntryUuids) }
        "STEAM" -> entries.filter { isSteamAuthenticatorEntry(it, steamEntryUuids) }
        else -> entries
    }
    val needle = query.trim()
    if (needle.isEmpty()) return byKind
    return byKind.filter {
        it.title.contains(needle, ignoreCase = true) ||
            it.subtitle.contains(needle, ignoreCase = true)
    }
}

/**
 * Formats OTP code for single-line display matching Monica Pass:
 * `2+3` uppercase for 5-char Steam Guard (`"2B C4X"`), grouped digits (`123 456` / `1234 5678`)
 * for standard TOTP.
 */
internal fun formatAuthenticatorDisplayCode(
    rawCode: String,
    isSteam: Boolean,
): String {
    val clean = rawCode.trim()
    if (clean.isEmpty()) return ""
    return if (isSteam) {
        val upper = clean.uppercase(Locale.ROOT)
        if (upper.length == 5) "${upper.substring(0, 2)} ${upper.substring(2)}" else upper
    } else {
        formatOtpCode(clean)
    }
}
