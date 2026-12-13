package dev.tedbin.vetra

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentVaultsCodecTest {

    @Test
    fun encodeDecodeRoundTripPreservesOrderDedupAndEscapesSpecialChars() {
        val items = listOf(
            PersistedRecentVault("v1", "Work | Main\nVault%1", "content://saf/doc|1", 100L),
            PersistedRecentVault("v1", "Work | Updated", "content://saf/doc|2", 300L),
            PersistedRecentVault("v2", "Personal.kdbx", null, 200L),
        )
        val decoded = RecentVaultCodec.decode(RecentVaultCodec.encode(items))
        assertEquals(2, decoded.size)
        assertEquals("v1", decoded[0].vaultId)
        assertEquals("Work | Updated", decoded[0].displayName)
        assertEquals("content://saf/doc|2", decoded[0].safUri)
        assertEquals(300L, decoded[0].lastOpenedEpochMs)
        assertEquals("v2", decoded[1].vaultId)
        assertNull(decoded[1].safUri)
        assertFalse(decoded[1].toUnlockRecentVaultItem().isSafBacked)
        assertTrue(decoded[0].toSettingsRecentVaultItem().isSafBacked)
    }

    @Test
    fun normalizeCapsAtEightMostRecentVaults() {
        val items = (1..12).map { i ->
            PersistedRecentVault("v$i", "Vault $i.kdbx", null, i.toLong() * 1000L)
        }
        val normalized = RecentVaultCodec.normalize(items)
        assertEquals(8, normalized.size)
        assertEquals("v12", normalized.first().vaultId)
        assertEquals("v5", normalized.last().vaultId)
    }
}
