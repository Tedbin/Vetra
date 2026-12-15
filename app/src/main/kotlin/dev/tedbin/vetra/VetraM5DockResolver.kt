package dev.tedbin.vetra

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.navigation.AuthenticatorKey
import dev.tedbin.vetra.core.navigation.GeneratorKey
import dev.tedbin.vetra.core.navigation.SecureNotesKey
import dev.tedbin.vetra.core.navigation.SettingsKey
import dev.tedbin.vetra.core.navigation.SteamKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.VetraRoute
import dev.tedbin.vetra.core.navigation.WalletCardsKey
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.feature.vault.VaultCardContentMode
import dev.tedbin.vetra.feature.vault.VaultGroupMode
import dev.tedbin.vetra.feature.vault.VaultListDensity
import dev.tedbin.vetra.feature.vault.VaultSortOrder

/**
 * Resolved top-level Dock / NavigationRail destination backed by [VetraSecurityPreferences.dockTabIds],
 * using a single filled icon per tab matching Monica Pass (`BottomNavModel.kt:25-35`).
 */
internal data class VetraDockDestination(
    val id: String,
    val route: VetraRoute,
    @param:StringRes val labelResId: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector = selectedIcon,
) {
    /** Single filled icon matching Monica Pass bottom navigation tabs. */
    val icon: ImageVector get() = selectedIcon

    fun iconFor(@Suppress("UNUSED_PARAMETER") selected: Boolean): ImageVector = selectedIcon
}

internal fun resolveDockDestinations(rawDockTabIds: List<String>): List<VetraDockDestination> {
    val sanitized = VetraSecurityPreferences.sanitizeDockTabIds(rawDockTabIds)
    return sanitized.mapNotNull { id ->
        when (id) {
            VetraSecurityPreferences.DOCK_VAULT -> VetraDockDestination(
                id = id,
                route = VaultListKey,
                labelResId = R.string.nav_tab_vault,
                selectedIcon = VetraIcons.Vault,
            )
            VetraSecurityPreferences.DOCK_AUTHENTICATOR -> VetraDockDestination(
                id = id,
                route = AuthenticatorKey,
                labelResId = R.string.nav_tab_authenticator,
                selectedIcon = VetraIcons.Authenticator,
            )
            VetraSecurityPreferences.DOCK_WALLET -> VetraDockDestination(
                id = id,
                route = WalletCardsKey,
                labelResId = R.string.nav_tab_wallet,
                selectedIcon = VetraActionIcons.CreditCard,
            )
            VetraSecurityPreferences.DOCK_NOTES -> VetraDockDestination(
                id = id,
                route = SecureNotesKey,
                labelResId = R.string.nav_tab_notes,
                selectedIcon = VetraActionIcons.Description,
            )
            VetraSecurityPreferences.DOCK_STEAM -> VetraDockDestination(
                id = id,
                route = SteamKey,
                labelResId = R.string.nav_tab_steam,
                selectedIcon = VetraExtraIcons.SteamDock,
            )
            VetraSecurityPreferences.DOCK_GENERATOR -> VetraDockDestination(
                id = id,
                route = GeneratorKey,
                labelResId = R.string.nav_tab_generator,
                selectedIcon = VetraExtraIcons.Generator,
            )
            VetraSecurityPreferences.DOCK_SETTINGS -> VetraDockDestination(
                id = id,
                route = SettingsKey,
                labelResId = R.string.nav_tab_settings,
                selectedIcon = VetraIcons.Settings,
            )
            else -> null
        }
    }
}

internal fun isDockChromeRoute(
    route: VetraRoute?,
    dockTabIds: List<String>,
): Boolean {
    if (route == null) return false
    return resolveDockDestinations(dockTabIds).any { it.route == route }
}

internal fun resolveVaultSortOrder(raw: String?): VaultSortOrder =
    VaultSortOrder.entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
        ?: VaultSortOrder.TITLE_ASC

internal fun resolveVaultGroupMode(raw: String?): VaultGroupMode = when (raw?.trim()?.uppercase()) {
    "BY_KIND", "CATEGORY" -> VaultGroupMode.BY_KIND
    else -> VaultGroupMode.NONE
}

internal fun resolveVaultListDensity(raw: String?): VaultListDensity =
    VaultListDensity.entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
        ?: VaultListDensity.COMFORTABLE

internal fun resolveVaultCardContentMode(raw: String?): VaultCardContentMode = when (
    VetraSecurityPreferences.normalizeCardContentMode(raw)
) {
    VetraSecurityPreferences.CARD_CONTENT_TITLE_USERNAME -> VaultCardContentMode.TITLE_USERNAME
    VetraSecurityPreferences.CARD_CONTENT_TITLE_ONLY -> VaultCardContentMode.TITLE_ONLY
    else -> VaultCardContentMode.SHOW_ALL
}
