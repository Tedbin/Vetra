package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.designsystem.vetraGlassScrollSource
import kotlinx.coroutines.delay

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
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    var showBindDialog by remember { mutableStateOf(false) }
    var showRecoveryConfirmDialog by remember { mutableStateOf(false) }
    var showQrLoginDialog by remember { mutableStateOf(false) }
    var showTokenDialog by remember { mutableStateOf(false) }
    var pendingNetworkAction by remember { mutableStateOf<PendingSteamNetworkAction?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isLifecycleStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val hasAccounts = state.accounts.isNotEmpty()
    LaunchedEffect(isLifecycleStarted, hasAccounts) {
        if (!isLifecycleStarted || !hasAccounts) return@LaunchedEffect
        while (true) {
            val nowMs = System.currentTimeMillis()
            onEvent(SteamGuardEvent.TickOtp(nowMs / 1000L))
            val delayMs = (1000L - (nowMs % 1000L)).coerceIn(50L, 1000L)
            delay(delayMs)
        }
    }

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val fallbackTopBarHeight = (if (showBackButton) 64.dp else VetraTopBarTokens.ContentHeight) + statusBarTopPadding
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeight = if (measuredTopBarHeightPx > 0) {
        with(density) { measuredTopBarHeightPx.toDp() }
    } else {
        fallbackTopBarHeight
    }
    val bottomDockClearance = maxOf(
        LocalVetraBottomDockClearance.current,
        navBarBottomPadding + 16.dp,
    )

    val selected = state.accounts.firstOrNull { it.entryUuid == state.selectedEntryUuid }
    val otp = selected?.let { state.codeByEntryUuid[it.entryUuid] }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .vetraGlassScrollSource(glassState),
            contentPadding = PaddingValues(
                start = VetraM3eTokens.ListHorizontalPadding,
                top = topBarHeight + 12.dp,
                end = VetraM3eTokens.ListHorizontalPadding,
                bottom = bottomDockClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
        ) {
            if (isScreenRecordingActive) {
                item(key = "screen_recording_banner") {
                    VetraScreenRecordingBanner(
                        visible = true,
                        message = stringResource(R.string.steam_screen_recording_banner),
                    )
                }
            }

            state.statusMessage?.let { msg ->
                item(key = "status_message") {
                    Surface(
                        shape = RoundedCornerShape(VetraM3eTokens.CardCornerRadius),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            state.errorMessage?.let { err ->
                item(key = "error_message") {
                    Surface(
                        shape = RoundedCornerShape(VetraM3eTokens.CardCornerRadius),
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
            }

            if (state.accounts.isEmpty()) {
                item(key = "empty_state") {
                    VetraConnectedCard(
                        position = ConnectedCardPosition.Single,
                        containerColor = VetraM3eTokens.listCardContainerColor(),
                        border = VetraM3eTokens.cardBorderStroke(),
                        shadowElevation = 0.dp,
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
                }
            } else {
                if (state.accounts.size > 1) {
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
                }

                if (selected != null) {
                    item(key = "hero_card") {
                        SteamTokenHeroCard(
                            account = selected,
                            otp = otp,
                            timeOffsetSec = state.timeOffsetSec,
                            isScreenRecordingActive = isScreenRecordingActive,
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            }
        }

        VetraSimpleGlassTopBar(
            glassState = glassState,
            title = stringResource(R.string.steam_title),
            scrolled = listState.canScrollBackward,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { size ->
                    if (size.height > 0 && size.height != measuredTopBarHeightPx) {
                        measuredTopBarHeightPx = size.height
                    }
                },
            navigationIcon = if (showBackButton) {
                {
                    IconButton(onClick = { haptics.segmentTick(); onBackClick() }, modifier = Modifier.size(48.dp)) {
                        Icon(VetraIcons.Back, contentDescription = stringResource(R.string.steam_back), modifier = Modifier.size(20.dp))
                    }
                }
            } else null,
            actions = {
                if (selected != null) {
                    IconButton(
                        enabled = !state.isBusy,
                        onClick = {
                            haptics.segmentTick()
                            pendingNetworkAction = PendingSteamNetworkAction.RefreshConfirmations
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        BadgedBox(
                            badge = {
                                if (state.confirmations.isNotEmpty()) {
                                    Badge {
                                        Text(
                                            text = state.confirmations.size.toString(),
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            },
                        ) {
                            Icon(
                                imageVector = VetraIcons.Security,
                                contentDescription = stringResource(R.string.steam_confirmations),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                IconButton(
                    enabled = !state.isBusy,
                    onClick = { haptics.segmentTick(); pendingNetworkAction = PendingSteamNetworkAction.AlignTime },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(VetraActionIcons.Sync, contentDescription = stringResource(R.string.steam_align_time), modifier = Modifier.size(20.dp))
                }
                if (state.accounts.isNotEmpty()) {
                    IconButton(
                        onClick = { haptics.segmentTick(); showBindDialog = true },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = VetraIcons.Add,
                            contentDescription = stringResource(R.string.steam_bind_action),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            },
        )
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
