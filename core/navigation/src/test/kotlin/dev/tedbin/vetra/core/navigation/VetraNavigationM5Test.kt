package dev.tedbin.vetra.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VetraNavigationM5Test {

    @Test
    fun topLevelTabsMapAndShowChromeCorrectly() {
        assertEquals(VetraTopLevelTab.VAULT, VaultListKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.VAULT, WalletCardsKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.VAULT, SecureNotesKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.AUTHENTICATOR, AuthenticatorKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.SECURITY, SecurityCenterKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.SECURITY, GeneratorKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.SETTINGS, SettingsKey.toTopLevelTabOrNull())
        assertNull(EntryDetailKey("u1").toTopLevelTabOrNull())

        assertTrue(VaultListKey.showsTopLevelChrome())
        assertTrue(AuthenticatorKey.showsTopLevelChrome())
        assertTrue(WalletCardsKey.showsTopLevelChrome())
        assertTrue(SecureNotesKey.showsTopLevelChrome())
        assertTrue(SteamKey.showsTopLevelChrome())
        assertTrue(GeneratorKey.showsTopLevelChrome())
        assertTrue(SecurityCenterKey.showsTopLevelChrome())
        assertTrue(SettingsKey.showsTopLevelChrome())
        assertFalse(EntryDetailKey("u1").showsTopLevelChrome())
        assertFalse(EntryEditKey().showsTopLevelChrome())
        assertFalse(UnlockKey().showsTopLevelChrome())
    }

    @Test
    fun defaultDockRoutesAndTwoToSixBoundsAreEnforced() {
        assertEquals(
            listOf(VaultListKey, AuthenticatorKey, WalletCardsKey, SecureNotesKey, SettingsKey),
            VETRA_DEFAULT_DOCK_ROUTES,
        )
        assertFalse(isValidDockDestinationCount(1))
        assertTrue(isValidDockDestinationCount(2))
        assertTrue(isValidDockDestinationCount(3))
        assertTrue(isValidDockDestinationCount(5))
        assertTrue(isValidDockDestinationCount(6))
        assertFalse(isValidDockDestinationCount(7))
    }

    @Test
    fun newM5RoutesRoundTripThroughEncodeAndDecode() {
        val routes = listOf(
            AuthenticatorKey,
            GeneratorKey,
            SecurityCenterKey,
            PasskeyManagerKey,
            ScannerKey("STEAM"),
        )
        for (route in routes) {
            val encoded = encodeVetraRoute(route)
            assertEquals(route, decodeVetraRoute(encoded))
        }
    }
}
