package dev.tedbin.vetra.feature.steam

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import dev.tedbin.vetra.core.model.SteamTokenPatch
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Immutable
data class SteamGuardUiState(
    val accounts: List<SteamGuardMetadata> = emptyList(),
    val selectedEntryUuid: String? = null,
    val codeByEntryUuid: Map<String, OtpCodeSnapshot> = emptyMap(),
    val timeOffsetSec: Long = 0L,
    val confirmations: List<SteamConfirmationItem> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

sealed interface SteamGuardEvent {
    data object RefreshAccounts : SteamGuardEvent
    data class SelectAccount(val entryUuid: String) : SteamGuardEvent
    data class TickOtp(val nowEpochSec: Long) : SteamGuardEvent
    data object AlignSteamTime : SteamGuardEvent
    data object RefreshConfirmations : SteamGuardEvent
    data class RespondConfirmation(val item: SteamConfirmationItem, val allow: Boolean) : SteamGuardEvent
    data class SignQrLoginChallenge(val challengeChars: CharArray) : SteamGuardEvent
    data class UpdateSessionTokens(
        val accessTokenChars: CharArray?,
        val refreshTokenChars: CharArray?,
    ) : SteamGuardEvent
}

@Composable
fun SteamGuardPresenter(
    handle: VaultHandle,
    events: Flow<SteamGuardEvent>,
    onPersistMutation: suspend () -> Unit = {},
    timeAligner: SteamTimeAligner = remember { SteamTimeAligner() },
    confirmationClient: SteamConfirmationClient = remember { SteamConfirmationClient() },
    initialNowEpochSec: Long = System.currentTimeMillis() / 1000L,
    enableTicker: Boolean = true,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): SteamGuardUiState {
    var accounts by remember(handle) { mutableStateOf<List<SteamGuardMetadata>>(emptyList()) }
    var selectedUuid by remember(handle) { mutableStateOf<String?>(null) }
    var codes by remember(handle) { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }
    var timeOffsetSec by remember(handle) { mutableStateOf(0L) }
    var confirmations by remember(handle) { mutableStateOf<List<SteamConfirmationItem>>(emptyList()) }
    var isBusy by remember(handle) { mutableStateOf(false) }
    var statusMessage by remember(handle) { mutableStateOf<String?>(null) }
    var errorMessage by remember(handle) { mutableStateOf<String?>(null) }
    var nowEpochSec by remember(handle) { mutableStateOf(initialNowEpochSec) }
    var reloadTick by remember(handle) { mutableStateOf(0) }

    LaunchedEffect(handle, enableTicker) {
        if (!enableTicker) return@LaunchedEffect
        while (true) {
            delay(1_000L)
            nowEpochSec = System.currentTimeMillis() / 1000L
        }
    }

    LaunchedEffect(handle, reloadTick) {
        if (handle.isLocked()) {
            accounts = emptyList()
            codes = emptyMap()
            confirmations = emptyList()
            return@LaunchedEffect
        }
        runCatching {
            val loaded = withContext(ioDispatcher) { handle.listSteamAccounts() }
            accounts = loaded
            if (selectedUuid == null || loaded.none { it.entryUuid == selectedUuid }) {
                selectedUuid = loaded.firstOrNull()?.entryUuid
            }
            errorMessage = null
        }.onFailure { err ->
            errorMessage = err.message ?: "Unable to load Steam accounts"
        }
    }

    LaunchedEffect(handle, accounts, nowEpochSec, timeOffsetSec) {
        if (handle.isLocked() || accounts.isEmpty()) {
            codes = emptyMap()
            return@LaunchedEffect
        }
        runCatching {
            val snapshots = withContext(ioDispatcher) {
                handle.computeOtpBatch(
                    entryUuids = accounts.map { it.entryUuid },
                    nowEpochSec = nowEpochSec,
                    steamTimeOffsetSec = timeOffsetSec,
                )
            }
            codes = snapshots.associateBy { it.entryUuid }
        }
    }

    LaunchedEffect(handle, events) {
        events.collect { event ->
            when (event) {
                SteamGuardEvent.RefreshAccounts -> reloadTick += 1
                is SteamGuardEvent.SelectAccount -> {
                    selectedUuid = event.entryUuid
                    confirmations = emptyList()
                }
                is SteamGuardEvent.TickOtp -> nowEpochSec = event.nowEpochSec
                SteamGuardEvent.AlignSteamTime -> {
                    isBusy = true
                    timeAligner.fetchOffsetSeconds()
                        .onSuccess { offset ->
                            timeOffsetSec = offset
                            statusMessage = "Steam clock offset: ${offset}s"
                            errorMessage = null
                        }
                        .onFailure { err ->
                            errorMessage = err.message ?: "Time alignment failed"
                        }
                    isBusy = false
                }
                SteamGuardEvent.RefreshConfirmations -> {
                    val account = accounts.firstOrNull { it.entryUuid == selectedUuid } ?: return@collect
                    isBusy = true
                    val aligned = timeAligner.alignedNowEpochSec(timeOffsetSec)
                    confirmationClient.fetchConfirmations(
                        handle = handle,
                        entryUuid = account.entryUuid,
                        steamId = account.steamId,
                        deviceId = account.deviceId,
                        alignedTimeSec = aligned,
                    ).onSuccess { list ->
                        confirmations = list
                        statusMessage = "${list.size} pending confirmation(s)"
                        errorMessage = null
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Failed to load confirmations"
                    }
                    isBusy = false
                }
                is SteamGuardEvent.RespondConfirmation -> {
                    val account = accounts.firstOrNull { it.entryUuid == selectedUuid } ?: return@collect
                    isBusy = true
                    val aligned = timeAligner.alignedNowEpochSec(timeOffsetSec)
                    confirmationClient.respondToConfirmation(
                        handle = handle,
                        entryUuid = account.entryUuid,
                        steamId = account.steamId,
                        deviceId = account.deviceId,
                        confirmation = event.item,
                        allow = event.allow,
                        alignedTimeSec = aligned,
                    ).onSuccess { ok ->
                        if (ok) {
                            confirmations = confirmations.filterNot { it.id == event.item.id }
                            statusMessage = if (event.allow) "Confirmation approved" else "Confirmation rejected"
                        } else {
                            errorMessage = "Steam rejected confirmation operation"
                        }
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Confirmation request failed"
                    }
                    isBusy = false
                }
                is SteamGuardEvent.SignQrLoginChallenge -> {
                    val account = accounts.firstOrNull { it.entryUuid == selectedUuid }
                    var payloadBytes: ByteArray? = null
                    var sigBytes: ByteArray? = null
                    isBusy = true
                    try {
                        if (account == null) return@collect
                        payloadBytes = event.challengeChars.toZeroizableUtf8Bytes()
                        val bytes = payloadBytes
                        sigBytes = withContext(ioDispatcher) {
                            handle.signSteamLoginApproval(account.entryUuid, bytes)
                        }
                        statusMessage = "Signed Steam QR login challenge (${sigBytes.size} bytes)"
                        errorMessage = null
                    } catch (t: Throwable) {
                        errorMessage = t.message ?: "Failed to sign Steam QR login challenge"
                    } finally {
                        event.challengeChars.fill('\u0000')
                        payloadBytes?.fill(0)
                        sigBytes?.fill(0)
                        isBusy = false
                    }
                }
                is SteamGuardEvent.UpdateSessionTokens -> {
                    val account = accounts.firstOrNull { it.entryUuid == selectedUuid }
                    var accessBytes: ByteArray? = null
                    var refreshBytes: ByteArray? = null
                    isBusy = true
                    try {
                        if (account == null) return@collect
                        accessBytes = event.accessTokenChars?.toZeroizableUtf8Bytes()
                        refreshBytes = event.refreshTokenChars?.toZeroizableUtf8Bytes()
                        val aPatch = accessBytes?.let { SteamTokenPatch.Set(it) } ?: SteamTokenPatch.Keep
                        val rPatch = refreshBytes?.let { SteamTokenPatch.Set(it) } ?: SteamTokenPatch.Keep
                        withContext(ioDispatcher) {
                            handle.updateSteamSessionTokens(
                                entryUuid = account.entryUuid,
                                accessToken = aPatch,
                                refreshToken = rPatch,
                            )
                        }
                        onPersistMutation()
                        statusMessage = "Steam session tokens updated"
                        errorMessage = null
                    } catch (t: Throwable) {
                        errorMessage = t.message ?: "Failed to update Steam session tokens"
                    } finally {
                        event.accessTokenChars?.fill('\u0000')
                        event.refreshTokenChars?.fill('\u0000')
                        accessBytes?.fill(0)
                        refreshBytes?.fill(0)
                        isBusy = false
                    }
                }
            }
        }
    }

    return SteamGuardUiState(
        accounts = accounts,
        selectedEntryUuid = selectedUuid,
        codeByEntryUuid = codes,
        timeOffsetSec = timeOffsetSec,
        confirmations = confirmations,
        isBusy = isBusy,
        statusMessage = statusMessage,
        errorMessage = errorMessage,
    )
}
