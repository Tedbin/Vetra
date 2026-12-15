package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * ISO/IEC 7810 ID-1 physical bank & identity card aspect ratio (`85.60mm / 53.98mm`).
 */
const val VETRA_ID1_CARD_ASPECT_RATIO: Float = 1.586f

/**
 * Semantic expiry states for tactile wallet card pills.
 */
enum class VetraCardExpiryStatus {
    VALID,
    EXPIRING_SOON,
    EXPIRED,
}

/**
 * Standard Vetra card surface implementing §3.1 (default no-border contract: borderless in
 * standard Light/Dark; `0.5.dp` hue-matched hairline in OLED; `1.dp` outline in high contrast)
 * and §3.2 (Light mode `surfaceContainerLowest` with `1.5.dp` resting / `4.dp` pressed shadow
 * over a tinted canvas; Dark mode monotonic surface luminance ladder).
 */
@Composable
fun VetraElevatedCardSurface(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(VetraM3eTokens.CardCornerRadius),
    containerColor: Color = LocalVetraVisualPolicy.current.cardContainerColor(MaterialTheme.colorScheme),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    border: BorderStroke? = LocalVetraVisualPolicy.current.cardBorderStroke(MaterialTheme.colorScheme),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visualPolicy = LocalVetraVisualPolicy.current
    val isLightTheme = MaterialTheme.colorScheme.background.luminance() >= 0.5f
    val resolvedInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val isPressed by resolvedInteractionSource.collectIsPressedAsState()
    val targetShadow = visualPolicy.cardShadowElevation(
        isLightTheme = isLightTheme,
        isPressed = onClick != null && enabled && isPressed,
    )
    val shadowElevation by animateDpAsState(
        targetValue = targetShadow,
        animationSpec = if (visualPolicy.isReducedMotionEnabled) snap() else spring(),
        label = "vetra_card_shadow",
    )

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            enabled = enabled,
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            tonalElevation = 0.dp,
            shadowElevation = shadowElevation,
            border = border,
            interactionSource = resolvedInteractionSource,
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content,
            )
        }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            tonalElevation = 0.dp,
            shadowElevation = shadowElevation,
            border = border,
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content,
            )
        }
    }
}

/**
 * Plan 3 "Tactile Vault" physical-ratio (`1.586:1`) matte card container supporting either
 * brand gradient fills or custom photo [backgroundContent]. Applies [VetraVisualPolicy.cardBorderStroke]
 * (§3.1 default no-border; OLED/high-contrast border only) and restrained Light-mode shadow elevation (§3.2).
 * Applies a soft edge vignette and bottom contrast scrim when rendering custom photo [backgroundContent]
 * to guarantee `>= 4.5:1` legibility for white foreground typography without muddying non-photo cards.
 */
@Composable
fun VetraTactileCardSurface(
    modifier: Modifier = Modifier,
    gradientColors: List<Color> = listOf(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.primary,
    ),
    cornerRadius: Dp = VetraM3eTokens.CardCornerRadius,
    contentPadding: Dp = 20.dp,
    backgroundContent: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val visualPolicy = LocalVetraVisualPolicy.current
    val colorScheme = MaterialTheme.colorScheme
    val isLightTheme = colorScheme.background.luminance() >= 0.5f
    val shape = RoundedCornerShape(cornerRadius)
    val safeGradient = when {
        gradientColors.size >= 2 -> gradientColors
        gradientColors.size == 1 -> listOf(gradientColors[0], gradientColors[0])
        else -> listOf(colorScheme.primary, colorScheme.tertiary)
    }
    val cardBorder = visualPolicy.cardBorderStroke(colorScheme)
    val shadowElevation = visualPolicy.cardShadowElevation(
        isLightTheme = isLightTheme,
        isPressed = false,
    )
    val needsLightGradientLegibilityScrim = backgroundContent == null &&
        (safeGradient.map { it.luminance() }.average() > 0.32)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(VETRA_ID1_CARD_ASPECT_RATIO),
        shape = shape,
        color = safeGradient.first(),
        tonalElevation = 0.dp,
        shadowElevation = shadowElevation,
        border = cardBorder,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(safeGradient)),
        ) {
            if (backgroundContent != null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    content = backgroundContent,
                )
                // Soft radial edge vignette + bottom contrast scrim for photo cards (>= 4.5:1 white text)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            drawContent()
                            val center = Offset(size.width * 0.35f, size.height * 0.25f)
                            val radius = size.maxDimension * 0.92f
                            drawRect(
                                brush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.12f),
                                        0.58f to Color.Black.copy(alpha = 0.30f),
                                        1.0f to Color.Black.copy(alpha = 0.62f),
                                    ),
                                    center = center,
                                    radius = radius.coerceAtLeast(1f),
                                ),
                            )
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.14f),
                                        0.45f to Color.Transparent,
                                        1.0f to Color.Black.copy(alpha = 0.46f),
                                    ),
                                ),
                            )
                        },
                )
            } else if (needsLightGradientLegibilityScrim) {
                // Only add a gentle legibility gradient when a non-photo card uses bright pastels
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black.copy(alpha = 0.16f),
                                    0.55f to Color.Black.copy(alpha = 0.24f),
                                    1.0f to Color.Black.copy(alpha = 0.42f),
                                ),
                            ),
                        ),
                )
            }
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                    content = content,
                )
            }
        }
    }
}

/**
 * Flat metallic EMV contact chip rendered purely via Compose [Canvas] so it scales crisply
 * across 90%/100%/110% UI density without raster assets.
 */
@Composable
fun VetraEmvChipVector(
    modifier: Modifier = Modifier,
    width: Dp = 42.dp,
    height: Dp = 32.dp,
) {
    Canvas(modifier = modifier.size(width = width, height = height)) {
        val radius = CornerRadius(size.height * 0.18f, size.height * 0.18f)
        val chipBrush = Brush.linearGradient(
            colors = listOf(
                Color(0xFFECD9A8),
                Color(0xFFCBA95A),
                Color(0xFFE3C884),
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        drawRoundRect(brush = chipBrush, cornerRadius = radius)

        val lineColor = Color(0xFF6E5620).copy(alpha = 0.58f)
        val strokeWidth = 1.dp.toPx()
        drawRoundRect(
            color = lineColor,
            cornerRadius = radius,
            style = Stroke(width = strokeWidth),
        )

        val leftX = size.width * 0.34f
        val rightX = size.width * 0.66f
        val topY = size.height * 0.33f
        val bottomY = size.height * 0.67f
        val midY = size.height * 0.50f

        drawLine(lineColor, Offset(leftX, 0f), Offset(leftX, size.height), strokeWidth)
        drawLine(lineColor, Offset(rightX, 0f), Offset(rightX, size.height), strokeWidth)
        drawLine(lineColor, Offset(0f, topY), Offset(leftX, topY), strokeWidth)
        drawLine(lineColor, Offset(0f, bottomY), Offset(leftX, bottomY), strokeWidth)
        drawLine(lineColor, Offset(rightX, topY), Offset(size.width, topY), strokeWidth)
        drawLine(lineColor, Offset(rightX, bottomY), Offset(size.width, bottomY), strokeWidth)
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(leftX, topY * 0.72f),
            size = Size(rightX - leftX, size.height - topY * 1.44f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = Stroke(width = strokeWidth),
        )
        drawLine(lineColor, Offset(rightX, midY), Offset(size.width, midY), strokeWidth * 0.8f)
    }
}

/**
 * Semantic expiry status badge tailored for tactile wallet cards (`VALID` green,
 * `EXPIRING_SOON` amber, `EXPIRED` red) over a high-contrast dark translucent pill backing.
 */
@Composable
fun VetraExpiryPill(
    status: VetraCardExpiryStatus,
    modifier: Modifier = Modifier,
    label: String = when (status) {
        VetraCardExpiryStatus.VALID -> "VALID"
        VetraCardExpiryStatus.EXPIRING_SOON -> "EXPIRING SOON"
        VetraCardExpiryStatus.EXPIRED -> "EXPIRED"
    },
) {
    val extended = LocalVetraExtendedColors.current
    val accent = when (status) {
        VetraCardExpiryStatus.VALID -> extended.strengthStrong
        VetraCardExpiryStatus.EXPIRING_SOON -> extended.strengthFair
        VetraCardExpiryStatus.EXPIRED -> extended.strengthWeak
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.52f),
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.72f)),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum, zero",
                ),
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}
