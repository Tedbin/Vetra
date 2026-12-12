package dev.tedbin.vetra.feature.dedup

import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import java.net.URI
import java.security.MessageDigest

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
 * Security invariant: hashes revealed passwords via SHA-256 and immediately zeroes password
 * byte buffers in `finally` — plaintext passwords are NEVER retained in analyzer results.
 */
object VaultDedupAnalyzer {

    fun analyze(handle: VaultHandle): List<DuplicateCluster> {
        if (handle.isLocked()) return emptyList()
        val entries = handle.listEntries()
        val clusters = mutableListOf<DuplicateCluster>()

        // 1. Same normalized host + username
        val bySiteUser = entries.groupBy { entry ->
            val host = entry.urls.firstNotNullOfOrNull { normalizeHost(it) } ?: entry.title.trim().lowercase()
            val user = entry.subtitle.trim().lowercase()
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

        // 2. Reused password clusters (hashed in-place, zeroed immediately)
        val byPasswordHash = linkedMapOf<String, MutableList<EntrySummary>>()
        val digest = MessageDigest.getInstance("SHA-256")
        for (entry in entries) {
            val pwBytes = runCatching {
                handle.revealSecretUtf8(entry.uuid, SecretFieldKey.Password)
            }.getOrNull() ?: continue
            val hashHex = try {
                if (pwBytes.isEmpty()) {
                    null
                } else {
                    digest.reset()
                    digest.digest(pwBytes).joinToString("") { "%02x".format(it) }
                }
            } finally {
                pwBytes.fill(0)
            }
            if (hashHex != null) {
                byPasswordHash.getOrPut(hashHex) { mutableListOf() }.add(entry)
            }
        }

        var reuseIndex = 1
        for ((hashHex, group) in byPasswordHash) {
            if (group.size > 1) {
                clusters.add(
                    DuplicateCluster(
                        id = "pw:${hashHex.take(12)}",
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
        return runCatching { URI(candidate).host?.lowercase()?.trimEnd('.') }.getOrNull()
    }
}
