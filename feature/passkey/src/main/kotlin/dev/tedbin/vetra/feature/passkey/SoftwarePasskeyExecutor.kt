package dev.tedbin.vetra.feature.passkey

import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.ProviderCreateCredentialRequest
import androidx.credentials.provider.ProviderGetCredentialRequest
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import java.util.Arrays

/**
 * Software KDBX Passkey assertion & registration orchestration with full WebAuthn Level 3 PRF
 * (`KPEX_PASSKEY_HMAC`) extension support.
 */
internal object SoftwarePasskeyExecutor {

    internal fun normalizeUnpaddedBase64Url(raw: String): String =
        raw.trim().replace('+', '-').replace('/', '_').trimEnd('=')

    suspend fun executeAssertion(
        handle: VaultHandle,
        targetEntryUuid: String,
        req: ProviderGetCredentialRequest,
        option: GetPublicKeyCredentialOption,
        credentialIdB64Url: String,
        expectedRpId: String?,
        userVerified: Boolean,
        verifyOrigin: suspend (CallingAppInfo, String) -> ResolvedPasskeyOrigin,
    ): String {
        val parsed = PasskeyWebAuthnBuilder.parseGetRequest(option.requestJson)
            ?: error("Malformed WebAuthn assertion request")
        val normalizedCredId = normalizeUnpaddedBase64Url(credentialIdB64Url)
        val normalizedAllowed = parsed.allowCredentialIds.map(::normalizeUnpaddedBase64Url)
        if (normalizedAllowed.isNotEmpty() && normalizedCredId !in normalizedAllowed) {
            error("Selected credential is not permitted by allowCredentials")
        }
        if (expectedRpId != null && !parsed.rpId.equals(expectedRpId, ignoreCase = true)) {
            error("Request RP ID mismatch")
        }
        val resolved = verifyOrigin(req.callingAppInfo, parsed.rpId)
        if (resolved !is ResolvedPasskeyOrigin.Valid) {
            error((resolved as ResolvedPasskeyOrigin.Rejected).reason)
        }
        val clientDataJson = PasskeyWebAuthnBuilder.buildClientDataJson("webauthn.get", parsed.challenge, resolved.origin)
        val clientDataHash = option.clientDataHash ?: PasskeyWebAuthnBuilder.sha256(clientDataJson)
        val assertion = handle.signPasskeyAssertion(targetEntryUuid, clientDataHash, userVerified = userVerified)

        val prfInputs = parsed.prfRequest?.resolveForCredential(normalizedCredId)
        var prfOutputs: WebAuthnPrfOutputs? = null
        try {
            if (prfInputs != null) {
                val hmacSecret = revealPasskeyHmacSecretBytes(handle, targetEntryUuid)
                if (hmacSecret != null) {
                    try {
                        prfOutputs = PasskeyPrfSupport.evaluatePrfHmacSha256(hmacSecret, prfInputs)
                    } finally {
                        Arrays.fill(hmacSecret, 0.toByte())
                    }
                }
            }
            return PasskeyWebAuthnBuilder.buildGetAssertionResponseJson(
                credentialIdB64Url = normalizedCredId,
                clientDataJson = clientDataJson,
                assertion = assertion,
                prfOutputs = prfOutputs,
            )
        } finally {
            prfOutputs?.zeroize()
        }
    }

    suspend fun executeRegistration(
        handle: VaultHandle,
        req: ProviderCreateCredentialRequest,
        createReq: CreatePublicKeyCredentialRequest,
        expectedRpId: String?,
        userVerified: Boolean,
        verifyOrigin: suspend (CallingAppInfo, String) -> ResolvedPasskeyOrigin,
    ): String {
        if (handle.isReadOnlyLegacyKdbx3()) {
            error("Vault is read-only KDBX 3.1; upgrade to KDBX 4.1 first")
        }
        val parsed = PasskeyWebAuthnBuilder.parseCreateRequest(createReq.requestJson)
            ?: error("Malformed WebAuthn registration request")
        if (expectedRpId != null && !parsed.rpId.equals(expectedRpId, ignoreCase = true)) {
            error("Registration RP ID mismatch")
        }
        val resolved = verifyOrigin(req.callingAppInfo, parsed.rpId)
        if (resolved !is ResolvedPasskeyOrigin.Valid) {
            error((resolved as ResolvedPasskeyOrigin.Rejected).reason)
        }
        val clientDataJson = PasskeyWebAuthnBuilder.buildClientDataJson("webauthn.create", parsed.challenge, resolved.origin)
        val clientDataHash = createReq.clientDataHash ?: PasskeyWebAuthnBuilder.sha256(clientDataJson)
        val registration = handle.createPasskeyEntry(
            rpId = resolved.normalizedRpId,
            userName = parsed.userName,
            userDisplayName = parsed.userDisplayName,
            userHandle = parsed.userHandle,
            clientDataHash = clientDataHash,
            userVerified = userVerified,
            bindToEntryUuid = null,
        )

        var prfOutputs: WebAuthnPrfOutputs? = null
        try {
            if (parsed.hasPrfExtension) {
                val generatedHmac = PasskeyPrfSupport.generateHmacSecretB64Url()
                attachHmacSecretToPasskeyEntry(handle, registration.entryUuid, generatedHmac)
                val initialEval = parsed.prfRequest?.eval
                if (initialEval != null) {
                    val secretBytes = PasskeyPrfSupport.decodeHmacSecretBytes(generatedHmac)
                    if (secretBytes != null) {
                        try {
                            prfOutputs = PasskeyPrfSupport.evaluatePrfHmacSha256(secretBytes, initialEval)
                        } finally {
                            Arrays.fill(secretBytes, 0.toByte())
                        }
                    }
                }
            }
            VetraCredentialProviderService.persistMutationProvider?.invoke()
            return PasskeyWebAuthnBuilder.buildCreateRegistrationResponseJson(
                clientDataJson = clientDataJson,
                registration = registration,
                prfEnabled = parsed.hasPrfExtension,
                prfOutputs = prfOutputs,
            )
        } finally {
            prfOutputs?.zeroize()
        }
    }

    private fun revealPasskeyHmacSecretBytes(handle: VaultHandle, entryUuid: String): ByteArray? {
        for (field in listOf(PasskeyPrfSupport.KPEX_PASSKEY_HMAC_KEY, PasskeyPrfSupport.KPEX_PASSKEY_PRF_SECRET_KEY)) {
            val rawUtf8 = runCatching { handle.revealSecretUtf8(entryUuid, SecretFieldKey.CustomProtected, customFieldName = field) }.getOrNull() ?: continue
            try {
                val decoded = PasskeyPrfSupport.decodeHmacSecretBytes(String(rawUtf8, Charsets.UTF_8))
                if (decoded != null) return decoded
            } finally {
                Arrays.fill(rawUtf8, 0.toByte())
            }
        }
        return null
    }

    private fun attachHmacSecretToPasskeyEntry(
        handle: VaultHandle,
        entryUuid: String,
        hmacB64Url: String,
    ) {
        val detail = handle.getEntryDetail(entryUuid)
        val plain = detail.customFields
            .filter { !it.isProtected && it.plainValue != null }
            .associate { it.key to it.plainValue.orEmpty() }
            .toMutableMap()
        plain[PasskeyPrfSupport.KPEX_PASSKEY_PRF_ENABLED_KEY] = "1"
        val hmacUtf8 = hmacB64Url.toByteArray(Charsets.UTF_8)
        try {
            handle.updateEntry(
                entryUuid,
                EntryDraft(
                    groupUuid = detail.summary.groupUuid,
                    kind = detail.summary.kind,
                    title = detail.summary.title,
                    username = detail.username,
                    passwordUtf8 = null,
                    urls = detail.summary.urls,
                    notes = detail.notes,
                    tags = detail.summary.tags,
                    isFavorite = detail.summary.isFavorite,
                    iconKey = detail.summary.iconKey,
                    totpUriUtf8 = null,
                    plainCustomFields = plain,
                    protectedCustomFieldsUtf8 = mapOf(PasskeyPrfSupport.KPEX_PASSKEY_HMAC_KEY to hmacUtf8),
                    preserveUnlistedProtectedFields = true,
                ),
            )
        } finally {
            Arrays.fill(hmacUtf8, 0.toByte())
        }
    }
}
