package dev.tedbin.vetra

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSearchableGlassTopBar
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryKind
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
 * Unified Authenticator & Passkey management tab:
 * - Segment 0: Live TOTP & Steam Guard codes with glass searchable top bar, brand avatars,
 *   inline TOTP linear progress bar + next-code preview (<= 5s), and offline QR scanning.
 * - Segment 1: Vault-wide Passkey (`KPEX_PASSKEY_*`) management in the same tab.
 */
@Composable
internal fun AuthenticatorTabScreen(
    controller: VetraVaultController,
    handle: VaultHandle,
    glassState: VetraGlassState,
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
    val haptics = rememberVetraHaptics()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val copiedMsg = stringResource(R.string.authenticator_copied)
    val passkeyDeletedMsg = stringResource(R.string.authenticator_passkey_deleted)

    var activeSegment by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf("ALL") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var isImportingQr by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<EntrySummary>>(emptyList()) }
    var passkeys by remember { mutableStateOf<List<PasskeyMatch>>(emptyList()) }
    var otpByUuid by remember { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }
    var nextOtpByUuid by remember { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var isDeletingPasskey by remember { mutableStateOf(false) }
    var showQrSheet by remember { mutableStateOf(false) }
    var qrStatus by remember { mutableStateOf<String?>(null) }
    var qrError by remember { mutableStateOf<String?>(null) }
    val isReadOnly = remember(handle) { runCatching { handle.isReadOnlyLegacyKdbx3() }.getOrDefault(false) }

    LaunchedEffect(externalQrTriggerNonce) {
        if (externalQrTriggerNonce > 0) {
            qrStatus = null
            qrError = null
            showQrSheet = true
            onConsumeQrTrigger()
        }
    }

    LaunchedEffect(handle, reloadNonce) {
        val (loadedEntries, loadedPasskeys) = withContext(Dispatchers.IO) {
            val e = try {
                handle.listEntries(includeRecycleBin = false)
                    .filter { it.hasTotp || it.kind == EntryKind.SteamGuard }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                emptyList()
            }
            val p = try {
                handle.listAllPasskeys()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                emptyList()
            }
            e to p
        }
        entries = loadedEntries
        passkeys = loadedPasskeys
    }

    LaunchedEffect(handle, entries) {
        val uuids = entries.map { it.uuid }
        if (uuids.isEmpty()) return@LaunchedEffect
        while (true) {
            val epochSec = System.currentTimeMillis() / 1000L
            val (currentMap, nextMap) = withContext(Dispatchers.IO) {
                val cur = runCatching { handle.computeOtpBatch(uuids, epochSec) }
                    .getOrDefault(emptyList())
                    .associateBy { it.entryUuid }
                val warningUuids = cur.values
                    .filter { it.remainingSec in 1..5 }
                    .map { it.entryUuid }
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
            delay(1000L)
        }
    }

    val totpCount = remember(entries) { entries.count { it.kind != EntryKind.SteamGuard } }
    val steamCount = remember(entries) { entries.count { it.kind == EntryKind.SteamGuard } }
    val normalizedQuery = searchQuery.trim()
    val filteredEntries = remember(entries, filter, normalizedQuery) {
        val byKind = when (filter) {
            "TOTP" -> entries.filter { it.kind != EntryKind.SteamGuard }
            "STEAM" -> entries.filter { it.kind == EntryKind.SteamGuard }
            else -> entries
        }
        if (normalizedQuery.isEmpty()) {
            byKind
        } else {
            byKind.filter {
                it.title.contains(normalizedQuery, ignoreCase = true) ||
                    it.subtitle.contains(normalizedQuery, ignoreCase = true)
            }
        }
    }
    val filteredPasskeys = remember(passkeys, normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            passkeys
        } else {
            passkeys.filter {
                it.entryTitle.contains(normalizedQuery, ignoreCase = true) ||
                    it.rpId.contains(normalizedQuery, ignoreCase = true) ||
                    it.userName.contains(normalizedQuery, ignoreCase = true) ||
                    it.userDisplayName.contains(normalizedQuery, ignoreCase = true)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
                actions = {
                    if (activeSegment == 0) {
                        IconButton(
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
                        IconButton(onClick = onOpenSteamGuard) {
                            Icon(
                                imageVector = VetraIcons.Key,
                                contentDescription = stringResource(R.string.authenticator_open_steam_guard),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else {
                        IconButton(onClick = onOpenCredentialProviderSettings) {
                            Icon(
                                imageVector = VetraActionIcons.Tune,
                                contentDescription = stringResource(R.string.authenticator_passkey_open_settings),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                },
            )

            AuthenticatorSegmentSelector(
                activeSegment = activeSegment,
                otpCount = entries.size,
                passkeyCount = passkeys.size,
                onSelectSegment = { activeSegment = it },
            )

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
                                haptics.confirm()
                                snackbarHostState.showSnackbar(passkeyDeletedMsg)
                            } else {
                                haptics.reject()
                                snackbarHostState.showSnackbar(
                                    outcome.exceptionOrNull()?.message ?: context.getString(R.string.error_delete_failed),
                                )
                            }
                        }
                    },
                    onOpenCredentialProviderSettings = onOpenCredentialProviderSettings,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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

                if (filteredEntries.isEmpty()) {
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
                        itemsIndexed(filteredEntries, key = { _, item -> item.uuid }) { idx, entry ->
                            val snap = otpByUuid[entry.uuid]
                            val code = snap?.code.orEmpty()
                            AuthenticatorTotpCard(
                                index = idx,
                                count = filteredEntries.size,
                                entry = entry,
                                snapshot = snap,
                                nextSnapshot = nextOtpByUuid[entry.uuid],
                                isScreenRecordingActive = isScreenRecordingActive,
                                onCardClick = {
                                    if (code.isNotBlank()) {
                                        haptics.confirm()
                                        onCopyCode(entry.title, code)
                                        scope.launch { snackbarHostState.showSnackbar("$copiedMsg · ${entry.title}") }
                                    } else {
                                        onOpenEntry(entry.uuid)
                                    }
                                },
                                onCopyClick = {
                                    if (code.isNotBlank()) {
                                        haptics.confirm()
                                        onCopyCode(entry.title, code)
                                        scope.launch { snackbarHostState.showSnackbar("$copiedMsg · ${entry.title}") }
                                    }
                                },
                            )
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
            isBusy = isImportingQr,
            onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
            onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            onSubmitUri = { chars ->
                if (isImportingQr) {
                    chars.fill('\u0000')
                    return@QrScannerSheet
                }
                scope.launch {
                    isImportingQr = true
                    qrError = null
                    qrStatus = null
                    val result = try {
                        importOtpUriIntoVault(context, controller, handle, chars, persistMutation)
                    } finally {
                        isImportingQr = false
                    }
                    result.onSuccess { count ->
                        reloadNonce += 1
                        val msg = context.getString(R.string.authenticator_import_success, count)
                        qrStatus = msg
                        showQrSheet = false
                        haptics.confirm()
                        snackbarHostState.showSnackbar(msg)
                    }.onFailure { err ->
                        haptics.reject()
                        qrError = err.message ?: context.getString(R.string.authenticator_unsupported_uri)
                    }
                }
            },
            onDismiss = { showQrSheet = false },
        )
    }
}
