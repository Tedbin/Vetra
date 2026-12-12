package dev.tedbin.vetra.feature.passkey

import android.app.PendingIntent
import android.content.Intent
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.security.MessageDigest

/**
 * Android 15–17 CredentialProviderService for Passkeys (Single-KDBX `KPEX_PASSKEY_*`).
 *
 * Security & performance invariants:
 * - Strictly parses WebAuthn `requestJson` using a depth-bounded JSON parser (never regex).
 * - Verifies `callingAppInfo` (package, SHA-256 signing cert, privileged browser origin or DAL)
 *   via [PasskeyOriginResolver] before disclosing any passkeys or allowing passkey creation.
 * - Hot state (vault unlocked): returns up to [MAX_PASSKEY_ENTRIES] (12) `PublicKeyCredentialEntry`
 *   items with `BiometricPromptData` (BIOMETRIC_STRONG) and unique `PendingIntent` request codes.
 * - Cold state (vault locked): returns a single `AuthenticationAction` to unlock the vault.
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
                .setAuthenticationActions(
                    listOf(AuthenticationAction("Unlock Vetra Vault", pi)),
                )
                .build()
            callback.onResult(response)
            return
        }

        val job = serviceScope.launch {
            val certSha256 = extractPrimaryCertSha256(callingAppInfo)
            if (certSha256 == null) {
                callback.onError(GetCredentialUnknownException("Unable to verify caller certificate"))
                return@launch
            }
            val privilegedOrigin = resolvePrivilegedOrigin(callingAppInfo)
            val entries = mutableListOf<PublicKeyCredentialEntry>()

            for (option in request.beginGetCredentialOptions) {
                if (cancellationSignal.isCanceled) {
                    callback.onError(GetCredentialUnknownException("Cancelled"))
                    return@launch
                }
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
                    val intent = Intent(this@VetraCredentialProviderService, CredentialHardwareHostActivity::class.java).apply {
                        putExtra(CredentialHardwareHostActivity.EXTRA_MODE, CredentialHardwareHostActivity.MODE_ASSERT)
                        putExtra(CredentialHardwareHostActivity.EXTRA_ENTRY_UUID, match.entryUuid)
                        putExtra(CredentialHardwareHostActivity.EXTRA_VERIFIED_ORIGIN, resolvedOrigin.origin)
                        putExtra(CredentialHardwareHostActivity.EXTRA_RP_ID, resolvedOrigin.normalizedRpId)
                    }
                    val pi = PendingIntent.getActivity(
                        this@VetraCredentialProviderService,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    val biometricData = BiometricPromptData.Builder()
                        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                        .build()
                    val entry = PublicKeyCredentialEntry.Builder(
                        context = this@VetraCredentialProviderService,
                        username = match.userName.ifBlank { match.rpId },
                        pendingIntent = pi,
                        beginGetPublicKeyCredentialOption = option,
                    )
                        .setDisplayName(match.userDisplayName.ifBlank { match.userName })
                        .setBiometricPromptData(biometricData)
                        .build()
                    entries.add(entry)
                }
                if (entries.size >= MAX_PASSKEY_ENTRIES) break
            }

            val response = BeginGetCredentialResponse.Builder()
                .setCredentialEntries(entries)
                .build()
            callback.onResult(response)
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
            val createEntry = CreateEntry.Builder(
                accountName = "Vetra Single-KDBX Vault",
                pendingIntent = pi,
            )
                .setDescription("Save passkey for ${resolved.normalizedRpId}")
                .build()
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

    private fun extractPrimaryCertSha256(info: CallingAppInfo): ByteArray? = runCatching {
        val signer = info.signingInfo.apkContentsSigners?.firstOrNull() ?: return null
        MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
    }.getOrNull()

    private fun resolvePrivilegedOrigin(info: CallingAppInfo): String? = runCatching {
        info.getOrigin(TrustedBrowserRegistry.buildPrivilegedBrowserAllowlistJson())
    }.getOrNull()

    internal data class ParsedGetRequest(
        val rpId: String,
        val allowCredentialIds: List<String>,
    )

    companion object {
        const val MAX_PASSKEY_ENTRIES: Int = 12

        @Volatile
        var sessionProvider: (() -> VaultSessionController?)? = null

        internal fun parseGetRequestJson(requestJson: String): ParsedGetRequest? {
            val root = StrictWebAuthnJsonParser.parseObject(requestJson) ?: return null
            val rpId = root["rpId"] as? String ?: return null
            val allowCreds = (root["allowCredentials"] as? List<*>)
                ?.mapNotNull { item -> (item as? Map<*, *>)?.get("id") as? String }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            return ParsedGetRequest(rpId = rpId, allowCredentialIds = allowCreds)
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

private class StrictWebAuthnJsonParser(
    private val src: String,
    private val maxDepth: Int = 16,
) {
    private var pos = 0

    fun parseValue(depth: Int = 0): Any? {
        if (depth > maxDepth) error("JSON depth exceeded")
        skipWs()
        if (pos >= src.length) error("EOF")
        return when (src[pos]) {
            '{' -> parseObj(depth + 1)
            '[' -> parseArr(depth + 1)
            '"' -> parseStr()
            't' -> parseLit("true", true)
            'f' -> parseLit("false", false)
            'n' -> parseLit("null", null)
            else -> parseNum()
        }
    }

    private fun parseObj(depth: Int): Map<String, Any?> {
        expect('{')
        val map = LinkedHashMap<String, Any?>()
        skipWs()
        if (peek() == '}') {
            pos++
            return map
        }
        while (true) {
            skipWs()
            val k = parseStr()
            skipWs()
            expect(':')
            map[k] = parseValue(depth)
            skipWs()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return map
                }
                else -> error("Expected ',' or '}'")
            }
        }
    }

    private fun parseArr(depth: Int): List<Any?> {
        expect('[')
        val list = mutableListOf<Any?>()
        skipWs()
        if (peek() == ']') {
            pos++
            return list
        }
        while (true) {
            list.add(parseValue(depth))
            skipWs()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return list
                }
                else -> error("Expected ',' or ']'")
            }
        }
    }

    private fun parseStr(): String {
        expect('"')
        val sb = StringBuilder()
        while (pos < src.length) {
            when (val ch = src[pos++]) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= src.length) error("Unterminated escape")
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) error("Truncated unicode")
                            sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                            pos += 4
                        }
                        else -> error("Invalid escape")
                    }
                }
                else -> sb.append(ch)
            }
        }
        error("Unterminated string")
    }

    private fun parseLit(lit: String, v: Any?): Any? {
        if (!src.startsWith(lit, pos)) error("Expected $lit")
        pos += lit.length
        return v
    }

    private fun parseNum(): Number {
        val start = pos
        while (pos < src.length && src[pos] in "-0123456789.eE+") pos++
        val tok = src.substring(start, pos)
        return tok.toLongOrNull() ?: tok.toDouble()
    }

    private fun skipWs() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'
    private fun expect(c: Char) {
        if (pos >= src.length || src[pos] != c) error("Expected $c")
        pos++
    }

    companion object {
        fun parseObject(json: String): Map<String, Any?>? = runCatching {
            val parser = StrictWebAuthnJsonParser(json)
            val result = parser.parseValue() as? Map<*, *> ?: return null
            @Suppress("UNCHECKED_CAST")
            result as Map<String, Any?>
        }.getOrNull()
    }
}
