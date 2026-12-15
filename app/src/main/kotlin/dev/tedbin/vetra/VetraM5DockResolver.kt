package dev.tedbin.vetra

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Key
import androidx.compose.ui.graphics.vector.ImageVector
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.navigation.AuthenticatorKey
import dev.tedbin.vetra.core.navigation.PasskeyManagerKey
import dev.tedbin.vetra.core.navigation.SecureNotesKey
import dev.tedbin.vetra.core.navigation.SecurityCenterKey
import dev.tedbin.vetra.core.navigation.SettingsKey
import dev.tedbin.vetra.core.navigation.SteamKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.VetraRoute
import dev.tedbin.vetra.core.navigation.WalletCardsKey
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.tedbin.vetra.feature.vault.VaultGroupMode
import dev.tedbin.vetra.feature.vault.VaultListDensity
import dev.tedbin.vetra.feature.vault.VaultSortOrder

/**
 * Default 1Password 8 minimalist 4-tab dock configuration:
 * Vault, Authenticator, Wallet (WalletCards), Settings.
 */
internal val DEFAULT_DOCK_TAB_IDS: List<String> = listOf(
    VetraSecurityPreferences.DOCK_VAULT,
    VetraSecurityPreferences.DOCK_AUTHENTICATOR,
    VetraSecurityPreferences.DOCK_WALLET,
    VetraSecurityPreferences.DOCK_SETTINGS,
)

/**
 * Resolved top-level Dock / NavigationRail destination backed by [VetraSecurityPreferences.dockTabIds],
 * carrying distinct Filled/Rounded ([selectedIcon]) and Outlined ([unselectedIcon]) states
 * per UI Design Spec §1.1.
 */
internal data class VetraDockDestination(
    val id: String,
    val route: VetraRoute,
    @param:StringRes val labelResId: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    /** Compatibility accessor returning [selectedIcon]. */
    val icon: ImageVector get() = selectedIcon

    fun iconFor(selected: Boolean): ImageVector = if (selected) selectedIcon else unselectedIcon
}

internal fun resolveDefaultDockDestinations(): List<VetraDockDestination> =
    resolveDockDestinations(DEFAULT_DOCK_TAB_IDS)

internal fun resolveDockDestinations(
    rawDockTabIds: List<String> = DEFAULT_DOCK_TAB_IDS,
): List<VetraDockDestination> {
    val effectiveIds = if (rawDockTabIds.isEmpty()) DEFAULT_DOCK_TAB_IDS else rawDockTabIds
    val sanitized = VetraSecurityPreferences.sanitizeDockTabIds(effectiveIds)
    return sanitized.mapNotNull { id ->
        when (id) {
            VetraSecurityPreferences.DOCK_VAULT -> VetraDockDestination(
                id = id,
                route = VaultListKey,
                labelResId = R.string.nav_tab_vault,
                selectedIcon = VetraIcons.VaultSelected,
                unselectedIcon = VetraIcons.VaultUnselected,
            )
            VetraSecurityPreferences.DOCK_AUTHENTICATOR -> VetraDockDestination(
                id = id,
                route = AuthenticatorKey,
                labelResId = R.string.nav_tab_authenticator,
                selectedIcon = VetraIcons.AuthenticatorSelected,
                unselectedIcon = VetraIcons.AuthenticatorUnselected,
            )
            VetraSecurityPreferences.DOCK_STEAM -> VetraDockDestination(
                id = id,
                route = SteamKey,
                labelResId = R.string.nav_tab_steam,
                selectedIcon = VetraIcons.Key,
                unselectedIcon = Icons.Outlined.Key,
            )
            VetraSecurityPreferences.DOCK_WALLET -> VetraDockDestination(
                id = id,
                route = WalletCardsKey,
                labelResId = R.string.nav_tab_wallet,
                selectedIcon = VetraActionIcons.CreditCard,
                unselectedIcon = Icons.Outlined.CreditCard,
            )
            VetraSecurityPreferences.DOCK_NOTES -> VetraDockDestination(
                id = id,
                route = SecureNotesKey,
                labelResId = R.string.nav_tab_notes,
                selectedIcon = VetraActionIcons.Description,
                unselectedIcon = Icons.Outlined.Description,
            )
            VetraSecurityPreferences.DOCK_PASSKEY -> VetraDockDestination(
                id = id,
                route = PasskeyManagerKey,
                labelResId = R.string.nav_tab_passkey,
                selectedIcon = VetraActionIcons.Fingerprint,
                unselectedIcon = Icons.Outlined.Fingerprint,
            )
            VetraSecurityPreferences.DOCK_TOOLS -> VetraDockDestination(
                id = id,
                route = SecurityCenterKey,
                labelResId = R.string.nav_tab_security,
                selectedIcon = VetraIcons.SecuritySelected,
                unselectedIcon = VetraIcons.SecurityUnselected,
            )
            VetraSecurityPreferences.DOCK_SETTINGS -> VetraDockDestination(
                id = id,
                route = SettingsKey,
                labelResId = R.string.nav_tab_settings,
                selectedIcon = VetraIcons.SettingsSelected,
                unselectedIcon = VetraIcons.SettingsUnselected,
            )
            else -> null
        }
    }
}

internal fun isDockChromeRoute(
    route: VetraRoute?,
    dockTabIds: List<String> = DEFAULT_DOCK_TAB_IDS,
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
