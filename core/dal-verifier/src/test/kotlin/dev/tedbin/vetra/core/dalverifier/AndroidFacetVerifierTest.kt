package dev.tedbin.vetra.core.dalverifier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class AndroidFacetVerifierTest {

    @Test
    fun parsesSignedHexAndBase64UrlFacetsAndVerifiesMatchingSignature() {
        val fakeCertBytes = ByteArray(64) { index -> (index * 3 + 7).toByte() }
        val expectedHex = fakeCertBytes.joinToString("") { "%02X".format(it) }
        val expectedB64Url = Base64.getUrlEncoder().withoutPadding().encodeToString(fakeCertBytes)

        val hexUri = "android://$expectedHex@com.example.bank/"
        val b64Uri = "android://$expectedB64Url@com.example.bank/"

        val parsedHex = AndroidFacetVerifier.parseFacetUri(hexUri) as? ParsedAndroidFacetUri.SignedFacet
        val parsedB64 = AndroidFacetVerifier.parseFacetUri(b64Uri) as? ParsedAndroidFacetUri.SignedFacet
        assertNotNull(parsedHex)
        assertNotNull(parsedB64)
        assertEquals(expectedHex, parsedHex?.expectedSha512Hex)
        assertEquals(expectedHex, parsedB64?.expectedSha512Hex)

        val verified = AndroidFacetVerifier.verifyAgainstActualDigests(b64Uri, listOf(expectedHex))
        assertEquals(AndroidFacetVerificationStatus.VERIFIED, verified.status)
        assertEquals("com.example.bank", verified.packageName)

        val spoofedHex = "00".repeat(64)
        val mismatch = AndroidFacetVerifier.verifyAgainstActualDigests(b64Uri, listOf(spoofedHex))
        assertEquals(AndroidFacetVerificationStatus.SIGNATURE_MISMATCH, mismatch.status)
    }

    @Test
    fun handlesAndroidAppPackageOnlyNotInstalledAndInvalidUris() {
        val pkgOnly = AndroidFacetVerifier.verifyAgainstActualDigests(
            rawUri = "androidapp://com.example.app",
            actualSha512HexDigests = listOf("AA".repeat(64)),
        )
        assertEquals(AndroidFacetVerificationStatus.UNSIGNED_PACKAGE_ONLY, pkgOnly.status)
        assertEquals("com.example.app", pkgOnly.packageName)

        val missing = AndroidFacetVerifier.verifyAgainstActualDigests(
            rawUri = "androidapp://com.example.missing",
            actualSha512HexDigests = null,
        )
        assertEquals(AndroidFacetVerificationStatus.NOT_INSTALLED, missing.status)

        assertNull(AndroidFacetVerifier.parseFacetUri("https://example.com"))
        assertEquals(
            AndroidFacetVerificationStatus.INVALID_URI,
            AndroidFacetVerifier.verifyAgainstActualDigests("android://short@bad", emptyList()).status,
        )
    }

    @Test
    fun trustedBrowserRegistryIncludesIronFoxAndCromite() {
        val packages = TrustedBrowserRegistry.knownPrivilegedPackages()
        assertTrue("org.ironfoxoss.ironfox" in packages)
        assertTrue("org.cromite.cromite" in packages)
        assertTrue("com.android.chrome" in packages)
        assertTrue("com.microsoft.emmx" in packages)
        assertTrue("com.brave.browser" in packages)
        assertTrue("org.mozilla.firefox" in packages)
        val allowlistJson = TrustedBrowserRegistry.buildPrivilegedBrowserAllowlistJson()
        assertTrue(allowlistJson.contains("org.ironfoxoss.ironfox"))
        assertTrue(allowlistJson.contains("org.cromite.cromite"))
    }
}
