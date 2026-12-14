package dev.tedbin.vetra.feature.passkey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class PasskeyPhase3Test {

    @Test
    fun singleTapBiometricPromptIsGatedToApi35AndAbove() {
        assertFalse(VetraCredentialProviderService.supportsSingleTapBiometricPrompt(sdkInt = 34))
        assertNull(VetraCredentialProviderService.buildSingleTapBiometricPromptData(sdkInt = 34))
        assertTrue(VetraCredentialProviderService.supportsSingleTapBiometricPrompt(sdkInt = 35))
        assertTrue(VetraCredentialProviderService.supportsSingleTapBiometricPrompt(sdkInt = 37))
    }

    @Test
    fun kpexPasskeyHmacParserSupportsBase64UrlAndHexSecrets() {
        val secret32 = ByteArray(32) { i -> (i + 1).toByte() }
        val b64Url = Base64.getUrlEncoder().withoutPadding().encodeToString(secret32)
        val parsedB64 = PasskeyWebAuthnBuilder.parseKpexPasskeyHmac(
            mapOf("KPEX_PASSKEY_HMAC" to b64Url),
        )
        assertNotNull(parsedB64)
        assertTrue(parsedB64!!.prfSupported)
        assertEquals(32, parsedB64.decodedSecretBytes?.size)

        val hexSecret = secret32.joinToString("") { "%02x".format(it) }
        val parsedHex = PasskeyWebAuthnBuilder.parseKpexPasskeyHmac(
            mapOf("kpex_passkey_hmac" to hexSecret),
        )
        assertNotNull(parsedHex)
        assertTrue(parsedHex!!.prfSupported)
        assertEquals(32, parsedHex.decodedSecretBytes?.size)

        val shortSecret = PasskeyWebAuthnBuilder.parseKpexPasskeyHmac(
            mapOf("KPEX_PASSKEY_HMAC" to Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(8))),
        )
        assertNotNull(shortSecret)
        assertFalse(shortSecret!!.prfSupported)

        assertNull(PasskeyWebAuthnBuilder.parseKpexPasskeyHmac(emptyMap()))
    }

    @Test
    fun webAuthnParserDetectsPrfExtensionPresence() {
        val getJson = """{"rpId":"example.com","challenge":"abc123","extensions":{"prf":{"eval":{"first":"AAAA"}}}}"""
        val parsedGet = PasskeyWebAuthnBuilder.parseGetRequest(getJson)
        assertNotNull(parsedGet)
        assertTrue(parsedGet!!.hasPrfExtension)

        val plainGet = PasskeyWebAuthnBuilder.parseGetRequest("""{"rpId":"example.com","challenge":"abc123"}""")
        assertNotNull(plainGet)
        assertFalse(plainGet!!.hasPrfExtension)
    }
}
