package dev.tedbin.vetra.feature.vault

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.RSAPublicKey
import java.util.Base64

enum class SshKeyAlgorithm(
    val labelRes: Int,
    val keyType: String,
    val rsaBits: Int?,
) {
    ED25519(R.string.gen_monica_ssh_ed25519, "ssh-ed25519", null),
    RSA_2048(R.string.gen_monica_ssh_rsa_2048, "ssh-rsa", 2048),
    RSA_3072(R.string.gen_monica_ssh_rsa_3072, "ssh-rsa", 3072),
    RSA_4096(R.string.gen_monica_ssh_rsa_4096, "ssh-rsa", 4096),
}

internal data class LocalSshKeyPairOutput(
    val algorithm: SshKeyAlgorithm,
    val algorithmLabel: String,
    val fingerprintSha256: String,
    val publicKeyOpenSsh: String,
    val privateKeyPem: String,
)

private val SSH_SECURE_RANDOM = SecureRandom()

private val ED25519_SPKI_PREFIX = byteArrayOf(
    0x30, 0x2A, 0x30, 0x05, 0x06, 0x03, 0x2B, 0x65, 0x70, 0x03, 0x21, 0x00,
)

internal suspend fun generateLocalSshKeyPair(
    algorithm: SshKeyAlgorithm = SshKeyAlgorithm.ED25519,
    comment: String = "vetra-local",
): LocalSshKeyPairOutput = withContext(Dispatchers.Default) {
    generateLocalSshKeyPairSync(algorithm = algorithm, comment = comment)
}

internal fun generateLocalSshKeyPairSync(
    algorithm: SshKeyAlgorithm = SshKeyAlgorithm.ED25519,
    comment: String = "vetra-local",
): LocalSshKeyPairOutput {
    val kp = when (algorithm) {
        SshKeyAlgorithm.ED25519 -> KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        SshKeyAlgorithm.RSA_2048,
        SshKeyAlgorithm.RSA_3072,
        SshKeyAlgorithm.RSA_4096,
        -> KeyPairGenerator.getInstance("RSA").apply {
            initialize(algorithm.rsaBits ?: 2048, SSH_SECURE_RANDOM)
        }.generateKeyPair()
    }

    val wireBlob = when (algorithm) {
        SshKeyAlgorithm.ED25519 -> encodeOpenSshEd25519PublicKey(extractEd25519RawPublicKey(kp.public.encoded))
        SshKeyAlgorithm.RSA_2048,
        SshKeyAlgorithm.RSA_3072,
        SshKeyAlgorithm.RSA_4096,
        -> encodeOpenSshRsaPublicKey(kp.public as RSAPublicKey)
    }

    val pubB64 = Base64.getEncoder().encodeToString(wireBlob)
    val fpDigest = MessageDigest.getInstance("SHA-256").digest(wireBlob)
    val fingerprint = "SHA256:${Base64.getEncoder().withoutPadding().encodeToString(fpDigest)}"

    val privBytes = kp.private.encoded
    val pemPrivate = try {
        val privB64 = Base64.getEncoder().encodeToString(privBytes)
        val wrapped = privB64.chunked(64).joinToString("\n")
        "-----BEGIN PRIVATE KEY-----\n$wrapped\n-----END PRIVATE KEY-----"
    } finally {
        privBytes.fill(0)
    }

    val safeComment = comment.trim().ifEmpty { "vetra-local" }
    return LocalSshKeyPairOutput(
        algorithm = algorithm,
        algorithmLabel = algorithm.keyType,
        fingerprintSha256 = fingerprint,
        publicKeyOpenSsh = "${algorithm.keyType} $pubB64 $safeComment",
        privateKeyPem = pemPrivate,
    )
}

internal fun extractEd25519RawPublicKey(spkiDer: ByteArray): ByteArray {
    if (spkiDer.size == ED25519_SPKI_PREFIX.size + 32 &&
        spkiDer.copyOfRange(0, ED25519_SPKI_PREFIX.size).contentEquals(ED25519_SPKI_PREFIX)
    ) {
        return spkiDer.copyOfRange(ED25519_SPKI_PREFIX.size, spkiDer.size)
    }
    val tailOffset = spkiDer.size - 35
    if (tailOffset >= 0 &&
        spkiDer[tailOffset] == 0x03.toByte() &&
        spkiDer[tailOffset + 1] == 0x21.toByte() &&
        spkiDer[tailOffset + 2] == 0x00.toByte()
    ) {
        return spkiDer.copyOfRange(tailOffset + 3, spkiDer.size)
    }
    error("Unsupported Ed25519 X.509 SPKI encoding (${spkiDer.size} bytes)")
}

internal fun encodeOpenSshEd25519PublicKey(rawPublicKey32: ByteArray): ByteArray {
    require(rawPublicKey32.size == 32) { "Ed25519 raw public key must be 32 bytes" }
    val out = ByteArrayOutputStream(64)
    writeSshString(out, "ssh-ed25519".toByteArray(Charsets.US_ASCII))
    writeSshString(out, rawPublicKey32)
    return out.toByteArray()
}

internal fun encodeOpenSshRsaPublicKey(rsaPub: RSAPublicKey): ByteArray {
    val out = ByteArrayOutputStream(600)
    writeSshString(out, "ssh-rsa".toByteArray(Charsets.US_ASCII))
    writeSshMpint(out, rsaPub.publicExponent)
    writeSshMpint(out, rsaPub.modulus)
    return out.toByteArray()
}

private fun writeSshUint32(out: ByteArrayOutputStream, value: Int) {
    out.write((value ushr 24) and 0xFF)
    out.write((value ushr 16) and 0xFF)
    out.write((value ushr 8) and 0xFF)
    out.write(value and 0xFF)
}

private fun writeSshString(out: ByteArrayOutputStream, bytes: ByteArray) {
    writeSshUint32(out, bytes.size)
    out.write(bytes)
}

private fun writeSshMpint(out: ByteArrayOutputStream, value: BigInteger) {
    if (value == BigInteger.ZERO) {
        writeSshUint32(out, 0)
        return
    }
    val raw = value.toByteArray()
    writeSshString(out, raw)
}
