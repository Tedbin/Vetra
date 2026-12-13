package dev.tedbin.vetra

import android.content.Context
import android.content.pm.PackageManager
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

data class BiometricCapability(
    val hardwareAvailable: Boolean,
    val systemEnrolled: Boolean,
    val hasStrongBox: Boolean,
    val unavailableReason: String? = null,
)

/**
 * Class 3 StrongBox/TEE `BiometricPrompt.CryptoObject` helper for enrolling and unlocking
 * Vetra's sealed composite key slot. All KeyStore/FFI/disk work is offloaded to [Dispatchers.IO].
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
                unavailableReason = "No Class 3 biometrics enrolled in Android Settings",
            )
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricCapability(
                hardwareAvailable = false,
                systemEnrolled = false,
                hasStrongBox = hasStrongBox,
                unavailableReason = "Biometric sensor temporarily unavailable",
            )
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricCapability(
                hardwareAvailable = false,
                systemEnrolled = false,
                hasStrongBox = hasStrongBox,
                unavailableReason = "No Class 3 biometric hardware detected",
            )
            else -> BiometricCapability(
                hardwareAvailable = false,
                systemEnrolled = false,
                hasStrongBox = hasStrongBox,
                unavailableReason = "Class 3 biometrics unavailable (status=$status)",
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
                        if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                        ) {
                            onError(errString.toString())
                        }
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
                        if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                        ) {
                            onError(errString.toString())
                        }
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
