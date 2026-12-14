package dev.tedbin.vetra

import dev.tedbin.vetra.core.navigation.AuthenticatorKey
import dev.tedbin.vetra.core.navigation.PasskeyManagerKey
import dev.tedbin.vetra.core.navigation.SecureNotesKey
import dev.tedbin.vetra.core.navigation.SecurityCenterKey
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
    fun resolveDockDestinationsDefaultsToFourTabsAndEnforcesThreeToFiveBounds() {
        val defaults = resolveDockDestinations(VetraSecurityPreferences.DEFAULT_DOCK_TAB_IDS)
        assertEquals(
            listOf(VaultListKey, AuthenticatorKey, SecurityCenterKey, SettingsKey),
            defaults.map { it.route },
        )

        val padded = resolveDockDestinations(listOf(VetraSecurityPreferences.DOCK_VAULT, VetraSecurityPreferences.DOCK_SETTINGS))
        assertEquals(3, padded.size)
        assertTrue(VaultListKey in padded.map { it.route } && SettingsKey in padded.map { it.route })

        val clamped = resolveDockDestinations(VetraSecurityPreferences.SUPPORTED_DOCK_TAB_IDS)
        assertEquals(5, clamped.size)
        assertTrue(VaultListKey in clamped.map { it.route } && SettingsKey in clamped.map { it.route })
    }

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

    @Test
    fun m5CallbacksForwardSolidHighContrastModeUpdates() {
        var latestSolidMode: Boolean? = null
        val callbacks = VetraM5Callbacks(
            onThemeModeChanged = {},
            onAmoledBlackChanged = {},
            onColorPaletteChanged = {},
            onGlassEffectChanged = {},
            onLanguageTagChanged = {},
            onFaviconFetchChanged = {},
            onSeedColorChanged = {},
            onCatppuccinFlavorChanged = {},
            onUiScaleChanged = {},
            onHapticsLevelChanged = {},
            onReduceMotionChanged = {},
            onSolidHighContrastModeChanged = { latestSolidMode = it },
            onDockTabIdsChanged = {},
            onVaultListPrefsChanged = { _, _, _ -> },
            onRecycleBinRetentionDaysChanged = {},
            onImmediateFlushChanged = {},
            onAuthenticatorTwoColumnChanged = {},
            onAuthenticatorLiveNotificationChanged = {},
            onCompleteOnboarding = {},
        )
        callbacks.onSolidHighContrastModeChanged(true)
        assertEquals(true, latestSolidMode)
        callbacks.onSolidHighContrastModeChanged(false)
        assertEquals(false, latestSolidMode)
    }
}
