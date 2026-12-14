package dev.tedbin.vetra

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.VaultHealthReport
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.vault.WalletExpiryAlert
import dev.tedbin.vetra.feature.vault.WalletExpiryStatus
import dev.tedbin.vetra.feature.vault.collectExpiringWalletAlerts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.tedbin.vetra.core.designsystem.VetraDockContentBottomPadding

/**
 * Plan 1 "Crystalline Vault" Security Center tab powered by zero-plaintext Rust `auditVaultHealth`
 * and `listAllPasskeys`, featuring a semi-circular 4-segment health gauge, 2x3 M3E connected risk
 * tiles, expandable audit drill-down, 30-day wallet expiry alerts, and M3E quick shortcuts.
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
    onPersistMutation: suspend () -> Unit,
) {
    val extendedColors = LocalVetraExtendedColors.current
    val scope = rememberCoroutineScope()
    var report by remember(handle) { mutableStateOf<VaultHealthReport?>(null) }
    var passkeyCount by remember(handle) { mutableIntStateOf(0) }
    var entryMap by remember(handle) { mutableStateOf<Map<String, EntrySummary>>(emptyMap()) }
    var expandedMetricIndex by remember(handle) { mutableStateOf<Int?>(null) }
    var expiringWalletAlerts by remember(handle) { mutableStateOf<List<WalletExpiryAlert>>(emptyList()) }
    var ignoredHttpUuids by remember(handle) { mutableStateOf<Set<String>>(emptySet()) }
    var reloadTick by remember(handle) { mutableIntStateOf(0) }

    LaunchedEffect(handle, reloadTick) {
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

    val r = report
    val reusedUuids = remember(r) { r?.reusedPasswordGroups?.flatten()?.distinct().orEmpty() }
    val activeHttpUuids = remember(r, ignoredHttpUuids) {
        filterActiveHttpUuids(r?.insecureHttpUuids.orEmpty(), ignoredHttpUuids)
    }
    val weakSet = remember(r) { r?.weakPasswordUuids?.toSet().orEmpty() }
    val reusedOnly = remember(reusedUuids, weakSet) { reusedUuids.count { it !in weakSet } }
    val oldOnly = remember(r, weakSet, reusedUuids) {
        r?.oldPasswordUuids?.count { it !in weakSet && it !in reusedUuids } ?: 0
    }
    val healthyCount = remember(r, weakSet, reusedOnly, oldOnly) {
        ((r?.totalLoginEntries ?: 0) - weakSet.size - reusedOnly - oldOnly).coerceAtLeast(0)
    }

    val scrollState = rememberScrollState()
    Column(modifier = Modifier.fillMaxSize()) {
        VetraSimpleGlassTopBar(
            glassState = glassState,
            title = stringResource(R.string.security_center_title),
            scrolled = scrollState.value > 0,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {

        SecurityHealthGaugeCard(
            score = r?.score ?: 100,
            totalAudited = r?.totalLoginEntries,
            passkeyCount = passkeyCount,
            strongCount = healthyCount,
            goodCount = oldOnly,
            fairCount = reusedOnly,
            weakCount = weakSet.size,
        )

        if (r != null) {
            val expiringUuids = remember(r) { (r.expiredUuids + r.expiringSoonUuids).distinct() }
            val riskTiles = listOf(
                SecurityRiskTileItem(0, stringResource(R.string.security_risk_weak), r.weakPasswordUuids.size, extendedColors.strengthWeak),
                SecurityRiskTileItem(1, stringResource(R.string.security_risk_reused), reusedUuids.size, extendedColors.strengthFair),
                SecurityRiskTileItem(2, stringResource(R.string.security_risk_old), r.oldPasswordUuids.size, MaterialTheme.colorScheme.tertiary),
                SecurityRiskTileItem(3, stringResource(R.string.security_metric_expiring), expiringUuids.size, extendedColors.otpWarning),
                SecurityRiskTileItem(4, stringResource(R.string.security_metric_http), activeHttpUuids.size, extendedColors.strengthWeak),
                SecurityRiskTileItem(5, stringResource(R.string.security_risk_no_2fa), r.missing2faUuids.size, MaterialTheme.colorScheme.secondary),
            )
            SecurityRiskTileGrid(
                tiles = riskTiles,
                selectedMetricIndex = expandedMetricIndex,
                onSelectMetric = { idx ->
                    expandedMetricIndex = if (expandedMetricIndex == idx) null else idx
                },
            )

            val metrics = listOf(
                R.string.security_metric_weak to r.weakPasswordUuids,
                R.string.security_metric_reused to reusedUuids,
                R.string.security_metric_old to r.oldPasswordUuids,
                R.string.security_metric_expiring to expiringUuids,
                R.string.security_metric_http to activeHttpUuids,
                R.string.security_metric_no_2fa to r.missing2faUuids,
            )
            val selectedIdx = expandedMetricIndex
            val selectedMetric = selectedIdx?.let { metrics.getOrNull(it) }
            if (selectedMetric != null && selectedMetric.second.isNotEmpty()) {
                val (labelRes, uuids) = selectedMetric
                val isHttpMetric = labelRes == R.string.security_metric_http
                SecurityMetricRowCard(
                    index = 0,
                    totalCount = 1,
                    label = stringResource(labelRes),
                    uuids = uuids,
                    entryMap = entryMap,
                    isExpanded = true,
                    onToggleExpand = { expandedMetricIndex = null },
                    onOpenEntry = onOpenEntry,
                    onIgnoreEntry = if (canIgnoreHttpAuditEntry(isHttpMetric, handle.isReadOnlyLegacyKdbx3())) {
                        { targetUuid ->
                            ignoredHttpUuids = ignoredHttpUuids + targetUuid
                            if (!handle.isLocked() && !handle.isReadOnlyLegacyKdbx3()) {
                                scope.launch {
                                    val updated = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val detail = handle.getEntryDetail(targetUuid)
                                            handle.updateEntry(targetUuid, buildIgnoreHttpEntryDraft(detail))
                                            true
                                        }.getOrDefault(false)
                                    }
                                    if (updated) {
                                        runCatching { onPersistMutation() }
                                        reloadTick += 1
                                    }
                                }
                            }
                        }
                    } else {
                        null
                    },
                )
            }
        }

        if (expiringWalletAlerts.isNotEmpty()) {
            WalletExpiryAlertsCard(
                alerts = expiringWalletAlerts,
                onOpenEntry = onOpenEntry,
            )
        }

        SecurityQuickActionsGroup(
            onOpenDedup = onOpenDedup,
            onOpenPasskeyManager = onOpenPasskeyManager,
            onOpenWalletCards = onOpenWalletCards,
            onOpenSecureNotes = onOpenSecureNotes,
        )

        Spacer(modifier = Modifier.navigationBarsPadding().height(VetraDockContentBottomPadding))
        }
    }
}

@Composable
private fun WalletExpiryAlertsCard(
    alerts: List<WalletExpiryAlert>,
    onOpenEntry: (String) -> Unit,
) {
    VetraConnectedCardGroup(
        title = stringResource(R.string.security_wallet_expiry_title),
        horizontalPadding = 0.dp,
    ) {
        val visible = alerts.take(6)
        visible.forEachIndexed { idx, alert ->
            VetraConnectedCard(
                index = idx,
                count = visible.size,
                onClick = { onOpenEntry(alert.entryUuid) },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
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

@Composable
private fun SecurityQuickActionsGroup(
    onOpenDedup: () -> Unit,
    onOpenPasskeyManager: () -> Unit,
    onOpenWalletCards: () -> Unit,
    onOpenSecureNotes: () -> Unit,
) {
    val actions: List<Triple<ImageVector, Int, () -> Unit>> = listOf(
        Triple(VetraActionIcons.Sync, R.string.security_action_dedup, onOpenDedup),
        Triple(VetraIcons.Key, R.string.security_action_passkeys, onOpenPasskeyManager),
        Triple(VetraActionIcons.CreditCard, R.string.security_action_wallet_cards, onOpenWalletCards),
        Triple(VetraActionIcons.Description, R.string.security_action_secure_notes, onOpenSecureNotes),
    )
    VetraConnectedCardGroup(
        title = stringResource(R.string.security_quick_actions_title),
        horizontalPadding = 0.dp,
    ) {
        actions.forEachIndexed { idx, (icon, labelRes, onClick) ->
            VetraConnectedCard(
                index = idx,
                count = actions.size,
                onClick = onClick,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VetraIconBadge(icon = icon, size = 36.dp, iconSize = 18.dp)
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.titleSmall,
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
