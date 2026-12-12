package dev.tedbin.vetra.core.dalverifier

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrustedBrowserRegistryTest {

    @Test
    fun verifiesBuiltInOfficialBrowserFingerprints() {
        val chromeCert = "F0FD6C5B410F25CB25C3B53346C8972FAE30F8EE7411DF910480AD6B2D60DB83"
        assertTrue(TrustedBrowserRegistry.isTrustedBrowser("com.android.chrome", chromeCert))
        assertTrue(
            TrustedBrowserRegistry.isTrustedBrowser(
                "com.android.chrome",
                "f0:fd:6c:5b:41:0f:25:cb:25:c3:b5:33:46:c8:97:2f:ae:30:f8:ee:74:11:df:91:04:80:ad:6b:2d:60:db:83",
            ),
        )
        // Reject spoofed cert for Chrome
        assertFalse(
            TrustedBrowserRegistry.isTrustedBrowser(
                "com.android.chrome",
                "0000000000000000000000000000000000000000000000000000000000000000",
            ),
        )
        // Reject untrusted package even with Chrome's cert
        assertFalse(TrustedBrowserRegistry.isTrustedBrowser("com.evil.browser", chromeCert))
    }

    @Test
    fun buildsPrivilegedBrowserAllowlistJsonContainingMajorBrowsers() {
        val json = TrustedBrowserRegistry.buildPrivilegedBrowserAllowlistJson()
        assertTrue(json.contains("\"package_name\":\"com.android.chrome\""))
        assertTrue(json.contains("\"package_name\":\"com.microsoft.emmx\""))
        assertTrue(json.contains("\"package_name\":\"org.mozilla.firefox\""))
        assertTrue(json.contains("\"package_name\":\"com.brave.browser\""))
        assertTrue(json.contains("\"package_name\":\"com.sec.android.app.sbrowser\""))
    }
}
