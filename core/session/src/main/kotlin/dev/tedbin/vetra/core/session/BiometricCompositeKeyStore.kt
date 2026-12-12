package dev.tedbin.vetra.core.session

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

enum class HardwareKeystoreTier {
    STRONG_BOX,
    TEE,
    UNAVAILABLE,
}

sealed interface BiometricCipherPrepResult {
    data class Ready(val cipher: Cipher, val tier: HardwareKeystoreTier) : BiometricCipherPrepResult
    data object NotEnrolled : BiometricCipherPrepResult
    data object KeyInvalidatedFallbackToPassword : BiometricCipherPrepResult
    data class Unavailable(val reason: String) : BiometricCipherPrepResult
}

/**
 * Hardware-backed Android Keystore wrapper for per-unlock StrongBox/TEE sealing of
 * pre-KDF `raw_composite_key` bytes.
 *
 * Security invariants:
 * - Uses `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` so every single
 *   encrypt/decrypt requires an explicit `BiometricPrompt.CryptoObject` Class 3 biometric auth
 *   (zero timed validity window).
 * - Prefers StrongBox (`setIsStrongBoxBacked(true)`), cleanly degrading to TEE on devices
 *   without StrongBox and reporting the exact [HardwareKeystoreTier] for Settings visibility.
 * - Catches [KeyPermanentlyInvalidatedException] and automatically deletes both the Keystore
 *   alias and the sealed slot file before falling back to master password unlock.
 */
class BiometricCompositeKeyStore(
    private val baseDir: File,
) {
    private val slotDir = File(baseDir, "biometric_slots").apply { mkdirs() }

    fun hasSlot(vaultId: String): Boolean = slotFile(vaultId).isFile

    fun hardwareTier(vaultId: String): HardwareKeystoreTier {
        return runCatching {
            val key = loadSecretKey(aliasFor(vaultId)) ?: return HardwareKeystoreTier.UNAVAILABLE
            inspectKeyTier(key)
        }.getOrDefault(HardwareKeystoreTier.UNAVAILABLE)
    }

    fun prepareEncryptCipher(vaultId: String): BiometricCipherPrepResult {
        val alias = aliasFor(vaultId)
        return try {
            deleteKeystoreAlias(alias)
            val (key, tier) = generateBiometricKey(alias)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            BiometricCipherPrepResult.Ready(cipher = cipher, tier = tier)
        } catch (e: KeyPermanentlyInvalidatedException) {
            clearSlot(vaultId)
            BiometricCipherPrepResult.KeyInvalidatedFallbackToPassword
        } catch (e: Exception) {
            BiometricCipherPrepResult.Unavailable(e.message ?: "Keystore unavailable")
        }
    }

    /**
     * Seals `rawCompositeKey` with an authenticated encrypt [Cipher] from `BiometricPrompt.CryptoObject`.
     * Zeroes its internal copy of `rawCompositeKey` in `finally`.
     */
    fun sealCompositeKey(
        vaultId: String,
        authenticatedCipher: Cipher,
        rawCompositeKey: ByteArray,
    ) {
        val copy = rawCompositeKey.copyOf()
        try {
            val iv = authenticatedCipher.iv
            require(iv.size == GCM_IV_LEN) { "Unexpected GCM IV length: ${iv.size}" }
            val ciphertext = authenticatedCipher.doFinal(copy)
            slotDir.mkdirs()
            val out = ByteArray(1 + iv.size + ciphertext.size)
            out[0] = FORMAT_VERSION
            System.arraycopy(iv, 0, out, 1, iv.size)
            System.arraycopy(ciphertext, 0, out, 1 + iv.size, ciphertext.size)
            slotFile(vaultId).writeBytes(out)
        } finally {
            copy.fill(0)
        }
    }

    fun prepareDecryptCipher(vaultId: String): BiometricCipherPrepResult {
        val file = slotFile(vaultId)
        if (!file.isFile) return BiometricCipherPrepResult.NotEnrolled
        val blob = runCatching { file.readBytes() }.getOrNull()
            ?: return BiometricCipherPrepResult.NotEnrolled
        if (blob.size <= 1 + GCM_IV_LEN || blob[0] != FORMAT_VERSION) {
            clearSlot(vaultId)
            return BiometricCipherPrepResult.KeyInvalidatedFallbackToPassword
        }
        val iv = blob.copyOfRange(1, 1 + GCM_IV_LEN)
        val key = loadSecretKey(aliasFor(vaultId)) ?: run {
            clearSlot(vaultId)
            return BiometricCipherPrepResult.KeyInvalidatedFallbackToPassword
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            BiometricCipherPrepResult.Ready(cipher = cipher, tier = inspectKeyTier(key))
        } catch (_: KeyPermanentlyInvalidatedException) {
            clearSlot(vaultId)
            BiometricCipherPrepResult.KeyInvalidatedFallbackToPassword
        } catch (e: Exception) {
            BiometricCipherPrepResult.Unavailable(e.message ?: "Cipher init failed")
        }
    }

    /**
     * Unwraps the pre-KDF `raw_composite_key` using an authenticated decrypt [Cipher].
     * Caller MUST zeroize the returned [ByteArray] immediately after passing to `VaultEngine`.
     */
    fun unwrapCompositeKey(
        vaultId: String,
        authenticatedCipher: Cipher,
    ): ByteArray {
        val blob = slotFile(vaultId).readBytes()
        require(blob.size > 1 + GCM_IV_LEN && blob[0] == FORMAT_VERSION) {
            "Corrupted biometric slot"
        }
        val ciphertext = blob.copyOfRange(1 + GCM_IV_LEN, blob.size)
        return authenticatedCipher.doFinal(ciphertext)
    }

    fun clearSlot(vaultId: String) {
        slotFile(vaultId).delete()
        deleteKeystoreAlias(aliasFor(vaultId))
    }

    fun clearAllSlots() {
        slotDir.listFiles()?.forEach { file ->
            val vaultId = file.name.removeSuffix(".slot")
            file.delete()
            deleteKeystoreAlias(aliasFor(vaultId))
        }
    }

    private fun generateBiometricKey(alias: String): Pair<SecretKey, HardwareKeystoreTier> {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val strongBoxSpec = buildKeySpec(alias, strongBox = true)
        return try {
            keyGenerator.init(strongBoxSpec)
            keyGenerator.generateKey() to HardwareKeystoreTier.STRONG_BOX
        } catch (_: StrongBoxUnavailableException) {
            val teeSpec = buildKeySpec(alias, strongBox = false)
            keyGenerator.init(teeSpec)
            keyGenerator.generateKey() to HardwareKeystoreTier.TEE
        }
    }

    private fun buildKeySpec(alias: String, strongBox: Boolean): KeyGenParameterSpec =
        KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            .setInvalidatedByBiometricEnrollment(true)
            .setIsStrongBoxBacked(strongBox)
            .build()

    private fun loadSecretKey(alias: String): SecretKey? {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return ks.getKey(alias, null) as? SecretKey
    }

    private fun deleteKeystoreAlias(alias: String) {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(alias)) {
                ks.deleteEntry(alias)
            }
        }
    }

    private fun inspectKeyTier(key: SecretKey): HardwareKeystoreTier {
        return runCatching {
            val factory = SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE)
            val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> HardwareKeystoreTier.STRONG_BOX
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> HardwareKeystoreTier.TEE
                else -> HardwareKeystoreTier.UNAVAILABLE
            }
        }.getOrDefault(HardwareKeystoreTier.TEE)
    }

    private fun aliasFor(vaultId: String): String =
        "vetra_biometric_v1_${vaultId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)}"

    private fun slotFile(vaultId: String): File =
        File(slotDir, "${vaultId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)}.slot")

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_LEN = 12
        const val GCM_TAG_BITS = 128
        const val FORMAT_VERSION: Byte = 1
    }
}
