package dev.tedbin.vetra.core.iconloader

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ThreeTierIconResolverTest {

    private val validPngBytes = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    @Test
    fun tier1ResolvesAndroidAndAndroidAppSchemesOffline() = runBlocking {
        val networkCalls = AtomicInteger(0)
        val resolver = ThreeTierIconResolver(
            installedAppLookup = { pkg, _ ->
                InstalledAppInfo(packageName = pkg, appLabel = "Demo App", iconBitmap = null)
            },
            onlineFaviconFetcher = { _, _ ->
                networkCalls.incrementAndGet()
                validPngBytes
            },
        )

        val r1 = resolver.resolve(IconResolveRequest(rawUrls = listOf("androidapp://com.example.banking")))
        assertTrue(r1 is ResolvedIcon.InstalledApp)
        assertEquals(1, r1.tier)
        assertEquals("com.example.banking", (r1 as ResolvedIcon.InstalledApp).packageName)
        assertEquals("Demo App", r1.appLabel)

        val r2 = resolver.resolve(IconResolveRequest(rawUrls = listOf("android://sha256hash@org.mozilla.firefox")))
        assertTrue(r2 is ResolvedIcon.InstalledApp)
        assertEquals("org.mozilla.firefox", (r2 as ResolvedIcon.InstalledApp).packageName)
        assertEquals(0, networkCalls.get())
    }

    @Test
    fun tier2ResolvesMajorWebCloudBankSocialDevDomainsOffline() = runBlocking {
        val networkCalls = AtomicInteger(0)
        val resolver = ThreeTierIconResolver(
            installedAppLookup = { _, _ -> null },
            onlineFaviconFetcher = { _, _ ->
                networkCalls.incrementAndGet()
                validPngBytes
            },
        )

        val cases = listOf(
            "https://gist.github.com/user" to "github",
            "https://console.aws.amazon.com/ec2" to "aws",
            "https://online.cmbchina.com" to "cmb",
            "https://discord.com/login" to "discord",
            "https://accounts.google.com" to "google",
            "https://portal.azure.com" to "microsoft",
            "https://www.paypal.com/signin" to "paypal",
        )
        for ((url, expectedId) in cases) {
            val resolved = resolver.resolve(IconResolveRequest(rawUrls = listOf(url)))
            assertTrue("Expected Tier 2 offline vector for $url", resolved is ResolvedIcon.OfflineVector)
            assertEquals(2, resolved.tier)
            assertEquals(expectedId, (resolved as ResolvedIcon.OfflineVector).spec.id)
        }
        assertEquals(0, networkCalls.get())
        assertTrue(OfflineVectorIconCatalog.all().size >= 50)
    }

    @Test
    fun tier3RefusesNetworkByDefaultForUnknownDomain() = runBlocking {
        val networkCalls = AtomicInteger(0)
        val resolver = ThreeTierIconResolver(
            installedAppLookup = { _, _ -> null },
            onlineFaviconFetcher = { _, _ ->
                networkCalls.incrementAndGet()
                validPngBytes
            },
        )

        // Default allowOnlineFaviconFetch == false MUST NOT trigger any network fetch
        val request = IconResolveRequest(rawUrls = listOf("https://unknown-private-saas.example.org"))
        assertFalse(request.allowOnlineFaviconFetch)
        val resolved = resolver.resolve(request)
        assertEquals(ResolvedIcon.None, resolved)
        assertEquals(0, networkCalls.get())
        assertNull(resolver.resolveIconUri("https://unknown-private-saas.example.org"))
        assertEquals(0, networkCalls.get())
    }

    @Test
    fun tier3FetchesAndCachesToKdbxOnlyWhenExplicitlyEnabled() = runBlocking {
        val networkCalls = AtomicInteger(0)
        var cachedHost: String? = null
        val resolver = ThreeTierIconResolver(
            installedAppLookup = { _, _ -> null },
            onlineFaviconFetcher = { _, allow ->
                assertTrue(allow)
                networkCalls.incrementAndGet()
                validPngBytes
            },
        )

        val resolved = resolver.resolve(
            IconResolveRequest(
                rawUrls = listOf("https://custom-site.example.org/login"),
                allowOnlineFaviconFetch = true,
                onCacheToKdbxCustomIcon = { host, bytes ->
                    cachedHost = host
                    assertEquals(validPngBytes.size, bytes.size)
                    "kdbx-icon-uuid-42"
                },
            ),
        )
        assertTrue(resolved is ResolvedIcon.OnlineFavicon)
        val online = resolved as ResolvedIcon.OnlineFavicon
        assertEquals(3, online.tier)
        assertEquals("custom-site.example.org", online.host)
        assertEquals("kdbx-icon-uuid-42", online.kdbxCustomIconUuid)
        assertEquals("custom-site.example.org", cachedHost)
        assertEquals(1, networkCalls.get())
        assertNotNull(FaviconFetcher.extractSafeHttpsHost("https://custom-site.example.org"))
        assertNull(FaviconFetcher.extractSafeHttpsHost("android://com.example.app"))
    }
}
