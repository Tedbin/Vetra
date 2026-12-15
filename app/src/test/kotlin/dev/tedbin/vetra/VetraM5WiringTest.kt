package dev.tedbin.vetra

import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.navigation.AuthenticatorKey
import dev.tedbin.vetra.core.navigation.GeneratorKey
import dev.tedbin.vetra.core.navigation.PasskeyManagerKey
import dev.tedbin.vetra.core.navigation.SecureNotesKey
import dev.tedbin.vetra.core.navigation.SecurityCenterKey
import dev.tedbin.vetra.core.navigation.SettingsKey
import dev.tedbin.vetra.core.navigation.SteamKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.WalletCardsKey
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.feature.vault.VaultCardContentMode
import dev.tedbin.vetra.feature.vault.VaultGroupMode
import dev.tedbin.vetra.feature.vault.VaultListDensity
import dev.tedbin.vetra.feature.vault.VaultSortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VetraM5WiringTest {

    @Test
    fun resolveDockDestinationsDefaultsToMonicaFiveTabsAndEnforcesTwoToSixBounds() {
        val defaults = resolveDockDestinations(VetraSecurityPreferences.DEFAULT_DOCK_TAB_IDS)
        assertEquals(
            listOf(VaultListKey, AuthenticatorKey, WalletCardsKey, SecureNotesKey, SettingsKey),
            defaults.map { it.route },
        )

        val minimal = resolveDockDestinations(
            listOf(VetraSecurityPreferences.DOCK_VAULT, VetraSecurityPreferences.DOCK_SETTINGS),
        )
        assertEquals(listOf(VaultListKey, SettingsKey), minimal.map { it.route })

        val clamped = resolveDockDestinations(VetraSecurityPreferences.SUPPORTED_DOCK_TAB_IDS)
        assertEquals(VetraSecurityPreferences.MAX_DOCK_TABS, clamped.size)
        assertTrue(VaultListKey in clamped.map { it.route } && SettingsKey in clamped.map { it.route })
    }

    @Test
    fun resolveDockDestinationsSupportsGeneratorAndSteamAndDropsLegacyPasskeyAndTools() {
        val destinations = resolveDockDestinations(
            listOf(
                VetraSecurityPreferences.DOCK_GENERATOR,
                VetraSecurityPreferences.DOCK_STEAM,
                VetraSecurityPreferences.DOCK_PASSKEY,
                VetraSecurityPreferences.DOCK_TOOLS,
            ),
        )
        val routes = destinations.map { it.route }
        assertTrue(VaultListKey in routes)
        assertTrue(SettingsKey in routes)
        assertTrue(GeneratorKey in routes)
        assertTrue(SteamKey in routes)
        assertFalse(PasskeyManagerKey in routes)
        assertFalse(SecurityCenterKey in routes)
        assertEquals(4, destinations.size)

        val generatorDest = destinations.first { it.route == GeneratorKey }
        val steamDest = destinations.first { it.route == SteamKey }
        assertEquals(VetraExtraIcons.Generator, generatorDest.icon)
        assertEquals(VetraExtraIcons.SteamDock, steamDest.icon)
    }

    @Test
    fun isDockChromeRouteFollowsActiveDockConfiguration() {
        val customDock = listOf(
            VetraSecurityPreferences.DOCK_VAULT,
            VetraSecurityPreferences.DOCK_AUTHENTICATOR,
            VetraSecurityPreferences.DOCK_STEAM,
            VetraSecurityPreferences.DOCK_GENERATOR,
            VetraSecurityPreferences.DOCK_SETTINGS,
        )
        assertTrue(isDockChromeRoute(VaultListKey, customDock))
        assertTrue(isDockChromeRoute(AuthenticatorKey, customDock))
        assertTrue(isDockChromeRoute(SteamKey, customDock))
        assertTrue(isDockChromeRoute(GeneratorKey, customDock))
        assertTrue(isDockChromeRoute(SettingsKey, customDock))
        assertFalse(isDockChromeRoute(WalletCardsKey, customDock))
        assertFalse(isDockChromeRoute(SecureNotesKey, customDock))
        assertFalse(isDockChromeRoute(SecurityCenterKey, customDock))
        assertFalse(isDockChromeRoute(PasskeyManagerKey, customDock))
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

        assertEquals(VaultCardContentMode.SHOW_ALL, resolveVaultCardContentMode("SHOW_ALL"))
        assertEquals(VaultCardContentMode.TITLE_USERNAME, resolveVaultCardContentMode("TITLE_USERNAME"))
        assertEquals(VaultCardContentMode.TITLE_ONLY, resolveVaultCardContentMode("TITLE_ONLY"))
        assertEquals(VaultCardContentMode.SHOW_ALL, resolveVaultCardContentMode("unknown"))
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
