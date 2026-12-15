package dev.tedbin.vetra

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import java.util.Locale

/**
 * Monica Pass `SecurityOverviewHeader` 1:1 port:
 * - `Card(RoundedCornerShape(20.dp), surfaceVariant@0.22f)`, `padding = 20.dp`
 * - M3E `LoadingIndicator` (`120.dp` box, `112.dp` indicator, `72.dp` auto-sized score)
 * - Rating label (Good / Fair / Needs Attention) + `"/100"` + audited count + passkey pill
 * - Never flashes a fake `100` score while [isLoading] is true.
 */
@Composable
internal fun SecurityHealthGaugeCard(
    score: Int?,
    totalAudited: Int?,
    passkeyCount: Int,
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
        else -> scheme.error
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = scheme.surfaceVariant.copy(alpha = 0.22f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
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
    }
}

/**
 * Monica Pass `SecurityStrengthDistributionCard` 1:1 port:
 * - `Card(RoundedCornerShape(22.dp), surfaceVariant@0.18f)`, `16.dp` padding, `spacedBy(14.dp)`
 * - Segmented horizontal `18.dp` rounded bar (`spacedBy(5.dp)`, min weight `0.08f`)
 * - 2×2 `StrengthStatistic` count grid
 */
@Composable
internal fun SecurityStrengthDistributionCard(
    weakCount: Int,
    reusedCount: Int,
    oldCount: Int,
    strongCount: Int,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = LocalVetraExtendedColors.current
    val total = weakCount + reusedCount + oldCount + strongCount
    val segments = listOf(
        Triple(stringResource(R.string.security_dist_weak), weakCount, scheme.error),
        Triple(stringResource(R.string.security_dist_reused), reusedCount, extended.strengthFair),
        Triple(stringResource(R.string.security_dist_old), oldCount, scheme.tertiary),
        Triple(stringResource(R.string.security_dist_strong), strongCount, extended.strengthStrong),
    )

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = scheme.surfaceVariant.copy(alpha = 0.18f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.security_distribution_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (total > 0) {
                    segments.forEach { (_, count, color) ->
                        if (count > 0) {
                            val rawWeight = count / total.toFloat()
                            val weight = if (rawWeight < 0.08f) 0.08f else rawWeight
                            Box(
                                modifier = Modifier
                                    .weight(weight)
                                    .fillMaxSize()
                                    .background(
                                        color = color.copy(alpha = 0.72f),
                                        shape = RoundedCornerShape(6.dp),
                                    ),
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                color = scheme.surfaceVariant.copy(alpha = 0.3f),
                                shape = RoundedCornerShape(6.dp),
                            ),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    StrengthStatistic(
                        label = segments[0].first,
                        count = segments[0].second,
                        color = segments[0].third,
                        modifier = Modifier.weight(1f),
                    )
                    StrengthStatistic(
                        label = segments[1].first,
                        count = segments[1].second,
                        color = segments[1].third,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    StrengthStatistic(
                        label = segments[2].first,
                        count = segments[2].second,
                        color = segments[2].third,
                        modifier = Modifier.weight(1f),
                    )
                    StrengthStatistic(
                        label = segments[3].first,
                        count = segments[3].second,
                        color = segments[3].third,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun StrengthStatistic(
    label: String,
    count: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleMedium.copy(
                fontFeatureSettings = "tnum, zero",
            ),
            color = color,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
    val scanningLabel = stringResource(R.string.security_scanning_vault)
    val ratingLabel = if (isAnalyzing || score == null) {
        scanningLabel
    } else {
        stringResource(
            when {
                score >= 80 -> R.string.security_score_good
                score >= 55 -> R.string.security_score_fair
                else -> R.string.security_score_needs_attention
            },
        )
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = ratingLabel,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (!isAnalyzing && score != null) {
            Text(
                text = stringResource(R.string.security_score_out_of_100),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
            )
        }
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
