package dev.tedbin.vetra.feature.steam

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import dev.tedbin.vetra.core.model.SteamTokenPatch
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

private const val FIELD_STEAM_REVOCATION_CODE = "VETRA_STEAM_REVOCATION_CODE"

@Immutable
data class SteamGuardUiState(
    val accounts: List<SteamGuardMetadata> = emptyList(),
    val selectedEntryUuid: String? = null,
    val codeByEntryUuid: Map<String, OtpCodeSnapshot> = emptyMap(),
    val nextCodeByEntryUuid: Map<String, String> = emptyMap(),
    val timeOffsetSec: Long = 0L,
    val confirmations: List<SteamConfirmationItem> = emptyList(),
    val recoveryCodeMasked: Boolean = true,
    val revealedRecoveryCode: String? = null,
    val activeBindMethod: SteamBindMethod = SteamBindMethod.MAFILE,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

sealed interface SteamGuardEvent {
    data object RefreshAccounts : SteamGuardEvent
    data class SelectAccount(val entryUuid: String) : SteamGuardEvent
    data class SelectBindMethod(val method: SteamBindMethod) : SteamGuardEvent
    data class TickOtp(val nowEpochSec: Long) : SteamGuardEvent
    data class AlignSteamTime(val userConsented: Boolean = false) : SteamGuardEvent
    data class RefreshConfirmations(val userConsented: Boolean = false) : SteamGuardEvent
    data class RespondConfirmation(
        val item: SteamConfirmationItem,
        val allow: Boolean,
        val userConsented: Boolean = false,
    ) : SteamGuardEvent
    data class SignQrLoginChallenge(val challengeChars: CharArray) : SteamGuardEvent
    data class UpdateSessionTokens(
        val accessTokenChars: CharArray?,
        val refreshTokenChars: CharArray?,
    ) : SteamGuardEvent
    data class BindSecretOnly(
        val accountName: String,
        val sharedSecretChars: CharArray,
        val identitySecretChars: CharArray? = null,
        val steamIdRaw: String = "",
        val revocationCodeChars: CharArray? = null,
    ) : SteamGuardEvent
    data class BindWithCredentials(
        val accountName: String,
        val passwordChars: CharArray,
        val sharedSecretChars: CharArray? = null,
        val refreshTokenChars: CharArray? = null,
        val steamIdRaw: String = "",
    ) : SteamGuardEvent
    data object RevealRecoveryCode : SteamGuardEvent
    data class ImportMaFileOffline(
        val payloadBytes: ByteArray,
        val passphraseChars: CharArray? = null,
        val manifestBytes: ByteArray? = null,
        val fileName: String = "account.maFile",
        val successMessage: String? = null,
        val defaultErrorMessage: String? = null,
    ) : SteamGuardEvent
    data object HideRecoveryCode : SteamGuardEvent
}

@Composable
fun SteamGuardPresenter(
    handle: VaultHandle,
    events: Flow<SteamGuardEvent>,
    onPersistMutation: suspend () -> Unit = {},
    timeAligner: SteamTimeAligner = remember { SteamTimeAligner() },
    confirmationClient: SteamConfirmationsClient = remember { SteamConfirmationsClient() },
    initialNowEpochSec: Long = System.currentTimeMillis() / 1000L,
    enableTicker: Boolean = true,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): SteamGuardUiState {
    var accounts by remember(handle) { mutableStateOf<List<SteamGuardMetadata>>(emptyList()) }
    var selectedUuid by remember(handle) { mutableStateOf<String?>(null) }
    var codes by remember(handle) { mutableStateOf<Map<String, OtpCodeSnapshot>>(emptyMap()) }
    var nextCodes by remember(handle) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var timeOffsetSec by remember(handle) { mutableStateOf(0L) }
    var confirmations by remember(handle) { mutableStateOf<List<SteamConfirmationItem>>(emptyList()) }
    var recoveryCodeMasked by remember(handle) { mutableStateOf(true) }
    var revealedRecoveryCode by remember(handle) { mutableStateOf<String?>(null) }
    var activeBindMethod by remember(handle) { mutableStateOf(SteamBindMethod.MAFILE) }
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
            recoveryCodeMasked = true
            revealedRecoveryCode = null
            return@LaunchedEffect
        }
        runCatching {
            val loaded = withContext(ioDispatcher) { handle.listSteamAccounts() }
            accounts = loaded
            if (selectedUuid == null || loaded.none { it.entryUuid == selectedUuid }) {
                selectedUuid = loaded.firstOrNull()?.entryUuid
                recoveryCodeMasked = true
                revealedRecoveryCode = null
            }
            errorMessage = null
        }.onFailure { err ->
            errorMessage = SteamSecretSanitizer.sanitizeThrowable(err, "Unable to load Steam accounts")
        }
    }

    LaunchedEffect(handle, accounts, nowEpochSec, timeOffsetSec) {
        if (handle.isLocked() || accounts.isEmpty()) {
            codes = emptyMap(); nextCodes = emptyMap(); return@LaunchedEffect
        }
        runCatching {
            val uuids = accounts.map { it.entryUuid }
            val (cur, nxt) = withContext(ioDispatcher) {
                handle.computeOtpBatch(uuids, nowEpochSec, timeOffsetSec) to
                    handle.computeOtpBatch(uuids, nowEpochSec + 30L, timeOffsetSec)
            }
            codes = cur.associateBy { it.entryUuid }
            nextCodes = nxt.associate { it.entryUuid to it.code }
        }
    }

    LaunchedEffect(handle, events) {
        events.collect { event ->
            when (event) {
                SteamGuardEvent.RefreshAccounts -> reloadTick += 1
                is SteamGuardEvent.SelectAccount -> {
                    selectedUuid = event.entryUuid
                    confirmations = emptyList()
                    recoveryCodeMasked = true
                    revealedRecoveryCode = null
                }
                is SteamGuardEvent.SelectBindMethod -> activeBindMethod = event.method
                is SteamGuardEvent.TickOtp -> nowEpochSec = event.nowEpochSec
                is SteamGuardEvent.AlignSteamTime -> {
                    isBusy = true
                    timeAligner.fetchOffsetSeconds(userConsented = event.userConsented)
                        .onSuccess { offset ->
                            timeOffsetSec = offset
                            statusMessage = "Steam clock offset: ${offset}s"
                            errorMessage = null
                        }
                        .onFailure { err ->
                            errorMessage = SteamSecretSanitizer.sanitizeThrowable(err, "Time alignment failed")
                        }
                    isBusy = false
                }
                is SteamGuardEvent.RefreshConfirmations -> {
                    val account = accounts.firstOrNull { it.entryUuid == selectedUuid } ?: return@collect
                    isBusy = true
                    val aligned = timeAligner.alignedNowEpochSec(timeOffsetSec)
                    confirmationClient.fetchConfirmations(
                        handle = handle,
                        entryUuid = account.entryUuid,
                        steamId = account.steamId,
                        deviceId = account.deviceId,
                        alignedTimeSec = aligned,
                        userConsented = event.userConsented,
                    ).onSuccess { list ->
                        confirmations = list
                        statusMessage = "${list.size} pending confirmation(s)"
                        errorMessage = null
                    }.onFailure { err ->
                        errorMessage = SteamSecretSanitizer.sanitizeThrowable(err, "Failed to load confirmations")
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
                        userConsented = event.userConsented,
                    ).onSuccess { ok ->
                        if (ok) {
                            confirmations = confirmations.filterNot { it.id == event.item.id }
                            statusMessage = if (event.allow) "Confirmation approved" else "Confirmation rejected"
                        } else {
                            errorMessage = "Steam rejected confirmation operation"
                        }
                    }.onFailure { err ->
                        errorMessage = SteamSecretSanitizer.sanitizeThrowable(err, "Confirmation request failed")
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
                        sigBytes = withContext(ioDispatcher) { handle.signSteamLoginApproval(account.entryUuid, bytes) }
                        statusMessage = "Signed Steam QR login challenge (${sigBytes.size} bytes)"
                        errorMessage = null
                    } catch (t: Throwable) {
                        errorMessage = SteamSecretSanitizer.sanitizeThrowable(t, "Failed to sign Steam QR login challenge")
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
                        accessBytes = SteamIdFormatter.toTrimmedZeroizableUtf8Bytes(event.accessTokenChars)
                        refreshBytes = SteamIdFormatter.toTrimmedZeroizableUtf8Bytes(event.refreshTokenChars)
                        val aPatch = accessBytes?.let { SteamTokenPatch.Set(it) } ?: SteamTokenPatch.Keep
                        val rPatch = refreshBytes?.let { SteamTokenPatch.Set(it) } ?: SteamTokenPatch.Keep
                        withContext(ioDispatcher) {
                            handle.updateSteamSessionTokens(account.entryUuid, aPatch, rPatch)
                        }
                        onPersistMutation()
                        statusMessage = "Steam session tokens updated"
                        errorMessage = null
                    } catch (t: Throwable) {
                        errorMessage = SteamSecretSanitizer.sanitizeThrowable(t, "Failed to update Steam session tokens")
                    } finally {
                        event.accessTokenChars?.fill('\u0000')
                        event.refreshTokenChars?.fill('\u0000')
                        accessBytes?.fill(0)
                        refreshBytes?.fill(0)
                        isBusy = false
                    }
                }
                is SteamGuardEvent.BindSecretOnly -> {
                    var payloadBytes: ByteArray? = null
                    isBusy = true
                    try {
                        val accountName = event.accountName.trim()
                        if (accountName.isEmpty() || !SteamIdFormatter.hasNonBlank(event.sharedSecretChars)) {
                            errorMessage = "Account name and Base64 shared_secret are required"
                        } else {
                            payloadBytes = SteamIdFormatter.buildMaFileJsonBytes(
                                accountName = accountName,
                                sharedSecretChars = event.sharedSecretChars,
                                identitySecretChars = event.identitySecretChars,
                                steamIdRaw = event.steamIdRaw,
                                revocationCodeChars = event.revocationCodeChars,
                            )
                            val newUuid = withContext(ioDispatcher) { handle.importSteamMafile(payloadUtf8 = payloadBytes) }
                            onPersistMutation()
                            selectedUuid = newUuid
                            recoveryCodeMasked = true
                            revealedRecoveryCode = null
                            reloadTick += 1
                            statusMessage = "Bound Steam Guard account: $accountName"
                            errorMessage = null
                        }
                    } catch (t: Throwable) {
                        errorMessage = SteamSecretSanitizer.sanitizeThrowable(t, "Failed to bind Steam Guard secret")
                    } finally {
                        event.sharedSecretChars.fill('\u0000')
                        event.identitySecretChars?.fill('\u0000')
                        event.revocationCodeChars?.fill('\u0000')
                        payloadBytes?.fill(0)
                        isBusy = false
                    }
                }
                is SteamGuardEvent.BindWithCredentials -> {
                    var payloadBytes: ByteArray? = null
                    var refreshBytes: ByteArray? = null
                    isBusy = true
                    try {
                        val accountName = event.accountName.trim()
                        val hasPassword = SteamIdFormatter.hasNonBlank(event.passwordChars)
                        val hasSecret = SteamIdFormatter.hasNonBlank(event.sharedSecretChars)
                        val hasRefresh = SteamIdFormatter.hasNonBlank(event.refreshTokenChars)
                        if (accountName.isEmpty() || !hasPassword) {
                            errorMessage = "Account name and password are required"
                        } else if (hasSecret) {
                            payloadBytes = SteamIdFormatter.buildMaFileJsonBytes(
                                accountName = accountName,
                                sharedSecretChars = event.sharedSecretChars!!,
                                steamIdRaw = event.steamIdRaw,
                                refreshTokenChars = event.refreshTokenChars,
                            )
                            val newUuid = withContext(ioDispatcher) { handle.importSteamMafile(payloadUtf8 = payloadBytes) }
                            onPersistMutation()
                            selectedUuid = newUuid
                            recoveryCodeMasked = true
                            revealedRecoveryCode = null
                            reloadTick += 1
                            statusMessage = "Bound Steam Guard credentials: $accountName"
                            errorMessage = null
                        } else if (hasRefresh) {
                            val target = accounts.firstOrNull { it.entryUuid == selectedUuid }
                            if (target == null) {
                                errorMessage = "Select an existing Steam account or provide a Shared Secret to create one"
                            } else {
                                refreshBytes = SteamIdFormatter.toTrimmedZeroizableUtf8Bytes(event.refreshTokenChars)
                                val patch = refreshBytes?.let { SteamTokenPatch.Set(it) } ?: SteamTokenPatch.Keep
                                withContext(ioDispatcher) {
                                    handle.updateSteamSessionTokens(target.entryUuid, SteamTokenPatch.Keep, patch)
                                }
                                onPersistMutation()
                                statusMessage = "Updated Steam session token for ${target.accountName}"
                                errorMessage = null
                            }
                        } else {
                            errorMessage = "Offline credential binding requires a Shared Secret or Refresh Token"
                        }
                    } catch (t: Throwable) {
                        errorMessage = SteamSecretSanitizer.sanitizeThrowable(t, "Failed to bind Steam Guard credentials")
                    } finally {
                        event.passwordChars.fill('\u0000')
                        event.sharedSecretChars?.fill('\u0000')
                        event.refreshTokenChars?.fill('\u0000')
                        payloadBytes?.fill(0)
                        refreshBytes?.fill(0)
                        isBusy = false
                    }
                }
                SteamGuardEvent.RevealRecoveryCode -> {
                    val account = accounts.firstOrNull { it.entryUuid == selectedUuid } ?: return@collect
                    var secretBytes: ByteArray? = null
                    isBusy = true
                    try {
                        secretBytes = withContext(ioDispatcher) {
                            handle.revealSecretUtf8(
                                entryUuid = account.entryUuid,
                                fieldKey = SecretFieldKey.CustomProtected,
                                customFieldName = FIELD_STEAM_REVOCATION_CODE,
                            )
                        }
                        val decoded = secretBytes.decodeToString().trim()
                        if (decoded.isEmpty()) {
                            recoveryCodeMasked = true
                            revealedRecoveryCode = null
                            errorMessage = "No revocation code stored for this account"
                        } else {
                            recoveryCodeMasked = false
                            revealedRecoveryCode = decoded
                            errorMessage = null
                        }
                    } catch (t: Throwable) {
                        errorMessage = SteamSecretSanitizer.sanitizeThrowable(t, "Failed to read revocation code")
                    } finally {
                        secretBytes?.fill(0)
                        isBusy = false
                    }
                }
                is SteamGuardEvent.ImportMaFileOffline -> {
                    var passBytes: ByteArray? = null
                    isBusy = true
                    try {
                        passBytes = SteamIdFormatter.toTrimmedZeroizableUtf8Bytes(event.passphraseChars)
                        val newUuid = withContext(ioDispatcher) {
                            handle.importSteamMafile(
                                payloadUtf8 = event.payloadBytes,
                                passphraseUtf8 = passBytes,
                                sdaManifestJsonUtf8 = event.manifestBytes,
                            )
                        }
                        onPersistMutation()
                        selectedUuid = newUuid
                        recoveryCodeMasked = true
                        revealedRecoveryCode = null
                        reloadTick += 1
                        statusMessage = event.successMessage ?: event.fileName
                        errorMessage = null
                    } catch (t: Throwable) {
                        errorMessage = SteamSecretSanitizer.sanitizeThrowable(
                            t,
                            event.defaultErrorMessage ?: event.fileName,
                        )
                    } finally {
                        event.payloadBytes.fill(0)
                        event.passphraseChars?.fill('\u0000')
                        event.manifestBytes?.fill(0)
                        passBytes?.fill(0)
                        isBusy = false
                    }
                }
                SteamGuardEvent.HideRecoveryCode -> {
                    recoveryCodeMasked = true
                    revealedRecoveryCode = null
                }
            }
        }
    }

    return SteamGuardUiState(
        accounts = accounts,
        selectedEntryUuid = selectedUuid,
        codeByEntryUuid = codes,
        nextCodeByEntryUuid = nextCodes,
        timeOffsetSec = timeOffsetSec,
        confirmations = confirmations,
        recoveryCodeMasked = recoveryCodeMasked,
        revealedRecoveryCode = revealedRecoveryCode,
        activeBindMethod = activeBindMethod,
        isBusy = isBusy,
        statusMessage = statusMessage,
        errorMessage = errorMessage,
    )
}
