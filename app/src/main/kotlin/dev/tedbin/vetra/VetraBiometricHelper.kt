package dev.tedbin.vetra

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
import javax.crypto.Cipher

/**
 * Class 3 StrongBox/TEE `BiometricPrompt.CryptoObject` helper for enrolling and unlocking
 * Vetra's sealed composite key slot. All KeyStore/FFI/disk work is offloaded to [Dispatchers.IO].
 */
object VetraBiometricHelper {

    fun enrollBiometric(
        activity: FragmentActivity,
        vaultId: String,
        keyStore: BiometricCompositeKeyStore,
        handle: VaultHandle,
        onSuccess: (HardwareKeystoreTier) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (handle.isLocked()) {
            onError("Unlock the vault before enrolling biometrics")
            return
        }
        activity.lifecycleScope.launch {
            val prep = withContext(Dispatchers.IO) { keyStore.prepareEncryptCipher(vaultId) }
            if (prep !is BiometricCipherPrepResult.Ready) {
                onError(describePrepFailure(prep))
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
                            onError("Authenticated cipher missing")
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
                                }
                            }
                            sealOutcome
                                .onSuccess { onSuccess(prep.tier) }
                                .onFailure { err -> onError(err.message ?: "Failed to seal biometric slot") }
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        onError(errString.toString())
                    }
                },
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Enroll Biometric Unlock")
                .setSubtitle("Hardware-backed Class 3 verification (${prep.tier.name})")
                .setNegativeButtonText("Cancel")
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
    ) {
        activity.lifecycleScope.launch {
            val prep = withContext(Dispatchers.IO) { keyStore.prepareDecryptCipher(vaultId) }
            if (prep !is BiometricCipherPrepResult.Ready) {
                onError(describePrepFailure(prep))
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
                            onError("Authenticated cipher missing")
                            return
                        }
                        onAuthenticatedCipher(cipher)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        onError(errString.toString())
                    }
                },
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Vetra Vault")
                .setSubtitle("Verify with Class 3 biometrics")
                .setNegativeButtonText("Use Master Password")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .build()

            prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(prep.cipher))
        }
    }

    private fun describePrepFailure(result: BiometricCipherPrepResult): String = when (result) {
        BiometricCipherPrepResult.NotEnrolled -> "Biometric unlock is not enrolled for this vault"
        BiometricCipherPrepResult.KeyInvalidatedFallbackToPassword ->
            "Biometric key was invalidated by device security changes; please unlock with Master Password"
        is BiometricCipherPrepResult.Unavailable -> "Biometric hardware unavailable: ${result.reason}"
        is BiometricCipherPrepResult.Ready -> ""
    }
}
