package dev.tedbin.vetra

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import java.util.Locale

/**
 * Semi-circular 4-segment health gauge with center tabular score (`tnum, zero`),
 * audited login summary, passkey pill, and 4-tier legend.
 *
 * UI Design Spec §3.3 invariant:
 * Before the async audit finishes ([isLoading] == true or [score] == null / [totalAudited] == null),
 * NEVER display a fake `100` score—render an explicit scanning/loading gauge state instead.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SecurityHealthGaugeCard(
    score: Int?,
    totalAudited: Int?,
    passkeyCount: Int,
    strongCount: Int,
    goodCount: Int,
    fairCount: Int,
    weakCount: Int,
    isLoading: Boolean = (score == null || totalAudited == null),
    modifier: Modifier = Modifier,
) {
    val reducedMotion = isVetraReducedMotionEnabled
    val extended = LocalVetraExtendedColors.current
    val scheme = MaterialTheme.colorScheme
    val auditReady = !isLoading && score != null && totalAudited != null
    val sweepProgress by animateFloatAsState(
        targetValue = if (auditReady) 1f else 0f,
        animationSpec = VetraMotionTokens.containerMorphSpring(reducedMotion = reducedMotion),
        label = "security_semi_gauge_progress",
    )
    val scoreColor = when {
        score == null -> scheme.onSurfaceVariant
        score >= 80 -> extended.strengthStrong
        score >= 55 -> extended.strengthFair
        else -> extended.strengthWeak
    }
    val segments = listOf(
        Triple(stringResource(R.string.security_dist_strong), strongCount, extended.strengthStrong),
        Triple(stringResource(R.string.security_dist_old), goodCount, extended.strengthGood),
        Triple(stringResource(R.string.security_dist_reused), fairCount, extended.strengthFair),
        Triple(stringResource(R.string.security_dist_weak), weakCount, extended.strengthWeak),
    )
    val trackColor = scheme.surfaceContainerHighest
    val scanningLabel = if (Locale.getDefault().language.equals("zh", ignoreCase = true)) {
        "正在扫描密码库…"
    } else {
        "Scanning vault…"
    }

    VetraConnectedCard(
        index = 0,
        count = 1,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Canvas(
                    modifier = Modifier
                        .size(width = 224.dp, height = 116.dp)
                        .align(Alignment.TopCenter),
                ) {
                    val strokePx = 12.dp.toPx()
                    val diameter = minOf(size.width - strokePx, (size.height - strokePx * 0.5f) * 2f)
                    val topLeft = Offset((size.width - diameter) * 0.5f, strokePx * 0.5f)
                    val arcSize = Size(diameter, diameter)
                    val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Round)

                    drawArc(
                        color = trackColor,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = strokeStyle,
                    )

                    if (auditReady && sweepProgress > 0f) {
                        val nonZero = segments.filter { it.second > 0 }
                        if (nonZero.isEmpty()) {
                            drawArc(
                                color = extended.strengthStrong,
                                startAngle = 180f,
                                sweepAngle = 180f * sweepProgress,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = strokeStyle,
                            )
                        } else {
                            val total = nonZero.sumOf { it.second }.toFloat().coerceAtLeast(1f)
                            val gapDeg = if (nonZero.size > 1) 4f else 0f
                            val availableDeg = (180f - gapDeg * (nonZero.size - 1)).coerceAtLeast(10f)
                            var cursor = 180f
                            nonZero.forEach { (_, count, color) ->
                                val segSweep = (count / total) * availableDeg * sweepProgress
                                if (segSweep > 0.5f) {
                                    drawArc(
                                        color = color,
                                        startAngle = cursor,
                                        sweepAngle = segSweep,
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = strokeStyle,
                                    )
                                }
                                cursor += (count / total) * availableDeg + gapDeg
                            }
                        }
                    }
                }

                if (!auditReady) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(30.dp),
                            strokeWidth = 3.dp,
                            color = scheme.primary,
                            trackColor = scheme.surfaceContainerHighest,
                        )
                        Text(
                            text = scanningLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = score.toString(),
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontSize = 36.sp,
                                lineHeight = 40.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum, zero",
                            ),
                            color = scoreColor,
                        )
                        Text(
                            text = stringResource(R.string.security_score_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (auditReady && totalAudited != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.security_audited_logins, totalAudited),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    VetraStatusPill(
                        text = stringResource(R.string.security_passkeys_count, passkeyCount),
                        containerColor = scheme.primaryContainer,
                        contentColor = scheme.onPrimaryContainer,
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    segments.forEach { (label, count, color) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(modifier = Modifier.size(8.dp).background(color, CircleShape))
                            Text(
                                text = "$label $count",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum, zero",
                                ),
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
