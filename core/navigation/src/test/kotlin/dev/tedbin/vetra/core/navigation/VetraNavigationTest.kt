package dev.tedbin.vetra.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class VetraNavigationTest {

    @Test
    fun sanitizeBackStackCollapsesProtectedRoutesWhenLockedPreservingOpaqueTargetUuid() {
        val stack = mutableListOf<VetraRoute>(
            VaultListKey,
            EntryDetailKey("entry-123"),
        )
        sanitizeBackStackForLockState(stack, isVaultUnlocked = false)
        assertEquals(listOf(UnlockKey(pendingTargetUuid = "entry-123")), stack)
    }

    @Test
    fun sanitizeBackStackPreservesWalRecoveryWhenLockedAndLeavesStackUntouchedWhenUnlocked() {
        val walStack = mutableListOf<VetraRoute>(WalRecoveryKey("default"))
        sanitizeBackStackForLockState(walStack, isVaultUnlocked = false)
        assertEquals(listOf(WalRecoveryKey("default")), walStack)

        val unlockedStack = mutableListOf<VetraRoute>(VaultListKey, SettingsKey)
        sanitizeBackStackForLockState(unlockedStack, isVaultUnlocked = true)
        assertEquals(listOf(VaultListKey, SettingsKey), unlockedStack)
    }

    @Test
    fun routeTokenRoundTripPreservesOnlyOpaqueIds() {
        val routes = listOf(
            UnlockKey("target-1"),
            VaultListKey,
            EntryDetailKey("uuid-9"),
            EntryEditKey("uuid-9", "grp-2"),
            SteamKey,
            DedupKey,
            SettingsKey,
            WalRecoveryKey("default"),
        )
        for (route in routes) {
            val encoded = encodeVetraRoute(route)
            assertEquals(route, decodeVetraRoute(encoded))
        }
    }
}
