package dev.tedbin.vetra

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassCard
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.VaultHealthReport
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.vault.WalletExpiryAlert
import dev.tedbin.vetra.feature.vault.WalletExpiryStatus
import dev.tedbin.vetra.feature.vault.collectExpiringWalletAlerts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Top-level Security Center tab powered by zero-plaintext Rust `auditVaultHealth`
 * and `listAllPasskeys`, featuring a spring-animated score ring, 2-column risk overview grid,
 * horizontal stacked password health distribution bar, and drill-down segmented cards.
 */
@Composable
internal fun SecurityCenterTabScreen(
    handle: VaultHandle,
    glassState: VetraGlassState,
    onOpenDedup: () -> Unit,
    onOpenPasskeyManager: () -> Unit,
    onOpenWalletCards: () -> Unit = {},
    onOpenSecureNotes: () -> Unit = {},
    onOpenEntry: (String) -> Unit,
) {
    val reducedMotion = isVetraReducedMotionEnabled
    val extendedColors = LocalVetraExtendedColors.current
    var report by remember(handle) { mutableStateOf<VaultHealthReport?>(null) }
    var passkeyCount by remember(handle) { mutableStateOf(0) }
    var entryMap by remember(handle) { mutableStateOf<Map<String, EntrySummary>>(emptyMap()) }
    var expandedMetricIndex by remember(handle) { mutableStateOf<Int?>(null) }
    var expiringWalletAlerts by remember(handle) { mutableStateOf<List<WalletExpiryAlert>>(emptyList()) }

    LaunchedEffect(handle) {
        if (handle.isLocked()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val nowSec = System.currentTimeMillis() / 1000L
            report = runCatching { handle.auditVaultHealth(nowSec) }.getOrNull()
            passkeyCount = runCatching { handle.listAllPasskeys().size }.getOrDefault(0)
            val allSummaries = runCatching { handle.listEntries(includeRecycleBin = false) }.getOrDefault(emptyList())
            entryMap = allSummaries.associateBy { it.uuid }
            val walletDetails = allSummaries
                .filter { it.kind == EntryKind.BankCard || it.kind == EntryKind.IdentityDoc }
                .mapNotNull { s -> runCatching { handle.getEntryDetail(s.uuid) }.getOrNull() }
            expiringWalletAlerts = collectExpiringWalletAlerts(walletDetails)
        }
    }

    val score = report?.score ?: 100
    val animatedScoreFraction by animateFloatAsState(
        targetValue = if (report != null) score.coerceIn(0, 100) / 100f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.78f, stiffness = 240f),
        label = "security_score_ring",
    )
    val ringColor = when {
        score >= 80 -> extendedColors.strengthStrong
        score >= 55 -> extendedColors.strengthFair
        else -> MaterialTheme.colorScheme.error
    }
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VetraSimpleGlassTopBar(
            glassState = glassState,
            title = stringResource(R.string.security_center_title),
        )

        VetraGlassCard(glassState = glassState, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(86.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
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
                            sweepAngle = 360f * animatedScoreFraction,
                            useCenter = false,
                            style = stroke,
                        )
                    }
                    Text(
                        text = "$score",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = ringColor,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.security_score_label),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    report?.let { r ->
                        Text(
                            text = stringResource(R.string.security_audited_logins, r.totalLoginEntries),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    VetraStatusPill(
                        text = stringResource(R.string.security_passkeys_count, passkeyCount),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        val r = report
        if (r != null) {
            val reusedUuids = remember(r) { r.reusedPasswordGroups.flatten().distinct() }
            val weakCount = r.weakPasswordUuids.size
            val reusedCount = reusedUuids.size
            val oldCount = r.oldPasswordUuids.size
            val no2faCount = r.missing2faUuids.size

            // 2-column risk overview stat grid
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SecurityStatTile(
                        label = stringResource(R.string.security_risk_weak),
                        count = weakCount,
                        accentColor = extendedColors.strengthWeak,
                        onClick = { if (weakCount > 0) expandedMetricIndex = 0 },
                        modifier = Modifier.weight(1f),
                    )
                    SecurityStatTile(
                        label = stringResource(R.string.security_risk_reused),
                        count = reusedCount,
                        accentColor = extendedColors.strengthFair,
                        onClick = { if (reusedCount > 0) expandedMetricIndex = 1 },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SecurityStatTile(
                        label = stringResource(R.string.security_risk_old),
                        count = oldCount,
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        onClick = { if (oldCount > 0) expandedMetricIndex = 2 },
                        modifier = Modifier.weight(1f),
                    )
                    SecurityStatTile(
                        label = stringResource(R.string.security_risk_no_2fa),
                        count = no2faCount,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onClick = { if (no2faCount > 0) expandedMetricIndex = 5 },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Horizontal stacked password strength distribution bar
            if (r.totalLoginEntries > 0) {
                val weakSet = r.weakPasswordUuids.toSet()
                val reusedOnly = reusedUuids.count { it !in weakSet }
                val oldOnly = r.oldPasswordUuids.count { it !in weakSet && it !in reusedUuids }
                val healthyCount = (r.totalLoginEntries - weakSet.size - reusedOnly - oldOnly).coerceAtLeast(0)
                PasswordDistributionCard(
                    healthyCount = healthyCount,
                    oldCount = oldOnly,
                    reusedCount = reusedOnly,
                    weakCount = weakSet.size,
                )
            }

            val metrics = listOf(
                R.string.security_metric_weak to r.weakPasswordUuids,
                R.string.security_metric_reused to reusedUuids,
                R.string.security_metric_old to r.oldPasswordUuids,
                R.string.security_metric_expiring to (r.expiredUuids + r.expiringSoonUuids).distinct(),
                R.string.security_metric_http to r.insecureHttpUuids,
                R.string.security_metric_no_2fa to r.missing2faUuids,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                metrics.forEachIndexed { idx, (labelRes, uuids) ->
                    val isExpanded = expandedMetricIndex == idx && uuids.isNotEmpty()
                    val hasIssues = uuids.isNotEmpty()
                    VetraSegmentedCard(
                        index = idx,
                        count = metrics.size,
                        onClick = if (hasIssues) {
                            { expandedMetricIndex = if (isExpanded) null else idx }
                        } else {
                            null
                        },
                        contentPadding = 14.dp,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VetraIconBadge(
                                icon = if (hasIssues) VetraActionIcons.Warning else VetraActionIcons.Check,
                                size = 36.dp,
                                iconSize = 18.dp,
                                containerColor = if (hasIssues) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                },
                                contentColor = if (hasIssues) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                            )
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            VetraStatusPill(
                                text = uuids.size.toString(),
                                containerColor = if (hasIssues) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                contentColor = if (hasIssues) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                            )
                        }
                        if (isExpanded) {
                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                uuids.take(20).forEach { uuid ->
                                    val summary = entryMap[uuid]
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenEntry(uuid) }
                                            .padding(horizontal = 6.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = summary?.let {
                                                if (it.subtitle.isNotBlank()) "${it.title} · ${it.subtitle}" else it.title
                                            } ?: uuid.take(8),
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            imageVector = VetraIcons.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (expiringWalletAlerts.isNotEmpty()) {
            VetraGlassCard(glassState = glassState, modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.security_wallet_expiry_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    expiringWalletAlerts.take(6).forEach { alert ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenEntry(alert.entryUuid) }.padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = alert.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            val badgeText = if (alert.expiryInfo.status == WalletExpiryStatus.EXPIRED) {
                                stringResource(R.string.security_wallet_expiry_expired)
                            } else {
                                stringResource(R.string.security_wallet_expiry_days_left, alert.expiryInfo.daysRemaining.coerceAtLeast(0L))
                            }
                            VetraStatusPill(
                                text = badgeText,
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onOpenWalletCards, modifier = Modifier.weight(1f)) {
                Icon(VetraActionIcons.CreditCard, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(R.string.security_action_wallet_cards))
            }
            OutlinedButton(onClick = onOpenSecureNotes, modifier = Modifier.weight(1f)) {
                Icon(VetraActionIcons.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(R.string.security_action_secure_notes))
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
                Icon(VetraActionIcons.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(R.string.security_action_dedup))
            }
            OutlinedButton(
                onClick = onOpenPasskeyManager,
                modifier = Modifier.weight(1f),
            ) {
                Icon(VetraIcons.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(R.string.security_action_passkeys))
            }
        }

        Spacer(modifier = Modifier.navigationBarsPadding().height(104.dp))
    }
}

