package dev.tedbin.vetra.feature.passkey

import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.ProviderCreateCredentialRequest
import androidx.credentials.provider.ProviderGetCredentialRequest
import dev.tedbin.vetra.core.vaultapi.VaultHandle

/**
 * Software KDBX Passkey assertion & registration orchestration extracted from
 * [CredentialHardwareHostActivity] so the host Activity stays concise (< 360 lines).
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
        return PasskeyWebAuthnBuilder.buildGetAssertionResponseJson(normalizedCredId, clientDataJson, assertion)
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
        VetraCredentialProviderService.persistMutationProvider?.invoke()
        return PasskeyWebAuthnBuilder.buildCreateRegistrationResponseJson(clientDataJson, registration)
    }
}
