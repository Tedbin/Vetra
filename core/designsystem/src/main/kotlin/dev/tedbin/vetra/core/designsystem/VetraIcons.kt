package dev.tedbin.vetra.core.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Official Material Icons (Rounded / Outlined / AutoMirrored) facade for Vetra UI modules.
 *
 * Uses computed getters so R8 dead-code elimination strips unreferenced icon classes in
 * Release builds without eager `<clinit>` initialization.
 */
object VetraIcons {

    // Core navigation & common icons (preserving all existing public property names)
    val Vault: ImageVector get() = Icons.Rounded.Lock
    val Authenticator: ImageVector get() = Icons.Rounded.WatchLater
    val Security: ImageVector get() = Icons.Rounded.VerifiedUser
    val Settings: ImageVector get() = Icons.Rounded.Settings
    val Add: ImageVector get() = Icons.Rounded.Add
    val Back: ImageVector get() = Icons.AutoMirrored.Rounded.ArrowBack
    val Close: ImageVector get() = Icons.Rounded.Close
    val Copy: ImageVector get() = Icons.Rounded.ContentCopy
    val Search: ImageVector get() = Icons.Rounded.Search
    val Star: ImageVector get() = Icons.Rounded.Star
    val Folder: ImageVector get() = Icons.Rounded.Folder
    val QrCode: ImageVector get() = Icons.Rounded.QrCode
    val Palette: ImageVector get() = Icons.Rounded.Palette
    val Key: ImageVector get() = Icons.Rounded.Key
    val ChevronRight: ImageVector get() = Icons.AutoMirrored.Rounded.KeyboardArrowRight
    val DragHandle: ImageVector get() = Icons.Rounded.DragHandle
    val MoreVert: ImageVector get() = Icons.Rounded.MoreVert

    // Dual-state bottom navigation icons (Filled/Rounded when selected, Outlined when unselected)
    val VaultSelected: ImageVector get() = Icons.Rounded.Lock
    val VaultUnselected: ImageVector get() = Icons.Outlined.Lock
    val AuthenticatorSelected: ImageVector get() = Icons.Rounded.WatchLater
    val AuthenticatorUnselected: ImageVector get() = Icons.Outlined.WatchLater
    val SecuritySelected: ImageVector get() = Icons.Rounded.VerifiedUser
    val SecurityUnselected: ImageVector get() = Icons.Outlined.VerifiedUser
    val SettingsSelected: ImageVector get() = Icons.Rounded.Settings
    val SettingsUnselected: ImageVector get() = Icons.Outlined.Settings

    // Dual-state toggleable icons (Filled/Rounded vs Outlined)
    val FavoriteSelected: ImageVector get() = Icons.Rounded.Star
    val FavoriteUnselected: ImageVector get() = Icons.Outlined.StarOutline
    val PinSelected: ImageVector get() = Icons.Rounded.PushPin
    val PinUnselected: ImageVector get() = Icons.Outlined.PushPin
    val VisibilityOn: ImageVector get() = Icons.Rounded.Visibility
    val VisibilityOff: ImageVector get() = Icons.Outlined.VisibilityOff
    val LockClosed: ImageVector get() = Icons.Rounded.Lock
    val LockOpen: ImageVector get() = Icons.Outlined.LockOpen

    // RTL auto-mirrored directional icons
    val Forward: ImageVector get() = Icons.AutoMirrored.Rounded.ArrowForward
    val OpenInNew: ImageVector get() = Icons.AutoMirrored.Rounded.OpenInNew
    val Send: ImageVector get() = Icons.AutoMirrored.Rounded.Send
    val Logout: ImageVector get() = Icons.AutoMirrored.Rounded.Logout
    val Sort: ImageVector get() = Icons.AutoMirrored.Rounded.Sort
}
