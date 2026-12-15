package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 1Password 8 grouped section container:
 * - Single `14.dp` rounded [Surface] with zero drop shadow (`0.dp`).
 * - Pure white (`surfaceContainerLowest`) in Light mode, elevated slate (`surfaceContainerLow`)
 *   in Dark mode, and `#12141A` with a subtle `1.dp` outline border in OLED / high-contrast modes.
 */
@Composable
fun VetraGroupedSection(
    modifier: Modifier = Modifier,
    containerColor: Color = LocalVetraVisualPolicy.current.cardContainerColor(MaterialTheme.colorScheme),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visualPolicy = LocalVetraVisualPolicy.current
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(VetraM3eTokens.CardCornerRadius),
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = visualPolicy.cardBorderStroke(colorScheme),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

/**
 * Crisp `0.5.dp` inset hairline divider for separating rows inside a [VetraGroupedSection].
 */
@Composable
fun VetraHairlineDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = 16.dp,
) {
    HorizontalDivider(
        modifier = modifier.padding(start = startIndent),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    )
}
