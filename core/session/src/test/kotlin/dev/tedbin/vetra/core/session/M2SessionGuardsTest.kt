package dev.tedbin.vetra.core.session

import dev.tedbin.vetra.core.model.KdbxHeaderInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M2SessionGuardsTest {

    @Test
    fun kdfMemoryGuardWarnsAbove128MiBOr40PercentAvailableRam() {
        val normalHeader = KdbxHeaderInfo(
            formatMajor = 4,
            formatMinor = 1,
            kdfMemoryBytes = 64L * 1024L * 1024L,
            kdfIterations = 3L,
            kdfParallelism = 2,
        )
        assertTrue(
            KdfMemoryGuard.evaluate(normalHeader, availableRamBytes = 2L * 1024L * 1024L * 1024L)
                is KdfMemoryPreflightResult.Safe,
        )

        val hugeHeader = normalHeader.copy(kdfMemoryBytes = 256L * 1024L * 1024L)
        assertTrue(
            KdfMemoryGuard.evaluate(hugeHeader, availableRamBytes = 4L * 1024L * 1024L * 1024L)
                is KdfMemoryPreflightResult.HighMemoryWarning,
        )

        // 64 MiB exceeds 40% of 100 MiB available RAM
        assertTrue(
            KdfMemoryGuard.evaluate(normalHeader, availableRamBytes = 100L * 1024L * 1024L)
                is KdfMemoryPreflightResult.HighMemoryWarning,
        )
    }

    @Test
    fun attachmentTokenRegistryIssuesUniqueTokensAndInvalidatesOnLock() {
        val registry = AttachmentTokenRegistry()
        val handle = StubVaultHandle()
        val g1 = registry.issueGrant("e-1", "doc.pdf", "application/pdf", handle)
        val g2 = registry.issueGrant("e-1", "doc.pdf", "application/pdf", handle)
        assertNotEquals(g1.token, g2.token)
        assertNotNull(registry.resolve(g1.token))

        val revoked = registry.invalidateAll()
        assertEquals(2, revoked.size)
        assertNull(registry.resolve(g1.token))
        assertNull(registry.resolve(g2.token))
    }
}
