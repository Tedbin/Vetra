package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val VetraShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Full-pill capsule shape (`RoundedCornerShape(50)`) for top-bar floating action capsules
 * and expanded in-place search fields.
 */
val VetraCapsuleShape: RoundedCornerShape = RoundedCornerShape(50)

/**
 * Position of an item inside a connected card group.
 */
enum class ConnectedCardPosition {
    Single,
    First,
    Middle,
    Last,
    ;

    companion object {
        fun fromIndex(index: Int, count: Int): ConnectedCardPosition = when {
            count <= 1 -> Single
            index <= 0 -> First
            index >= count - 1 -> Last
            else -> Middle
        }
    }
}

/**
 * Connected card shape using tight 1Password 8 corner radii:
 * - [ConnectedCardPosition.Single]: all corners [outerRadius] (`14.dp`)
 * - [ConnectedCardPosition.First]: top [outerRadius], bottom [innerRadius] (`4.dp`)
 * - [ConnectedCardPosition.Middle]: all corners [innerRadius]
 * - [ConnectedCardPosition.Last]: top [innerRadius], bottom [outerRadius]
 */
fun connectedCardShape(
    position: ConnectedCardPosition,
    outerRadius: Dp = 14.dp,
    innerRadius: Dp = 4.dp,
): RoundedCornerShape = when (position) {
    ConnectedCardPosition.Single -> RoundedCornerShape(outerRadius)
    ConnectedCardPosition.First -> RoundedCornerShape(
        topStart = outerRadius,
        topEnd = outerRadius,
        bottomStart = innerRadius,
        bottomEnd = innerRadius,
    )
    ConnectedCardPosition.Middle -> RoundedCornerShape(innerRadius)
    ConnectedCardPosition.Last -> RoundedCornerShape(
        topStart = innerRadius,
        topEnd = innerRadius,
        bottomStart = outerRadius,
        bottomEnd = outerRadius,
    )
}

fun connectedCardShape(
    index: Int,
    count: Int,
    outerRadius: Dp = 14.dp,
    innerRadius: Dp = 4.dp,
): RoundedCornerShape = connectedCardShape(
    position = ConnectedCardPosition.fromIndex(index = index, count = count),
    outerRadius = outerRadius,
    innerRadius = innerRadius,
)

/**
 * Backward-compatible segmented list item shape delegating to [connectedCardShape].
 */
fun segmentedItemShape(index: Int, count: Int): RoundedCornerShape =
    connectedCardShape(index = index, count = count, outerRadius = 14.dp, innerRadius = 4.dp)
