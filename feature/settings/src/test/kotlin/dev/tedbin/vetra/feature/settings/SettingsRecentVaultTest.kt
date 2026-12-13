package dev.tedbin.vetra.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRecentVaultTest {

    @Test
    fun `orderedRecentVaults deduplicates by vaultId keeping newest timestamp and caps at max`() {
        val raw = listOf(
            SettingsRecentVaultItem("v1", "Personal Old", "local", false, 100L),
            SettingsRecentVaultItem("v2", "Work", "saf://work.kdbx", true, 300L),
            SettingsRecentVaultItem("v1", "Personal Latest", "saf://personal.kdbx", true, 500L),
            SettingsRecentVaultItem("v3", "Archive", "local", false, 200L),
        )
        val ordered = SettingsRecentVaultPolicy.orderedRecentVaults(raw, maxItems = 2)
        assertEquals(listOf("v1", "v2"), ordered.map { it.vaultId })
        assertEquals("Personal Latest", ordered.first().displayName)
    }

    @Test
    fun `canSwitchTo blocks active vault blank id and concurrent switching state`() {
        assertTrue(SettingsRecentVaultPolicy.canSwitchTo("v1", "v2", isSwitchingVault = false))
        assertFalse(SettingsRecentVaultPolicy.canSwitchTo("v1", "v1", isSwitchingVault = false))
        assertFalse(SettingsRecentVaultPolicy.canSwitchTo("v1", "v2", isSwitchingVault = true))
        assertFalse(SettingsRecentVaultPolicy.canSwitchTo("v1", "  ", isSwitchingVault = false))
    }

    @Test
    fun `SettingsUiState retains active vault info while switching to prevent flicker`() {
        val initial = SettingsUiState(
            activeVaultId = "v1",
            activeVaultName = "Personal",
            recentVaults = listOf(
                SettingsRecentVaultItem("v1", "Personal", "local", false, 200L),
                SettingsRecentVaultItem("v2", "Work", "saf://work", true, 100L),
            ),
            isSwitchingVault = false,
        )
        val switching = initial.copy(isSwitchingVault = true, switchingTargetVaultName = "Work")
        assertTrue(switching.isSwitchingVault)
        assertEquals("v1", switching.activeVaultId)
        assertEquals("Personal", switching.activeVaultName)
        assertEquals("Work", switching.switchingTargetVaultName)
    }
}
