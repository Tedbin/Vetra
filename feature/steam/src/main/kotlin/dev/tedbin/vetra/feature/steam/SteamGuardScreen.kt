package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics

private val SteamDarkBg = Color(0xFF171A21)
private val SteamMidBg = Color(0xFF1B2838)
private val SteamBlueEnd = Color(0xFF2A475E)
private val SteamCyanAccent = Color(0xFF66C0F4)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SteamGuardScreen(
    state: SteamGuardUiState,
    isScreenRecordingActive: Boolean,
    pendingEncryptedMaFileName: String? = null,
    onEvent: (SteamGuardEvent) -> Unit,
    onCopyCode: (String) -> Unit,
    onImportMaFileClick: () -> Unit,
    onExportMaFileClick: (entryUuid: String) -> Unit,
    onSubmitMaFilePassphrase: (CharArray) -> Unit = {},
    onDismissMaFilePassphrase: () -> Unit = {},
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    var showQrLoginDialog by remember { mutableStateOf(false) }
    var showTokenDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(onClick = onBackClick) {
                Icon(
                    imageVector = VetraIcons.Back,
                    contentDescription = stringResource(R.string.steam_back),
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = stringResource(R.string.steam_title),
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            FilledTonalIconButton(
                enabled = !state.isBusy,
                onClick = { onEvent(SteamGuardEvent.AlignSteamTime) },
            ) {
                Icon(
                    imageVector = VetraActionIcons.Sync,
                    contentDescription = stringResource(R.string.steam_align_time),
                    modifier = Modifier.size(20.dp),
                )
            }
            Button(onClick = onImportMaFileClick) {
                Text(stringResource(R.string.steam_import_short), maxLines = 1)
            }
        }

        state.statusMessage?.let { msg ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        state.errorMessage?.let { err ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }

        if (state.accounts.isEmpty()) {
            VetraEmptyStateCard(
                icon = VetraIcons.Authenticator,
                title = stringResource(R.string.steam_empty_title),
                subtitle = stringResource(R.string.steam_empty_desc),
                actionLabel = stringResource(R.string.steam_import_mafile),
                onActionClick = onImportMaFileClick,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.accounts.forEach { acc ->
                    FilterChip(
                        selected = acc.entryUuid == state.selectedEntryUuid,
                        onClick = {
                            haptics.segmentTick()
                            onEvent(SteamGuardEvent.SelectAccount(acc.entryUuid))
                        },
                        label = { Text(acc.accountName.ifBlank { acc.steamId }) },
                    )
                }
            }

            val selected = state.accounts.firstOrNull { it.entryUuid == state.selectedEntryUuid }
            val otp = selected?.let { state.codeByEntryUuid[it.entryUuid] }
            if (selected != null) {
                // Steam-themed gradient header card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(SteamDarkBg, SteamMidBg, SteamBlueEnd)))
                        .padding(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VetraEntryAvatar(
                                title = "Steam",
                                urls = listOf("https://steampowered.com"),
                                size = 44.dp,
                                cornerRadius = 12.dp,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.steam_header_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SteamCyanAccent,
                                )
                                Text(
                                    text = selected.accountName.ifBlank { selected.steamId },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                            if (otp != null) {
                                VetraOtpCountdownRing(
                                    remainingSeconds = otp.remainingSec.coerceAtLeast(0),
                                    periodSeconds = otp.periodSec.coerceAtLeast(1),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val displayCode = if (isScreenRecordingActive) "•••••" else (otp?.code ?: "-----")
                                Text(
                                    text = displayCode,
                                    style = VetraSecretTypography.otpHero,
                                    color = SteamCyanAccent,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.steam_remaining_offset,
                                        otp?.remainingSec ?: 0,
                                        state.timeOffsetSec,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.72f),
                                )
                            }
                            if (!isScreenRecordingActive && otp != null) {
                                Button(
                                    onClick = {
                                        haptics.confirm()
                                        onCopyCode(otp.code)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SteamCyanAccent,
                                        contentColor = SteamDarkBg,
                                    ),
                                ) {
                                    Text(stringResource(R.string.steam_copy_code))
                                }
                            }
                        }

                        if (otp != null) {
                            VetraOtpLinearProgress(
                                remainingSeconds = otp.remainingSec,
                                periodSeconds = otp.periodSec,
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = { onEvent(SteamGuardEvent.RefreshConfirmations) },
                    ) { Text(stringResource(R.string.steam_confirmations)) }
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = { showQrLoginDialog = true },
                    ) { Text(stringResource(R.string.steam_qr_login)) }
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = { showTokenDialog = true },
                    ) { Text(stringResource(R.string.steam_tokens)) }
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = { onExportMaFileClick(selected.entryUuid) },
                    ) { Text(stringResource(R.string.steam_export_mafile)) }
                }
            }

            if (state.confirmations.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.steam_confirmations_section, state.confirmations.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.confirmations, key = { it.id }) { item ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 1.dp,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.headline,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                VetraStatusPill(
                                    text = stringResource(R.string.steam_confirmation_badge),
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            if (item.summary.isNotBlank()) {
                                Text(
                                    text = item.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    enabled = !state.isBusy,
                                    onClick = {
                                        haptics.reject()
                                        onEvent(SteamGuardEvent.RespondConfirmation(item, allow = false))
                                    },
                                    modifier = Modifier.weight(1f),
                                ) { Text(stringResource(R.string.steam_reject)) }
                                Button(
                                    enabled = !state.isBusy,
                                    onClick = {
                                        haptics.confirm()
                                        onEvent(SteamGuardEvent.RespondConfirmation(item, allow = true))
                                    },
                                    modifier = Modifier.weight(1f),
                                ) { Text(stringResource(R.string.steam_allow)) }
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.navigationBarsPadding().height(24.dp)) }
            }
        }
    }

    SteamGuardDialogs(
        showQrLoginDialog = showQrLoginDialog,
        showTokenDialog = showTokenDialog,
        pendingEncryptedMaFileName = pendingEncryptedMaFileName,
        isScreenRecordingActive = isScreenRecordingActive,
        onDismissQrLogin = { showQrLoginDialog = false },
        onDismissTokenDialog = { showTokenDialog = false },
        onEvent = onEvent,
        onSubmitMaFilePassphrase = onSubmitMaFilePassphrase,
        onDismissMaFilePassphrase = onDismissMaFilePassphrase,
    )
}
