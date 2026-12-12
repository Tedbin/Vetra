package dev.tedbin.vetra.feature.passkey

import dev.tedbin.vetra.core.model.PasskeyAssertionResult
import dev.tedbin.vetra.core.model.PasskeyRegistrationResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PasskeyWebAuthnBuilderTest {

    @Test
    fun parseCreateAndBuildRegistrationResponseJson() {
        val reqJson = """
            {
              "rp": {"id": "example.com", "name": "Example"},
              "user": {"id": "dXNlci0xMjM", "name": "alice@example.com", "displayName": "Alice"},
              "challenge": "Y2hhbGxlbmdlLTE",
              "pubKeyCredParams": [{"type": "public-key", "alg": -7}]
            }
        """.trimIndent()
        val parsed = PasskeyWebAuthnBuilder.parseCreateRequest(reqJson)
        assertNotNull(parsed)
        assertEquals("example.com", parsed!!.rpId)
        assertEquals("Y2hhbGxlbmdlLTE", parsed.challenge)
        assertEquals("alice@example.com", parsed.userName)
        assertEquals("Alice", parsed.userDisplayName)
        assertArrayEquals("user-123".toByteArray(), parsed.userHandle)

        val clientData = PasskeyWebAuthnBuilder.buildClientDataJson(
            type = "webauthn.create",
            challenge = parsed.challenge,
            origin = "https://example.com",
        )
        val clientDataText = clientData.decodeToString()
        assertTrue(clientDataText.contains("\"type\":\"webauthn.create\""))
        assertTrue(clientDataText.contains("\"origin\":\"https://example.com\""))
        assertEquals(32, PasskeyWebAuthnBuilder.sha256(clientData).size)

        val regJson = PasskeyWebAuthnBuilder.buildCreateRegistrationResponseJson(
            clientDataJson = clientData,
            registration = PasskeyRegistrationResult(
                entryUuid = "uuid-1",
                credentialIdB64Url = "Y3JlZC0x",
                attestationObject = byteArrayOf(1, 2, 3),
                authenticatorData = byteArrayOf(4, 5, 6),
                cosePublicKey = byteArrayOf(7, 8, 9),
            ),
        )
        val obj = StrictWebAuthnJsonParser.parseObject(regJson)
        assertNotNull(obj)
        assertEquals("Y3JlZC0x", obj!!["id"])
        assertEquals("public-key", obj["type"])
        val resp = obj["response"] as Map<*, *>
        assertNotNull(resp["clientDataJSON"])
        assertNotNull(resp["attestationObject"])
    }

    @Test
    fun parseGetAndBuildAssertionResponseJson() {
        val reqJson = """
            {
              "rpId": "github.com",
              "challenge": "YWJjZGVm",
              "allowCredentials": [{"type": "public-key", "id": "Y3JlZC0y"}]
            }
        """.trimIndent()
        val parsed = PasskeyWebAuthnBuilder.parseGetRequest(reqJson)
        assertNotNull(parsed)
        assertEquals("github.com", parsed!!.rpId)
        assertEquals("YWJjZGVm", parsed.challenge)
        assertEquals(listOf("Y3JlZC0y"), parsed.allowCredentialIds)

        val clientData = PasskeyWebAuthnBuilder.buildClientDataJson(
            type = "webauthn.get",
            challenge = parsed.challenge,
            origin = "https://github.com",
        )
        val assertJson = PasskeyWebAuthnBuilder.buildGetAssertionResponseJson(
            credentialIdB64Url = "Y3JlZC0y",
            clientDataJson = clientData,
            assertion = PasskeyAssertionResult(
                authenticatorData = byteArrayOf(10, 11),
                signature = byteArrayOf(12, 13, 14),
                userHandle = "user-123".toByteArray(),
            ),
        )
        val obj = StrictWebAuthnJsonParser.parseObject(assertJson)
        assertNotNull(obj)
        assertEquals("Y3JlZC0y", obj!!["id"])
        val resp = obj["response"] as Map<*, *>
        assertNotNull(resp["signature"])
        assertNotNull(resp["userHandle"])
    }

    @Test
    fun rejectsMissingOrBlankChallengeAndTrailingGarbage() {
        assertNull(PasskeyWebAuthnBuilder.parseGetRequest("""{"rpId":"example.com"}"""))
        assertNull(PasskeyWebAuthnBuilder.parseGetRequest("""{"rpId":"example.com","challenge":"   "}"""))
        assertNull(PasskeyWebAuthnBuilder.parseGetRequest("""{"rpId":"example.com","challenge":"abc"} trailing"""))
        assertNull(
            PasskeyWebAuthnBuilder.parseCreateRequest(
                """{"rp":{"id":"example.com"},"challenge":"","user":{"id":"AQID","name":"a"}}"""
            )
        )
    }
}
