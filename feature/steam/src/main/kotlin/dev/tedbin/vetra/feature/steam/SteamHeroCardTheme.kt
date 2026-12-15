package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Scheme-3 card material themes for [SteamTokenHeroCard]:
 * - [CLASSIC]: deep Steam steel blue with metallic sheen
 * - [CYBER]: dark indigo-cyan with subtle micro-grid
 * - [MIDNIGHT]: AMOLED pure black with deterministic starfield dots
 *
 * All foreground/accent pairs maintain >= 7:1 contrast on their card surfaces.
 */
internal enum class SteamCardTheme(
    val gradient: List<Color>,
    val accent: Color,
    val onAccent: Color,
    val warningColor: Color,
    val borderStart: Color,
    val borderEnd: Color,
    val subtleText: Color,
) {
    CLASSIC(
        gradient = listOf(Color(0xFF131922), Color(0xFF1B2838), Color(0xFF233B52)),
        accent = Color(0xFF8AD2FF),
        onAccent = Color(0xFF0A141E),
        warningColor = Color(0xFFFF9E80),
        borderStart = Color(0xFF8AD2FF).copy(alpha = 0.55f),
        borderEnd = Color(0xFF66C0F4).copy(alpha = 0.16f),
        subtleText = Color(0xFFD6E6F5),
    ),
    CYBER(
        gradient = listOf(Color(0xFF0A101D), Color(0xFF102030), Color(0xFF122C3D)),
        accent = Color(0xFF72EFEF),
        onAccent = Color(0xFF07191E),
        warningColor = Color(0xFFFF9E80),
        borderStart = Color(0xFF72EFEF).copy(alpha = 0.58f),
        borderEnd = Color(0xFF38B6B6).copy(alpha = 0.18f),
        subtleText = Color(0xFFCDECEC),
    ),
    MIDNIGHT(
        gradient = listOf(Color(0xFF000000), Color(0xFF080C12), Color(0xFF101620)),
        accent = Color(0xFF79C0FF),
        onAccent = Color(0xFF06111D),
        warningColor = Color(0xFFFF9E80),
        borderStart = Color(0xFF79C0FF).copy(alpha = 0.48f),
        borderEnd = Color(0xFF58A6FF).copy(alpha = 0.14f),
        subtleText = Color(0xFFD0DBE8),
    ),
}

private val MidnightStarCoords = listOf(
    Triple(0.08f, 0.18f, 1.3f),
    Triple(0.22f, 0.12f, 1.0f),
    Triple(0.37f, 0.24f, 1.5f),
    Triple(0.54f, 0.14f, 1.1f),
    Triple(0.71f, 0.21f, 1.4f),
    Triple(0.88f, 0.16f, 1.2f),
    Triple(0.14f, 0.52f, 1.0f),
    Triple(0.31f, 0.64f, 1.3f),
    Triple(0.49f, 0.48f, 0.9f),
    Triple(0.66f, 0.58f, 1.4f),
    Triple(0.83f, 0.44f, 1.1f),
    Triple(0.92f, 0.68f, 1.5f),
    Triple(0.19f, 0.84f, 1.2f),
    Triple(0.42f, 0.88f, 1.0f),
    Triple(0.76f, 0.82f, 1.3f),
)

internal fun Modifier.steamCardBackdrop(
    theme: SteamCardTheme,
    showBorder: Boolean = false,
): Modifier {
    val shape = RoundedCornerShape(24.dp)
    val base = this
        .clip(shape)
        .background(Brush.linearGradient(theme.gradient))
        .drawBehind {
            when (theme) {
                SteamCardTheme.CLASSIC -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(theme.accent.copy(alpha = 0.14f), Color.Transparent),
                            center = Offset(size.width * 0.86f, size.height * 0.14f),
                            radius = size.width * 0.55f,
                        ),
                        center = Offset(size.width * 0.86f, size.height * 0.14f),
                        radius = size.width * 0.55f,
                    )
                    val sheenStroke = 1.dp.toPx()
                    drawLine(
                        color = Color.White.copy(alpha = 0.06f),
                        start = Offset(size.width * 0.15f, 0f),
                        end = Offset(size.width * 0.65f, size.height),
                        strokeWidth = sheenStroke,
                    )
                }
                SteamCardTheme.CYBER -> {
                    val step = 18.dp.toPx()
                    val gridColor = theme.accent.copy(alpha = 0.08f)
                    val stroke = 0.75.dp.toPx()
                    var x = step
                    while (x < size.width) {
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), stroke)
                        x += step
                    }
                    var y = step
                    while (y < size.height) {
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), stroke)
                        y += step
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(theme.accent.copy(alpha = 0.12f), Color.Transparent),
                            center = Offset(size.width * 0.18f, size.height * 0.2f),
                            radius = size.width * 0.45f,
                        ),
                        center = Offset(size.width * 0.18f, size.height * 0.2f),
                        radius = size.width * 0.45f,
                    )
                }
                SteamCardTheme.MIDNIGHT -> {
                    MidnightStarCoords.forEachIndexed { idx, (fx, fy, rDp) ->
                        val alpha = if (idx % 3 == 0) 0.34f else 0.18f
                        drawCircle(
                            color = theme.accent.copy(alpha = alpha),
                            radius = rDp.dp.toPx(),
                            center = Offset(size.width * fx, size.height * fy),
                        )
                    }
                }
            }
        }
    return if (showBorder) {
        base.border(
            width = 1.dp,
            brush = Brush.linearGradient(listOf(theme.borderStart, theme.borderEnd)),
            shape = shape,
        )
    } else {
        base
    }
}
