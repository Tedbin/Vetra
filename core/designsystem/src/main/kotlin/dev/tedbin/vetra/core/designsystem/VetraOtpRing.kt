package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Clockwise depleting circular countdown ring for TOTP / Steam Guard codes.
 * Transitions to warning color in the final 5 seconds and steps cleanly without
 * continuous interpolation when reduced-motion is enabled.
 */
@Composable
fun VetraOtpCountdownRing(
    remainingSeconds: Int,
    periodSeconds: Int,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    strokeWidth: Dp = 3.5.dp,
    showSecondsText: Boolean = true,
) {
    val safePeriod = periodSeconds.coerceAtLeast(1)
    val clampedRemaining = remainingSeconds.coerceIn(0, safePeriod)
    val rawProgress = clampedRemaining.toFloat() / safePeriod.toFloat()
    val reducedMotion = LocalVetraVisualPolicy.current.isReducedMotionEnabled

    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 280),
        label = "otp_ring_progress",
    )
    val isWarning = clampedRemaining <= 5
    val targetColor = if (isWarning) {
        LocalVetraExtendedColors.current.otpWarning
    } else {
        MaterialTheme.colorScheme.primary
    }
    val ringColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 250),
        label = "otp_ring_color",
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke,
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * animatedProgress,
                useCenter = false,
                style = stroke,
            )
        }
        if (showSecondsText) {
            Text(
                text = clampedRemaining.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = ringColor,
            )
        }
    }
}

/**
 * Compact inline horizontal progress bar for TOTP items in lists & Authenticator cards.
 */
@Composable
fun VetraOtpLinearProgress(
    remainingSeconds: Int,
    periodSeconds: Int,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp,
) {
    val safePeriod = periodSeconds.coerceAtLeast(1)
    val clampedRemaining = remainingSeconds.coerceIn(0, safePeriod)
    val rawProgress = clampedRemaining.toFloat() / safePeriod.toFloat()
    val reducedMotion = LocalVetraVisualPolicy.current.isReducedMotionEnabled

    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 280),
        label = "otp_bar_progress",
    )
    val isWarning = clampedRemaining <= 5
    val barColor by animateColorAsState(
        targetValue = if (isWarning) LocalVetraExtendedColors.current.otpWarning else MaterialTheme.colorScheme.primary,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 250),
        label = "otp_bar_color",
    )
    val shape = RoundedCornerShape(height)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                .height(height)
                .clip(shape)
                .background(barColor),
        )
    }
}
