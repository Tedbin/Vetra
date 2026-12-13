package dev.tedbin.vetra.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun sanitizeBackStackPreservesWalRecoveryAndOnboardingWhenLocked() {
        val walStack = mutableListOf<VetraRoute>(WalRecoveryKey("default"))
        sanitizeBackStackForLockState(walStack, isVaultUnlocked = false)
        assertEquals(listOf(WalRecoveryKey("default")), walStack)

        val onboardingStack = mutableListOf<VetraRoute>(OnboardingKey)
        sanitizeBackStackForLockState(onboardingStack, isVaultUnlocked = false)
        assertEquals(listOf(OnboardingKey), onboardingStack)
        assertFalse(OnboardingKey.requiresUnlockedVault)
        assertTrue(RecycleBinKey.requiresUnlockedVault)
        assertTrue(AppearanceKey.requiresUnlockedVault)
        assertTrue(PermissionDiagnosticsKey.requiresUnlockedVault)

        val unlockedStack = mutableListOf<VetraRoute>(VaultListKey, SettingsKey)
        sanitizeBackStackForLockState(unlockedStack, isVaultUnlocked = true)
        assertEquals(listOf(VaultListKey, SettingsKey), unlockedStack)
    }

    @Test
    fun routeTokenRoundTripPreservesOnlyOpaqueIds() {
        val routes = listOf(
            UnlockKey("target-1"),
            OnboardingKey,
            VaultListKey,
            WalletCardsKey,
            SecureNotesKey,
            EntryDetailKey("uuid-9"),
            EntryEditKey("uuid-9", "grp-2"),
            EntryEditKey(null, "grp-3", "BankCard"),
            EntryEditKey(null, null, "SecureNote"),
            SteamKey,
            DedupKey,
            SettingsKey,
            RecycleBinKey,
            AppearanceKey,
            PermissionDiagnosticsKey,
            WalRecoveryKey("default"),
        )
        for (route in routes) {
            val encoded = encodeVetraRoute(route)
            assertEquals(route, decodeVetraRoute(encoded))
        }
        // Legacy 2-part entry_edit token remains decodable
        assertEquals(
            EntryEditKey(entryUuid = "uuid-9", groupUuid = "grp-2", initialKindName = null),
            decodeVetraRoute("entry_edit:uuid-9|grp-2"),
        )
    }

    @Test
    fun routesMapToExpectedTopLevelTabs() {
        assertEquals(VetraTopLevelTab.VAULT, WalletCardsKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.VAULT, SecureNotesKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.AUTHENTICATOR, SteamKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.SETTINGS, RecycleBinKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.SETTINGS, AppearanceKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.SETTINGS, PermissionDiagnosticsKey.toTopLevelTabOrNull())
    }
}
