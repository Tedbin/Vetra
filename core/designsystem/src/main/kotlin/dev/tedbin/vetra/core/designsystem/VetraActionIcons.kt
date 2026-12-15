package dev.tedbin.vetra.core.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Official Material Rounded action icons for Vetra UI modules.
 *
 * Uses computed getters so R8 dead-code elimination strips unreferenced icon classes in
 * Release builds while preserving every existing public property name.
 */
object VetraActionIcons {

    val Fingerprint: ImageVector get() = Icons.Rounded.Fingerprint
    val Edit: ImageVector get() = Icons.Rounded.Edit
    val Delete: ImageVector get() = Icons.Rounded.Delete
    val CreditCard: ImageVector get() = Icons.Rounded.CreditCard
    val Badge: ImageVector get() = Icons.Rounded.Badge
    val Description: ImageVector get() = Icons.Rounded.Description
    val Visibility: ImageVector get() = Icons.Rounded.Visibility
    val Sync: ImageVector get() = Icons.Rounded.Sync
    val Download: ImageVector get() = Icons.Rounded.Download
    val Upload: ImageVector get() = Icons.Rounded.Upload
    val BugReport: ImageVector get() = Icons.Rounded.BugReport
    val Tune: ImageVector get() = Icons.Rounded.Tune
    val Check: ImageVector get() = Icons.Rounded.Check
    val Warning: ImageVector get() = Icons.Rounded.Warning
    val VisibilityOff: ImageVector get() = Icons.Rounded.VisibilityOff
    val MoreVert: ImageVector get() = Icons.Rounded.MoreVert
}
