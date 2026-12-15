package dev.tedbin.vetra.feature.steam

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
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
    showBackButton: Boolean = true,
    glassState: VetraGlassState = rememberVetraGlassState(),
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    var showBindDialog by remember { mutableStateOf(false) }
    var showRecoveryConfirmDialog by remember { mutableStateOf(false) }
    var showQrLoginDialog by remember { mutableStateOf(false) }
    var showTokenDialog by remember { mutableStateOf(false) }
    var pendingNetworkAction by remember { mutableStateOf<PendingSteamNetworkAction?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var isViewingAccountDetail by remember(state.accounts.size) { mutableStateOf(state.accounts.size <= 1) }
    var selectedConfirmationIds by remember(state.confirmations) { mutableStateOf(emptySet<String>()) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isLifecycleStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hasAccounts = state.accounts.isNotEmpty()
    LaunchedEffect(isLifecycleStarted, hasAccounts) {
        if (!isLifecycleStarted || !hasAccounts) return@LaunchedEffect
        while (true) {
            val nowMs = System.currentTimeMillis()
            onEvent(SteamGuardEvent.TickOtp(nowMs / 1000L))
            delay((1000L - (nowMs % 1000L)).coerceIn(50L, 1000L))
        }
    }

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val fallbackTopBarHeight = (if (showBackButton) 64.dp else VetraTopBarTokens.ContentHeight) + statusBarTopPadding
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeight = if (measuredTopBarHeightPx > 0) with(density) { measuredTopBarHeightPx.toDp() } else fallbackTopBarHeight
    val baseDockClearance = maxOf(LocalVetraBottomDockClearance.current, navBarBottomPadding + 16.dp)
    val bottomListClearance = if (!showBackButton) baseDockClearance + 76.dp else baseDockClearance

    val filteredAccounts = remember(state.accounts, searchQuery) { filterSteamAccounts(state.accounts, searchQuery) }
    val isMultiAccountListMode = state.accounts.size > 1 && (!isViewingAccountDetail || searchQuery.isNotBlank())
    val selected = state.accounts.firstOrNull { it.entryUuid == state.selectedEntryUuid } ?: state.accounts.firstOrNull()
    val otp = selected?.let { state.codeByEntryUuid[it.entryUuid] }
    val selectedConfirmations = remember(state.confirmations, selectedConfirmationIds) {
        state.confirmations.filter { it.id in selectedConfirmationIds }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().vetraGlassScrollSource(glassState),
            contentPadding = PaddingValues(
                start = VetraM3eTokens.ListHorizontalPadding,
                top = topBarHeight + 12.dp,
                end = VetraM3eTokens.ListHorizontalPadding,
                bottom = bottomListClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
        ) {
            if (isScreenRecordingActive) {
                item(key = "screen_recording_banner") {
                    VetraScreenRecordingBanner(visible = true, message = stringResource(R.string.steam_screen_recording_banner))
                }
            }
            state.statusMessage?.let { msg ->
                item(key = "status_message") {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                    }
                }
            }
            state.errorMessage?.let { err ->
                item(key = "error_message") {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                        Text(err, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                    }
                }
            }

            if (state.accounts.isEmpty()) {
                item(key = "empty_state") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = monicaSteamCardBorder(),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SteamEmptyShieldIllustration()
                            Text(stringResource(R.string.steam_empty_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                            Text(stringResource(R.string.steam_empty_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(onClick = { haptics.confirm(); showBindDialog = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.steam_bind_action), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            } else if (isMultiAccountListMode) {
                item(key = "accounts_header") {
                    Text(
                        text = stringResource(R.string.steam_accounts_section, filteredAccounts.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (filteredAccounts.isEmpty()) {
                    item(key = "search_empty") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = monicaSteamCardBorder(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.steam_search_empty, searchQuery.trim()),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(filteredAccounts, key = { it.entryUuid }) { acc ->
                        SteamAccountListCard(
                            account = acc,
                            otp = state.codeByEntryUuid[acc.entryUuid],
                            isScreenRecordingActive = isScreenRecordingActive,
                            onClick = {
                                haptics.segmentTick()
                                onEvent(SteamGuardEvent.SelectAccount(acc.entryUuid))
                                searchQuery = ""
                                isSearchExpanded = false
                                isViewingAccountDetail = true
                            },
                        )
                    }
                }
            } else {
                if (selected != null) {
                    item(key = "hero_card") {
                        SteamTokenHeroCard(
                            account = selected,
                            otp = otp,
                            timeOffsetSec = state.timeOffsetSec,
                            isScreenRecordingActive = isScreenRecordingActive,
                            onCopyCode = { code -> haptics.confirm(); onCopyCode(code) },
                            nextCode = state.nextCodeByEntryUuid[selected.entryUuid],
                        )
                    }
                    item(key = "action_buttons") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(enabled = !state.isBusy, onClick = { haptics.segmentTick(); showQrLoginDialog = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.steam_qr_login), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(enabled = !state.isBusy, onClick = { haptics.segmentTick(); showTokenDialog = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.steam_tokens), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(enabled = !state.isBusy, onClick = { haptics.segmentTick(); onExportMaFileClick(selected.entryUuid) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.steam_export_mafile), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    item(key = "identity_and_recovery") {
                        SteamIdentityAndRecoveryCard(
                            steamIdRaw = selected.steamId,
                            revealedRecoveryCode = if (state.recoveryCodeMasked) null else state.revealedRecoveryCode,
                            isScreenRecordingActive = isScreenRecordingActive,
                            onCopyValue = { value -> haptics.confirm(); onCopyCode(value) },
                            onRequestRevealRecoveryCode = { haptics.segmentTick(); showRecoveryConfirmDialog = true },
                            onHideRecoveryCode = { haptics.segmentTick(); onEvent(SteamGuardEvent.HideRecoveryCode) },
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
                    if (state.confirmations.size > 1 || selectedConfirmationIds.isNotEmpty()) {
                        item(key = "confirmations_batch_bar") {
                            SteamBatchConfirmationBar(
                                selectedCount = selectedConfirmations.size,
                                totalCount = state.confirmations.size,
                                isBusy = state.isBusy,
                                onSelectAll = { haptics.segmentTick(); selectedConfirmationIds = state.confirmations.map { it.id }.toSet() },
                                onClearSelection = { haptics.segmentTick(); selectedConfirmationIds = emptySet() },
                                onRejectSelected = { haptics.reject(); pendingNetworkAction = PendingSteamNetworkAction.RespondBatchConfirmations(selectedConfirmations, allow = false) },
                                onAllowSelected = { haptics.confirm(); pendingNetworkAction = PendingSteamNetworkAction.RespondBatchConfirmations(selectedConfirmations, allow = true) },
                            )
                        }
                    }
                }
                itemsIndexed(state.confirmations, key = { _, item -> item.id }) { idx, item ->
                    SteamConfirmationCard(
                        index = idx,
                        count = state.confirmations.size,
                        item = item,
                        isBusy = state.isBusy,
                        isSelected = item.id in selectedConfirmationIds,
                        showSelectionCheckbox = state.confirmations.size > 1 || selectedConfirmationIds.isNotEmpty(),
                        onToggleSelect = {
                            haptics.segmentTick()
                            selectedConfirmationIds = if (item.id in selectedConfirmationIds) selectedConfirmationIds - item.id else selectedConfirmationIds + item.id
                        },
                        onReject = { haptics.reject(); pendingNetworkAction = PendingSteamNetworkAction.RespondConfirmation(item, allow = false) },
                        onAllow = { haptics.confirm(); pendingNetworkAction = PendingSteamNetworkAction.RespondConfirmation(item, allow = true) },
                    )
                }
            }
        }

        val showInternalDetailBack = state.accounts.size > 1 && !isMultiAccountListMode
        BackHandler(enabled = showInternalDetailBack) { isViewingAccountDetail = false }
        val topBarNavIcon: (@Composable () -> Unit)? = when {
            showInternalDetailBack -> ({
                IconButton(onClick = { haptics.segmentTick(); isViewingAccountDetail = false }, modifier = Modifier.size(48.dp)) {
                    Icon(VetraIcons.Back, contentDescription = stringResource(R.string.steam_back_to_accounts), modifier = Modifier.size(20.dp))
                }
            })
            showBackButton -> ({
                IconButton(onClick = { haptics.segmentTick(); onBackClick() }, modifier = Modifier.size(48.dp)) {
                    Icon(VetraIcons.Back, contentDescription = stringResource(R.string.steam_back), modifier = Modifier.size(20.dp))
                }
            })
            else -> null
        }

        VetraSearchableGlassTopBar(
            glassState = glassState,
            title = stringResource(R.string.steam_topbar_title),
            searchQuery = searchQuery,
            isSearchExpanded = isSearchExpanded,
            onSearchExpandedChange = { isSearchExpanded = it },
            onSearchQueryChange = { searchQuery = it },
            searchPlaceholder = stringResource(R.string.steam_search_placeholder),
            searchContentDescription = stringResource(R.string.steam_search_action),
            clearSearchContentDescription = stringResource(R.string.steam_search_clear),
            badgeCount = state.accounts.size.takeIf { it > 0 },
            scrolled = listState.canScrollBackward,
            navigationIcon = topBarNavIcon,
            modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { size ->
                if (size.height > 0 && size.height != measuredTopBarHeightPx) measuredTopBarHeightPx = size.height
            },
            actions = {
                if (selected != null) {
                    IconButton(enabled = !state.isBusy, onClick = { haptics.segmentTick(); pendingNetworkAction = PendingSteamNetworkAction.RefreshConfirmations }, modifier = Modifier.size(48.dp)) {
                        BadgedBox(badge = { if (state.confirmations.isNotEmpty()) Badge { Text(state.confirmations.size.toString(), maxLines = 1, softWrap = false) } }) {
                            Icon(VetraIcons.Security, contentDescription = stringResource(R.string.steam_confirmations), modifier = Modifier.size(20.dp))
                        }
                    }
                }
                IconButton(enabled = !state.isBusy, onClick = { haptics.segmentTick(); pendingNetworkAction = PendingSteamNetworkAction.AlignTime }, modifier = Modifier.size(48.dp)) {
                    Icon(VetraActionIcons.Sync, contentDescription = stringResource(R.string.steam_align_time), modifier = Modifier.size(20.dp))
                }
                if (state.accounts.isNotEmpty() && showBackButton) {
                    IconButton(onClick = { haptics.segmentTick(); showBindDialog = true }, modifier = Modifier.size(48.dp)) {
                        Icon(VetraIcons.Add, contentDescription = stringResource(R.string.steam_bind_action), modifier = Modifier.size(20.dp))
                    }
                }
            },
        )

        if (!showBackButton) {
            VetraGlassFab(
                glassState = glassState,
                onClick = { haptics.confirm(); showBindDialog = true },
                expanded = false,
                icon = { Icon(VetraIcons.Add, contentDescription = stringResource(R.string.steam_bind_action), modifier = Modifier.size(24.dp)) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = baseDockClearance),
            )
        }
    }

    SteamNetworkConsentDialog(
        action = pendingNetworkAction,
        onDismiss = { pendingNetworkAction = null },
        onConfirm = { confirmed ->
            when (confirmed) {
                PendingSteamNetworkAction.AlignTime -> onEvent(SteamGuardEvent.AlignSteamTime(userConsented = true))
                PendingSteamNetworkAction.RefreshConfirmations -> onEvent(SteamGuardEvent.RefreshConfirmations(userConsented = true))
                is PendingSteamNetworkAction.RespondConfirmation -> onEvent(
                    SteamGuardEvent.RespondConfirmation(item = confirmed.item, allow = confirmed.allow, userConsented = true),
                )
                is PendingSteamNetworkAction.RespondBatchConfirmations -> {
                    confirmed.items.forEach { item ->
                        onEvent(SteamGuardEvent.RespondConfirmation(item = item, allow = confirmed.allow, userConsented = true))
                    }
                    selectedConfirmationIds = emptySet()
                }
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
