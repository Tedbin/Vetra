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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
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
import dev.tedbin.vetra.core.model.PasskeyMatch
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.vault.QrScannerSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLDecoder

/**
 * Unified Authenticator & Passkey management tab:
 * - Segment 0: Live TOTP & Steam Guard codes with offline CameraX/ZXing QR scanning.
 * - Segment 1: Vault-wide Passkey (`KPEX_PASSKEY_*`) management in the same tab.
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
    onOpenCredentialProviderSettings: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberVetraHaptics()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val copiedMsg = stringResource(R.string.authenticator_copied)
    val passkeyDeletedMsg = stringResource(R.string.authenticator_passkey_deleted)
    val extendedColors = LocalVetraExtendedColors.current

    var activeSegment by remember { mutableIntStateOf(0) } // 0 = TOTP/Steam, 1 = Passkeys
    var filter by remember { mutableStateOf("ALL") }
    var entries by remember { mutableStateOf<List<EntrySummary>>(emptyList()) }
    var passkeys by remember { mutableStateOf<List<PasskeyMatch>>(emptyList()) }
    var otpByUuid by remember { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var isDeletingPasskey by remember { mutableStateOf(false) }
    var showQrSheet by remember { mutableStateOf(false) }
    var qrStatus by remember { mutableStateOf<String?>(null) }
    var qrError by remember { mutableStateOf<String?>(null) }
    val isReadOnly = remember(handle) { runCatching { handle.isReadOnlyLegacyKdbx3() }.getOrDefault(false) }

    LaunchedEffect(handle, reloadNonce) {
        withContext(Dispatchers.IO) {
            entries = runCatching {
                handle.listEntries(includeRecycleBin = false)
                    .filter { it.hasTotp || it.kind == EntryKind.SteamGuard }
            }.getOrDefault(emptyList())
            passkeys = runCatching { handle.listAllPasskeys() }.getOrDefault(emptyList())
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
                    val totalBadge = if (activeSegment == 0) entries.size else passkeys.size
                    if (totalBadge > 0) {
                        VetraStatusPill(text = "$totalBadge")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (activeSegment == 0) {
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
                    } else {
                        FilledTonalIconButton(onClick = onOpenCredentialProviderSettings) {
                            Icon(
                                imageVector = VetraActionIcons.Tune,
                                contentDescription = stringResource(R.string.authenticator_passkey_open_settings),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = activeSegment == 0,
                    onClick = { activeSegment = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) {
                    Text(stringResource(R.string.authenticator_segment_otp, entries.size))
                }
                SegmentedButton(
                    selected = activeSegment == 1,
                    onClick = { activeSegment = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                    Text(stringResource(R.string.authenticator_segment_passkeys, passkeys.size))
                }
            }

            if (activeSegment == 1) {
                AuthenticatorPasskeySection(
                    passkeys = passkeys,
                    isReadOnly = isReadOnly,
                    isBusy = isDeletingPasskey,
                    onOpenEntry = onOpenEntry,
                    onDeletePasskey = { target ->
                        scope.launch {
                            isDeletingPasskey = true
                            runCatching {
                                withContext(Dispatchers.IO) { handle.deletePasskey(target.entryUuid) }
                                persistMutation()
                                reloadNonce += 1
                                snackbarHostState.showSnackbar(passkeyDeletedMsg)
                            }.onFailure { err ->
                                snackbarHostState.showSnackbar(err.message ?: "Delete failed")
                            }
                            isDeletingPasskey = false
                        }
                    },
                    onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
                    modifier = Modifier.weight(1f),
                )
            } else {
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
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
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
                                        Text(
                                            text = displayCode.ifBlank { "••• •••" },
                                            style = VetraSecretTypography.otpHero,
                                            color = if (isWarning) extendedColors.otpWarning else MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        VetraOtpCountdownRing(
                                            remainingSeconds = remaining.coerceAtLeast(0),
                                            periodSeconds = (snap?.periodSec ?: 30).coerceAtLeast(1),
                                        )
                                        FilledTonalIconButton(
                                            onClick = {
                                                if (code.isNotBlank()) {
                                                    haptics.confirm()
                                                    onCopyCode(entry.title, code)
                                                    scope.launch { snackbarHostState.showSnackbar("$copiedMsg · ${entry.title}") }
                                                }
                                            },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = VetraIcons.Copy,
                                                contentDescription = copiedMsg,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item { Spacer(modifier = Modifier.navigationBarsPadding().height(104.dp)) }
                    }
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
            onSubmitUri = { chars ->
                scope.launch {
                    qrError = null
                    qrStatus = null
                    val result = importOtpUriIntoVault(context, controller, handle, chars, persistMutation)
                    result.onSuccess { count ->
                        reloadNonce += 1
                        val msg = context.getString(R.string.authenticator_import_success, count)
                        qrStatus = msg
                        showQrSheet = false
                        snackbarHostState.showSnackbar(msg)
                    }.onFailure { err ->
                        qrError = err.message ?: context.getString(R.string.authenticator_unsupported_uri)
                    }
                }
            },
            onDismiss = { showQrSheet = false },
        )
    }
}

