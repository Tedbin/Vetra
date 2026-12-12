package dev.tedbin.vetra.feature.passkey

import dev.tedbin.vetra.core.dalverifier.AssetLinksFetcher
import dev.tedbin.vetra.core.dalverifier.DalVerifier
import dev.tedbin.vetra.core.dalverifier.TrustedBrowserRegistry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PasskeyOriginResolverTest {

    private val certBytes = ByteArray(32) { 0xAB.toByte() }
    private val certHex = "AB".repeat(32)

    @Test
    fun rpIdNormalizerRejectsIpPublicSuffixesAndMalformedOrigins() {
        assertEquals("github.com", PasskeyRpIdNormalizer.normalizeRpId("GitHub.com."))
        assertNull(PasskeyRpIdNormalizer.normalizeRpId("192.168.1.1"))
        assertNull(PasskeyRpIdNormalizer.normalizeRpId("localhost"))
        assertNull(PasskeyRpIdNormalizer.normalizeRpId("co.uk"))
        assertNull(PasskeyRpIdNormalizer.normalizeRpId("github.io"))
        assertTrue(PasskeyRpIdNormalizer.isOriginAllowedForRpId("https://login.github.com", "github.com"))
        assertFalse(PasskeyRpIdNormalizer.isOriginAllowedForRpId("https://evilgithub.com", "github.com"))
        assertFalse(PasskeyRpIdNormalizer.isOriginAllowedForRpId("http://github.com", "github.com"))
        assertFalse(PasskeyRpIdNormalizer.isOriginAllowedForRpId("https://github.com/login?x=1", "github.com"))
        assertFalse(PasskeyRpIdNormalizer.isOriginAllowedForRpId("https://user@github.com", "github.com"))
        assertEquals(
            "https://github.com",
            PasskeyRpIdNormalizer.canonicalizeOriginForRpId("HTTPS://GitHub.COM:443", "github.com"),
        )
    }

    @Test
    fun parsesWebAuthnGetAndCreateRequestJsonStrictly() {
        val getJson = """{"rpId":"github.com","allowCredentials":[{"id":"cred-1","type":"public-key"},{"id":"cred-2","type":"public-key"}]}"""
        val parsed = VetraCredentialProviderService.parseGetRequestJson(getJson)
        assertEquals("github.com", parsed?.rpId)
        assertEquals(listOf("cred-1", "cred-2"), parsed?.allowCredentialIds)

        val createJson = """{"rp":{"id":"example.com","name":"Example"},"user":{"name":"alice"}}"""
        assertEquals("example.com", VetraCredentialProviderService.parseCreateRpIdFromRequestJson(createJson))
    }

    @Test
    fun resolvesTrustedBrowserOriginAndRejectsUntrustedBrowser() = runTest {
        val resolver = PasskeyOriginResolver(
            dalVerifier = DalVerifier(fetcher = AssetLinksFetcher { Result.success("[]") }),
            extraBrowserAllowlist = mapOf("com.trusted.browser" to setOf(certHex)),
        )
        val ok = resolver.resolve(
            rpId = "github.com",
            callingPackageName = "com.trusted.browser",
            signingCertSha256Bytes = certBytes,
            privilegedOrigin = "https://github.com",
        )
        assertTrue(ok is ResolvedPasskeyOrigin.Valid)
        assertEquals("https://github.com", (ok as ResolvedPasskeyOrigin.Valid).origin)

        val denied = resolver.resolve(
            rpId = "github.com",
            callingPackageName = "com.untrusted.browser",
            signingCertSha256Bytes = certBytes,
            privilegedOrigin = "https://github.com",
        )
        assertTrue(denied is ResolvedPasskeyOrigin.Rejected)
    }

    @Test
    fun verifiesNativeAppViaDalAndProducesApkKeyHashOrigin() = runTest {
        val assetLinks = """
            [{
              "relation": ["delegate_permission/common.get_login_creds"],
              "target": {
                "namespace": "android_app",
                "package_name": "com.example.app",
                "sha256_cert_fingerprints": ["$certHex"]
              }
            }]
        """.trimIndent()
        val resolver = PasskeyOriginResolver(
            dalVerifier = DalVerifier(fetcher = AssetLinksFetcher { Result.success(assetLinks) }),
        )
        val res = resolver.resolve(
            rpId = "example.com",
            callingPackageName = "com.example.app",
            signingCertSha256Bytes = certBytes,
            privilegedOrigin = null,
        )
        assertTrue(res is ResolvedPasskeyOrigin.Valid)
        assertTrue((res as ResolvedPasskeyOrigin.Valid).origin.startsWith("android:apk-key-hash:"))
    }

    @Test
    fun buildsValidPrivilegedAllowlistJsonForMultiCertAndEmptyCertEntries() {
        val cert2Hex = "CD".repeat(32)
        val json = TrustedBrowserRegistry.buildPrivilegedBrowserAllowlistJson(
            extraAllowlist = mapOf(
                "com.multi.browser" to linkedSetOf(certHex, cert2Hex),
                "com.empty.browser" to setOf("not-a-sha256"),
            ),
        )
        val cert1Colon = certHex.chunked(2).joinToString(":")
        val cert2Colon = cert2Hex.chunked(2).joinToString(":")
        assertTrue(
            json.contains(
                """{"build":"release","cert_fingerprint_sha256":"$cert1Colon"},{"build":"release","cert_fingerprint_sha256":"$cert2Colon"}""",
            ),
        )
        assertFalse(json.contains("com.empty.browser"))
    }
}
