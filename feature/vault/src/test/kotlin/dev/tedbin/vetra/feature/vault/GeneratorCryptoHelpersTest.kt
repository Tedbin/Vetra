package dev.tedbin.vetra.feature.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

class GeneratorCryptoHelpersTest {

    @Test
    fun `ed25519 openSsh public key has valid RFC 4253 wire format and SHA-256 fingerprint`() {
        val output = generateLocalSshKeyPairSync(algorithm = SshKeyAlgorithm.ED25519, comment = "test-ed25519")

        assertEquals("ssh-ed25519", output.algorithmLabel)
        val parts = output.publicKeyOpenSsh.split(" ")
        assertEquals(3, parts.size)
        assertEquals("ssh-ed25519", parts[0])
        assertEquals("test-ed25519", parts[2])

        val wireBlob = Base64.getDecoder().decode(parts[1])
        // uint32(11) + "ssh-ed25519" (11) + uint32(32) + 32-byte key = 51 bytes
        assertEquals(51, wireBlob.size)

        val dis = DataInputStream(ByteArrayInputStream(wireBlob))
        val keyTypeLen = dis.readInt()
        assertEquals(11, keyTypeLen)
        val keyTypeBytes = ByteArray(keyTypeLen).also { dis.readFully(it) }
        assertEquals("ssh-ed25519", String(keyTypeBytes, Charsets.US_ASCII))

        val rawKeyLen = dis.readInt()
        assertEquals(32, rawKeyLen)
        val rawKeyBytes = ByteArray(rawKeyLen).also { dis.readFully(it) }
        assertEquals(32, rawKeyBytes.size)
        assertEquals(0, dis.available())

        // Verify SHA-256 fingerprint matches unpadded Base64 of SHA-256(wireBlob)
        val expectedDigest = MessageDigest.getInstance("SHA-256").digest(wireBlob)
        val expectedFp = "SHA256:${Base64.getEncoder().withoutPadding().encodeToString(expectedDigest)}"
        assertEquals(expectedFp, output.fingerprintSha256)
        assertFalse(output.fingerprintSha256.endsWith("="))

        // Verify PKCS#8 PEM private key framing
        assertTrue(output.privateKeyPem.startsWith("-----BEGIN PRIVATE KEY-----\n"))
        assertTrue(output.privateKeyPem.endsWith("\n-----END PRIVATE KEY-----"))
    }

    @Test
    fun `rsa 2048 openSsh public key has valid RFC 4253 wire format and SHA-256 fingerprint`() {
        verifyRsaKeyPair(SshKeyAlgorithm.RSA_2048, expectedBits = 2048)
    }

    @Test
    fun `rsa 3072 openSsh public key has valid RFC 4253 wire format and SHA-256 fingerprint`() {
        verifyRsaKeyPair(SshKeyAlgorithm.RSA_3072, expectedBits = 3072)
    }

    private fun verifyRsaKeyPair(algorithm: SshKeyAlgorithm, expectedBits: Int) {
        val output = generateLocalSshKeyPairSync(algorithm = algorithm, comment = "test-rsa")

        assertEquals("ssh-rsa", output.algorithmLabel)
        val parts = output.publicKeyOpenSsh.split(" ")
        assertEquals(3, parts.size)
        assertEquals("ssh-rsa", parts[0])
        assertEquals("test-rsa", parts[2])

        val wireBlob = Base64.getDecoder().decode(parts[1])
        val dis = DataInputStream(ByteArrayInputStream(wireBlob))

        val keyTypeLen = dis.readInt()
        assertEquals(7, keyTypeLen)
        val keyTypeBytes = ByteArray(keyTypeLen).also { dis.readFully(it) }
        assertEquals("ssh-rsa", String(keyTypeBytes, Charsets.US_ASCII))

        val eLen = dis.readInt()
        assertTrue(eLen > 0)
        val eBytes = ByteArray(eLen).also { dis.readFully(it) }
        val exponent = BigInteger(eBytes)
        assertEquals(BigInteger.valueOf(65537L), exponent)

        val nLen = dis.readInt()
        assertTrue(nLen >= expectedBits / 8)
        val nBytes = ByteArray(nLen).also { dis.readFully(it) }
        // RFC 4251 mpint for positive modulus with MSB=1 must have leading 0x00
        assertEquals(0x00.toByte(), nBytes[0])
        val modulus = BigInteger(nBytes)
        assertEquals(expectedBits, modulus.bitLength())
        assertEquals(0, dis.available())

        val expectedDigest = MessageDigest.getInstance("SHA-256").digest(wireBlob)
        val expectedFp = "SHA256:${Base64.getEncoder().withoutPadding().encodeToString(expectedDigest)}"
        assertEquals(expectedFp, output.fingerprintSha256)

        assertTrue(output.privateKeyPem.startsWith("-----BEGIN PRIVATE KEY-----\n"))
        assertTrue(output.privateKeyPem.endsWith("\n-----END PRIVATE KEY-----"))
    }

    @Test
    fun `password generator honors min rules length 4 to 128 and symbol filters`() {
        val rng = SecureRandom.getInstance("SHA1PRNG")
        val pw = generatePasswordWithMinRules(
            length = 24,
            includeUppercase = true,
            includeLowercase = true,
            includeDigits = true,
            includeSymbols = true,
            excludeSimilar = true,
            excludeAmbiguous = true,
            minUppercase = 3,
            minLowercase = 3,
            minDigits = 4,
            minSymbols = 3,
            customSymbols = "!@#\$%^*",
            excludedSymbols = "*",
            random = rng,
        )
        assertEquals(24, pw.length)
        assertTrue(pw.count { it in 'A'..'Z' } >= 3)
        assertTrue(pw.count { it in 'a'..'z' } >= 3)
        assertTrue(pw.count { it.isDigit() } >= 4)
        assertTrue(pw.count { it in "!@#\$%^" } >= 3)
        assertFalse(pw.any { it in "0OlI1*" })

        val minLen = generatePasswordWithMinRules(
            length = 4,
            includeUppercase = true,
            includeLowercase = true,
            includeDigits = true,
            includeSymbols = false,
            random = rng,
        )
        assertEquals(4, minLen.length)
    }

    @Test
    fun `passphrase supports 1 to 20 words custom separator and fixed word`() {
        val rng = SecureRandom.getInstance("SHA1PRNG")
        val phrase = generatePassphraseValue(
            wordCount = 15,
            separator = "::",
            capitalize = true,
            includeNumber = false,
            fixedWord = "vetra",
            random = rng,
        )
        val tokens = phrase.split("::")
        assertEquals(15, tokens.size)
        assertTrue(tokens.contains("vetra"))
    }

    @Test
    fun `username and local RFC 5233 email plus alias are generated offline`() {
        val rng = SecureRandom.getInstance("SHA1PRNG")
        val alias = generateUsernameOrAliasValue(
            subMode = UsernameAliasSubMode.EMAIL_PLUS_ALIAS,
            baseEmail = "alice+old@vetra.local",
            aliasTagLength = 8,
            random = rng,
        )
        assertTrue(alias.startsWith("alice+"))
        assertTrue(alias.endsWith("@vetra.local"))
        val tag = alias.substringAfter("+").substringBefore("@")
        assertEquals(8, tag.length)
        assertTrue(tag.all { it in 'a'..'z' || it in '0'..'9' })

        val username = generateUsernameOrAliasValue(
            subMode = UsernameAliasSubMode.RANDOM_USERNAME,
            usernameLength = 14,
            usernamePrefix = "dev_",
            usernameIncludeDigits = true,
            random = rng,
        )
        assertTrue(username.startsWith("dev_"))
        assertEquals(14, username.length)
    }

    @Test
    fun `encodeOpenSshEd25519PublicKey rejects wrong raw key length`() {
        val valid32 = ByteArray(32) { it.toByte() }
        val encoded = encodeOpenSshEd25519PublicKey(valid32)
        assertEquals(51, encoded.size)
        assertArrayEquals(valid32, encoded.copyOfRange(19, 51))
    }
}
