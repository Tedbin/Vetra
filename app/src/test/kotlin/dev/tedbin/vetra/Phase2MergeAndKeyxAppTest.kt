package dev.tedbin.vetra

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class Phase2MergeAndKeyxAppTest {
    @Test
    fun xmlV2KeyxGeneratesKeePassXcStandard20VersionAndAcceptsBoth20And200() {
        val xmlBytes = XmlV2KeyxCodec.generateXmlV2KeyxBytes()
        val xmlText = String(xmlBytes, StandardCharsets.UTF_8)
        assertTrue(xmlText.contains("<Version>2.0</Version>"))
        assertTrue(xmlText.contains("<Data Hash=\""))

        val decoded = XmlV2KeyxCodec.verifyXmlV2KeyxBytes(xmlBytes)
        assertEquals(XmlV2KeyxCodec.KEYFILE_V2_KEY_BYTES, decoded.size)

        val compat200 = xmlText.replace("<Version>2.0</Version>", "<Version>2.00</Version>")
            .toByteArray(StandardCharsets.UTF_8)
        assertArrayEquals(decoded, XmlV2KeyxCodec.verifyXmlV2KeyxBytes(compat200))
    }

    @Test
    fun xmlV2KeyxRejectsTamperedDataHashAndWrongKeyLength() {
        val fixedKey = ByteArray(32) { (it + 1).toByte() }
        val xmlBytes = XmlV2KeyxCodec.formatXmlV2KeyxBytes(fixedKey)
        assertArrayEquals(fixedKey, XmlV2KeyxCodec.verifyXmlV2KeyxBytes(xmlBytes))

        val tampered = String(xmlBytes, StandardCharsets.UTF_8)
            .replaceFirst(Regex("Hash=\"[0-9A-F]{8}\""), "Hash=\"DEADBEEF\"")
            .toByteArray(StandardCharsets.UTF_8)
        assertThrows(IllegalArgumentException::class.java) {
            XmlV2KeyxCodec.verifyXmlV2KeyxBytes(tampered)
        }

        assertThrows(IllegalArgumentException::class.java) {
            XmlV2KeyxCodec.formatXmlV2KeyxBytes(ByteArray(16))
        }
    }
}
