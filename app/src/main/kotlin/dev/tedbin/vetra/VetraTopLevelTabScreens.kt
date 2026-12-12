package dev.tedbin.vetra

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraGlassCard
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.VaultHealthReport
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Top-level Authenticator tab backed by real VaultHandle TOTP + Steam Guard entries.
 * Upgraded further in M5-C with QR scanner, Steam login approval, and SDA manifest import.
 */
@Composable
internal fun AuthenticatorTabScreen(
    handle: VaultHandle,
    isScreenRecordingActive: Boolean,
    onCopyCode: (label: String, code: String) -> Unit,
    onOpenSteamGuard: () -> Unit,
    onOpenEntry: (String) -> Unit,
) {
    val haptics = rememberVetraHaptics()
    var filter by remember { mutableStateOf("ALL") }
    var entries by remember { mutableStateOf<List<EntrySummary>>(emptyList()) }
    var otpByUuid by remember { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }

    LaunchedEffect(handle) {
        entries = withContext(Dispatchers.IO) {
            runCatching {
                handle.listEntries(includeRecycleBin = false)
                    .filter { it.hasTotp || it.kind == EntryKind.SteamGuard }
            }.getOrDefault(emptyList())
        }
    }

    LaunchedEffect(handle, entries) {
        val uuids = entries.map { it.uuid }
        if (uuids.isEmpty()) return@LaunchedEffect
        while (true) {
            val epochSec = System.currentTimeMillis() / 1000L
            val snapshots = withContext(Dispatchers.IO) {
                runCatching { handle.computeOtpBatch(uuids, epochSec) }.getOrDefault(emptyList())
            }
            otpByUuid = snapshots.associateBy { it.entryUuid }
            delay(1000L)
        }
    }

    val filtered = remember(entries, filter) {
        when (filter) {
            "TOTP" -> entries.filter { it.kind != EntryKind.SteamGuard }
            "STEAM" -> entries.filter { it.kind == EntryKind.SteamGuard }
            else -> entries
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.authenticator_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            OutlinedButton(onClick = onOpenSteamGuard) {
                Text(stringResource(R.string.authenticator_open_steam_guard))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "ALL" to R.string.authenticator_filter_all,
                "TOTP" to R.string.authenticator_filter_totp,
                "STEAM" to R.string.authenticator_filter_steam,
            ).forEach { (key, resId) ->
                FilterChip(
                    selected = filter == key,
                    onClick = { filter = key },
                    label = { Text(stringResource(resId)) },
                )
            }
        }

        if (filtered.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Text(
                    text = stringResource(R.string.authenticator_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { it.uuid }) { entry ->
                    val snap = otpByUuid[entry.uuid]
                    val code = snap?.code.orEmpty()
                    val displayCode = if (isScreenRecordingActive) "••••••" else formatOtpCode(code)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (code.isNotBlank()) {
                                    haptics.confirm()
                                    onCopyCode(entry.title, code)
                                } else {
                                    onOpenEntry(entry.uuid)
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = entry.title, style = MaterialTheme.typography.titleMedium)
                                if (entry.subtitle.isNotBlank()) {
                                    Text(
                                        text = entry.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = displayCode.ifBlank { "--- ---" },
                                    style = VetraSecretTypography.otpHero,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (snap != null) {
                                VetraOtpCountdownRing(
                                    remainingSeconds = snap.remainingSec.coerceAtLeast(0),
                                    periodSeconds = snap.periodSec.coerceAtLeast(1),
                                )
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(84.dp)) }
            }
        }
    }
}

/**
 * Top-level Security Center tab powered by zero-plaintext Rust `auditVaultHealth`
 * and `listAllPasskeys`. Upgraded further in M5-D with lossless merge and Passkey manager.
 */
@Composable
internal fun SecurityCenterTabScreen(
    handle: VaultHandle,
    glassState: VetraGlassState,
    onOpenDedup: () -> Unit,
) {
    var report by remember { mutableStateOf<VaultHealthReport?>(null) }
    var passkeyCount by remember { mutableStateOf(0) }

    LaunchedEffect(handle) {
        withContext(Dispatchers.IO) {
            val nowSec = System.currentTimeMillis() / 1000L
            report = runCatching { handle.auditVaultHealth(nowSec) }.getOrNull()
            passkeyCount = runCatching { handle.listAllPasskeys().size }.getOrDefault(0)
        }
    }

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
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.security_score_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${report?.score ?: 100} / 100",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.security_passkeys_count, passkeyCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        val r = report
        if (r != null) {
            val metrics = listOf(
                R.string.security_metric_weak to r.weakPasswordUuids.size,
                R.string.security_metric_reused to r.reusedPasswordGroups.sumOf { it.size },
                R.string.security_metric_old to r.oldPasswordUuids.size,
                R.string.security_metric_expiring to (r.expiredUuids.size + r.expiringSoonUuids.size),
                R.string.security_metric_http to r.insecureHttpUuids.size,
                R.string.security_metric_no_2fa to r.missing2faUuids.size,
            )
            metrics.forEach { (labelRes, count) ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = stringResource(labelRes), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (count > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        Button(
            onClick = onOpenDedup,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.security_action_dedup))
        }

        Spacer(modifier = Modifier.height(84.dp))
    }
}
