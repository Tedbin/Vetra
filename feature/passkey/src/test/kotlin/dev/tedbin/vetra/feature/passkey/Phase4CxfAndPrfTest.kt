package dev.tedbin.vetra.feature.passkey

import dev.tedbin.vetra.core.model.PasskeyAssertionResult
import dev.tedbin.vetra.core.model.PasskeyRegistrationResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class Phase4CxfAndPrfTest {
    private val b64Url = Base64.getUrlEncoder().withoutPadding()

    @Test
    fun cxfEnvelopeEncryptDecryptRoundTripAndRejectsWrongPassphraseOrTamper() {
        val plaintext = """{"version":{"major":0,"minor":1},"accounts":[{"id":"v","items":[{"title":"Bank","secret":"TopSecret!99"}]}]}"""
            .toByteArray(Charsets.UTF_8)
        val pass = "transfer-passphrase-2026".toCharArray()
        val encrypted = CxfCredentialExchangeManager.encryptEnvelope(plaintext, pass)
        val envText = String(encrypted, Charsets.UTF_8)

        assertFalse(envText.contains("TopSecret!99"))
        assertTrue(envText.contains("HKDF-SHA256"))
        assertTrue(envText.contains("AES-256-GCM"))

        val decrypted = CxfCredentialExchangeManager.decryptEnvelope(encrypted, "transfer-passphrase-2026".toCharArray())
        assertArrayEquals(plaintext, decrypted)

        try {
            CxfCredentialExchangeManager.decryptEnvelope(encrypted, "wrong-pass".toCharArray())
            fail("Expected decryption failure for wrong passphrase")
        } catch (_: Exception) {
            // expected
        }

        val tampered = envText.toByteArray(Charsets.UTF_8).also {
            val idx = envText.indexOf("ciphertextB64url") + 22
            it[idx] = if (it[idx] == 'A'.code.toByte()) 'B'.code.toByte() else 'A'.code.toByte()
        }
        try {
            CxfCredentialExchangeManager.decryptEnvelope(tampered, "transfer-passphrase-2026".toCharArray())
            fail("Expected decryption failure for tampered ciphertext")
        } catch (_: Exception) {
            // expected
        }
    }

    @Test
    fun cxfGoldenVectorMatchesRustWireFormat() {
        val goldenEnvelope = """{"version":1,"kdf":"HKDF-SHA256","cipher":"AES-256-GCM","saltB64url":"AQIDBAUGBwgJCgsMDQ4PEA","nonceB64url":"FRYXGBkaGxwdHh8g","ciphertextB64url":"1bMjtbW3pAql9aqQS2QNap4_73AbJ0mFHe4ZLCPgmjmqGawG5GkOtBBA4-bCfa_WO8eX2xxqXMUwEBOtiY3I3G91GQVzsYCsx7g3mtlyVqEU6EQDq8w_oSI"}"""
        val decrypted = CxfCredentialExchangeManager.decryptEnvelope(
            goldenEnvelope.toByteArray(Charsets.UTF_8),
            "vetra-golden-cxf-2026".toCharArray(),
        )
        assertEquals(
            """{"version":{"major":0,"minor":1},"accounts":[{"id":"golden","items":[]}]}""",
            String(decrypted, Charsets.UTF_8),
        )
    }

    @Test
    fun webAuthnPrfRequestParsingEvaluationAndResponseJsonMatchSpec() {
        val salt1 = "vault-key-salt-1".toByteArray(Charsets.UTF_8)
        val salt2 = "vault-key-salt-2".toByteArray(Charsets.UTF_8)
        val credId = "cred_id_prf_001"
        val reqJson = """
            {
              "rpId": "prf.example.com",
              "challenge": "Y2hhbGxlbmdl",
              "allowCredentials": [{"type": "public-key", "id": "$credId"}],
              "extensions": {
                "prf": {
                  "eval": {
                    "first": "${b64Url.encodeToString(salt1)}"
                  },
                  "evalByCredential": {
                    "$credId": {
                      "first": "${b64Url.encodeToString(salt1)}",
                      "second": "${b64Url.encodeToString(salt2)}"
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val parsed = PasskeyWebAuthnBuilder.parseGetRequest(reqJson)
        assertNotNull(parsed)
        assertTrue(parsed!!.hasPrfExtension)
        val resolved = parsed.prfRequest?.resolveForCredential(credId)
        assertNotNull(resolved)
        assertArrayEquals(salt1, resolved!!.first)
        assertArrayEquals(salt2, resolved.second)

        val secretB64 = PasskeyPrfSupport.generateHmacSecretB64Url()
        val secretBytes = PasskeyPrfSupport.decodeHmacSecretBytes(secretB64)
        assertNotNull(secretBytes)
        assertEquals(32, secretBytes!!.size)

        val outputs = PasskeyPrfSupport.evaluatePrfHmacSha256(secretBytes, resolved)
        val secondOut = outputs.second
        assertNotNull(secondOut)
        assertEquals(32, outputs.first.size)
        assertEquals(32, secondOut!!.size)

        val sha = MessageDigest.getInstance("SHA-256").apply {
            update("WebAuthn PRF\u0000".toByteArray(Charsets.UTF_8))
            update(salt1)
        }.digest()
        val expectedFirst = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(secretBytes, "HmacSHA256"))
        }.doFinal(sha)
        assertArrayEquals(expectedFirst, outputs.first)

        // WebAuthn Level 3: Assertion response MUST contain prf.results and MUST NOT emit prf.enabled
        val assertionJson = PasskeyWebAuthnBuilder.buildGetAssertionResponseJson(
            credentialIdB64Url = credId,
            clientDataJson = "{}".toByteArray(),
            assertion = PasskeyAssertionResult(ByteArray(37), ByteArray(64), ByteArray(16)),
            prfOutputs = outputs,
        )
        val parsedResp = StrictWebAuthnJsonParser.parseObject(assertionJson)!!
        val prfResult = ((parsedResp["clientExtensionResults"] as Map<*, *>)["prf"] as Map<*, *>)
        assertFalse(prfResult.containsKey("enabled"))
        val resultsMap = prfResult["results"] as Map<*, *>
        assertEquals(b64Url.encodeToString(outputs.first), resultsMap["first"])
        assertEquals(b64Url.encodeToString(secondOut), resultsMap["second"])

        // Registration response emits prf.enabled = true
        val regJson = PasskeyWebAuthnBuilder.buildCreateRegistrationResponseJson(
            clientDataJson = "{}".toByteArray(),
            registration = PasskeyRegistrationResult("u1", credId, ByteArray(16), ByteArray(37), ByteArray(16)),
            prfEnabled = true,
            prfOutputs = null,
        )
        val parsedReg = StrictWebAuthnJsonParser.parseObject(regJson)!!
        val regPrf = ((parsedReg["clientExtensionResults"] as Map<*, *>)["prf"] as Map<*, *>)
        assertEquals(true, regPrf["enabled"])

        outputs.zeroize()
        assertTrue(outputs.first.all { it == 0.toByte() })
        assertTrue(secondOut.all { it == 0.toByte() })
    }
}
