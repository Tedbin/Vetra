package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Custom two-tone Steam Guard shield vector illustration for P09 empty state.
 * Renders a crisp monochrome + primary-accent shield housing a stylized linkage emblem.
 */
@Composable
internal fun SteamEmptyShieldIllustration(
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val haloColor = scheme.primaryContainer.copy(alpha = 0.42f)
    val shieldFill = scheme.surfaceContainerHigh
    val shieldAccentFill = scheme.primary.copy(alpha = 0.14f)
    val shieldStroke = scheme.primary
    val emblemColor = scheme.primary
    val secondaryAccent = scheme.tertiary

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f

        // Soft circular ambient halo
        drawCircle(
            color = haloColor,
            radius = w * 0.44f,
            center = Offset(cx, cy),
        )

        // Outer shield silhouette
        val shieldPath = Path().apply {
            moveTo(cx, h * 0.14f)
            lineTo(w * 0.78f, h * 0.25f)
            cubicTo(
                w * 0.78f, h * 0.54f,
                w * 0.67f, h * 0.74f,
                cx, h * 0.86f,
            )
            cubicTo(
                w * 0.33f, h * 0.74f,
                w * 0.22f, h * 0.54f,
                w * 0.22f, h * 0.25f,
            )
            close()
        }
        drawPath(path = shieldPath, color = shieldFill)

        // Right-half two-tone facet inside shield
        val rightFacetPath = Path().apply {
            moveTo(cx, h * 0.14f)
            lineTo(w * 0.78f, h * 0.25f)
            cubicTo(
                w * 0.78f, h * 0.54f,
                w * 0.67f, h * 0.74f,
                cx, h * 0.86f,
            )
            close()
        }
        drawPath(path = rightFacetPath, color = shieldAccentFill)

        drawPath(
            path = shieldPath,
            color = shieldStroke,
            style = Stroke(
                width = w * 0.036f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )

        // Stylized Steam linkage motif (two connected rotary nodes + diagonal arm)
        val upperNode = Offset(w * 0.57f, h * 0.43f)
        val lowerNode = Offset(w * 0.43f, h * 0.59f)
        val anchorPoint = Offset(w * 0.31f, h * 0.54f)

        drawLine(
            color = emblemColor,
            start = lowerNode,
            end = upperNode,
            strokeWidth = w * 0.048f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = secondaryAccent,
            start = anchorPoint,
            end = lowerNode,
            strokeWidth = w * 0.036f,
            cap = StrokeCap.Round,
        )

        // Upper rotary ring
        drawCircle(
            color = shieldFill,
            radius = w * 0.095f,
            center = upperNode,
        )
        drawCircle(
            color = emblemColor,
            radius = w * 0.095f,
            center = upperNode,
            style = Stroke(width = w * 0.034f),
        )
        drawCircle(
            color = emblemColor,
            radius = w * 0.032f,
            center = upperNode,
        )

        // Lower joint ring
        drawCircle(
            color = shieldFill,
            radius = w * 0.066f,
            center = lowerNode,
        )
        drawCircle(
            color = secondaryAccent,
            radius = w * 0.066f,
            center = lowerNode,
            style = Stroke(width = w * 0.03f),
        )
    }
}
