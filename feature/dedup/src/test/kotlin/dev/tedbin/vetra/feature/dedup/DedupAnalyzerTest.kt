package dev.tedbin.vetra.feature.dedup

import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class DedupAnalyzerTest {

    @Test
    fun detectsDuplicateSiteUserAndReusedPasswordsWhileZeroingBuffers() {
        val entries = listOf(
            sampleEntry("e-1", "GitHub", "alice", "https://github.com/login", 200L),
            sampleEntry("e-2", "GitHub Old", "alice", "https://github.com", 100L),
            sampleEntry("e-3", "GitLab", "bob", "https://gitlab.com", 150L),
        )
        val buffers = mutableListOf<ByteArray>()
        val handle = Proxy.newProxyInstance(
            VaultHandle::class.java.classLoader,
            arrayOf(VaultHandle::class.java),
        ) { _, method, args ->
            when (method.name) {
                "isLocked" -> false
                "listEntries" -> entries
                "revealSecretUtf8" -> {
                    val uuid = args[0] as String
                    val pw = if (uuid == "e-1" || uuid == "e-3") "SharedPass!123" else "UniquePass!999"
                    pw.encodeToByteArray().also { buffers.add(it) }
                }
                else -> error("Unexpected call: ${method.name}")
            }
        } as VaultHandle

        val clusters = VaultDedupAnalyzer.analyze(handle)
        assertTrue(clusters.any { it.reason == DuplicateReason.SAME_SITE_AND_USERNAME && it.entries.size == 2 })
        assertTrue(clusters.any { it.reason == DuplicateReason.REUSED_PASSWORD && it.entries.size == 2 })
        assertEquals(3, buffers.size)
        assertTrue("All revealed password buffers must be zeroed", buffers.all { b -> b.all { it == 0.toByte() } })
    }

    private fun sampleEntry(uuid: String, title: String, user: String, url: String, updated: Long) =
        EntrySummary(
            uuid = uuid,
            groupUuid = "g-1",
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
