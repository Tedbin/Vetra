package dev.tedbin.vetra

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import java.util.Locale

/**
 * Monica-aligned M3E [LoadingIndicator] health gauge card with responsive [BoxWithConstraints]
 * layout, luminance-aware center score contrast, audited login summary, passkey pill, and
 * 4-tier distribution legend.
 *
 * UI Design Spec §3.3 invariant:
 * Before the async audit finishes ([isLoading] == true or [score] == null / [totalAudited] == null),
 * NEVER display a fake `100` score—render an indeterminate [LoadingIndicator] with `"…"`.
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
    val extended = LocalVetraExtendedColors.current
    val scheme = MaterialTheme.colorScheme
    val auditReady = !isLoading && score != null && totalAudited != null
    val scoreColor = when {
        !auditReady || score == null -> scheme.primary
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

    VetraConnectedCard(
        index = 0,
        count = 1,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackVertically = maxWidth < 280.dp || LocalDensity.current.fontScale >= 1.5f
                if (stackVertically) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SecurityScoreIndicator(
                            score = score,
                            isAnalyzing = !auditReady,
                            scoreColor = scoreColor,
                        )
                        SecurityOverviewSummary(
                            score = score,
                            totalAudited = totalAudited,
                            passkeyCount = passkeyCount,
                            isAnalyzing = !auditReady,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        SecurityScoreIndicator(
                            score = score,
                            isAnalyzing = !auditReady,
                            scoreColor = scoreColor,
                        )
                        SecurityOverviewSummary(
                            score = score,
                            totalAudited = totalAudited,
                            passkeyCount = passkeyCount,
                            isAnalyzing = !auditReady,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (auditReady) {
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SecurityScoreIndicator(
    score: Int?,
    isAnalyzing: Boolean,
    scoreColor: Color,
) {
    val indicatorColor = if (isAnalyzing) MaterialTheme.colorScheme.primary else scoreColor
    val labelColor = if (indicatorColor.luminance() > 0.179f) Color.Black else Color.White
    val description = stringResource(R.string.security_score_label)

    Box(
        modifier = Modifier
            .size(120.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                if (isAnalyzing) progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isAnalyzing) {
            LoadingIndicator(
                modifier = Modifier.size(112.dp).clearAndSetSemantics {},
                color = indicatorColor,
            )
        } else {
            LoadingIndicator(
                progress = { 0f },
                modifier = Modifier.size(112.dp).clearAndSetSemantics {},
                color = indicatorColor,
                polygons = LoadingIndicatorDefaults.IndeterminateIndicatorPolygons,
            )
        }
        Text(
            text = if (isAnalyzing || score == null) "…" else score.coerceIn(0, 100).toString(),
            modifier = Modifier.width(72.dp),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontFeatureSettings = "tnum, zero",
            ),
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 24.sp),
            fontWeight = FontWeight.Bold,
            color = labelColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SecurityOverviewSummary(
    score: Int?,
    totalAudited: Int?,
    passkeyCount: Int,
    isAnalyzing: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val scanningLabel = if (Locale.getDefault().language.equals("zh", ignoreCase = true)) {
        "正在扫描密码库…"
    } else {
        "Scanning vault…"
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = if (isAnalyzing || score == null) scanningLabel else stringResource(R.string.security_score_label),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (!isAnalyzing && totalAudited != null) {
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
    }
}
