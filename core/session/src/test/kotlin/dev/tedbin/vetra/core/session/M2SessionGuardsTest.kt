package dev.tedbin.vetra.core.session

import dev.tedbin.vetra.core.model.KdbxHeaderInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M2SessionGuardsTest {

    private fun headerWithMiB(mib: Long): KdbxHeaderInfo = KdbxHeaderInfo(
        formatMajor = 4,
        formatMinor = 1,
        kdfMemoryBytes = mib * 1024L * 1024L,
        kdfIterations = 3L,
        kdfParallelism = 2,
    )

    @Test
    fun kdfMemoryGuardThreeTierThresholds() {
        val ram4GiB = 4L * 1024L * 1024L * 1024L

        // Safe: <= 256 MiB and <= 40% available RAM (including AES-KDF with 0 memory)
        assertTrue(
            KdfMemoryGuard.evaluate(headerWithMiB(0), availableRamBytes = ram4GiB)
                is KdfMemoryPreflightResult.Safe,
        )
        assertTrue(
            KdfMemoryGuard.evaluate(headerWithMiB(64), availableRamBytes = ram4GiB)
                is KdfMemoryPreflightResult.Safe,
        )
        assertTrue(
            KdfMemoryGuard.evaluate(headerWithMiB(256), availableRamBytes = ram4GiB)
                is KdfMemoryPreflightResult.Safe,
        )

        // HighMemoryWarning: (256 MiB, 1024 MiB] when RAM share <= 80%
        assertTrue(
            KdfMemoryGuard.evaluate(headerWithMiB(257), availableRamBytes = ram4GiB)
                is KdfMemoryPreflightResult.HighMemoryWarning,
        )
        assertTrue(
            KdfMemoryGuard.evaluate(headerWithMiB(1024), availableRamBytes = ram4GiB)
                is KdfMemoryPreflightResult.HighMemoryWarning,
        )

        // HighMemoryWarning by RAM share: 64 MiB is 64% of 100 MiB (> 40%, <= 80%)
        assertTrue(
            KdfMemoryGuard.evaluate(headerWithMiB(64), availableRamBytes = 100L * 1024L * 1024L)
                is KdfMemoryPreflightResult.HighMemoryWarning,
        )

        // HardReject by absolute cap: > 1024 MiB even on high-RAM device
        assertTrue(
            KdfMemoryGuard.evaluate(headerWithMiB(1025), availableRamBytes = 16L * 1024L * 1024L * 1024L)
                is KdfMemoryPreflightResult.HardReject,
        )

        // HardReject by RAM share: 90 MiB > 80% of 100 MiB available RAM
        assertTrue(
            KdfMemoryGuard.evaluate(headerWithMiB(90), availableRamBytes = 100L * 1024L * 1024L)
                is KdfMemoryPreflightResult.HardReject,
        )

        // Unknown available RAM (0) falls back to absolute thresholds only
        assertTrue(
            KdfMemoryGuard.evaluate(headerWithMiB(256), availableRamBytes = 0L)
                is KdfMemoryPreflightResult.Safe,
        )
        assertTrue(
            KdfMemoryGuard.evaluate(headerWithMiB(512), availableRamBytes = 0L)
                is KdfMemoryPreflightResult.HighMemoryWarning,
        )
        assertTrue(
            KdfMemoryGuard.evaluate(headerWithMiB(1536), availableRamBytes = 0L)
                is KdfMemoryPreflightResult.HardReject,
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
