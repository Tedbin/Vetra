package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraDockContentBottomPadding
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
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

    val glassState = rememberVetraGlassState()
    val listState = rememberLazyListState()
    Column(modifier = modifier.fillMaxSize()) {
        VetraSimpleGlassTopBar(
            glassState = glassState,
            title = stringResource(R.string.steam_title),
            scrolled = listState.canScrollBackward,
            navigationIcon = if (showBackButton) {
                {
                    FilledTonalIconButton(onClick = { haptics.segmentTick(); onBackClick() }, modifier = Modifier.size(48.dp)) {
                        Icon(VetraIcons.Back, contentDescription = stringResource(R.string.steam_back), modifier = Modifier.size(20.dp))
                    }
                }
            } else null,
            actions = {
                FilledTonalIconButton(
                    enabled = !state.isBusy,
                    onClick = { haptics.segmentTick(); pendingNetworkAction = PendingSteamNetworkAction.AlignTime },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(VetraActionIcons.Sync, contentDescription = stringResource(R.string.steam_align_time), modifier = Modifier.size(20.dp))
                }
                if (state.accounts.isNotEmpty()) {
                    Button(
                        onClick = { haptics.segmentTick(); showBindDialog = true },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.steam_bind_action), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
        )
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VetraScreenRecordingBanner(
                visible = isScreenRecordingActive,
                message = stringResource(R.string.steam_screen_recording_banner),
            )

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
                VetraConnectedCard(
                    position = ConnectedCardPosition.Single,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 28.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SteamEmptyShieldIllustration()
                        Text(
                            text = stringResource(R.string.steam_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.steam_empty_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = {
                                haptics.confirm()
                                showBindDialog = true
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.steam_bind_action),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            } else {
                val selected = state.accounts.firstOrNull { it.entryUuid == state.selectedEntryUuid }
                val otp = selected?.let { state.codeByEntryUuid[it.entryUuid] }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "account_chips") {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.accounts.forEach { acc ->
                                VetraFilterPill(
                                    label = acc.accountName.ifBlank { acc.steamId },
                                    selected = acc.entryUuid == state.selectedEntryUuid,
                                    onClick = {
                                        haptics.segmentTick()
                                        onEvent(SteamGuardEvent.SelectAccount(acc.entryUuid))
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
                                        haptics.segmentTick()
                                        pendingNetworkAction = PendingSteamNetworkAction.RefreshConfirmations
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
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
                                    onClick = {
                                        haptics.segmentTick()
                                        showQrLoginDialog = true
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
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
                                    onClick = {
                                        haptics.segmentTick()
                                        showTokenDialog = true
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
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
                                    onClick = {
                                        haptics.segmentTick()
                                        onExportMaFileClick(selected.entryUuid)
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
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
                                onRequestRevealRecoveryCode = {
                                    haptics.segmentTick()
                                    showRecoveryConfirmDialog = true
                                },
                                onHideRecoveryCode = {
                                    haptics.segmentTick()
                                    onEvent(SteamGuardEvent.HideRecoveryCode)
                                },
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

                    itemsIndexed(state.confirmations, key = { _, item -> item.id }) { idx, item ->
                        SteamConfirmationCard(
                            index = idx,
                            count = state.confirmations.size,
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
                        Spacer(modifier = Modifier.navigationBarsPadding().height(VetraDockContentBottomPadding))
                    }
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
