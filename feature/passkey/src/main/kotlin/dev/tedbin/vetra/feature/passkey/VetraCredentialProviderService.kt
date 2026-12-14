package dev.tedbin.vetra.feature.passkey

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.biometric.BiometricManager
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.provider.AuthenticationAction
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.BiometricPromptData
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import dev.tedbin.vetra.core.dalverifier.DalVerifier
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.security.MessageDigest

/**
 * Android 15–17 CredentialProviderService for Passkeys (Single-KDBX `KPEX_PASSKEY_*`).
 */
class VetraCredentialProviderService : CredentialProviderService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val originResolver by lazy { PasskeyOriginResolver(DalVerifier()) }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        if (cancellationSignal.isCanceled) {
            callback.onError(GetCredentialUnknownException("Cancelled"))
            return
        }
        val callingAppInfo = request.callingAppInfo
        if (callingAppInfo == null) {
            callback.onError(GetCredentialUnknownException("Missing callingAppInfo"))
            return
        }

        val handle = sessionProvider?.invoke()?.session?.value?.vaultHandle
        if (handle == null || handle.isLocked()) {
            val unlockIntent = Intent(this, CredentialHardwareHostActivity::class.java).apply {
                putExtra(CredentialHardwareHostActivity.EXTRA_MODE, CredentialHardwareHostActivity.MODE_UNLOCK)
            }
            val pi = PendingIntent.getActivity(
                this,
                2001,
                unlockIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val response = BeginGetCredentialResponse.Builder()
                .setAuthenticationActions(listOf(AuthenticationAction("Unlock Vetra Vault", pi)))
                .build()
            callback.onResult(response)
            return
        }

        val job = serviceScope.launch {
            val response = buildUnlockedBeginGetResponse(
                context = this@VetraCredentialProviderService,
                request = request,
                handle = handle,
                originResolver = originResolver,
                isCancelled = { cancellationSignal.isCanceled },
            )
            if (response == null) {
                callback.onError(GetCredentialUnknownException("Unable to verify caller certificate or cancelled"))
            } else {
                callback.onResult(response)
            }
        }
        cancellationSignal.setOnCancelListener { job.cancel() }
    }

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        if (cancellationSignal.isCanceled || request !is BeginCreatePublicKeyCredentialRequest) {
            callback.onError(CreateCredentialUnknownException("Unsupported create request"))
            return
        }
        val callingAppInfo = request.callingAppInfo
        if (callingAppInfo == null) {
            callback.onError(CreateCredentialUnknownException("Missing callingAppInfo"))
            return
        }
        val rpId = parseCreateRpIdFromRequestJson(request.requestJson)
        if (rpId == null) {
            callback.onError(CreateCredentialUnknownException("Invalid WebAuthn creation request JSON"))
            return
        }

        val job = serviceScope.launch {
            val certSha256 = extractPrimaryCertSha256(callingAppInfo)
            if (certSha256 == null) {
                callback.onError(CreateCredentialUnknownException("Unable to verify caller certificate"))
                return@launch
            }
            val privilegedOrigin = resolvePrivilegedOrigin(callingAppInfo)
            val resolved = originResolver.resolve(
                rpId = rpId,
                callingPackageName = callingAppInfo.packageName,
                signingCertSha256Bytes = certSha256,
                privilegedOrigin = privilegedOrigin,
            )
            if (resolved !is ResolvedPasskeyOrigin.Valid) {
                val reason = (resolved as ResolvedPasskeyOrigin.Rejected).reason
                callback.onError(CreateCredentialUnknownException("Caller origin verification failed: $reason"))
                return@launch
            }

            val intent = Intent(this@VetraCredentialProviderService, CredentialHardwareHostActivity::class.java).apply {
                putExtra(CredentialHardwareHostActivity.EXTRA_MODE, CredentialHardwareHostActivity.MODE_CREATE)
                putExtra(CredentialHardwareHostActivity.EXTRA_VERIFIED_ORIGIN, resolved.origin)
                putExtra(CredentialHardwareHostActivity.EXTRA_RP_ID, resolved.normalizedRpId)
            }
            val pi = PendingIntent.getActivity(
                this@VetraCredentialProviderService,
                2200,
                intent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val createEntryBuilder = CreateEntry.Builder(
                accountName = "Vetra Single-KDBX Vault",
                pendingIntent = pi,
            ).setDescription("Save passkey for ${resolved.normalizedRpId}")
            buildSingleTapBiometricPromptData()?.let { createEntryBuilder.setBiometricPromptData(it) }
            val createEntry = createEntryBuilder.build()
            callback.onResult(
                BeginCreateCredentialResponse.Builder()
                    .setCreateEntries(listOf(createEntry))
                    .build(),
            )
        }
        cancellationSignal.setOnCancelListener { job.cancel() }
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>,
    ) {
        callback.onResult(null)
    }

    internal data class ParsedGetRequest(
        val rpId: String,
        val allowCredentialIds: List<String>,
    )

    companion object {
        const val MAX_PASSKEY_ENTRIES: Int = 12
        const val SINGLE_TAP_MIN_SDK: Int = Build.VERSION_CODES.VANILLA_ICE_CREAM

        @Volatile
        var sessionProvider: (() -> VaultSessionController?)? = null

        @Volatile
        var persistMutationProvider: (suspend () -> Unit)? = null

        @Volatile
        var unlockWithPasswordProvider: (suspend (CharArray) -> Result<Unit>)? = null

        internal fun supportsSingleTapBiometricPrompt(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
            sdkInt >= SINGLE_TAP_MIN_SDK

        internal fun buildSingleTapBiometricPromptData(
            sdkInt: Int = Build.VERSION.SDK_INT,
        ): BiometricPromptData? {
            if (!supportsSingleTapBiometricPrompt(sdkInt)) return null
            return runCatching {
                BiometricPromptData.Builder()
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    .build()
            }.getOrNull()
        }

        internal fun extractPrimaryCertSha256(info: CallingAppInfo): ByteArray? = runCatching {
            val signer = info.signingInfo.apkContentsSigners?.firstOrNull() ?: return null
            MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
        }.getOrNull()

        internal fun resolvePrivilegedOrigin(info: CallingAppInfo): String? = runCatching {
            info.getOrigin(TrustedBrowserRegistry.buildPrivilegedBrowserAllowlistJson())
        }.getOrNull()

        internal suspend fun buildUnlockedBeginGetResponse(
            context: Context,
            request: BeginGetCredentialRequest,
            handle: VaultHandle,
            originResolver: PasskeyOriginResolver,
            isCancelled: () -> Boolean = { false },
        ): BeginGetCredentialResponse? {
            val callingAppInfo = request.callingAppInfo ?: return null
            val certSha256 = extractPrimaryCertSha256(callingAppInfo) ?: return null
            val privilegedOrigin = resolvePrivilegedOrigin(callingAppInfo)
            val entries = mutableListOf<PublicKeyCredentialEntry>()

            for (option in request.beginGetCredentialOptions) {
                if (isCancelled()) return null
                if (option !is BeginGetPublicKeyCredentialOption) continue
                val parsedReq = parseGetRequestJson(option.requestJson) ?: continue
                val resolvedOrigin = originResolver.resolve(
                    rpId = parsedReq.rpId,
                    callingPackageName = callingAppInfo.packageName,
                    signingCertSha256Bytes = certSha256,
                    privilegedOrigin = privilegedOrigin,
                )
                if (resolvedOrigin !is ResolvedPasskeyOrigin.Valid) continue

                val matches = runCatching {
                    handle.findPasskeys(resolvedOrigin.normalizedRpId, parsedReq.allowCredentialIds)
                }.getOrDefault(emptyList())

                for (match in matches.take(MAX_PASSKEY_ENTRIES - entries.size)) {
                    val requestCode = 2100 + entries.size
                    val intent = Intent(context, CredentialHardwareHostActivity::class.java).apply {
                        putExtra(CredentialHardwareHostActivity.EXTRA_MODE, CredentialHardwareHostActivity.MODE_ASSERT)
                        putExtra(CredentialHardwareHostActivity.EXTRA_ENTRY_UUID, match.entryUuid)
                        putExtra(CredentialHardwareHostActivity.EXTRA_CREDENTIAL_ID, match.credentialIdB64Url)
                        putExtra(CredentialHardwareHostActivity.EXTRA_VERIFIED_ORIGIN, resolvedOrigin.origin)
                        putExtra(CredentialHardwareHostActivity.EXTRA_RP_ID, resolvedOrigin.normalizedRpId)
                    }
                    val pi = PendingIntent.getActivity(
                        context,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    val entryBuilder = PublicKeyCredentialEntry.Builder(
                        context = context,
                        username = match.userName.ifBlank { match.rpId },
                        pendingIntent = pi,
                        beginGetPublicKeyCredentialOption = option,
                    ).setDisplayName(match.userDisplayName.ifBlank { match.userName })
                    buildSingleTapBiometricPromptData()?.let { entryBuilder.setBiometricPromptData(it) }
                    entries.add(entryBuilder.build())
                }
                if (entries.size >= MAX_PASSKEY_ENTRIES) break
            }

            return BeginGetCredentialResponse.Builder()
                .setCredentialEntries(entries)
                .build()
        }

        internal fun parseGetRequestJson(requestJson: String): ParsedGetRequest? {
            val root = StrictWebAuthnJsonParser.parseObject(requestJson) ?: return null
            val rpId = (root["rpId"] as? String)?.takeIf { it.isNotBlank() } ?: return null
            val allowCreds = (root["allowCredentials"] as? List<*>)
                ?.mapNotNull { item -> (item as? Map<*, *>)?.get("id") as? String }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            return ParsedGetRequest(
                rpId = rpId,
                allowCredentialIds = allowCreds,
            )
        }

        internal fun parseCreateRpIdFromRequestJson(requestJson: String): String? {
            val root = StrictWebAuthnJsonParser.parseObject(requestJson) ?: return null
            val rp = root["rp"] as? Map<*, *> ?: return null
            return rp["id"] as? String
        }

        internal fun extractRpIdFromRequestJson(requestJson: String): String? =
            parseGetRequestJson(requestJson)?.rpId ?: parseCreateRpIdFromRequestJson(requestJson)
    }
}
