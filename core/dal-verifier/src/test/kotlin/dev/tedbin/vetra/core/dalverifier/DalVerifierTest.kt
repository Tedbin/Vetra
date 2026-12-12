package dev.tedbin.vetra.core.dalverifier

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DalVerifierTest {

    private val sampleAssetLinks = """
        [
          {
            "relation": ["delegate_permission/common.get_login_creds", "delegate_permission/common.handle_all_urls"],
            "target": {
              "namespace": "android_app",
              "package_name": "com.example.bank",
              "sha256_cert_fingerprints": [
                "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
              ]
            }
          }
        ]
    """.trimIndent()

    @Test
    fun verifiesMatchingPackageAndNormalizedFingerprintWithCaching() = runTest {
        var fetchCount = 0
        var nowMs = 1_000L
        val verifier = DalVerifier(
            fetcher = AssetLinksFetcher {
                fetchCount += 1
                Result.success(sampleAssetLinks)
            },
            clockEpochMs = { nowMs },
        )

        val certNoColonsLower = "aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899"
        val r1 = verifier.verifyAndroidApp("bank.example.com", "com.example.bank", certNoColonsLower)
        assertEquals(DalVerificationResult.Verified, r1)
        assertEquals(1, fetchCount)

        // Cached within TTL
        nowMs += 60_000L
        val r2 = verifier.verifyAndroidApp("bank.example.com", "com.example.bank", certNoColonsLower)
        assertEquals(DalVerificationResult.Verified, r2)
        assertEquals(1, fetchCount)
    }

    @Test
    fun rejectsWrongFingerprintOrWrongPackageOrIpLiteral() = runTest {
        val verifier = DalVerifier(
            fetcher = AssetLinksFetcher { Result.success(sampleAssetLinks) },
        )
        val wrongCert = "00".repeat(32)
        assertTrue(
            verifier.verifyAndroidApp("bank.example.com", "com.example.bank", wrongCert)
                is DalVerificationResult.Rejected,
        )
        assertTrue(
            verifier.verifyAndroidApp("bank.example.com", "com.evil.spoof", "aa".repeat(32))
                is DalVerificationResult.Rejected,
        )
        assertTrue(
            verifier.verifyAndroidApp("127.0.0.1", "com.example.bank", "aa".repeat(32))
                is DalVerificationResult.Rejected,
        )
    }
}
