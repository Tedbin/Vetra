package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Pure frame-level OTP progress helper from millisecond remaining time.
 */
fun computeSmoothOtpProgress(
    remainingMillis: Long,
    periodSeconds: Int,
): Float {
    val safePeriodMillis = periodSeconds.coerceAtLeast(1) * 1_000L
    val clampedRemaining = remainingMillis.coerceIn(0L, safePeriodMillis)
    return (clampedRemaining.toFloat() / safePeriodMillis.toFloat()).coerceIn(0f, 1f)
}

/**
 * Pure sub-second interpolation helper for integer-second OTP snapshots so
 * progress depletes smoothly across frames instead of stepping once per second.
 */
fun computeInterpolatedSecondProgress(
    remainingSeconds: Int,
    periodSeconds: Int,
    elapsedInSecondMillis: Long,
): Float {
    val safePeriod = periodSeconds.coerceAtLeast(1)
    val clampedSeconds = remainingSeconds.coerceIn(0, safePeriod)
    val clampedElapsed = elapsedInSecondMillis.coerceIn(0L, 1_000L)
    val remainingMillis = (clampedSeconds * 1_000L - clampedElapsed).coerceAtLeast(0L)
    return computeSmoothOtpProgress(remainingMillis = remainingMillis, periodSeconds = safePeriod)
}

@Composable
private fun rememberSmoothOtpProgress(
    remainingSeconds: Int,
    periodSeconds: Int,
    remainingMillis: Long?,
    reducedMotion: Boolean,
): Float {
    val safePeriod = periodSeconds.coerceAtLeast(1)
    val clampedSeconds = remainingSeconds.coerceIn(0, safePeriod)
    val initialProgress = if (remainingMillis != null) {
        computeSmoothOtpProgress(remainingMillis, safePeriod)
    } else {
        computeInterpolatedSecondProgress(clampedSeconds, safePeriod, 0L)
    }
    var progress by remember { mutableFloatStateOf(initialProgress) }

    LaunchedEffect(clampedSeconds, safePeriod, remainingMillis, reducedMotion) {
        if (reducedMotion || (remainingMillis == null && clampedSeconds <= 0) || (remainingMillis != null && remainingMillis <= 0L)) {
            progress = initialProgress
            return@LaunchedEffect
        }
        val startFrameNanos = withFrameNanos { it }
        progress = initialProgress
        while (true) {
            val frameNanos = withFrameNanos { it }
            val elapsedMs = ((frameNanos - startFrameNanos) / 1_000_000L).coerceAtLeast(0L)
            val nextProgress = if (remainingMillis != null) {
                computeSmoothOtpProgress(
                    remainingMillis = (remainingMillis - elapsedMs).coerceAtLeast(0L),
                    periodSeconds = safePeriod,
                )
            } else {
                computeInterpolatedSecondProgress(
                    remainingSeconds = clampedSeconds,
                    periodSeconds = safePeriod,
                    elapsedInSecondMillis = elapsedMs.coerceAtMost(1_000L),
                )
            }
            progress = nextProgress
            if (remainingMillis == null && elapsedMs >= 1_000L) break
            if (remainingMillis != null && nextProgress <= 0f) break
        }
    }
    return progress
}

/**
 * Clockwise depleting circular countdown ring for TOTP / Steam Guard codes.
 * Uses frame-level `withFrameNanos` interpolation to eliminate whole-second jumps,
 * transitions to warning color in the final 5 seconds, and steps cleanly when
 * reduced-motion is enabled.
 */
@Composable
fun VetraOtpCountdownRing(
    remainingSeconds: Int,
    periodSeconds: Int,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    strokeWidth: Dp = 3.5.dp,
    showSecondsText: Boolean = true,
    remainingMillis: Long? = null,
) {
    val safePeriod = periodSeconds.coerceAtLeast(1)
    val clampedRemaining = remainingSeconds.coerceIn(0, safePeriod)
    val reducedMotion = LocalVetraVisualPolicy.current.isReducedMotionEnabled
    val smoothProgress = rememberSmoothOtpProgress(
        remainingSeconds = clampedRemaining,
        periodSeconds = safePeriod,
        remainingMillis = remainingMillis,
        reducedMotion = reducedMotion,
    )
    val isWarning = clampedRemaining <= 5
    val targetColor = if (isWarning) {
        LocalVetraExtendedColors.current.otpWarning
    } else {
        MaterialTheme.colorScheme.primary
    }
    val ringColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 200),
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
                sweepAngle = 360f * smoothProgress,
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
 * Uses frame-level `withFrameNanos` interpolation while preserving backward compatibility.
 */
@Composable
fun VetraOtpLinearProgress(
    remainingSeconds: Int,
    periodSeconds: Int,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp,
    remainingMillis: Long? = null,
) {
    val safePeriod = periodSeconds.coerceAtLeast(1)
    val clampedRemaining = remainingSeconds.coerceIn(0, safePeriod)
    val reducedMotion = LocalVetraVisualPolicy.current.isReducedMotionEnabled
    val smoothProgress = rememberSmoothOtpProgress(
        remainingSeconds = clampedRemaining,
        periodSeconds = safePeriod,
        remainingMillis = remainingMillis,
        reducedMotion = reducedMotion,
    )
    val isWarning = clampedRemaining <= 5
    val barColor by animateColorAsState(
        targetValue = if (isWarning) LocalVetraExtendedColors.current.otpWarning else MaterialTheme.colorScheme.primary,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 200),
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
                .fillMaxWidth(smoothProgress.coerceIn(0f, 1f))
                .height(height)
                .clip(shape)
                .background(barColor),
        )
    }
}

/**
 * Monica Pass M3E disconnected linear progress indicator (`height = 12.dp`, `height * 0.6f` stroke,
 * rounded caps, `8.dp` disconnected gap between filled elapsed track and remaining
 * `surfaceVariant@0.3f` track, `error` color when [isWarning] else `primary`).
 */
@Composable
fun MonicaM3eProgressIndicator(
    progress: Float,
    isWarning: Boolean,
    modifier: Modifier = Modifier,
) {
    val progressColor = if (isWarning) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
    val clampedProgress = progress.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(12.dp),
    ) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val strokeWidth = height * 0.6f
        val centerY = height / 2f
        val progressWidth = width * clampedProgress
        val gap = 8.dp.toPx()

        if (progressWidth > strokeWidth) {
            drawLine(
                color = progressColor,
                start = Offset(strokeWidth / 2f, centerY),
                end = Offset(progressWidth, centerY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }

        val trackStartX = progressWidth + gap
        if (trackStartX < width - strokeWidth / 2f) {
            drawLine(
                color = trackColor,
                start = Offset(trackStartX, centerY),
                end = Offset(width - strokeWidth / 2f, centerY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}
