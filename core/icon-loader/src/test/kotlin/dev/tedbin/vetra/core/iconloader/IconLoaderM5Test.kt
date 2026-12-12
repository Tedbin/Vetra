package dev.tedbin.vetra.core.iconloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class IconLoaderM5Test {

    @Test
    fun builtinIconsCoverAll69StandardKeePassIds() {
        val all = KeePassBuiltinIcons.all()
        assertEquals(69, all.size)
        for (id in 0..68) {
            val icon = KeePassBuiltinIcons.findById(id)
            assertNotNull("Missing KeePass icon id $id", icon)
            assertTrue(icon!!.label.isNotBlank())
            assertTrue(icon.glyph.isNotBlank())
        }
    }

    @Test
    fun builtinIconsResolveOutOfRangeAndIconKeysSafely() {
        assertNull(KeePassBuiltinIcons.findById(-5))
        assertNull(KeePassBuiltinIcons.findById(999))
        assertEquals(48, KeePassBuiltinIcons.findByIconKey("48")?.id)
        assertNull(KeePassBuiltinIcons.findByIconKey("custom:abc"))
    }

    @Test
    fun faviconHostFilterRejectsHttpLocalhostAndIpTricks() {
        assertEquals("github.com", FaviconFetcher.extractSafeHttpsHost("https://github.com/login"))
        assertEquals("example.org", FaviconFetcher.extractSafeHttpsHost("example.org"))
        assertNull(FaviconFetcher.extractSafeHttpsHost("http://github.com"))
        assertNull(FaviconFetcher.extractSafeHttpsHost("https://localhost/test"))
        assertNull(FaviconFetcher.extractSafeHttpsHost("https://router.local"))
        assertNull(FaviconFetcher.extractSafeHttpsHost("https://printer.lan"))
        assertNull(FaviconFetcher.extractSafeHttpsHost("https://nas.home.arpa"))
        assertNull(FaviconFetcher.extractSafeHttpsHost("https://127.0.0.1"))
        assertNull(FaviconFetcher.extractSafeHttpsHost("https://0x7f.0.0.1"))
        assertNull(FaviconFetcher.extractSafeHttpsHost("androidapp://com.example.app"))
    }

    @Test
    fun faviconPublicAddressCheckBlocksPrivateCgnatAndUlaRanges() {
        assertFalse(FaviconFetcher.isPublicRoutableAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))))
        assertFalse(FaviconFetcher.isPublicRoutableAddress(InetAddress.getByAddress(byteArrayOf(10, 0, 0, 1))))
        assertFalse(FaviconFetcher.isPublicRoutableAddress(InetAddress.getByAddress(byteArrayOf(100, 64, 0, 1))))
        assertFalse(FaviconFetcher.isPublicRoutableAddress(InetAddress.getByAddress(byteArrayOf(172.toByte(), 16, 0, 1))))
        assertFalse(FaviconFetcher.isPublicRoutableAddress(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 1))))
        assertFalse(FaviconFetcher.isPublicRoutableAddress(InetAddress.getByAddress(byteArrayOf(169.toByte(), 254.toByte(), 169.toByte(), 254.toByte()))))
        // IPv6 ULA fc00::1
        val ula = ByteArray(16).apply { this[0] = 0xFD.toByte(); this[15] = 1 }
        assertFalse(FaviconFetcher.isPublicRoutableAddress(InetAddress.getByAddress(ula)))
        // Public IPv4 93.184.216.34
        assertTrue(FaviconFetcher.isPublicRoutableAddress(InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))))
    }
}
