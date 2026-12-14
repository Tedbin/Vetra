package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics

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
    onBeforeLaunchExternalPicker: () -> Unit = {},
    onExternalPickerLaunchFailed: () -> Unit = {},
    onBackClick: () -> Unit = {},
    showBackButton: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    var showBindDialog by remember { mutableStateOf(false) }
    var showRecoveryConfirmDialog by remember { mutableStateOf(false) }
    var showQrLoginDialog by remember { mutableStateOf(false) }
    var showTokenDialog by remember { mutableStateOf(false) }
    var pendingNetworkAction by remember { mutableStateOf<PendingSteamNetworkAction?>(null) }
    var cardTheme by remember { mutableStateOf(SteamCardTheme.CLASSIC) }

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
            if (showBackButton) {
                FilledTonalIconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = VetraIcons.Back,
                        contentDescription = stringResource(R.string.steam_back),
                        modifier = Modifier.size(20.dp),
                    )
                }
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
                onClick = { pendingNetworkAction = PendingSteamNetworkAction.AlignTime },
            ) {
                Icon(
                    imageVector = VetraActionIcons.Sync,
                    contentDescription = stringResource(R.string.steam_align_time),
                    modifier = Modifier.size(20.dp),
                )
            }
            Button(onClick = { showBindDialog = true }) {
                Text(
                    text = stringResource(R.string.steam_bind_action),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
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
                actionLabel = stringResource(R.string.steam_bind_action),
                onActionClick = { showBindDialog = true },
            )
        } else {
            val selected = state.accounts.firstOrNull { it.entryUuid == state.selectedEntryUuid }
            val otp = selected?.let { state.codeByEntryUuid[it.entryUuid] }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "account_chips") {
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
                                label = {
                                    Text(
                                        text = acc.accountName.ifBlank { acc.steamId },
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }

                if (selected != null) {
                    item(key = "hero_card") {
                        SteamTokenHeroCard(
                            account = selected,
                            otp = otp,
                            timeOffsetSec = state.timeOffsetSec,
                            theme = cardTheme,
                            isScreenRecordingActive = isScreenRecordingActive,
                            onSelectTheme = {
                                haptics.segmentTick()
                                cardTheme = it
                            },
                            onCopyCode = { code ->
                                haptics.confirm()
                                onCopyCode(code)
                            },
                        )
                    }

                    item(key = "action_buttons") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = {
                                    pendingNetworkAction = PendingSteamNetworkAction.RefreshConfirmations
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.steam_confirmations),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = { showQrLoginDialog = true },
                            ) {
                                Text(
                                    text = stringResource(R.string.steam_qr_login),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = { showTokenDialog = true },
                            ) {
                                Text(
                                    text = stringResource(R.string.steam_tokens),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = { onExportMaFileClick(selected.entryUuid) },
                            ) {
                                Text(
                                    text = stringResource(R.string.steam_export_mafile),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    item(key = "identity_and_recovery") {
                        SteamIdentityAndRecoveryCard(
                            steamIdRaw = selected.steamId,
                            revealedRecoveryCode = if (state.recoveryCodeMasked) null else state.revealedRecoveryCode,
                            isScreenRecordingActive = isScreenRecordingActive,
                            onCopyValue = { value ->
                                haptics.confirm()
                                onCopyCode(value)
                            },
                            onRequestRevealRecoveryCode = { showRecoveryConfirmDialog = true },
                            onHideRecoveryCode = { onEvent(SteamGuardEvent.HideRecoveryCode) },
                        )
                    }
                }

                if (state.confirmations.isNotEmpty()) {
                    item(key = "confirmations_header") {
                        Text(
                            text = stringResource(R.string.steam_confirmations_section, state.confirmations.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                items(state.confirmations, key = { it.id }) { item ->
                    SteamConfirmationCard(
                        item = item,
                        isBusy = state.isBusy,
                        onReject = {
                            haptics.reject()
                            pendingNetworkAction =
                                PendingSteamNetworkAction.RespondConfirmation(item, allow = false)
                        },
                        onAllow = {
                            haptics.confirm()
                            pendingNetworkAction =
                                PendingSteamNetworkAction.RespondConfirmation(item, allow = true)
                        },
                    )
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.navigationBarsPadding().height(92.dp))
                }
            }
        }
    }

    SteamNetworkConsentDialog(
        action = pendingNetworkAction,
        onDismiss = { pendingNetworkAction = null },
        onConfirm = { confirmed ->
            when (confirmed) {
                PendingSteamNetworkAction.AlignTime ->
                    onEvent(SteamGuardEvent.AlignSteamTime(userConsented = true))
                PendingSteamNetworkAction.RefreshConfirmations ->
                    onEvent(SteamGuardEvent.RefreshConfirmations(userConsented = true))
                is PendingSteamNetworkAction.RespondConfirmation ->
                    onEvent(
                        SteamGuardEvent.RespondConfirmation(
                            item = confirmed.item,
                            allow = confirmed.allow,
                            userConsented = true,
                        ),
                    )
            }
        },
    )

    SteamGuardDialogs(
        showBindDialog = showBindDialog,
        activeBindMethod = state.activeBindMethod,
        hasSelectedAccount = state.selectedEntryUuid != null,
        showRecoveryConfirmDialog = showRecoveryConfirmDialog,
        showQrLoginDialog = showQrLoginDialog,
        showTokenDialog = showTokenDialog,
        pendingEncryptedMaFileName = pendingEncryptedMaFileName,
        isScreenRecordingActive = isScreenRecordingActive,
        onDismissBindDialog = { showBindDialog = false },
        onImportMaFileClick = onImportMaFileClick,
        onOpenQrLoginFromBind = { showQrLoginDialog = true },
        onDismissRecoveryConfirm = { showRecoveryConfirmDialog = false },
        onConfirmRevealRecovery = { onEvent(SteamGuardEvent.RevealRecoveryCode) },
        onDismissQrLogin = { showQrLoginDialog = false },
        onDismissTokenDialog = { showTokenDialog = false },
        onEvent = onEvent,
        onSubmitMaFilePassphrase = onSubmitMaFilePassphrase,
        onDismissMaFilePassphrase = onDismissMaFilePassphrase,
        onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
        onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
    )
}

@Composable
private fun SteamConfirmationCard(
    item: SteamConfirmationItem,
    isBusy: Boolean,
    onReject: () -> Unit,
    onAllow: () -> Unit,
) {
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
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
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
                    enabled = !isBusy,
                    onClick = onReject,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.steam_reject),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    enabled = !isBusy,
                    onClick = onAllow,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.steam_allow),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
