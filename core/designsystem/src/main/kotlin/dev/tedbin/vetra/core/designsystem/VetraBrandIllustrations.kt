package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Plan 1 "Crystalline Vault" geometric faceted hexagonal crystal shield emblem drawn purely
 * on Compose [Canvas]. Adapts automatically to light/dark surfaces and active primary color.
 */
@Composable
fun VetraCrystalShieldEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentDescription: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val ridgeHighlight = if (isDark) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.80f)
    val deepFacet = primaryColor.copy(alpha = if (isDark) 0.55f else 0.88f)
    val midFacet = primaryColor.copy(alpha = if (isDark) 0.32f else 0.62f)
    val crownFacet = containerColor.copy(alpha = if (isDark) 0.72f else 0.92f)
    val coreColor = if (isDark) scheme.onPrimaryContainer else scheme.onPrimary

    val semanticsModifier = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }

    Canvas(modifier = semanticsModifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.50f
        val top = Offset(cx, h * 0.06f)
        val topLeft = Offset(w * 0.14f, h * 0.24f)
        val topRight = Offset(w * 0.86f, h * 0.24f)
        val midLeft = Offset(w * 0.18f, h * 0.64f)
        val midRight = Offset(w * 0.82f, h * 0.64f)
        val bottom = Offset(cx, h * 0.94f)
        val center = Offset(cx, h * 0.46f)

        val leftFacet = Path().apply {
            moveTo(top.x, top.y)
            lineTo(topLeft.x, topLeft.y)
            lineTo(midLeft.x, midLeft.y)
            lineTo(bottom.x, bottom.y)
            lineTo(center.x, center.y)
            close()
        }
        val rightFacet = Path().apply {
            moveTo(top.x, top.y)
            lineTo(topRight.x, topRight.y)
            lineTo(midRight.x, midRight.y)
            lineTo(bottom.x, bottom.y)
            lineTo(center.x, center.y)
            close()
        }
        val topCrown = Path().apply {
            moveTo(top.x, top.y)
            lineTo(topLeft.x, topLeft.y)
            lineTo(center.x, center.y)
            lineTo(topRight.x, topRight.y)
            close()
        }
        val outline = Path().apply {
            moveTo(top.x, top.y)
            lineTo(topRight.x, topRight.y)
            lineTo(midRight.x, midRight.y)
            lineTo(bottom.x, bottom.y)
            lineTo(midLeft.x, midLeft.y)
            lineTo(topLeft.x, topLeft.y)
            close()
        }

        drawPath(leftFacet, brush = Brush.verticalGradient(listOf(midFacet, deepFacet)))
        drawPath(rightFacet, color = deepFacet)
        drawPath(topCrown, color = crownFacet)
        drawLine(ridgeHighlight, top, bottom, strokeWidth = 1.dp.toPx())
        drawLine(ridgeHighlight.copy(alpha = 0.5f), topLeft, center, strokeWidth = 0.8.dp.toPx())
        drawLine(ridgeHighlight.copy(alpha = 0.35f), topRight, center, strokeWidth = 0.8.dp.toPx())
        drawPath(
            path = outline,
            color = primaryColor,
            style = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round),
        )
        // Central crystal diamond core
        val core = Path().apply {
            moveTo(cx, h * 0.36f)
            lineTo(cx + w * 0.09f, h * 0.48f)
            lineTo(cx, h * 0.62f)
            lineTo(cx - w * 0.09f, h * 0.48f)
            close()
        }
        drawPath(core, color = coreColor.copy(alpha = 0.92f))
    }
}

/**
 * Unified empty-state illustration subjects rendered with `1.5dp` monochrome geometry
 * plus a single primary-colored crystal accent.
 */
enum class VetraEmptyIllustrationKind {
    EMPTY_VAULT,
    NO_SEARCH_RESULTS,
    EMPTY_RECYCLE_BIN,
    EMPTY_WALLET,
    EMPTY_NOTES,
    EMPTY_AUTHENTICATOR,
}

/**
 * Pure-vector empty-state illustration (`1.5dp` monochrome wireframe + 1 primary crystal
 * highlight accent) adapting automatically to light, dark, OLED, and dynamic color schemes.
 */
@Composable
fun VetraEmptyIllustration(
    kind: VetraEmptyIllustrationKind,
    modifier: Modifier = Modifier,
    size: Dp = 88.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val lineColor = scheme.onSurfaceVariant.copy(alpha = 0.58f)
    val accent = scheme.primary
    val accentFill = scheme.primaryContainer.copy(alpha = 0.65f)

    Canvas(modifier = modifier.size(size)) {
        val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = this.size.width
        val h = this.size.height
        when (kind) {
            VetraEmptyIllustrationKind.EMPTY_VAULT -> {
                drawRoundRect(
                    color = lineColor,
                    topLeft = Offset(w * 0.16f, h * 0.16f),
                    size = Size(w * 0.68f, h * 0.68f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke,
                )
                drawCircle(lineColor, radius = w * 0.16f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
                drawCrystalSpark(Offset(w * 0.50f, h * 0.50f), w * 0.09f, accent, accentFill)
            }
            VetraEmptyIllustrationKind.NO_SEARCH_RESULTS -> {
                drawCircle(lineColor, radius = w * 0.24f, center = Offset(w * 0.44f, h * 0.44f), style = stroke)
                drawLine(lineColor, Offset(w * 0.62f, h * 0.62f), Offset(w * 0.82f, h * 0.82f), stroke.width, StrokeCap.Round)
                drawCrystalSpark(Offset(w * 0.44f, h * 0.44f), w * 0.08f, accent, accentFill)
            }
            VetraEmptyIllustrationKind.EMPTY_RECYCLE_BIN -> {
                drawLine(lineColor, Offset(w * 0.22f, h * 0.26f), Offset(w * 0.78f, h * 0.26f), stroke.width, StrokeCap.Round)
                drawRoundRect(
                    color = lineColor,
                    topLeft = Offset(w * 0.28f, h * 0.26f),
                    size = Size(w * 0.44f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke,
                )
                drawLine(lineColor, Offset(w * 0.42f, h * 0.38f), Offset(w * 0.42f, h * 0.70f), stroke.width, StrokeCap.Round)
                drawLine(lineColor, Offset(w * 0.58f, h * 0.38f), Offset(w * 0.58f, h * 0.70f), stroke.width, StrokeCap.Round)
                drawCrystalSpark(Offset(w * 0.50f, h * 0.16f), w * 0.07f, accent, accentFill)
            }
            VetraEmptyIllustrationKind.EMPTY_WALLET -> {
                drawRoundRect(
                    color = lineColor,
                    topLeft = Offset(w * 0.14f, h * 0.26f),
                    size = Size(w * 0.72f, h * 0.48f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                    style = stroke,
                )
                drawLine(lineColor, Offset(w * 0.14f, h * 0.42f), Offset(w * 0.86f, h * 0.42f), stroke.width)
                drawCrystalSpark(Offset(w * 0.72f, h * 0.58f), w * 0.08f, accent, accentFill)
            }
            VetraEmptyIllustrationKind.EMPTY_NOTES -> {
                drawRoundRect(
                    color = lineColor,
                    topLeft = Offset(w * 0.22f, h * 0.14f),
                    size = Size(w * 0.56f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke,
                )
                drawLine(lineColor, Offset(w * 0.34f, h * 0.34f), Offset(w * 0.66f, h * 0.34f), stroke.width, StrokeCap.Round)
                drawLine(lineColor, Offset(w * 0.34f, h * 0.48f), Offset(w * 0.60f, h * 0.48f), stroke.width, StrokeCap.Round)
                drawCrystalSpark(Offset(w * 0.64f, h * 0.68f), w * 0.08f, accent, accentFill)
            }
            VetraEmptyIllustrationKind.EMPTY_AUTHENTICATOR -> {
                drawCircle(lineColor, radius = w * 0.32f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
                drawLine(lineColor, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.50f, h * 0.30f), stroke.width, StrokeCap.Round)
                drawLine(lineColor, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.64f, h * 0.56f), stroke.width, StrokeCap.Round)
                drawCrystalSpark(Offset(w * 0.50f, h * 0.50f), w * 0.07f, accent, accentFill)
            }
        }
    }
}

/**
 * Hardware security key transport mode for [VetraHardwareKeyGuideVector].
 */
enum class VetraHardwareKeyTransport {
    NFC,
    USB_C,
    BOTH,
}

/**
 * Lightweight pure-vector NFC / USB-C hardware security key interaction guide (`1.5dp`
 * monochrome wireframe + 1 primary crystal touch-sensor highlight), honoring reduced-motion.
 */
@Composable
fun VetraHardwareKeyGuideVector(
    transport: VetraHardwareKeyTransport = VetraHardwareKeyTransport.BOTH,
    modifier: Modifier = Modifier,
    width: Dp = 148.dp,
    height: Dp = 112.dp,
    animatePulse: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = isVetraReducedMotionEnabled
    val pulseAlpha = if (animatePulse && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "vetra_hw_key_pulse")
        val value by transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "vetra_hw_key_pulse_alpha",
        )
        value
    } else {
        0.55f
    }

    val lineColor = scheme.onSurfaceVariant.copy(alpha = 0.62f)
    val accent = scheme.primary
    val accentFill = scheme.primaryContainer.copy(alpha = 0.72f)

    Canvas(modifier = modifier.size(width = width, height = height)) {
        val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = this.size.width
        val h = this.size.height

        // Left: phone outline
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(w * 0.10f, h * 0.14f),
            size = Size(w * 0.30f, h * 0.72f),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = stroke,
        )
        drawLine(lineColor, Offset(w * 0.21f, h * 0.22f), Offset(w * 0.29f, h * 0.22f), stroke.width, StrokeCap.Round)

        // Right: hardware security key silhouette
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(w * 0.62f, h * 0.28f),
            size = Size(w * 0.28f, h * 0.44f),
            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
            style = stroke,
        )
        // USB-C connector neck
        if (transport == VetraHardwareKeyTransport.USB_C || transport == VetraHardwareKeyTransport.BOTH) {
            drawRoundRect(
                color = lineColor,
                topLeft = Offset(w * 0.52f, h * 0.41f),
                size = Size(w * 0.10f, h * 0.18f),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                style = stroke,
            )
        }
        // NFC wave arcs between phone and key
        if (transport == VetraHardwareKeyTransport.NFC || transport == VetraHardwareKeyTransport.BOTH) {
            val arcCenter = Offset(w * 0.46f, h * 0.34f)
            drawArc(
                color = accent.copy(alpha = pulseAlpha),
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(arcCenter.x - 10.dp.toPx(), arcCenter.y - 10.dp.toPx()),
                size = Size(20.dp.toPx(), 20.dp.toPx()),
                style = stroke,
            )
            drawArc(
                color = accent.copy(alpha = pulseAlpha * 0.65f),
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(arcCenter.x - 16.dp.toPx(), arcCenter.y - 16.dp.toPx()),
                size = Size(32.dp.toPx(), 32.dp.toPx()),
                style = stroke,
            )
        }
        // Single primary crystal highlight on key touch-sensor
        drawCrystalSpark(Offset(w * 0.76f, h * 0.50f), w * 0.065f, accent, accentFill)
    }
}

private fun DrawScope.drawCrystalSpark(
    center: Offset,
    radius: Float,
    strokeColor: Color,
    fillColor: Color,
) {
    val diamond = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius * 0.82f, center.y)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - radius * 0.82f, center.y)
        close()
    }
    drawPath(diamond, color = fillColor)
    drawPath(
        path = diamond,
        color = strokeColor,
        style = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round),
    )
}
