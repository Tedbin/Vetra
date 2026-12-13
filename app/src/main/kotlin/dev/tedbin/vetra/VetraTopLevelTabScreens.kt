package dev.tedbin.vetra

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.vault.QrScannerSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLDecoder

/**
 * Top-level Authenticator tab inspired by Ente Auth / Aegis, backed by live Rust TOTP +
 * Steam Guard batch computation and offline `otpauth://` & `otpauth-migration://` import.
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
    val snackbarHostState = remember { SnackbarHostState() }
    val copiedMsg = stringResource(R.string.authenticator_copied)
    val extendedColors = LocalVetraExtendedColors.current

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

    val totpCount = remember(entries) { entries.count { it.kind != EntryKind.SteamGuard } }
    val steamCount = remember(entries) { entries.count { it.kind == EntryKind.SteamGuard } }
    val filtered = remember(entries, filter) {
        when (filter) {
            "TOTP" -> entries.filter { it.kind != EntryKind.SteamGuard }
            "STEAM" -> entries.filter { it.kind == EntryKind.SteamGuard }
            else -> entries
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.authenticator_title),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (entries.isNotEmpty()) {
                        VetraStatusPill(text = "${entries.size}")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalIconButton(
                        onClick = {
                            qrStatus = null
                            qrError = null
                            showQrSheet = true
                        },
                    ) {
                        Icon(
                            imageVector = VetraIcons.QrCode,
                            contentDescription = stringResource(R.string.authenticator_import_qr),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    FilledTonalIconButton(onClick = onOpenSteamGuard) {
                        Icon(
                            imageVector = VetraIcons.Key,
                            contentDescription = stringResource(R.string.authenticator_open_steam_guard),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("ALL", R.string.authenticator_filter_all, entries.size),
                    Triple("TOTP", R.string.authenticator_filter_totp, totpCount),
                    Triple("STEAM", R.string.authenticator_filter_steam, steamCount),
                ).forEach { (key, resId, count) ->
                    FilterChip(
                        selected = filter == key,
                        onClick = { filter = key },
                        label = { Text("${stringResource(resId)} · $count") },
                    )
                }
            }

            if (filtered.isEmpty()) {
                VetraEmptyStateCard(
                    icon = VetraIcons.Authenticator,
                    title = stringResource(R.string.authenticator_empty_title),
                    subtitle = stringResource(R.string.authenticator_empty),
                    actionLabel = stringResource(R.string.authenticator_import_qr),
                    onActionClick = {
                        qrStatus = null
                        qrError = null
                        showQrSheet = true
                    },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(filtered, key = { _, item -> item.uuid }) { idx, entry ->
                        val snap = otpByUuid[entry.uuid]
                        val code = snap?.code.orEmpty()
                        val remaining = snap?.remainingSec ?: 30
                        val isWarning = remaining in 1..5
                        val isSteam = entry.kind == EntryKind.SteamGuard
                        val displayCode = if (isScreenRecordingActive) "••••••" else formatOtpCode(code)
                        val avatarChar = entry.title.firstOrNull()?.uppercaseChar()?.toString() ?: "T"

                        VetraSegmentedCard(
                            index = idx,
                            count = filtered.size,
                            onClick = {
                                if (code.isNotBlank()) {
                                    haptics.confirm()
                                    onCopyCode(entry.title, code)
                                    scope.launch { snackbarHostState.showSnackbar("$copiedMsg · ${entry.title}") }
                                } else {
                                    onOpenEntry(entry.uuid)
                                }
                            },
                            contentPadding = 16.dp,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isSteam) {
                                                MaterialTheme.colorScheme.tertiaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.primaryContainer
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (isSteam) "S" else avatarChar,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (isSteam) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        },
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (isSteam) {
                                            VetraStatusPill(
                                                text = "Steam",
                                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                            )
                                        }
                                    }
                                    if (entry.subtitle.isNotBlank()) {
                                        Text(
                                            text = entry.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = displayCode.ifBlank { "--- ---" },
                                        style = VetraSecretTypography.otpHero,
                                        color = if (isWarning) extendedColors.otpWarning else MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (snap != null) {
                                        VetraOtpCountdownRing(
                                            remainingSeconds = snap.remainingSec.coerceAtLeast(0),
                                            periodSeconds = snap.periodSec.coerceAtLeast(1),
                                        )
                                    }
                                    Icon(
                                        imageVector = VetraIcons.Copy,
                                        contentDescription = copiedMsg,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.navigationBarsPadding().height(104.dp)) }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 96.dp, start = 16.dp, end = 16.dp),
        )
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
                        snackbarHostState.showSnackbar(qrStatus!!)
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
