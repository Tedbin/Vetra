package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Pure surface token snapshot for high-contrast light, dark, and OLED pure-black verification.
 */
@Immutable
data class VetraSurfaceTokens(
    val canvas: Color,
    val listCard: Color,
    val elevatedCard: Color,
    val modalSurface: Color,
    val modalCard: Color,
    val highContrastOutline: Color,
)

/**
 * Unified Material 3 Expressive (M3E) layout and surface tokens for connected card groups,
 * 16dp horizontal list margins, unified Dock bottom clearance, elevated modal sheets, and
 * borderless-by-default Light/Dark cards with OLED & high-contrast borders.
 */
object VetraM3eTokens {
    val ListHorizontalPadding: Dp = 16.dp
    val ConnectedCardSpacing: Dp = 2.dp
    val ConnectedCardOuterRadius: Dp = 24.dp
    val ConnectedCardInnerRadius: Dp = 4.dp
    val SectionVerticalSpacing: Dp = 16.dp
    val CardContentPadding: Dp = 16.dp
    val ModalSheetTopRadius: Dp = 28.dp
    val DockContentBottomPadding: Dp = 104.dp

    fun resolveSurfaceTokens(colorScheme: ColorScheme): VetraSurfaceTokens = VetraSurfaceTokens(
        canvas = colorScheme.background,
        listCard = colorScheme.surfaceContainerLow,
        elevatedCard = colorScheme.surfaceContainer,
        modalSurface = colorScheme.surfaceContainerHigh,
        modalCard = colorScheme.surfaceContainerHighest,
        highContrastOutline = colorScheme.outline,
    )

    @Suppress("UNUSED_PARAMETER")
    fun resolveCardBorderStroke(
        highContrast: Boolean,
        oledPureBlack: Boolean,
        outlineColor: Color,
        oledBorderColor: Color = VetraOledTokens.oledBorderLow,
        isLightSurface: Boolean = false,
        lightBorderColor: Color = outlineColor.copy(alpha = 0.35f),
    ): BorderStroke? = when {
        highContrast -> BorderStroke(1.dp, outlineColor)
        oledPureBlack -> BorderStroke(VetraOledTokens.oledBorderWidth, oledBorderColor)
        else -> null
    }

    @Composable
    fun listCardContainerColor(): Color {
        val scheme = MaterialTheme.colorScheme
        val isLightSurface = scheme.background.luminance() >= 0.5f
        return if (isLightSurface) scheme.surfaceContainerLowest else scheme.surfaceContainerLow
    }

    @Composable
    fun listCardShadowElevation(
        oledPureBlack: Boolean = LocalVetraOledPureBlack.current || LocalVetraVisualPolicy.current.isOledPureBlack,
        solidHighContrast: Boolean = LocalVetraVisualPolicy.current.isSolidSurfaceForced,
    ): Dp {
        val isLightSurface = MaterialTheme.colorScheme.background.luminance() >= 0.5f
        return if (isLightSurface && !oledPureBlack && !solidHighContrast) {
            VetraCardElevationTokens.LightRestingShadowElevation
        } else {
            0.dp
        }
    }

    @Composable
    fun elevatedCardContainerColor(): Color = MaterialTheme.colorScheme.surfaceContainer

    @Composable
    fun modalSurfaceContainerColor(): Color = MaterialTheme.colorScheme.surfaceContainerHigh

    @Composable
    fun modalCardContainerColor(): Color = MaterialTheme.colorScheme.surfaceContainerHighest

    @Composable
    fun cardBorderStroke(
        highContrast: Boolean = LocalVetraVisualPolicy.current.isSolidSurfaceForced,
        oledPureBlack: Boolean = LocalVetraOledPureBlack.current || LocalVetraVisualPolicy.current.isOledPureBlack,
    ): BorderStroke? {
        val scheme = MaterialTheme.colorScheme
        return resolveCardBorderStroke(
            highContrast = highContrast,
            oledPureBlack = oledPureBlack,
            outlineColor = scheme.outline,
            oledBorderColor = LocalVetraExtendedColors.current.oledCardBorder,
        )
    }

    @Composable
    fun chromeBorderStroke(
        highContrast: Boolean = LocalVetraVisualPolicy.current.isSolidSurfaceForced,
        oledPureBlack: Boolean = LocalVetraOledPureBlack.current || LocalVetraVisualPolicy.current.isOledPureBlack,
    ): BorderStroke? = resolveCardBorderStroke(
        highContrast = highContrast,
        oledPureBlack = oledPureBlack,
        outlineColor = MaterialTheme.colorScheme.outline,
        oledBorderColor = LocalVetraExtendedColors.current.oledChromeBorder,
    )
}

/**
 * Standard bottom clearance (Dock height ~88dp + 16dp breathing room) for scrollable screens
 * hosted inside the Compact floating bottom Dock; pair with `navigationBarsPadding()`.
 */
val VetraDockContentBottomPadding: Dp = VetraM3eTokens.DockContentBottomPadding

/**
 * Monica Pass detail section layout: external `titleSmall` section header (`onSurfaceVariant`),
 * `8.dp` header-to-cards gap, and `2.dp` connected item seams.
 */
@Composable
fun MonicaDetailSectionLayout(
    title: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!title.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                trailing?.invoke()
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing),
            content = content,
        )
    }
}

/**
 * Monica Pass connected detail item surface (`24.dp` outer / `4.dp` inner radius,
 * `surfaceContainerLow` fill, `0.dp` shadow, OLED/high-contrast border only).
 */
@Composable
fun MonicaDetailGroupItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = connectedCardShape(
        index = index,
        count = count,
        outerRadius = VetraM3eTokens.ConnectedCardOuterRadius,
        innerRadius = VetraM3eTokens.ConnectedCardInnerRadius,
    )
    val border = VetraM3eTokens.cardBorderStroke()
    if (onClick != null) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = border,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    } else {
        Surface(
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = border,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

/**
 * Reusable M3E group section header aligned with the connected-list margin grid.
 */
@Composable
fun VetraConnectedGroupHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        if (trailing != null) {
            trailing()
        }
    }
}

/**
 * M3E connected filled card group container with unified `16.dp` horizontal list margin,
 * optional expressive header, and tight `2.dp` vertical seams between child cards.
 */
@Composable
fun VetraConnectedCardGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    headerTrailing: (@Composable () -> Unit)? = null,
    horizontalPadding: Dp = VetraM3eTokens.ListHorizontalPadding,
    itemSpacing: Dp = VetraM3eTokens.ConnectedCardSpacing,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!title.isNullOrBlank()) {
            VetraConnectedGroupHeader(
                title = title,
                trailing = headerTrailing,
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(itemSpacing),
            content = content,
        )
    }
}

/**
 * Single M3E filled connected card with position-aware corners (`24.dp` outer / `4.dp` inner).
 */
@Composable
fun VetraConnectedCard(
    position: ConnectedCardPosition,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    containerColor: Color = VetraM3eTokens.listCardContainerColor(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = VetraSpacing.CardPaddingHorizontal,
        vertical = VetraSpacing.CardPaddingVertical,
    ),
    border: BorderStroke? = VetraM3eTokens.cardBorderStroke(),
    shadowElevation: Dp = VetraM3eTokens.listCardShadowElevation(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = connectedCardShape(
        position = position,
        outerRadius = VetraM3eTokens.ConnectedCardOuterRadius,
        innerRadius = VetraM3eTokens.ConnectedCardInnerRadius,
    )
    if (onClick != null) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            tonalElevation = 0.dp,
            shadowElevation = shadowElevation,
            border = border,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content,
            )
        }
    } else {
        Surface(
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            tonalElevation = 0.dp,
            shadowElevation = shadowElevation,
            border = border,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content,
            )
        }
    }
}

/**
 * Index-based convenience overload of [VetraConnectedCard] for list/group iteration.
 */
@Composable
fun VetraConnectedCard(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    containerColor: Color = VetraM3eTokens.listCardContainerColor(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = VetraSpacing.CardPaddingHorizontal,
        vertical = VetraSpacing.CardPaddingVertical,
    ),
    border: BorderStroke? = VetraM3eTokens.cardBorderStroke(),
    shadowElevation: Dp = VetraM3eTokens.listCardShadowElevation(),
    content: @Composable ColumnScope.() -> Unit,
) {
    VetraConnectedCard(
        position = ConnectedCardPosition.fromIndex(index = index, count = count),
        modifier = modifier,
        onClick = onClick,
        enabled = enabled,
        containerColor = containerColor,
        contentColor = contentColor,
        contentPadding = contentPadding,
        border = border,
        shadowElevation = shadowElevation,
        content = content,
    )
}
