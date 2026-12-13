package dev.tedbin.vetra.feature.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentVaultSwitcherTest {

    @Test
    fun `normalizeRecent deduplicates by vaultId keeping newest timestamp and sorts descending`() {
        val raw = listOf(
            RecentVaultItem("v1", "Personal (Old)", "local", false, 100L),
            RecentVaultItem("v2", "Work", "saf://work.kdbx", true, 300L),
            RecentVaultItem("v1", "Personal", "saf://personal.kdbx", true, 500L),
            RecentVaultItem("v3", "Backup", "local", false, 200L),
        )
        val normalized = RecentVaultSwitcherReducer.normalizeRecent(raw, maxItems = 2)
        assertEquals(listOf("v1", "v2"), normalized.map { it.vaultId })
        assertEquals("Personal", normalized.first().displayName)
    }

    @Test
    fun `startSwitch preserves displayed vault snapshot and blocks concurrent taps`() {
        val v1 = RecentVaultItem("v1", "Personal", "local", false, 200L)
        val v2 = RecentVaultItem("v2", "Work", "saf://work.kdbx", true, 100L)
        val v3 = RecentVaultItem("v3", "Shared", "saf://shared.kdbx", true, 50L)
        val initial = VaultSwitchState(
            displayedVaultId = "v1",
            displayedVaultName = "Personal",
            displayedSourceSummary = "local",
            recentVaults = listOf(v1, v2, v3),
        )

        // Switching to already-active vault is a no-op
        assertEquals(initial, RecentVaultSwitcherReducer.startSwitch(initial, "v1"))

        val switching = RecentVaultSwitcherReducer.startSwitch(initial, "v2")
        assertTrue(switching.isSwitching)
        assertEquals("v2", switching.switchingTargetVaultId)
        // Old displayed vault remains intact to prevent white-screen flicker
        assertEquals("v1", switching.displayedVaultId)
        assertEquals("Personal", switching.displayedVaultName)
        assertEquals("local", switching.displayedSourceSummary)

        // Concurrent tap to v3 while switching must be ignored
        val concurrentTap = RecentVaultSwitcherReducer.startSwitch(switching, "v3")
        assertEquals("v2", concurrentTap.switchingTargetVaultId)
        assertTrue(concurrentTap.isSwitching)
    }

    @Test
    fun `completeSwitch atomically swaps displayed vault and promotes it to top`() {
        val v1 = RecentVaultItem("v1", "Personal", "local", false, 200L)
        val v2 = RecentVaultItem("v2", "Work", "saf://work.kdbx", true, 100L)
        val switching = RecentVaultSwitcherReducer.startSwitch(
            VaultSwitchState("v1", "Personal", "local", listOf(v1, v2)),
            "v2",
        )
        val completed = RecentVaultSwitcherReducer.completeSwitch(switching, v2, nowEpochMs = 999L)
        assertFalse(completed.isSwitching)
        assertNull(completed.switchingTargetVaultId)
        assertEquals("v2", completed.displayedVaultId)
        assertEquals("Work", completed.displayedVaultName)
        assertEquals("saf://work.kdbx", completed.displayedSourceSummary)
        assertEquals(listOf("v2", "v1"), completed.recentVaults.map { it.vaultId })
        assertEquals(999L, completed.recentVaults.first().lastOpenedEpochMs)
    }

    @Test
    fun `failSwitch clears overlay keeps original vault and records error`() {
        val v1 = RecentVaultItem("v1", "Personal", "local", false, 200L)
        val v2 = RecentVaultItem("v2", "Work", "saf://work.kdbx", true, 100L)
        val switching = RecentVaultSwitcherReducer.startSwitch(
            VaultSwitchState("v1", "Personal", "local", listOf(v1, v2)),
            "v2",
        )
        val failed = RecentVaultSwitcherReducer.failSwitch(switching, "SAF permission revoked")
        assertFalse(failed.isSwitching)
        assertNull(failed.switchingTargetVaultId)
        assertEquals("v1", failed.displayedVaultId)
        assertEquals("Personal", failed.displayedVaultName)
        assertEquals("SAF permission revoked", failed.lastError)
    }
}
