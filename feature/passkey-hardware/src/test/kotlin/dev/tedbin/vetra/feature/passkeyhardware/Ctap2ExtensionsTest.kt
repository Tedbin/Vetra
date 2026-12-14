package dev.tedbin.vetra.feature.passkeyhardware

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class Ctap2ExtensionsTest {
    @Test
    fun parseGetInfoCapabilities_detectsHmacSecretAndCredMgmt() {
        val getInfoMap = CborValue.Map(
            listOf(
                CborValue.Unsigned(1) to CborValue.Array(listOf(CborValue.Text("FIDO_2_0"), CborValue.Text("FIDO_2_1"))),
                CborValue.Unsigned(2) to CborValue.Array(listOf(CborValue.Text("credProtect"), CborValue.Text("hmac-secret"))),
                CborValue.Unsigned(3) to CborValue.Bytes(ByteArray(16) { 0xAB.toByte() }),
                CborValue.Unsigned(4) to CborValue.Map(
                    listOf(
                        CborValue.Text("clientPin") to CborValue.Bool(true),
                        CborValue.Text("credMgmt") to CborValue.Bool(true),
                    ),
                ),
            ),
        )
        val caps = Ctap2Extensions.parseGetInfoCapabilities(
            Ctap2Response(Ctap2Status.OK, getInfoMap),
        )
        assertTrue(caps.supportsHmacSecret)
        assertTrue(caps.supportsCredMgmt)
        assertTrue(caps.clientPinSet)
        assertEquals("ab".repeat(16), caps.aaguidHex)
        assertEquals(listOf("FIDO_2_0", "FIDO_2_1"), caps.versions)
    }

    @Test
    fun hmacSecretSaltsEncryptDecryptAndAuthDataExtractionRoundTrip() {
        val sharedSecret = ByteArray(32) { (it + 1).toByte() }
        val salt1 = "first-prf-salt".toByteArray(Charsets.UTF_8)
        val salt2 = "second-prf-salt".toByteArray(Charsets.UTF_8)

        val (saltEnc, saltAuth) = Ctap2Extensions.encryptHmacSecretSaltsV1(sharedSecret, salt1, salt2)
        assertEquals(64, saltEnc.size)
        assertEquals(16, saltAuth.size)
        assertArrayEquals(
            Ctap2ClientPinCrypto.computePinUvAuthParamV1(sharedSecret, saltEnc),
            saltAuth,
        )

        // Simulate authenticator returning encrypted 64-byte hmac-secret output in authData extensions
        val fakeOut1 = MessageDigest.getInstance("SHA-256").digest("out1".toByteArray())
        val fakeOut2 = MessageDigest.getInstance("SHA-256").digest("out2".toByteArray())
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(sharedSecret, "AES"), IvParameterSpec(ByteArray(16)))
        val encryptedOut = cipher.doFinal(fakeOut1 + fakeOut2)

        val extCbor = CborCodec.encode(
            CborValue.Map(
                listOf(CborValue.Text("hmac-secret") to CborValue.Bytes(encryptedOut)),
            ),
        )
        // 32B rpIdHash + 1B flags (UP|UV|ED = 0x85) + 4B signCount + extCbor
        val authData = ByteArray(37)
        authData[32] = 0x85.toByte()
        val fullAuthData = authData + extCbor

        val extracted = Ctap2Extensions.extractHmacSecretFromAssertionAuthData(fullAuthData)
        assertNotNull(extracted)
        assertArrayEquals(encryptedOut, extracted)

        val decrypted = Ctap2Extensions.decryptHmacSecretOutputV1(sharedSecret, extracted!!)
        assertArrayEquals(fakeOut1, decrypted.output1)
        assertArrayEquals(fakeOut2, decrypted.output2)
        decrypted.zeroize()
        assertTrue(decrypted.output1.all { it == 0.toByte() })
        assertTrue(decrypted.output2!!.all { it == 0.toByte() })
    }

    @Test
    fun makeCredentialWithHmacSecretAndCredMgmtCommandEncodeCleanly() {
        val mcCmd = Ctap2Protocol.buildMakeCredentialCommand(
            clientDataHash = ByteArray(32) { 0x11 },
            rpId = "example.com",
            rpName = "Example",
            userId = byteArrayOf(1, 2, 3),
            userName = "alice",
            userDisplayName = "Alice",
            enableHmacSecret = true,
        )
        assertEquals(Ctap2Protocol.CMD_MAKE_CREDENTIAL, mcCmd[0])
        val mcMap = CborCodec.decode(mcCmd.copyOfRange(1, mcCmd.size)) as CborValue.Map
        val extMap = mcMap.findUnsigned(6) as? CborValue.Map
        assertNotNull(extMap)
        assertEquals(CborValue.Bool(true), extMap?.findText("hmac-secret"))

        val cmCmd = Ctap2Extensions.buildCredentialManagementCommand(
            subCommand = Ctap2Extensions.SUBCMD_GET_CREDS_METADATA,
            pinUvAuthParam = ByteArray(16) { 0x55 },
            pinProtocol = 1L,
        )
        assertEquals(Ctap2Extensions.CMD_CREDENTIAL_MANAGEMENT, cmCmd[0])
        val meta = Ctap2Extensions.parseCredMgmtMetadata(
            Ctap2Response(
                Ctap2Status.OK,
                CborValue.Map(
                    listOf(
                        CborValue.Unsigned(1) to CborValue.Unsigned(4),
                        CborValue.Unsigned(2) to CborValue.Unsigned(21),
                    ),
                ),
            ),
        )
        assertEquals(4, meta.existingResidentCredentialsCount)
        assertEquals(21, meta.maxPossibleRemainingResidentCredentialsCount)
    }

    @Test
    fun getAssertionWithPrf_reusesSingleGetKeyAgreementEvenWithPin() {
        val kpg = java.security.KeyPairGenerator.getInstance("EC").apply {
            initialize(java.security.spec.ECGenParameterSpec("secp256r1"))
        }
        val authPair = kpg.generateKeyPair()
        val authPub = authPair.public as java.security.interfaces.ECPublicKey
        fun fix32(v: java.math.BigInteger): ByteArray {
            val raw = v.toByteArray()
            val out = ByteArray(32)
            if (raw.size >= 32) System.arraycopy(raw, raw.size - 32, out, 0, 32)
            else System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
            return out
        }
        val authCose = CborValue.Map(
            listOf(
                CborValue.Unsigned(1) to CborValue.Unsigned(2),
                CborValue.Unsigned(3) to CborValue.Negative(-25),
                CborValue.Negative(-1) to CborValue.Unsigned(1),
                CborValue.Negative(-2) to CborValue.Bytes(fix32(authPub.w.affineX)),
                CborValue.Negative(-3) to CborValue.Bytes(fix32(authPub.w.affineY)),
            ),
        )
        var keyAgreementCalls = 0
        val fakeTransport = object : Ctap2Transport {
            override val transportType: HardwareTransportType = HardwareTransportType.USB_HID
            override fun transceiveCtap2(commandPayload: ByteArray): Ctap2Response {
                return when (commandPayload[0]) {
                    Ctap2Protocol.CMD_CLIENT_PIN -> {
                        val map = CborCodec.decode(commandPayload.copyOfRange(1, commandPayload.size)) as CborValue.Map
                        val subCmd = (map.findUnsigned(2) as CborValue.Unsigned).value
                        if (subCmd == 0x02L) {
                            keyAgreementCalls += 1
                            Ctap2Response(Ctap2Status.OK, CborValue.Map(listOf(CborValue.Unsigned(1) to authCose)))
                        } else {
                            // getPinToken (0x05): return 16-byte dummy encrypted token
                            Ctap2Response(Ctap2Status.OK, CborValue.Map(listOf(CborValue.Unsigned(2) to CborValue.Bytes(ByteArray(16)))))
                        }
                    }
                    Ctap2Protocol.CMD_GET_ASSERTION -> {
                        val authData = ByteArray(37).also { it[32] = 0x05 }
                        Ctap2Response(
                            Ctap2Status.OK,
                            CborValue.Map(
                                listOf(
                                    CborValue.Unsigned(2) to CborValue.Bytes(authData),
                                    CborValue.Unsigned(3) to CborValue.Bytes(ByteArray(64)),
                                ),
                            ),
                        )
                    }
                    else -> Ctap2Response(Ctap2Status.UNKNOWN, null)
                }
            }
            override fun close() = Unit
        }
        val (assertion, _) = Ctap2HardwareClient(fakeTransport).getAssertionWithPrf(
            rpId = "example.com",
            clientDataHash = ByteArray(32) { 0x22 },
            prfSalt1 = "salt1".toByteArray(),
            pinChars = "1234".toCharArray(),
        )
        assertEquals(1, keyAgreementCalls)
        assertEquals(37, assertion.authenticatorData.size)
    }
}
