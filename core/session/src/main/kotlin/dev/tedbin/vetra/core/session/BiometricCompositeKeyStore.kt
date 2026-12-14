package dev.tedbin.vetra.core.session

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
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

enum class KeyfileRecoveryReason {
    PERMISSION_EXPIRED,
    FILE_MOVED_OR_MISSING,
    NONE,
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
 *   encrypt/decrypt requires an explicit `BiometricPrompt.CryptoObject` Class 3 biometric auth.
 * - Uses alternating A/B keystore aliases during re-enrollment so cancelling biometric auth
 *   never destroys an existing working biometric slot.
 * - Prefers StrongBox (`setIsStrongBoxBacked(true)`), cleanly degrading to TEE on
 *   [StrongBoxUnavailableException], and strictly derives hardware tier from [KeyInfo.getSecurityLevel].
 * - Catches [KeyPermanentlyInvalidatedException] and automatically deletes both the Keystore
 *   alias and the sealed slot file before falling back to master password unlock.
 */
class BiometricCompositeKeyStore(
    private val baseDir: File,
) {
    private val slotDir = File(baseDir, "biometric_slots").apply { mkdirs() }
    private val pendingSlotIndex = ConcurrentHashMap<String, Byte>()

    fun hasSlot(vaultId: String): Boolean = slotFile(vaultId).isFile

    fun hardwareTier(vaultId: String): HardwareKeystoreTier {
        return runCatching {
            val activeAlias = resolveActiveAlias(vaultId)
            val key = loadSecretKey(activeAlias) ?: return HardwareKeystoreTier.UNAVAILABLE
            inspectKeyTier(key)
        }.getOrDefault(HardwareKeystoreTier.UNAVAILABLE)
    }

    /**
     * Resolves the effective hardware security tier for UI:
     * - When a biometric slot is already sealed, strictly inspects the actual Keystore key's
     *   [KeyInfo.getSecurityLevel] (never hardcoded).
     * - Before enrollment, reports the device's hardware capability (StrongBox vs TEE) whenever
     *   Class 3 biometrics are supported.
     */
    fun resolvedHardwareTier(
        vaultId: String,
        hasStrongBoxFeature: Boolean,
        biometricHardwareAvailable: Boolean,
    ): HardwareKeystoreTier {
        if (hasSlot(vaultId)) {
            return hardwareTier(vaultId)
        }
        if (!biometricHardwareAvailable) return HardwareKeystoreTier.UNAVAILABLE
        return if (hasStrongBoxFeature) HardwareKeystoreTier.STRONG_BOX else HardwareKeystoreTier.TEE
    }

    fun abortPendingEnrollment(vaultId: String) {
        val stagedSlot = pendingSlotIndex.remove(vaultId) ?: return
        deleteKeystoreAlias(aliasFor(vaultId, stagedSlot))
    }

    fun prepareEncryptCipher(vaultId: String): BiometricCipherPrepResult {
        val currentSlot = readCurrentSlotIndex(vaultId)
        val nextSlot: Byte = if (currentSlot == 0.toByte()) 1.toByte() else 0.toByte()
        val stagedAlias = aliasFor(vaultId, nextSlot)
        return try {
            deleteKeystoreAlias(stagedAlias)
            val (key, tier) = generateBiometricKey(stagedAlias)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            pendingSlotIndex[vaultId] = nextSlot
            BiometricCipherPrepResult.Ready(cipher = cipher, tier = tier)
        } catch (_: KeyPermanentlyInvalidatedException) {
            deleteKeystoreAlias(stagedAlias)
            pendingSlotIndex.remove(vaultId)
            BiometricCipherPrepResult.KeyInvalidatedFallbackToPassword
        } catch (e: Exception) {
            deleteKeystoreAlias(stagedAlias)
            pendingSlotIndex.remove(vaultId)
            BiometricCipherPrepResult.Unavailable(e.message ?: "Keystore unavailable")
        }
    }

    fun sealCompositeKey(
        vaultId: String,
        authenticatedCipher: Cipher,
        rawCompositeKey: ByteArray,
    ) {
        val copy = rawCompositeKey.copyOf()
        val previousSlot = readCurrentSlotIndex(vaultId)
        val targetSlot = pendingSlotIndex.remove(vaultId) ?: 0.toByte()
        try {
            val iv = authenticatedCipher.iv
            require(iv.size == GCM_IV_LEN) { "Unexpected GCM IV length: ${iv.size}" }
            val ciphertext = authenticatedCipher.doFinal(copy)
            slotDir.mkdirs()
            val out = ByteArray(2 + iv.size + ciphertext.size)
            out[0] = FORMAT_VERSION_V2
            out[1] = targetSlot
            System.arraycopy(iv, 0, out, 2, iv.size)
            System.arraycopy(ciphertext, 0, out, 2 + iv.size, ciphertext.size)
            val targetFile = slotFile(vaultId)
            val tmpFile = File(slotDir, "${targetFile.name}.tmp")
            tmpFile.writeBytes(out)
            if (!tmpFile.renameTo(targetFile)) {
                targetFile.writeBytes(out)
                tmpFile.delete()
            }
            if (previousSlot != null && previousSlot != targetSlot) {
                deleteKeystoreAlias(aliasFor(vaultId, previousSlot))
            }
            deleteKeystoreAlias(legacyAliasFor(vaultId))
        } finally {
            copy.fill(0)
        }
    }

    fun prepareDecryptCipher(vaultId: String): BiometricCipherPrepResult {
        val file = slotFile(vaultId)
        if (!file.isFile) return BiometricCipherPrepResult.NotEnrolled
        val blob = runCatching { file.readBytes() }.getOrNull()
            ?: return BiometricCipherPrepResult.NotEnrolled
        val parsed = parseSlotBlob(vaultId, blob) ?: run {
            clearSlot(vaultId)
            return BiometricCipherPrepResult.KeyInvalidatedFallbackToPassword
        }
        val key = loadSecretKey(parsed.alias) ?: run {
            clearSlot(vaultId)
            return BiometricCipherPrepResult.KeyInvalidatedFallbackToPassword
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, parsed.iv))
            BiometricCipherPrepResult.Ready(cipher = cipher, tier = inspectKeyTier(key))
        } catch (_: KeyPermanentlyInvalidatedException) {
            clearSlot(vaultId)
            BiometricCipherPrepResult.KeyInvalidatedFallbackToPassword
        } catch (e: Exception) {
            BiometricCipherPrepResult.Unavailable(e.message ?: "Cipher init failed")
        }
    }

    fun unwrapCompositeKey(
        vaultId: String,
        authenticatedCipher: Cipher,
    ): ByteArray {
        val blob = slotFile(vaultId).readBytes()
        val parsed = parseSlotBlob(vaultId, blob)
            ?: throw IllegalArgumentException("Corrupted biometric slot")
        return authenticatedCipher.doFinal(parsed.ciphertext)
    }

    fun clearSlot(vaultId: String) {
        pendingSlotIndex.remove(vaultId)
        slotFile(vaultId).delete()
        deleteKeystoreAlias(legacyAliasFor(vaultId))
        deleteKeystoreAlias(aliasFor(vaultId, 0))
        deleteKeystoreAlias(aliasFor(vaultId, 1))
    }

    fun clearAllSlots() {
        pendingSlotIndex.clear()
        slotDir.listFiles()?.forEach { file ->
            val vaultId = file.name.removeSuffix(".slot").removeSuffix(".tmp")
            file.delete()
            deleteKeystoreAlias(legacyAliasFor(vaultId))
            deleteKeystoreAlias(aliasFor(vaultId, 0))
            deleteKeystoreAlias(aliasFor(vaultId, 1))
        }
    }

    private data class ParsedSlot(
        val alias: String,
        val iv: ByteArray,
        val ciphertext: ByteArray,
    )

    private fun parseSlotBlob(vaultId: String, blob: ByteArray): ParsedSlot? {
        if (blob.isEmpty()) return null
        return when (blob[0]) {
            FORMAT_VERSION_V2 -> {
                if (blob.size <= 2 + GCM_IV_LEN) return null
                val slotIdx = blob[1]
                if (slotIdx != 0.toByte() && slotIdx != 1.toByte()) return null
                ParsedSlot(
                    alias = aliasFor(vaultId, slotIdx),
                    iv = blob.copyOfRange(2, 2 + GCM_IV_LEN),
                    ciphertext = blob.copyOfRange(2 + GCM_IV_LEN, blob.size),
                )
            }
            FORMAT_VERSION_V1 -> {
                if (blob.size <= 1 + GCM_IV_LEN) return null
                ParsedSlot(
                    alias = legacyAliasFor(vaultId),
                    iv = blob.copyOfRange(1, 1 + GCM_IV_LEN),
                    ciphertext = blob.copyOfRange(1 + GCM_IV_LEN, blob.size),
                )
            }
            else -> null
        }
    }

    private fun readCurrentSlotIndex(vaultId: String): Byte? {
        val file = slotFile(vaultId)
        if (!file.isFile) return null
        val blob = runCatching { file.readBytes() }.getOrNull() ?: return null
        if (blob.size >= 2 && blob[0] == FORMAT_VERSION_V2) {
            return blob[1].takeIf { it == 0.toByte() || it == 1.toByte() }
        }
        return null
    }

    private fun resolveActiveAlias(vaultId: String): String {
        val current = readCurrentSlotIndex(vaultId)
        return if (current != null) aliasFor(vaultId, current) else legacyAliasFor(vaultId)
    }

    private fun generateBiometricKey(alias: String): Pair<SecretKey, HardwareKeystoreTier> {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val strongBoxSpec = buildKeySpec(alias, strongBox = true)
        return try {
            keyGenerator.init(strongBoxSpec)
            val key = keyGenerator.generateKey()
            val actualTier = inspectKeyTier(key).takeIf { it != HardwareKeystoreTier.UNAVAILABLE }
                ?: HardwareKeystoreTier.STRONG_BOX
            key to actualTier
        } catch (_: StrongBoxUnavailableException) {
            val teeSpec = buildKeySpec(alias, strongBox = false)
            keyGenerator.init(teeSpec)
            val key = keyGenerator.generateKey()
            val actualTier = inspectKeyTier(key).takeIf { it != HardwareKeystoreTier.UNAVAILABLE }
                ?: HardwareKeystoreTier.TEE
            key to actualTier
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
            mapKeyInfoSecurityLevel(info.securityLevel)
        }.getOrDefault(HardwareKeystoreTier.UNAVAILABLE)
    }

    private fun legacyAliasFor(vaultId: String): String =
        "vetra_biometric_v1_${sanitizeId(vaultId)}"

    private fun aliasFor(vaultId: String, slotIndex: Byte): String =
        "vetra_biometric_v2_${sanitizeId(vaultId)}_s$slotIndex"

    private fun sanitizeId(vaultId: String): String =
        vaultId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)

    private fun slotFile(vaultId: String): File =
        File(slotDir, "${sanitizeId(vaultId)}.slot")

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LEN = 12
        private const val GCM_TAG_BITS = 128
        private const val FORMAT_VERSION_V1: Byte = 1
        private const val FORMAT_VERSION_V2: Byte = 2

        fun mapKeyInfoSecurityLevel(securityLevel: Int): HardwareKeystoreTier = when (securityLevel) {
            KeyProperties.SECURITY_LEVEL_STRONGBOX -> HardwareKeystoreTier.STRONG_BOX
            KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> HardwareKeystoreTier.TEE
            else -> HardwareKeystoreTier.UNAVAILABLE
        }

        fun hardwareProtectionBadgeLabel(tier: HardwareKeystoreTier): String? = when (tier) {
            HardwareKeystoreTier.STRONG_BOX -> "STRONG BOX"
            HardwareKeystoreTier.TEE -> "TEE HARDWARE"
            HardwareKeystoreTier.UNAVAILABLE -> null
        }

        fun diagnoseKeyfileError(throwable: Throwable?): KeyfileRecoveryReason {
            if (throwable == null) return KeyfileRecoveryReason.NONE
            val msg = throwable.message.orEmpty()
            return when {
                throwable is SecurityException || msg.contains("permission", ignoreCase = true) ->
                    KeyfileRecoveryReason.PERMISSION_EXPIRED
                throwable is FileNotFoundException ||
                    msg.contains("ENOENT", ignoreCase = true) ||
                    msg.contains("not found", ignoreCase = true) ||
                    msg.contains("deleted", ignoreCase = true) ->
                    KeyfileRecoveryReason.FILE_MOVED_OR_MISSING
                else -> KeyfileRecoveryReason.NONE
            }
        }
    }
}
