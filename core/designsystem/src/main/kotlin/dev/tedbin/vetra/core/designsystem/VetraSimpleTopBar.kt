package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Simple floating frosted-glass Monica Expressive top bar for secondary and non-search pages. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun VetraSimpleGlassTopBar(
    glassState: VetraGlassState,
    title: String,
    modifier: Modifier = Modifier,
    scrolled: Boolean = false,
    consumeStatusBarInsets: Boolean = true,
    navigationIcon: (@Composable () -> Unit)? = null,
    moreContentDescription: String = "More",
    overflowMenuContent: (@Composable ColumnScope.(dismiss: () -> Unit) -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val isTopLevel = navigationIcon == null
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(topBarInsetModifier(consumeStatusBarInsets))
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp),
            shape = MonicaTopBarShape,
            color = monicaFrostedCardColors(),
            contentColor = MaterialTheme.colorScheme.onBackground,
            border = monicaFrostedCardBorder(),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                navigationIcon?.invoke()
                Text(
                    text = title,
                    style = monicaTitleStyle(title, isTopLevel = isTopLevel),
                    fontWeight = if (isTopLevel) FontWeight.Bold else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = if (isTopLevel && title.length > 10) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                actions()
                if (overflowMenuContent != null) {
                    TopBarOverflowMenu(moreContentDescription, overflowMenuContent)
                }
            }
        }
    }
}

/** Compact 4-tier visual password strength pill badge (Weak / Fair / Good / Strong). */
@Composable
fun VetraPasswordStrengthBadge(
    tier: Int,
    label: String,
    modifier: Modifier = Modifier,
) {
    val extended = LocalVetraExtendedColors.current
    val tint = when (tier) {
        0 -> extended.strengthWeak
        1 -> extended.strengthFair
        2 -> extended.strengthGood
        else -> extended.strengthStrong
    }
    Surface(shape = RoundedCornerShape(8.dp), color = tint.copy(alpha = 0.14f), modifier = modifier) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(modifier = Modifier.size(6.dp).background(tint, CircleShape))
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
        }
    }
}
