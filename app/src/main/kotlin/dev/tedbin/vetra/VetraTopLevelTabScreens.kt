package dev.tedbin.vetra

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.designsystem.vetraGlassScrollSource
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.PasskeyMatch
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.vault.QrScannerSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Unified Authenticator & Passkey management tab with M3E connected cards, virtualized
 * 1-col/2-col tile toggle, lifecycle-aware shared OTP clock, <5s next-cycle code copy,
 * floating Haze glass header, and dynamic bottom dock clearance.
 */
@Composable
internal fun AuthenticatorTabScreen(
    controller: VetraVaultController,
    handle: VaultHandle,
    glassState: VetraGlassState,
    twoColumn: Boolean = false,
    onToggleTwoColumn: (Boolean) -> Unit = {},
    liveNotificationEnabled: Boolean = false,
    onLiveNotificationEnabledChanged: (Boolean) -> Unit = {},
    externalQrTriggerNonce: Int = 0,
    onConsumeQrTrigger: () -> Unit = {},
    isScreenRecordingActive: Boolean,
    persistMutation: suspend () -> Unit,
    onCopyCode: (label: String, code: String) -> Unit,
    onOpenSteamGuard: () -> Unit,
    onOpenEntry: (String) -> Unit,
    onOpenCredentialProviderSettings: () -> Unit,
    onBeforeLaunchExternalPicker: () -> Unit = {},
    onExternalPickerLaunchFailed: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val haptics = rememberVetraHaptics()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val bottomClearance = LocalVetraBottomDockClearance.current
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val copiedMsg = stringResource(R.string.authenticator_copied)
    val copiedNextMsg = stringResource(R.string.authenticator_copied_next_code)
    val passkeyDeletedMsg = stringResource(R.string.authenticator_passkey_deleted)

    var activeSegment by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf("ALL") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var isImportingQr by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<EntrySummary>>(emptyList()) }
    var steamEntryUuids by remember { mutableStateOf<Set<String>>(emptySet()) }
    var passkeys by remember { mutableStateOf<List<PasskeyMatch>>(emptyList()) }
    var otpByUuid by remember { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }
    var nextOtpByUuid by remember { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }
    var pinnedLiveEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPinEntry by remember { mutableStateOf<EntrySummary?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var isDeletingPasskey by remember { mutableStateOf(false) }
    var showQrSheet by remember { mutableStateOf(false) }
    var qrStatus by remember { mutableStateOf<String?>(null) }
    var qrError by remember { mutableStateOf<String?>(null) }
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val isReadOnly = remember(handle) { runCatching { handle.isReadOnlyLegacyKdbx3() }.getOrDefault(false) }

    fun handleResolvedCopy(entry: EntrySummary, resolution: CopyableOtpResolution) {
        if (isScreenRecordingActive) return
        if (resolution.code.isBlank()) {
            if (isSteamAuthenticatorEntry(entry, steamEntryUuids)) onOpenSteamGuard() else onOpenEntry(entry.uuid)
            return
        }
        haptics.confirm()
        onCopyCode(entry.title, resolution.code)
        val prefix = if (resolution.copiedNextCycle) copiedNextMsg else copiedMsg
        scope.launch { snackbarHostState.showSnackbar("$prefix · ${entry.title}") }
    }

    fun updateLiveNotification(entry: EntrySummary, snap: OtpCodeSnapshot) {
        AuthenticatorLiveNotificationController.showOrUpdate(
            context,
            LiveOtpNotificationPayload(entry.uuid, entry.title, entry.subtitle, snap.code, snap.remainingSec, snap.periodSec),
        )
    }

    fun completePin(entry: EntrySummary) {
        val snap = otpByUuid[entry.uuid]
        pinnedLiveEntryId = entry.uuid
        onLiveNotificationEnabledChanged(true)
        if (snap != null) updateLiveNotification(entry, snap)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val target = pendingPinEntry
        pendingPinEntry = null
        if (granted && target != null) {
            completePin(target)
        } else if (!granted) {
            haptics.reject()
            scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.authenticator_live_notification_permission_missing)) }
        }
    }

    fun handleTogglePin(entry: EntrySummary) {
        if (pinnedLiveEntryId == entry.uuid) {
            pinnedLiveEntryId = null
            AuthenticatorLiveNotificationController.dismiss(context)
            onLiveNotificationEnabledChanged(false)
            return
        }
        if (AuthenticatorLiveNotificationController.hasNotificationPermission(context)) {
            completePin(entry)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pendingPinEntry = entry
            onBeforeLaunchExternalPicker()
            runCatching {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }.onFailure {
                pendingPinEntry = null
                onExternalPickerLaunchFailed()
            }
        } else {
            haptics.reject()
            scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.authenticator_live_notification_permission_missing)) }
        }
    }

    LaunchedEffect(externalQrTriggerNonce) {
        if (externalQrTriggerNonce > 0) {
            qrStatus = null; qrError = null; showQrSheet = true; onConsumeQrTrigger()
        }
    }

    LaunchedEffect(handle, reloadNonce) {
        val (unified, loadedPasskeys) = withContext(Dispatchers.IO) {
            val allEntries = try {
                handle.listEntries(includeRecycleBin = false)
            } catch (ce: CancellationException) { throw ce } catch (_: Exception) { emptyList() }
            val steamAccounts = try {
                handle.listSteamAccounts()
            } catch (ce: CancellationException) { throw ce } catch (_: Exception) { emptyList() }
            val p = try {
                handle.listAllPasskeys()
            } catch (ce: CancellationException) { throw ce } catch (_: Exception) { emptyList() }
            unifyAuthenticatorEntries(allEntries, steamAccounts) to p
        }
        entries = unified.entries
        steamEntryUuids = unified.steamEntryUuids
        passkeys = loadedPasskeys
    }

    // Single lifecycle-aware shared clock: pauses cleanly when backgrounded (< STARTED)
    LaunchedEffect(lifecycleOwner, handle, entries, pinnedLiveEntryId, liveNotificationEnabled) {
        val uuids = entries.map { it.uuid }
        if (uuids.isEmpty()) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val nowMs = System.currentTimeMillis()
                val epochSec = nowMs / 1000L
                val (currentMap, nextMap) = withContext(Dispatchers.IO) {
                    val cur = runCatching { handle.computeOtpBatch(uuids, epochSec) }
                        .getOrDefault(emptyList())
                        .associateBy { it.entryUuid }
                    val warningUuids = cur.values.filter { it.remainingSec in 1..5 }.map { it.entryUuid }
                    val nxt = if (warningUuids.isNotEmpty()) {
                        runCatching { handle.computeOtpBatch(warningUuids, epochSec + 6L) }
                            .getOrDefault(emptyList())
                            .associateBy { it.entryUuid }
                    } else {
                        emptyMap()
                    }
                    cur to nxt
                }
                otpByUuid = currentMap
                nextOtpByUuid = nextMap
                val pinnedId = pinnedLiveEntryId
                if (pinnedId != null && liveNotificationEnabled) {
                    val entry = entries.firstOrNull { it.uuid == pinnedId }
                    val snap = currentMap[pinnedId]
                    if (entry != null && snap != null) updateLiveNotification(entry, snap)
                }
                val nextTickDelayMs = (1000L - (System.currentTimeMillis() % 1000L)).coerceIn(50L, 1000L)
                delay(nextTickDelayMs)
            }
        }
    }

    val (totpCount, steamCount) = remember(entries, steamEntryUuids) {
        countAuthenticatorSegments(entries, steamEntryUuids)
    }
    val normalizedQuery = searchQuery.trim()
    val filteredEntries = remember(entries, steamEntryUuids, filter, normalizedQuery) {
        filterAuthenticatorEntries(entries, steamEntryUuids, filter, normalizedQuery)
    }
    val filteredPasskeys = remember(passkeys, normalizedQuery) {
        if (normalizedQuery.isEmpty()) passkeys else passkeys.filter {
            it.entryTitle.contains(normalizedQuery, ignoreCase = true) ||
                it.rpId.contains(normalizedQuery, ignoreCase = true) ||
                it.userName.contains(normalizedQuery, ignoreCase = true) ||
                it.userDisplayName.contains(normalizedQuery, ignoreCase = true)
        }
    }

    val totpListState = rememberLazyListState()
    val totpGridState = rememberLazyGridState()
    val passkeyListState = rememberLazyListState()
    val topBarHeightDp = with(density) {
        if (measuredTopBarHeightPx > 0) {
            measuredTopBarHeightPx.toDp()
        } else {
            VetraTopBarTokens.ContentHeight + statusBarTopPadding
        }
    }
    val scrollContentPadding = PaddingValues(
        start = VetraM3eTokens.ListHorizontalPadding,
        end = VetraM3eTokens.ListHorizontalPadding,
        top = topBarHeightDp + 8.dp,
        bottom = bottomClearance + 16.dp,
    )
    val isScrolled = when {
        activeSegment == 1 -> passkeyListState.canScrollBackward
        twoColumn -> totpGridState.canScrollBackward
        else -> totpListState.canScrollBackward
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Scrollable content layer tagged with vetraGlassScrollSource beneath the overlay top bar
        if (activeSegment == 1) {
            AuthenticatorPasskeySection(
                passkeys = filteredPasskeys,
                isReadOnly = isReadOnly,
                isBusy = isDeletingPasskey,
                onOpenEntry = onOpenEntry,
                onDeletePasskey = { target ->
                    scope.launch {
                        isDeletingPasskey = true
                        val outcome = try {
                            withContext(Dispatchers.IO) { handle.deletePasskey(target.entryUuid) }
                            persistMutation()
                            reloadNonce += 1
                            Result.success(Unit)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (err: Exception) {
                            Result.failure(err)
                        } finally {
                            isDeletingPasskey = false
                        }
                        if (outcome.isSuccess) {
                            haptics.confirm(); snackbarHostState.showSnackbar(passkeyDeletedMsg)
                        } else {
                            haptics.reject()
                            snackbarHostState.showSnackbar(outcome.exceptionOrNull()?.message ?: context.getString(R.string.error_delete_failed))
                        }
                    }
                },
                onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
                listState = passkeyListState,
                contentPadding = scrollContentPadding,
                headerContent = {
                    item(key = "passkey_header_controls") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VetraScreenRecordingBanner(
                                visible = isScreenRecordingActive,
                                message = stringResource(R.string.authenticator_screen_recording_banner),
                            )
                            AuthenticatorSegmentSelector(activeSegment, entries.size, passkeys.size) { activeSegment = it }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassScrollSource(glassState),
            )
        } else if (twoColumn && filteredEntries.isNotEmpty()) {
            AuthenticatorTotpTileGrid(
                entries = filteredEntries,
                steamEntryUuids = steamEntryUuids,
                snapshots = otpByUuid,
                nextSnapshots = nextOtpByUuid,
                isScreenRecordingActive = isScreenRecordingActive,
                pinnedEntryId = pinnedLiveEntryId,
                onCardClick = { entry ->
                    if (isSteamAuthenticatorEntry(entry, steamEntryUuids)) onOpenSteamGuard() else onOpenEntry(entry.uuid)
                },
                onCopyResolved = ::handleResolvedCopy,
                onPinLiveNotification = ::handleTogglePin,
                gridState = totpGridState,
                contentPadding = scrollContentPadding,
                headerContent = {
                    item(key = "totp_grid_header", span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VetraScreenRecordingBanner(
                                visible = isScreenRecordingActive,
                                message = stringResource(R.string.authenticator_screen_recording_banner),
                            )
                            AuthenticatorSegmentSelector(activeSegment, entries.size, passkeys.size) { activeSegment = it }
                            AuthenticatorFilterRow(filter, entries.size, totpCount, steamCount) { filter = it }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassScrollSource(glassState),
            )
        } else {
            LazyColumn(
                state = totpListState,
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassScrollSource(glassState),
                contentPadding = scrollContentPadding,
                verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
            ) {
                item(key = "totp_list_header") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VetraScreenRecordingBanner(
                            visible = isScreenRecordingActive,
                            message = stringResource(R.string.authenticator_screen_recording_banner),
                        )
                        AuthenticatorSegmentSelector(activeSegment, entries.size, passkeys.size) { activeSegment = it }
                        AuthenticatorFilterRow(filter, entries.size, totpCount, steamCount) { filter = it }
                    }
                }
                if (filteredEntries.isEmpty()) {
                    item(key = "totp_empty_state") {
                        AuthenticatorEmptyStateCard(
                            isSearchActive = normalizedQuery.isNotEmpty(),
                            isSteamFilter = filter == "STEAM",
                            onActionClick = {
                                if (filter == "STEAM") onOpenSteamGuard() else { qrStatus = null; qrError = null; showQrSheet = true }
                            },
                        )
                    }
                } else {
                    itemsIndexed(filteredEntries, key = { _, item -> item.uuid }) { _, entry ->
                        val snap = otpByUuid[entry.uuid]
                        val nextSnap = nextOtpByUuid[entry.uuid]
                        val isSteam = isSteamAuthenticatorEntry(entry, steamEntryUuids)
                        val copyNow = {
                            val resolved = resolveCopyableOtpCode(snap?.code.orEmpty(), nextSnap?.code, snap?.remainingSec ?: 0)
                            handleResolvedCopy(entry, resolved)
                        }
                        AuthenticatorTotpCard(
                            index = 0,
                            count = 1,
                            entry = entry,
                            isSteam = isSteam,
                            snapshot = snap,
                            nextSnapshot = nextSnap,
                            isScreenRecordingActive = isScreenRecordingActive,
                            onCardClick = copyNow,
                            onCopyClick = copyNow,
                            onCopyResolved = { resolution -> handleResolvedCopy(entry, resolution) },
                            onPinLiveNotification = { handleTogglePin(entry) },
                            isPinnedLiveNotification = pinnedLiveEntryId == entry.uuid,
                        )
                    }
                }
            }
        }

        // Floating glass top bar overlaid above the scrollable source layer (§4.1)
        VetraSearchableGlassTopBar(
            glassState = glassState,
            title = stringResource(R.string.authenticator_title),
            badgeCount = if (activeSegment == 0) entries.size else passkeys.size,
            searchQuery = searchQuery,
            isSearchExpanded = isSearchExpanded,
            onSearchExpandedChange = { isSearchExpanded = it },
            onSearchQueryChange = { searchQuery = it },
            searchPlaceholder = stringResource(R.string.authenticator_search_hint),
            searchContentDescription = stringResource(R.string.authenticator_search_action),
            clearSearchContentDescription = stringResource(R.string.authenticator_clear_search),
            moreContentDescription = stringResource(R.string.common_more),
            scrolled = isScrolled,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { measuredTopBarHeightPx = it.height },
            actions = {
                if (activeSegment == 0) {
                    if (steamCount > 0) {
                        IconButton(onClick = { haptics.segmentTick(); onOpenSteamGuard() }) {
                            Icon(VetraIcons.Security, stringResource(R.string.authenticator_open_steam_guard), modifier = Modifier.size(20.dp))
                        }
                    }
                    IconButton(onClick = { haptics.segmentTick(); qrStatus = null; qrError = null; showQrSheet = true }) {
                        Icon(VetraIcons.QrCode, stringResource(R.string.authenticator_import_qr), modifier = Modifier.size(20.dp))
                    }
                } else {
                    IconButton(onClick = { haptics.segmentTick(); onOpenCredentialProviderSettings() }) {
                        Icon(VetraActionIcons.Tune, stringResource(R.string.authenticator_passkey_open_settings), modifier = Modifier.size(20.dp))
                    }
                }
            },
            overflowMenuContent = if (activeSegment == 0) {
                { dismiss ->
                    DropdownMenuItem(
                        text = { Text(stringResource(if (twoColumn) R.string.authenticator_layout_list else R.string.authenticator_layout_tiles)) },
                        leadingIcon = { Icon(if (twoColumn) VetraExtraIcons.Sort else VetraActionIcons.Badge, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { haptics.segmentTick(); onToggleTwoColumn(!twoColumn); dismiss() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.authenticator_open_steam_guard)) },
                        leadingIcon = { Icon(VetraIcons.Key, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { haptics.segmentTick(); dismiss(); onOpenSteamGuard() },
                    )
                }
            } else null,
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomClearance, start = 16.dp, end = 16.dp),
        )
    }

    if (showQrSheet) {
        QrScannerSheet(
            isScreenRecordingActive = isScreenRecordingActive,
            statusMessage = qrStatus,
            errorMessage = qrError,
            isBusy = isImportingQr,
            onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
            onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            onSubmitUri = { chars ->
                if (isImportingQr) { chars.fill('\u0000'); return@QrScannerSheet }
                scope.launch {
                    isImportingQr = true; qrError = null; qrStatus = null
                    val result = try { importOtpUriIntoVault(context, controller, handle, chars, persistMutation) } finally { isImportingQr = false }
                    result.onSuccess { count ->
                        reloadNonce += 1
                        val msg = context.getString(R.string.authenticator_import_success, count)
                        qrStatus = msg; showQrSheet = false; haptics.confirm(); snackbarHostState.showSnackbar(msg)
                    }.onFailure { err ->
                        haptics.reject(); qrError = err.message ?: context.getString(R.string.authenticator_unsupported_uri)
                    }
                }
            },
            onDismiss = { showQrSheet = false },
        )
    }
}
