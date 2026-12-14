package dev.tedbin.vetra.feature.passkey

import org.junit.Assert.assertEquals
import org.junit.Test

class SoftwarePasskeyExecutorTest {

    @Test
    fun normalizeUnpaddedBase64UrlStripsPaddingAndConvertsStdAlphabet() {
        assertEquals(
            "-_8BAgM",
            SoftwarePasskeyExecutor.normalizeUnpaddedBase64Url("+/8BAgM="),
        )
        assertEquals(
            "abc_def-123",
            SoftwarePasskeyExecutor.normalizeUnpaddedBase64Url("  abc_def-123==  "),
        )
    }
}
