package dev.tedbin.vetra

import android.content.Context
import android.content.pm.PackageManager
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import dev.tedbin.vetra.core.session.BiometricCipherPrepResult
import dev.tedbin.vetra.core.session.BiometricCompositeKeyStore
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Arrays
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher

data class BiometricCapability(
    val hardwareAvailable: Boolean,
    val systemEnrolled: Boolean,
    val hasStrongBox: Boolean,
    val unavailableReason: String? = null,
)

/**
 * Class 3 StrongBox/TEE `BiometricPrompt.CryptoObject` helper for enrolling and unlocking
 * Vetra's sealed composite key slot, with localized user-friendly prompts and error mapping.
 */
object VetraBiometricHelper {

    fun inspectDeviceCapability(context: Context): BiometricCapability {
        val hasStrongBox = runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        }.getOrDefault(false)
        val status = runCatching {
            BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        }.getOrDefault(BiometricManager.BIOMETRIC_STATUS_UNKNOWN)

        return when (status) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricCapability(
                hardwareAvailable = true,
                systemEnrolled = true,
                hasStrongBox = hasStrongBox,
            )
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricCapability(
                hardwareAvailable = true,
                systemEnrolled = false,
                hasStrongBox = hasStrongBox,
                unavailableReason = context.getString(R.string.biometric_err_none_enrolled),
            )
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricCapability(
                hardwareAvailable = false,
                systemEnrolled = false,
                hasStrongBox = hasStrongBox,
                unavailableReason = context.getString(R.string.biometric_err_hw_unavailable),
            )
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricCapability(
                hardwareAvailable = false,
                systemEnrolled = false,
                hasStrongBox = hasStrongBox,
                unavailableReason = context.getString(R.string.biometric_err_no_hardware),
            )
            else -> BiometricCapability(
                hardwareAvailable = false,
                systemEnrolled = false,
                hasStrongBox = hasStrongBox,
                unavailableReason = context.getString(R.string.biometric_err_unavailable),
            )
        }
    }

    fun enrollBiometric(
        activity: FragmentActivity,
        vaultId: String,
        keyStore: BiometricCompositeKeyStore,
        handle: VaultHandle,
        onSuccess: (HardwareKeystoreTier) -> Unit,
        onError: (String) -> Unit,
        onCancelled: () -> Unit = {},
    ) {
        if (handle.isLocked()) {
            onError(activity.getString(R.string.biometric_err_unlock_first))
            return
        }
        activity.lifecycleScope.launch {
            val prep = withContext(Dispatchers.IO) { keyStore.prepareEncryptCipher(vaultId) }
            if (prep !is BiometricCipherPrepResult.Ready) {
                onError(describePrepFailure(activity, prep))
                return@launch
            }

            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        val cipher = result.cryptoObject?.cipher
                        if (cipher == null) {
                            onError(activity.getString(R.string.biometric_err_cipher_missing))
                            return
                        }
                        activity.lifecycleScope.launch {
                            val sealOutcome = withContext(Dispatchers.IO) {
                                runCatching {
                                    val rawKey = handle.exportRawCompositeKeyForKeystore()
                                    try {
                                        keyStore.sealCompositeKey(vaultId, cipher, rawKey)
                                    } finally {
                                        Arrays.fill(rawKey, 0.toByte())
                                    }
                                }.onFailure {
                                    keyStore.abortPendingEnrollment(vaultId)
                                }
                            }
                            sealOutcome
                                .onSuccess { onSuccess(prep.tier) }
                                .onFailure { err ->
                                    onError(friendlyErrorMessage(activity, err))
                                }
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        activity.lifecycleScope.launch(Dispatchers.IO) {
                            keyStore.abortPendingEnrollment(vaultId)
                        }
                        if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                            errorCode == BiometricPrompt.ERROR_CANCELED
                        ) {
                            onCancelled()
                            return
                        }
                        onError(errString.toString())
                    }
                },
            )

            val tierLabel = friendlyTierName(activity, prep.tier)
            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle(activity.getString(R.string.biometric_prompt_enroll_title))
                .setSubtitle(activity.getString(R.string.biometric_prompt_enroll_subtitle, tierLabel))
                .setNegativeButtonText(activity.getString(R.string.biometric_prompt_cancel))
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .build()

            prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(prep.cipher))
        }
    }

    fun authenticateForUnlock(
        activity: FragmentActivity,
        vaultId: String,
        keyStore: BiometricCompositeKeyStore,
        onAuthenticatedCipher: (Cipher) -> Unit,
        onError: (String) -> Unit,
        onCancelled: () -> Unit = {},
    ) {
        activity.lifecycleScope.launch {
            val prep = withContext(Dispatchers.IO) { keyStore.prepareDecryptCipher(vaultId) }
            if (prep !is BiometricCipherPrepResult.Ready) {
                onError(describePrepFailure(activity, prep))
                return@launch
            }

            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        val cipher = result.cryptoObject?.cipher
                        if (cipher == null) {
                            onError(activity.getString(R.string.biometric_err_cipher_missing))
                            return
                        }
                        onAuthenticatedCipher(cipher)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                            errorCode == BiometricPrompt.ERROR_CANCELED
                        ) {
                            onCancelled()
                            return
                        }
                        onError(errString.toString())
                    }
                },
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle(activity.getString(R.string.biometric_prompt_unlock_title))
                .setSubtitle(activity.getString(R.string.biometric_prompt_unlock_subtitle))
                .setNegativeButtonText(activity.getString(R.string.biometric_prompt_use_password))
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .build()

            prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(prep.cipher))
        }
    }

    fun friendlyTierName(context: Context, tier: HardwareKeystoreTier): String = when (tier) {
        HardwareKeystoreTier.STRONG_BOX -> context.getString(R.string.biometric_tier_strongbox)
        HardwareKeystoreTier.TEE -> context.getString(R.string.biometric_tier_tee)
        HardwareKeystoreTier.UNAVAILABLE -> context.getString(R.string.biometric_tier_unavailable)
    }

    fun friendlyErrorMessage(context: Context, throwable: Throwable): String {
        val raw = throwable.message.orEmpty()
        return when {
            throwable is KeyPermanentlyInvalidatedException ->
                context.getString(R.string.biometric_err_invalidated)
            throwable is AEADBadTagException || raw.contains("InvalidCredentials", ignoreCase = true) ->
                context.getString(R.string.biometric_err_mismatch)
            raw.contains("Corrupted biometric", ignoreCase = true) ->
                context.getString(R.string.biometric_err_corrupted)
            raw.contains("Vault file not found", ignoreCase = true) ->
                context.getString(R.string.biometric_err_vault_missing)
            // Guard against raw JVM/Rust exception class names leaking to users
            raw.isBlank() ||
                raw.contains("Exception") ||
                raw.contains("Error$") ||
                raw.contains("dev.tedbin.") ||
                raw.contains("javax.crypto.") ||
                raw.contains("android.security.") ||
                raw.contains("uniffi.") ->
                context.getString(R.string.biometric_err_generic_unlock)
            else -> raw
        }
    }

    private fun describePrepFailure(context: Context, result: BiometricCipherPrepResult): String = when (result) {
        BiometricCipherPrepResult.NotEnrolled -> context.getString(R.string.biometric_err_not_enrolled)
        BiometricCipherPrepResult.KeyInvalidatedFallbackToPassword ->
            context.getString(R.string.biometric_err_invalidated)
        is BiometricCipherPrepResult.Unavailable -> context.getString(R.string.biometric_err_unavailable)
        is BiometricCipherPrepResult.Ready -> ""
    }
}
