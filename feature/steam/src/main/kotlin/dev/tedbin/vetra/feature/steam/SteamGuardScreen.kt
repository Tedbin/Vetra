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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.MonicaUnifiedTotpProgressBar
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
    var selectedSection by rememberSaveable { mutableStateOf(SteamSection.CODE) }
    var isViewingAccountDetail by rememberSaveable { mutableStateOf(false) }
    var selectedConfirmationIds by remember(state.confirmations) { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(state.accounts.isEmpty()) {
        if (state.accounts.isEmpty()) isViewingAccountDetail = false
    }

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
    val bottomListClearance = if (hasAccounts) baseDockClearance + 76.dp else baseDockClearance

    val filteredAccounts = remember(state.accounts, searchQuery) { filterSteamAccounts(state.accounts, searchQuery) }
    val filteredConfirmations = remember(state.confirmations, searchQuery) { filterSteamConfirmations(state.confirmations, searchQuery) }
    val selected = state.accounts.firstOrNull { it.entryUuid == state.selectedEntryUuid } ?: state.accounts.firstOrNull()
    val otp = selected?.let { state.codeByEntryUuid[it.entryUuid] }
    val sampleOtp = otp ?: state.codeByEntryUuid.values.firstOrNull()
    val unifiedPeriod = (sampleOtp?.periodSec ?: 30).coerceAtLeast(1)
    val unifiedRemainingSec = (sampleOtp?.remainingSec ?: 0).coerceAtLeast(0)
    val unifiedIsWarning = sampleOtp != null && unifiedRemainingSec in 1..5
    val unifiedElapsedProgress = if (sampleOtp != null) {
        ((unifiedPeriod - unifiedRemainingSec).toFloat() / unifiedPeriod.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val isCodeListMode = hasAccounts && selectedSection == SteamSection.CODE && (!isViewingAccountDetail || searchQuery.isNotBlank())
    val showUnifiedProgressBar = isCodeListMode && sampleOtp != null

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(modifier = Modifier.height(topBarHeight))
            if (showUnifiedProgressBar) {
                MonicaUnifiedTotpProgressBar(
                    progress = unifiedElapsedProgress,
                    remainingSec = unifiedRemainingSec,
                    isWarning = unifiedIsWarning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VetraM3eTokens.ListHorizontalPadding, vertical = 8.dp),
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().vetraGlassScrollSource(glassState),
                contentPadding = PaddingValues(
                    start = VetraM3eTokens.ListHorizontalPadding,
                    top = if (showUnifiedProgressBar) 4.dp else 12.dp,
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

                if (!hasAccounts) {
                    item(key = "empty_state") {
                        SteamEmptyAccountsCard(onBindClick = { haptics.confirm(); showBindDialog = true })
                    }
                } else if (selectedSection == SteamSection.CONFIRMATIONS) {
                    steamConfirmationsSectionItems(
                        keyPrefix = "confirmations",
                        confirmations = filteredConfirmations,
                        selectedConfirmationIds = selectedConfirmationIds,
                        isBusy = state.isBusy,
                        showEmptyState = true,
                        canRefresh = selected != null,
                        searchQuery = searchQuery,
                        onRefresh = { haptics.segmentTick(); pendingNetworkAction = PendingSteamNetworkAction.RefreshConfirmations },
                        onSelectAll = { haptics.segmentTick(); selectedConfirmationIds = filteredConfirmations.map { it.id }.toSet() },
                        onClearSelection = { haptics.segmentTick(); selectedConfirmationIds = emptySet() },
                        onToggleSelect = { id ->
                            haptics.segmentTick()
                            selectedConfirmationIds = if (id in selectedConfirmationIds) selectedConfirmationIds - id else selectedConfirmationIds + id
                        },
                        onReject = { item -> haptics.reject(); pendingNetworkAction = PendingSteamNetworkAction.RespondConfirmation(item, allow = false) },
                        onAllow = { item -> haptics.confirm(); pendingNetworkAction = PendingSteamNetworkAction.RespondConfirmation(item, allow = true) },
                        onRejectSelected = { items -> haptics.reject(); pendingNetworkAction = PendingSteamNetworkAction.RespondBatchConfirmations(items, allow = false) },
                        onAllowSelected = { items -> haptics.confirm(); pendingNetworkAction = PendingSteamNetworkAction.RespondBatchConfirmations(items, allow = true) },
                    )
                } else if (isCodeListMode) {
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
                                nextCode = state.nextCodeByEntryUuid[acc.entryUuid],
                                isScreenRecordingActive = isScreenRecordingActive,
                                onCopyCode = { code -> haptics.confirm(); onCopyCode(code) },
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
                    steamConfirmationsSectionItems(
                        keyPrefix = "detail_confirmations",
                        confirmations = state.confirmations,
                        selectedConfirmationIds = selectedConfirmationIds,
                        isBusy = state.isBusy,
                        showEmptyState = false,
                        canRefresh = selected != null,
                        searchQuery = "",
                        onRefresh = { haptics.segmentTick(); pendingNetworkAction = PendingSteamNetworkAction.RefreshConfirmations },
                        onSelectAll = { haptics.segmentTick(); selectedConfirmationIds = state.confirmations.map { it.id }.toSet() },
                        onClearSelection = { haptics.segmentTick(); selectedConfirmationIds = emptySet() },
                        onToggleSelect = { id ->
                            haptics.segmentTick()
                            selectedConfirmationIds = if (id in selectedConfirmationIds) selectedConfirmationIds - id else selectedConfirmationIds + id
                        },
                        onReject = { item -> haptics.reject(); pendingNetworkAction = PendingSteamNetworkAction.RespondConfirmation(item, allow = false) },
                        onAllow = { item -> haptics.confirm(); pendingNetworkAction = PendingSteamNetworkAction.RespondConfirmation(item, allow = true) },
                        onRejectSelected = { items -> haptics.reject(); pendingNetworkAction = PendingSteamNetworkAction.RespondBatchConfirmations(items, allow = false) },
                        onAllowSelected = { items -> haptics.confirm(); pendingNetworkAction = PendingSteamNetworkAction.RespondBatchConfirmations(items, allow = true) },
                    )
                }
            }
        }

        val showInternalDetailBack = hasAccounts && selectedSection == SteamSection.CODE && isViewingAccountDetail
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

        val searchPlaceholderRes = if (selectedSection == SteamSection.CONFIRMATIONS) {
            R.string.steam_search_confirmations_placeholder
        } else {
            R.string.steam_search_placeholder
        }
        VetraSearchableGlassTopBar(
            glassState = glassState,
            title = stringResource(R.string.steam_topbar_title),
            searchQuery = searchQuery,
            isSearchExpanded = isSearchExpanded,
            onSearchExpandedChange = { isSearchExpanded = it },
            onSearchQueryChange = { searchQuery = it },
            searchPlaceholder = stringResource(searchPlaceholderRes),
            searchContentDescription = stringResource(R.string.steam_search_action),
            clearSearchContentDescription = stringResource(R.string.steam_search_clear),
            scrolled = listState.canScrollBackward,
            navigationIcon = topBarNavIcon,
            moreContentDescription = stringResource(R.string.steam_more_actions),
            overflowMenuContent = { dismiss ->
                SteamTopBarOverflowMenuContent(
                    selectedSection = selectedSection,
                    hasSelectedAccount = selected != null,
                    pendingConfirmationCount = state.confirmations.size,
                    isBusy = state.isBusy,
                    onDismiss = dismiss,
                    onAddAccount = { haptics.segmentTick(); showBindDialog = true },
                    onAlignTime = { haptics.segmentTick(); pendingNetworkAction = PendingSteamNetworkAction.AlignTime },
                    onRefreshConfirmations = { haptics.segmentTick(); pendingNetworkAction = PendingSteamNetworkAction.RefreshConfirmations },
                    onSelectSection = { section ->
                        haptics.segmentTick()
                        selectedSection = section
                        isViewingAccountDetail = false
                        searchQuery = ""
                        isSearchExpanded = false
                    },
                )
            },
            modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { size ->
                if (size.height > 0 && size.height != measuredTopBarHeightPx) measuredTopBarHeightPx = size.height
            },
        )

        if (hasAccounts) {
            VetraGlassFab(
                glassState = glassState,
                onClick = { haptics.confirm(); showQrLoginDialog = true },
                expanded = false,
                icon = { Icon(VetraIcons.QrCode, contentDescription = stringResource(R.string.steam_qr_login), modifier = Modifier.size(24.dp)) },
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
