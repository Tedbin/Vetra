package dev.tedbin.vetra

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraGlassCard
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.VaultHealthReport
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Top-level Security Center tab powered by zero-plaintext Rust `auditVaultHealth`
 * and `listAllPasskeys`, with interactive score ring, drill-down issue cards,
 * lossless dedup entry, and Passkey Manager navigation.
 */
@Composable
internal fun SecurityCenterTabScreen(
    handle: VaultHandle,
    glassState: VetraGlassState,
    onOpenDedup: () -> Unit,
    onOpenPasskeyManager: () -> Unit,
    onOpenEntry: (String) -> Unit,
) {
    var report by remember(handle) { mutableStateOf<VaultHealthReport?>(null) }
    var passkeyCount by remember(handle) { mutableStateOf(0) }
    var entryMap by remember(handle) { mutableStateOf<Map<String, EntrySummary>>(emptyMap()) }
    var expandedMetricIndex by remember(handle) { mutableStateOf<Int?>(null) }

    LaunchedEffect(handle) {
        if (handle.isLocked()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val nowSec = System.currentTimeMillis() / 1000L
            report = runCatching { handle.auditVaultHealth(nowSec) }.getOrNull()
            passkeyCount = runCatching { handle.listAllPasskeys().size }.getOrDefault(0)
            entryMap = runCatching {
                handle.listEntries(includeRecycleBin = false).associateBy { it.uuid }
            }.getOrDefault(emptyMap())
        }
    }

    val score = report?.score ?: 100
    val ringColor = when {
        score >= 80 -> MaterialTheme.colorScheme.primary
        score >= 55 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.security_center_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )

        VetraGlassCard(glassState = glassState, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(76.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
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
                            sweepAngle = 360f * (score.coerceIn(0, 100) / 100f),
                            useCenter = false,
                            style = stroke,
                        )
                    }
                    Text(
                        text = "$score",
                        style = MaterialTheme.typography.titleLarge,
                        color = ringColor,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.security_score_label),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.security_passkeys_count, passkeyCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    report?.let { r ->
                        Text(
                            text = stringResource(R.string.security_audited_logins, r.totalLoginEntries),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        val r = report
        if (r != null) {
            val metrics = listOf(
                R.string.security_metric_weak to r.weakPasswordUuids,
                R.string.security_metric_reused to r.reusedPasswordGroups.flatten().distinct(),
                R.string.security_metric_old to r.oldPasswordUuids,
                R.string.security_metric_expiring to (r.expiredUuids + r.expiringSoonUuids).distinct(),
                R.string.security_metric_http to r.insecureHttpUuids,
                R.string.security_metric_no_2fa to r.missing2faUuids,
            )
            metrics.forEachIndexed { idx, (labelRes, uuids) ->
                val isExpanded = expandedMetricIndex == idx && uuids.isNotEmpty()
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = uuids.isNotEmpty()) {
                            expandedMetricIndex = if (isExpanded) null else idx
                        },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(text = stringResource(labelRes), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = uuids.size.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (uuids.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (isExpanded) {
                            HorizontalDivider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                uuids.take(20).forEach { uuid ->
                                    val summary = entryMap[uuid]
                                    OutlinedButton(
                                        onClick = { onOpenEntry(uuid) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = summary?.let {
                                                if (it.subtitle.isNotBlank()) "${it.title} · ${it.subtitle}" else it.title
                                            } ?: uuid.take(8),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onOpenDedup,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.security_action_dedup))
            }
            OutlinedButton(
                onClick = onOpenPasskeyManager,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.security_action_passkeys))
            }
        }

        Spacer(modifier = Modifier.height(84.dp))
    }
}
