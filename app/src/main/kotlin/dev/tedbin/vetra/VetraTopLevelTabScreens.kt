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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.net.URLDecoder
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraGlassCard
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.VaultHealthReport
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.vault.QrScannerSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Top-level Authenticator tab backed by real VaultHandle TOTP + Steam Guard entries,
 * plus 100% offline `otpauth://` and Google Authenticator `otpauth-migration://` import.
 */
@Composable
internal fun AuthenticatorTabScreen(
    controller: VetraVaultController,
    handle: VaultHandle,
    isScreenRecordingActive: Boolean,
    persistMutation: suspend () -> Unit,
    onCopyCode: (label: String, code: String) -> Unit,
    onOpenSteamGuard: () -> Unit,
    onOpenEntry: (String) -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberVetraHaptics()
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("ALL") }
    var entries by remember { mutableStateOf<List<EntrySummary>>(emptyList()) }
    var otpByUuid by remember { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var showQrSheet by remember { mutableStateOf(false) }
    var qrStatus by remember { mutableStateOf<String?>(null) }
    var qrError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(handle, reloadNonce) {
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        qrStatus = null
                        qrError = null
                        showQrSheet = true
                    },
                ) { Text("QR / URI") }
                OutlinedButton(onClick = onOpenSteamGuard) {
                    Text(stringResource(R.string.authenticator_open_steam_guard))
                }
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

    if (showQrSheet) {
        QrScannerSheet(
            isScreenRecordingActive = isScreenRecordingActive,
            statusMessage = qrStatus,
            errorMessage = qrError,
            onSubmitUri = { uriChars ->
                scope.launch {
                    val uriBytes = uriChars.toZeroizableUtf8Bytes()
                    uriChars.fill('\u0000')
                    try {
                        val imported = withContext(Dispatchers.IO) {
                            val rootGroupUuid = handle.listGroups().firstOrNull { !it.isRecycleBin }?.uuid.orEmpty()
                            val prefix = String(uriBytes.copyOf(minOf(uriBytes.size, 32)), Charsets.UTF_8)
                            when {
                                prefix.startsWith("otpauth-migration://", ignoreCase = true) -> {
                                    val accounts = controller.vaultEngine.parseOtpauthMigrationUri(uriBytes)
                                    var count = 0
                                    try {
                                        accounts.forEach { acc ->
                                            val label = acc.issuer.ifBlank { acc.accountName.ifBlank { "Imported TOTP" } }
                                            handle.createEntry(
                                                EntryDraft(
                                                    groupUuid = rootGroupUuid,
                                                    kind = EntryKind.TotpOnly,
                                                    title = label,
                                                    username = acc.accountName,
                                                    totpUriUtf8 = acc.otpauthUriUtf8,
                                                ),
                                            )
                                            count += 1
                                        }
                                    } finally {
                                        accounts.forEach { it.otpauthUriUtf8.fill(0) }
                                    }
                                    count
                                }
                                prefix.startsWith("otpauth://", ignoreCase = true) -> {
                                    val (parsedTitle, parsedUser) = parseOtpauthLabelFromNonSecretPath(uriBytes)
                                    handle.createEntry(
                                        EntryDraft(
                                            groupUuid = rootGroupUuid,
                                            kind = EntryKind.TotpOnly,
                                            title = parsedTitle,
                                            username = parsedUser,
                                            totpUriUtf8 = uriBytes,
                                        ),
                                    )
                                    1
                                }
                                else -> throw IllegalArgumentException("Unsupported URI scheme. Expected otpauth:// or otpauth-migration://")
                            }
                        }
                        persistMutation()
                        reloadNonce += 1
                        qrStatus = context.getString(R.string.authenticator_qr_imported, imported)
                        qrError = null
                        showQrSheet = false
                    } catch (t: Throwable) {
                        qrError = t.message ?: context.getString(R.string.authenticator_qr_error)
                    } finally {
                        uriBytes.fill(0)
                    }
                }
            },
            onDismiss = { showQrSheet = false },
        )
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

/**
 * Extracts only the non-secret label segment (`otpauth://totp/<issuer>:<account>`) before `?`
 * so the `secret=` query parameter is never decoded into an immutable JVM String.
 */
private fun parseOtpauthLabelFromNonSecretPath(uriBytes: ByteArray): Pair<String, String> {
    val qIdx = uriBytes.indexOf('?'.code.toByte()).let { if (it < 0) uriBytes.size else it }
    val pathPart = String(uriBytes, 0, qIdx, Charsets.UTF_8)
    val rawLabel = pathPart.substringAfter("://", "").substringAfter('/', "")
    val decoded = runCatching { URLDecoder.decode(rawLabel, "UTF-8") }.getOrDefault(rawLabel).trim()
    if (decoded.isEmpty()) return "Imported TOTP" to ""
    return if (':' in decoded) {
        val issuer = decoded.substringBefore(':').trim()
        val account = decoded.substringAfter(':').trim()
        issuer.ifBlank { account.ifBlank { "Imported TOTP" } } to account
    } else {
        decoded to ""
    }
}
