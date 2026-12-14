package dev.tedbin.vetra.feature.dedup

import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import java.net.URI
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class DuplicateReason {
    SAME_SITE_AND_USERNAME,
    REUSED_PASSWORD,
}

data class DuplicateCluster(
    val id: String,
    val reason: DuplicateReason,
    val label: String,
    val entries: List<EntrySummary>,
)

/**
 * Deduplication & password-reuse analyzer.
 *
 * Security invariants:
 * - Excludes entries residing in Recycle Bin groups (`isRecycleBin == true`).
 * - Groups site+username duplicates using canonical `EntryDetail.username`.
 * - Detects reused passwords via per-scan ephemeral-key HMAC-SHA256, immediately zeroizing both
 *   password byte buffers and the ephemeral HMAC key in `finally`.
 * - Uses opaque sequential IDs (`pw-reuse-1`) and never exposes password hashes or prefixes.
 */
object VaultDedupAnalyzer {

    fun analyze(handle: VaultHandle): List<DuplicateCluster> {
        if (handle.isLocked()) return emptyList()
        val recycleBinGroupUuids = runCatching { handle.listGroups() }
            .getOrDefault(emptyList())
            .filter { it.isRecycleBin }
            .map { it.uuid }
            .toSet()

        val entries = handle.listEntries().filterNot { it.groupUuid in recycleBinGroupUuids }
        val clusters = mutableListOf<DuplicateCluster>()

        // 1. Same normalized host + canonical username
        val bySiteUser = entries.groupBy { entry ->
            val host = entry.urls.firstNotNullOfOrNull { normalizeHost(it) } ?: entry.title.trim().lowercase()
            val detailUsername = runCatching { handle.getEntryDetail(entry.uuid).username }
                .getOrNull()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val user = (detailUsername ?: entry.subtitle.trim()).lowercase()
            if (host.isBlank() || user.isBlank()) null else "$host|$user"
        }.filterKeys { it != null }

        for ((key, group) in bySiteUser) {
            if (group.size > 1 && key != null) {
                clusters.add(
                    DuplicateCluster(
                        id = "site:$key",
                        reason = DuplicateReason.SAME_SITE_AND_USERNAME,
                        label = key.replace("|", " · "),
                        entries = group.sortedByDescending { it.updatedAtEpochSec },
                    ),
                )
            }
        }

        // 2. Reused password clusters via per-scan random-key HMAC-SHA256
        val byPasswordMac = linkedMapOf<String, MutableList<EntrySummary>>()
        val scanKeyBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        try {
            val mac = Mac.getInstance("HmacSHA256").apply {
                init(SecretKeySpec(scanKeyBytes, "HmacSHA256"))
            }
            for (entry in entries) {
                val pwBytes = runCatching {
                    handle.revealSecretUtf8(entry.uuid, SecretFieldKey.Password)
                }.getOrNull() ?: continue
                val macKey = try {
                    if (pwBytes.isEmpty()) {
                        null
                    } else {
                        mac.reset()
                        mac.doFinal(pwBytes).joinToString("") { "%02x".format(it) }
                    }
                } finally {
                    pwBytes.fill(0)
                }
                if (macKey != null) {
                    byPasswordMac.getOrPut(macKey) { mutableListOf() }.add(entry)
                }
            }
        } finally {
            scanKeyBytes.fill(0)
        }

        var reuseIndex = 1
        for ((_, group) in byPasswordMac) {
            if (group.size > 1) {
                clusters.add(
                    DuplicateCluster(
                        id = "pw-reuse-$reuseIndex",
                        reason = DuplicateReason.REUSED_PASSWORD,
                        label = "Reused password group #$reuseIndex (${group.size} entries)",
                        entries = group.sortedByDescending { it.updatedAtEpochSec },
                    ),
                )
                reuseIndex += 1
            }
        }

        return clusters
    }

    private fun normalizeHost(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        return runCatching { URI(candidate).host?.lowercase()?.trimEnd('.')?.removePrefix("www.") }.getOrNull()
    }
}
