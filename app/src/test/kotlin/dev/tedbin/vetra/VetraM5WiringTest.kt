package dev.tedbin.vetra

import dev.tedbin.vetra.core.navigation.AuthenticatorKey
import dev.tedbin.vetra.core.navigation.PasskeyManagerKey
import dev.tedbin.vetra.core.navigation.SecureNotesKey
import dev.tedbin.vetra.core.navigation.SettingsKey
import dev.tedbin.vetra.core.navigation.SteamKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.WalletCardsKey
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.feature.vault.VaultGroupMode
import dev.tedbin.vetra.feature.vault.VaultListDensity
import dev.tedbin.vetra.feature.vault.VaultSortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VetraM5WiringTest {

    @Test
    fun resolveDockDestinationsMapsAndSanitizesCustomTabs() {
        val destinations = resolveDockDestinations(
            listOf(
                VetraSecurityPreferences.DOCK_WALLET,
                VetraSecurityPreferences.DOCK_NOTES,
                VetraSecurityPreferences.DOCK_PASSKEY,
            ),
        )
        val routes = destinations.map { it.route }
        assertTrue(VaultListKey in routes)
        assertTrue(SettingsKey in routes)
        assertTrue(WalletCardsKey in routes)
        assertTrue(SecureNotesKey in routes)
        assertTrue(PasskeyManagerKey in routes)
        assertEquals(5, destinations.size)
    }

    @Test
    fun isDockChromeRouteFollowsActiveDockConfiguration() {
        val gamingDock = listOf(
            VetraSecurityPreferences.DOCK_VAULT,
            VetraSecurityPreferences.DOCK_AUTHENTICATOR,
            VetraSecurityPreferences.DOCK_STEAM,
            VetraSecurityPreferences.DOCK_SETTINGS,
        )
        assertTrue(isDockChromeRoute(VaultListKey, gamingDock))
        assertTrue(isDockChromeRoute(AuthenticatorKey, gamingDock))
        assertTrue(isDockChromeRoute(SteamKey, gamingDock))
        assertFalse(isDockChromeRoute(WalletCardsKey, gamingDock))
    }

    @Test
    fun vaultListPreferenceResolversHandleStoredAndPresetTokens() {
        assertEquals(VaultSortOrder.MODIFIED_NEWEST, resolveVaultSortOrder("MODIFIED_NEWEST"))
        assertEquals(VaultSortOrder.TITLE_ASC, resolveVaultSortOrder("unknown"))

        assertEquals(VaultGroupMode.BY_KIND, resolveVaultGroupMode("BY_KIND"))
        assertEquals(VaultGroupMode.BY_KIND, resolveVaultGroupMode("CATEGORY"))
        assertEquals(VaultGroupMode.NONE, resolveVaultGroupMode("ALL"))

        assertEquals(VaultListDensity.COMPACT, resolveVaultListDensity("COMPACT"))
        assertEquals(VaultListDensity.COMFORTABLE, resolveVaultListDensity("other"))
    }
}
