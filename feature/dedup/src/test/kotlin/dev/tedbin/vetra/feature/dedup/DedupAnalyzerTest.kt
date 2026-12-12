package dev.tedbin.vetra.feature.dedup

import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class DedupAnalyzerTest {

    @Test
    fun detectsDuplicateSiteUserAndReusedPasswordsExcludesRecycleBinAndZeroesBuffers() {
        val entries = listOf(
            sampleEntry("e-1", "g-1", "GitHub", "alice", "https://github.com/login", 200L),
            sampleEntry("e-2", "g-1", "GitHub Old", "alice", "https://github.com", 100L),
            sampleEntry("e-3", "g-1", "GitLab", "bob", "https://gitlab.com", 150L),
            sampleEntry("e-4", "g-trash", "GitHub Deleted", "alice", "https://github.com", 50L),
        )
        val groups = listOf(
            GroupSummary("g-1", null, "Root", null, false, 3),
            GroupSummary("g-trash", "g-1", "Recycle Bin", null, true, 1),
        )
        val buffers = mutableListOf<ByteArray>()
        val handle = Proxy.newProxyInstance(
            VaultHandle::class.java.classLoader,
            arrayOf(VaultHandle::class.java),
        ) { _, method, args ->
            when (method.name) {
                "isLocked" -> false
                "listGroups" -> groups
                "listEntries" -> entries
                "getEntryDetail" -> {
                    val uuid = args[0] as String
                    val summary = entries.first { it.uuid == uuid }
                    EntryDetail(
                        summary = summary,
                        username = summary.subtitle,
                        notes = "",
                        customFields = emptyList(),
                        attachments = emptyList(),
                        historyTimestampsEpochSec = emptyList(),
                        createdAtEpochSec = summary.updatedAtEpochSec,
                    )
                }
                "revealSecretUtf8" -> {
                    val uuid = args[0] as String
                    val pw = if (uuid == "e-1" || uuid == "e-3") "SharedPass!123" else "UniquePass!999"
                    pw.encodeToByteArray().also { buffers.add(it) }
                }
                else -> error("Unexpected call: ${method.name}")
            }
        } as VaultHandle

        val clusters = VaultDedupAnalyzer.analyze(handle)
        val siteCluster = clusters.first { it.reason == DuplicateReason.SAME_SITE_AND_USERNAME }
        assertEquals(2, siteCluster.entries.size)
        assertFalse("Recycle bin entry must be excluded", siteCluster.entries.any { it.uuid == "e-4" })

        val pwCluster = clusters.first { it.reason == DuplicateReason.REUSED_PASSWORD }
        assertEquals(2, pwCluster.entries.size)
        assertTrue("Reused password cluster ID must be opaque", pwCluster.id.startsWith("pw-reuse-"))

        assertEquals(3, buffers.size)
        assertTrue("All revealed password buffers must be zeroed", buffers.all { b -> b.all { it == 0.toByte() } })
    }

    private fun sampleEntry(
        uuid: String,
        groupUuid: String,
        title: String,
        user: String,
        url: String,
        updated: Long,
    ) = EntrySummary(
        uuid = uuid,
        groupUuid = groupUuid,
        kind = EntryKind.Login,
        title = title,
        subtitle = user,
        urls = listOf(url),
        tags = emptyList(),
        isFavorite = false,
        hasTotp = false,
        hasPasskey = false,
        hasAttachments = false,
        iconKey = null,
        updatedAtEpochSec = updated,
    )
}
