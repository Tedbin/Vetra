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
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import dev.tedbin.vetra.core.session.VaultSessionController

/**
 * Android 15–17 CredentialProviderService for Passkeys (Single-KDBX `KPEX_PASSKEY_*`).
 *
 * Security & performance invariants:
 * - Hot state (vault unlocked): returns up to [MAX_PASSKEY_ENTRIES] (12) `PublicKeyCredentialEntry`
 *   items with `BiometricPromptData` (BIOMETRIC_STRONG) for zero-activity Single-Tap signing.
 * - Cold state (vault locked): returns a single `AuthenticationAction` to unlock the vault.
 * - Strictly caps Binder payload size well under Android's 1MB TransactionTooLargeException limit.
 */
class VetraCredentialProviderService : CredentialProviderService() {

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        if (cancellationSignal.isCanceled) {
            callback.onError(GetCredentialUnknownException("Cancelled"))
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

        val entries = mutableListOf<PublicKeyCredentialEntry>()
        for (option in request.beginGetCredentialOptions) {
            if (option !is BeginGetPublicKeyCredentialOption) continue
            val rpId = extractRpIdFromRequestJson(option.requestJson) ?: continue
            val normalizedRpId = PasskeyRpIdNormalizer.normalizeRpId(rpId) ?: continue
            val matches = runCatching {
                handle.findPasskeys(normalizedRpId, emptyList())
            }.getOrDefault(emptyList())

            for ((idx, match) in matches.take(MAX_PASSKEY_ENTRIES - entries.size).withIndex()) {
                val intent = Intent(this, CredentialHardwareHostActivity::class.java).apply {
                    putExtra(CredentialHardwareHostActivity.EXTRA_MODE, CredentialHardwareHostActivity.MODE_ASSERT)
                    putExtra(CredentialHardwareHostActivity.EXTRA_ENTRY_UUID, match.entryUuid)
                }
                val pi = PendingIntent.getActivity(
                    this,
                    2100 + idx,
                    intent,
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                val biometricData = BiometricPromptData.Builder()
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    .build()
                val entry = PublicKeyCredentialEntry.Builder(
                    context = this,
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

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        if (cancellationSignal.isCanceled || request !is BeginCreatePublicKeyCredentialRequest) {
            callback.onError(CreateCredentialUnknownException("Unsupported create request"))
            return
        }
        val intent = Intent(this, CredentialHardwareHostActivity::class.java).apply {
            putExtra(CredentialHardwareHostActivity.EXTRA_MODE, CredentialHardwareHostActivity.MODE_CREATE)
        }
        val pi = PendingIntent.getActivity(
            this,
            2200,
            intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val createEntry = CreateEntry.Builder(
            accountName = "Vetra Single-KDBX Vault",
            pendingIntent = pi,
        )
            .setDescription("Save passkey to your encrypted KDBX 4.1 vault")
            .build()
        callback.onResult(
            BeginCreateCredentialResponse.Builder()
                .setCreateEntries(listOf(createEntry))
                .build(),
        )
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>,
    ) {
        callback.onResult(null)
    }

    companion object {
        const val MAX_PASSKEY_ENTRIES: Int = 12

        @Volatile
        var sessionProvider: (() -> VaultSessionController?)? = null

        internal fun extractRpIdFromRequestJson(requestJson: String): String? {
            val match = Regex(""""rpId"\s*:\s*"([^"]+)"""").find(requestJson)
            return match?.groupValues?.getOrNull(1)
        }
    }
}
