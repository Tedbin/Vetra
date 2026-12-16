package dev.tedbin.vetra.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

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
 * Monica Pass M3E wavy disconnected progress indicator (`height = 12.dp`, wavy filled segment with
 * `height * 0.5f` stroke and `35.dp` wavelength, `8.dp` disconnected gap, straight remaining
 * `surfaceVariant@0.5f` track, `error` color when [isWarning] else `primary`), honoring reduced
 * motion for static phase rendering.
 */
@Composable
fun MonicaM3eProgressIndicator(
    progress: Float,
    isWarning: Boolean,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = isVetraReducedMotionEnabled
    val clampedProgress = progress.coerceIn(0f, 1f)
    val animatedProgress = if (reducedMotion) {
        clampedProgress
    } else {
        val animated by animateFloatAsState(
            targetValue = clampedProgress,
            animationSpec = tween(durationMillis = 50, easing = FastOutSlowInEasing),
            label = "monica_m3e_wave_progress",
        )
        animated
    }
    val wavePhase = if (reducedMotion) {
        0f
    } else {
        val waveTransition = rememberInfiniteTransition(label = "monica_m3e_wave_animation")
        val phase by waveTransition.animateFloat(
            initialValue = 0f,
            targetValue = 2f * PI.toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "monica_m3e_wave_phase",
        )
        phase
    }
    val progressColor = if (isWarning) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(12.dp),
    ) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val strokeWidth = height * 0.5f
        val centerY = height / 2f
        val amplitude = height * 0.25f
        val wavelength = 35.dp.toPx()
        if (wavelength <= 0f) return@Canvas

        val progressWidth = width * animatedProgress
        val gap = 8.dp.toPx()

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

        if (progressWidth > strokeWidth) {
            val startX = strokeWidth / 2f
            val progressPath = Path().apply {
                var x = startX
                val startPhase = (x / wavelength) * 2f * PI.toFloat() + wavePhase
                moveTo(x, centerY + amplitude * sin(startPhase))
                while (x <= progressWidth) {
                    val phase = (x / wavelength) * 2f * PI.toFloat() + wavePhase
                    lineTo(x, centerY + amplitude * sin(phase))
                    x += 2f
                }
            }
            drawPath(
                path = progressPath,
                color = progressColor,
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                ),
            )
        }
    }
}
