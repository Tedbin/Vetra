package dev.tedbin.vetra.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VetraNavigationM5Test {

    @Test
    fun fourTopLevelTabsMapAndShowChromeCorrectly() {
        assertEquals(VetraTopLevelTab.VAULT, VaultListKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.AUTHENTICATOR, AuthenticatorKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.SECURITY, SecurityCenterKey.toTopLevelTabOrNull())
        assertEquals(VetraTopLevelTab.SETTINGS, SettingsKey.toTopLevelTabOrNull())
        assertNull(EntryDetailKey("u1").toTopLevelTabOrNull())

        assertTrue(VaultListKey.showsTopLevelChrome())
        assertTrue(AuthenticatorKey.showsTopLevelChrome())
        assertTrue(SecurityCenterKey.showsTopLevelChrome())
        assertTrue(SettingsKey.showsTopLevelChrome())
        assertFalse(EntryDetailKey("u1").showsTopLevelChrome())
        assertFalse(EntryEditKey().showsTopLevelChrome())
        assertFalse(UnlockKey().showsTopLevelChrome())
    }

    @Test
    fun defaultDockRoutesAndThreeToFiveBoundsAreEnforced() {
        assertEquals(
            listOf(VaultListKey, AuthenticatorKey, SecurityCenterKey, SettingsKey),
            VETRA_DEFAULT_DOCK_ROUTES,
        )
        assertFalse(isValidDockDestinationCount(2))
        assertTrue(isValidDockDestinationCount(3))
        assertTrue(isValidDockDestinationCount(4))
        assertTrue(isValidDockDestinationCount(5))
        assertFalse(isValidDockDestinationCount(6))
    }

    @Test
    fun newM5RoutesRoundTripThroughEncodeAndDecode() {
        val routes = listOf(
            AuthenticatorKey,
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
