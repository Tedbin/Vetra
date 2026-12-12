package dev.tedbin.vetra.feature.passkeyhardware

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class Ctap2ClientTest {

    private class FakeHardwareAuthenticator(
        private val expectedPin: String = "123456",
    ) : Ctap2Transport {
        override val transportType: HardwareTransportType = HardwareTransportType.NFC

        private val authKeyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        private val issuedPinToken = ByteArray(16) { (0xA0 + it).toByte() }
        val issuedCredentialId = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08)
        val expectedSignature = byteArrayOf(0x30, 0x06, 0x02, 0x01, 0x01, 0x02, 0x01, 0x02)
        var verifiedPinAuthOnLastOp: Boolean = false

        override fun transceiveCtap2(commandPayload: ByteArray): Ctap2Response {
            val cmd = commandPayload[0]
            val body = if (commandPayload.size > 1) {
                CborCodec.decode(commandPayload.copyOfRange(1, commandPayload.size)) as CborValue.Map
            } else {
                CborValue.Map(emptyList())
            }
            return when (cmd) {
                Ctap2Protocol.CMD_CLIENT_PIN -> handleClientPin(body)
                Ctap2Protocol.CMD_MAKE_CREDENTIAL -> handleMakeCredential(body)
                Ctap2Protocol.CMD_GET_ASSERTION -> handleGetAssertion(body)
                else -> Ctap2Response(Ctap2Status.OK, CborValue.Map(emptyList()))
            }
        }

        private fun handleClientPin(body: CborValue.Map): Ctap2Response {
            val subCmd = (body.findUnsigned(2) as CborValue.Unsigned).value
            if (subCmd == Ctap2Protocol.PIN_SUBCMD_GET_KEY_AGREEMENT) {
                val pub = authKeyPair.public as ECPublicKey
                val cose = CborValue.Map(
                    listOf(
                        CborValue.Unsigned(1) to CborValue.Unsigned(2),
                        CborValue.Unsigned(3) to CborValue.Negative(-25),
                        CborValue.Negative(-1) to CborValue.Unsigned(1),
                        CborValue.Negative(-2) to CborValue.Bytes(fixed32(pub.w.affineX)),
                        CborValue.Negative(-3) to CborValue.Bytes(fixed32(pub.w.affineY)),
                    ),
                )
                return Ctap2Response(Ctap2Status.OK, CborValue.Map(listOf(CborValue.Unsigned(1) to cose)))
            }
            val platformCose = body.findUnsigned(3) as CborValue.Map
            val pinHashEnc = (body.findUnsigned(6) as CborValue.Bytes).value
            val px = (platformCose.findNegative(-2) as CborValue.Bytes).value
            val py = (platformCose.findNegative(-3) as CborValue.Bytes).value
            val params = AlgorithmParameters.getInstance("EC").apply {
                init(ECGenParameterSpec("secp256r1"))
            }.getParameterSpec(ECParameterSpec::class.java)
            val peerPub = KeyFactory.getInstance("EC").generatePublic(
                ECPublicKeySpec(ECPoint(BigInteger(1, px), BigInteger(1, py)), params),
            )
            val ka = KeyAgreement.getInstance("ECDH")
            ka.init(authKeyPair.private)
            ka.doPhase(peerPub, true)
            val sharedSecret = MessageDigest.getInstance("SHA-256").digest(ka.generateSecret())

            val dec = Cipher.getInstance("AES/CBC/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(sharedSecret, "AES"), IvParameterSpec(ByteArray(16)))
            }.doFinal(pinHashEnc)
            val expectedHash16 = MessageDigest.getInstance("SHA-256")
                .digest(expectedPin.toByteArray(Charsets.UTF_8))
                .copyOfRange(0, 16)
            if (!dec.contentEquals(expectedHash16)) {
                return Ctap2Response(Ctap2Status.PIN_INVALID, null)
            }
            val encToken = Cipher.getInstance("AES/CBC/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(sharedSecret, "AES"), IvParameterSpec(ByteArray(16)))
            }.doFinal(issuedPinToken)
            return Ctap2Response(
                Ctap2Status.OK,
                CborValue.Map(listOf(CborValue.Unsigned(2) to CborValue.Bytes(encToken))),
            )
        }

        private fun handleMakeCredential(body: CborValue.Map): Ctap2Response {
            val clientDataHash = (body.findUnsigned(1) as CborValue.Bytes).value
            val pinParam = (body.findUnsigned(8) as? CborValue.Bytes)?.value
            if (pinParam != null) {
                val expectedMac = hmac16(issuedPinToken, clientDataHash)
                if (!pinParam.contentEquals(expectedMac)) {
                    return Ctap2Response(Ctap2Status.PIN_AUTH_INVALID, null)
                }
                verifiedPinAuthOnLastOp = true
            }
            // Build valid authData: 32B rpIdHash + flags(0x45: UP|UV|AT) + 4B signCount + 16B AAGUID + 2B len + credId
            val authData = ByteArray(55 + issuedCredentialId.size)
            authData[32] = 0x45.toByte()
            authData[53] = ((issuedCredentialId.size shr 8) and 0xFF).toByte()
            authData[54] = (issuedCredentialId.size and 0xFF).toByte()
            System.arraycopy(issuedCredentialId, 0, authData, 55, issuedCredentialId.size)
            return Ctap2Response(
                Ctap2Status.OK,
                CborValue.Map(
                    listOf(
                        CborValue.Unsigned(1) to CborValue.Text("none"),
                        CborValue.Unsigned(2) to CborValue.Bytes(authData),
                        CborValue.Unsigned(3) to CborValue.Map(emptyList()),
                    ),
                ),
            )
        }

        private fun handleGetAssertion(body: CborValue.Map): Ctap2Response {
            val clientDataHash = (body.findUnsigned(2) as CborValue.Bytes).value
            val pinParam = (body.findUnsigned(6) as? CborValue.Bytes)?.value
            if (pinParam != null) {
                val expectedMac = hmac16(issuedPinToken, clientDataHash)
                if (!pinParam.contentEquals(expectedMac)) {
                    return Ctap2Response(Ctap2Status.PIN_AUTH_INVALID, null)
                }
                verifiedPinAuthOnLastOp = true
            }
            val authData = ByteArray(37).also { it[32] = 0x05.toByte() }
            return Ctap2Response(
                Ctap2Status.OK,
                CborValue.Map(
                    listOf(
                        CborValue.Unsigned(1) to CborValue.Map(
                            listOf(
                                CborValue.Text("id") to CborValue.Bytes(issuedCredentialId),
                                CborValue.Text("type") to CborValue.Text("public-key"),
                            ),
                        ),
                        CborValue.Unsigned(2) to CborValue.Bytes(authData),
                        CborValue.Unsigned(3) to CborValue.Bytes(expectedSignature),
                        CborValue.Unsigned(4) to CborValue.Map(
                            listOf(CborValue.Text("id") to CborValue.Bytes(byteArrayOf(0x42, 0x43))),
                        ),
                    ),
                ),
            )
        }

        override fun close() = Unit

        private fun hmac16(key: ByteArray, msg: ByteArray): ByteArray =
            Mac.getInstance("HmacSHA256").apply {
                init(SecretKeySpec(key, "HmacSHA256"))
            }.doFinal(msg).copyOfRange(0, 16)

        private fun fixed32(v: BigInteger): ByteArray {
            val raw = v.toByteArray()
            val out = ByteArray(32)
            if (raw.size >= 32) {
                System.arraycopy(raw, raw.size - 32, out, 0, 32)
            } else {
                System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
            }
            return out
        }
    }

    @Test
    fun makeCredentialAndGetAssertionWithPinProtocol1EndToEnd() {
        val fake = FakeHardwareAuthenticator(expectedPin = "246810")
        val client = Ctap2HardwareClient(fake)
        val hash = ByteArray(32) { it.toByte() }

        val reg = client.makeCredential(
            clientDataHash = hash,
            rpId = "github.com",
            rpName = "GitHub",
            userId = byteArrayOf(0x11, 0x22),
            userName = "alice",
            userDisplayName = "Alice",
            pinChars = "246810".toCharArray(),
        )
        assertTrue(fake.verifiedPinAuthOnLastOp)
        assertEquals("none", reg.fmt)
        assertArrayEquals(fake.issuedCredentialId, reg.credentialId)
        assertTrue(reg.attestationObjectCbor.isNotEmpty())

        fake.verifiedPinAuthOnLastOp = false
        val assertion = client.getAssertion(
            rpId = "github.com",
            clientDataHash = hash,
            allowCredentialIds = listOf(fake.issuedCredentialId),
            pinChars = "246810".toCharArray(),
        )
        assertTrue(fake.verifiedPinAuthOnLastOp)
        assertArrayEquals(fake.issuedCredentialId, assertion.credentialId)
        assertArrayEquals(fake.expectedSignature, assertion.signature)
        assertArrayEquals(byteArrayOf(0x42, 0x43), assertion.userId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun wrongPinIsRejectedCleanly() {
        val fake = FakeHardwareAuthenticator(expectedPin = "246810")
        val client = Ctap2HardwareClient(fake)
        client.getAssertion(
            rpId = "github.com",
            clientDataHash = ByteArray(32) { 1 },
            pinChars = "000000".toCharArray(),
        )
    }
}
