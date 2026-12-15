package dev.tedbin.vetra.core.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Public
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Additional official Material Rounded/Outlined/AutoMirrored icons for Vetra UI modules.
 *
 * Uses computed getters so R8 dead-code elimination strips unreferenced icon classes in
 * Release builds while preserving every existing public property name.
 */
object VetraExtraIcons {

    val Attachment: ImageVector get() = Icons.Rounded.AttachFile
    val Sort: ImageVector get() = Icons.AutoMirrored.Rounded.Sort
    val FlashOn: ImageVector get() = Icons.Rounded.FlashOn
    val FlashOff: ImageVector get() = Icons.Rounded.FlashOff
    val AutoAwesome: ImageVector get() = Icons.Rounded.AutoAwesome
    val ExpandMore: ImageVector get() = Icons.Rounded.ExpandMore
    val ExpandLess: ImageVector get() = Icons.Rounded.ExpandLess
    val StarOutline: ImageVector get() = Icons.Outlined.StarOutline
    val Tag: ImageVector get() = Icons.Rounded.LocalOffer
    val MoveFolder: ImageVector get() = Icons.AutoMirrored.Rounded.DriveFileMove
    val History: ImageVector get() = Icons.Rounded.History
    val Globe: ImageVector get() = Icons.Rounded.Public
}
