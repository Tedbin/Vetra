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

    private val svgPathRegex = Regex("^[MmLlHhVvCcSsQqTtAaZz0-9.,\\s-]+$")

    @Test
    fun offlineBrandCatalogContainsAtLeast300UniqueValidEntries() {
        val all = OfflineVectorIconCatalog.all()
        assertTrue("Expected >= 300 curated offline brand entries, got ${all.size}", all.size >= 300)

        val seenIds = mutableSetOf<String>()
        for (spec in all) {
            assertTrue("Duplicate catalog id: ${spec.id}", seenIds.add(spec.id))
            assertTrue("Blank displayName for ${spec.id}", spec.displayName.isNotBlank())
            assertEquals("Monogram must be strictly 1 character for ${spec.id}", 1, spec.monogram.length)
            assertTrue("Empty vectorPathData for ${spec.id}", spec.vectorPathData.isNotBlank())
            assertTrue(
                "Invalid SVG path syntax for ${spec.id}",
                svgPathRegex.matches(spec.vectorPathData) &&
                    spec.vectorPathData.startsWith("M") &&
                    spec.vectorPathData.endsWith("Z"),
            )
            assertTrue("Missing domains for ${spec.id}", spec.domains.isNotEmpty())
        }
    }

    @Test
    fun offlineBrandCatalogMatchesByDomainTitleAndPackageName() {
        // Domain & subdomain matching
        assertEquals("github", OfflineVectorIconCatalog.matchHost("github.com")?.id)
        assertEquals("github", OfflineVectorIconCatalog.matchHost("https://gist.github.com/user")?.id)
        assertEquals("google", OfflineVectorIconCatalog.matchHost("https://accounts.google.com")?.id)
        assertEquals("aws", OfflineVectorIconCatalog.matchHost("https://console.aws.amazon.com/ec2")?.id)
        assertEquals("amazon", OfflineVectorIconCatalog.matchHost("https://www.amazon.com/dp/123")?.id)
        assertEquals("cmb", OfflineVectorIconCatalog.matchHost("https://online.cmbchina.com")?.id)
        assertEquals("alipay", OfflineVectorIconCatalog.matchHost("https://auth.alipay.com")?.id)

        // Title matching (English, multi-word, localized Chinese)
        assertEquals("github", OfflineVectorIconCatalog.matchTitle("GitHub Enterprise")?.id)
        assertEquals("steam", OfflineVectorIconCatalog.matchTitle("steam")?.id)
        assertEquals("steam", OfflineVectorIconCatalog.matchTitle("Steam Guard")?.id)
        assertEquals("alipay", OfflineVectorIconCatalog.matchTitle("alipay")?.id)
        assertEquals("alipay", OfflineVectorIconCatalog.matchTitle("我的支付宝")?.id)
        assertEquals("wechat", OfflineVectorIconCatalog.matchTitle("微信工作号")?.id)
        assertEquals("cmb", OfflineVectorIconCatalog.matchTitle("招商银行信用卡")?.id)

        // Package name matching
        assertEquals("github", OfflineVectorIconCatalog.matchPackageName("com.github.android")?.id)
        assertEquals("alipay", OfflineVectorIconCatalog.matchPackageName("androidapp://com.eg.android.AlipayGphone")?.id)
        assertEquals("wechat", OfflineVectorIconCatalog.matchPackageName("com.tencent.mm")?.id)

        // False-positive protection on short aliases
        assertNull(OfflineVectorIconCatalog.matchTitle("Online Banking"))
        assertNull(OfflineVectorIconCatalog.matchTitle("My Private Intranet"))
        assertNull(OfflineVectorIconCatalog.matchTitle("Example Note"))
    }

    @Test
    fun cardNetworkCatalogCoversAllSixNetworksWithBinAndNameLookup() {
        val all = CardNetworkCatalog.all()
        assertEquals(6, all.size)
        for (network in CardNetwork.entries) {
            val spec = CardNetworkCatalog.findByNetwork(network)
            assertTrue("Missing vector layers for ${spec.id}", spec.vectorPaths.isNotEmpty())
            assertTrue("Invalid monochrome path for ${spec.id}", svgPathRegex.matches(spec.vectorPathData))
            for (layer in spec.vectorPaths) {
                assertTrue("Invalid layer path for ${spec.id}", svgPathRegex.matches(layer.pathData))
            }
        }

        // IIN/BIN prefix detection
        assertEquals(CardNetwork.VISA, CardNetworkCatalog.detectFromCardNumber("4111 1111 1111 1111")?.network)
        assertEquals(CardNetwork.MASTERCARD, CardNetworkCatalog.detectFromCardNumber("5500 0000 0000 0004")?.network)
        assertEquals(CardNetwork.MASTERCARD, CardNetworkCatalog.detectFromCardNumber("2221 0000 0000 0009")?.network)
        assertEquals(CardNetwork.AMERICAN_EXPRESS, CardNetworkCatalog.detectFromCardNumber("3782 822463 10005")?.network)
        assertEquals(CardNetwork.UNIONPAY, CardNetworkCatalog.detectFromCardNumber("6222 0200 0000 0000")?.network)
        assertEquals(CardNetwork.JCB, CardNetworkCatalog.detectFromCardNumber("3528 0000 0000 0000")?.network)
        assertEquals(CardNetwork.DISCOVER, CardNetworkCatalog.detectFromCardNumber("6011 1111 1111 1117")?.network)

        // Name & localized alias lookup
        assertEquals(CardNetwork.VISA, CardNetworkCatalog.matchName("Visa Signature")?.network)
        assertEquals(CardNetwork.MASTERCARD, CardNetworkCatalog.matchName("万事达世界卡")?.network)
        assertEquals(CardNetwork.AMERICAN_EXPRESS, CardNetworkCatalog.matchName("AMEX Platinum")?.network)
        assertEquals(CardNetwork.UNIONPAY, CardNetworkCatalog.matchName("中国银联白金卡")?.network)
        assertEquals(CardNetwork.JCB, CardNetworkCatalog.matchName("JCB Gold")?.network)
        assertEquals(CardNetwork.DISCOVER, CardNetworkCatalog.matchName("Discover It")?.network)

        // Combined resolve falls back to hint when PAN is masked
        assertEquals(
            CardNetwork.UNIONPAY,
            CardNetworkCatalog.resolve(cardNumber = "**** **** **** 8888", networkHint = "银联")?.network,
        )
    }

    @Test
    fun fiveTierPrecedenceEnforcedStrictlyWithZeroImplicitNetwork() = runBlocking {
        val networkCalls = AtomicInteger(0)
        val resolver = ThreeTierIconResolver(
            installedAppLookup = { pkg, _ ->
                InstalledAppInfo(packageName = pkg, appLabel = "Installed App", iconBitmap = null)
            },
            onlineFaviconFetcher = { _, allow ->
                assertTrue(allow)
                networkCalls.incrementAndGet()
                validPngBytes
            },
            customIconLookup = { uuid ->
                if (uuid == "custom-uuid-1") validPngBytes else null
            },
        )

        // Tier 1 beats Tier 2, 3, 4, 5
        val t1 = resolver.resolve(
            IconResolveRequest(
                title = "GitHub Enterprise",
                rawUrls = listOf("https://github.com", "androidapp://com.github.android"),
                customIconUuid = "custom-uuid-1",
                allowOnlineFaviconFetch = true,
            ),
        )
        assertTrue(t1 is ResolvedIcon.CustomIcon)
        assertEquals(1, t1.tier)
        assertEquals(0, networkCalls.get())

        // Tier 2 beats Tier 3, 4, 5 (matched by domain, package, or title)
        val t2 = resolver.resolve(
            IconResolveRequest(
                title = "GitHub Enterprise",
                rawUrls = listOf("androidapp://com.example.customwrapper"),
                allowOnlineFaviconFetch = true,
            ),
        )
        assertTrue(t2 is ResolvedIcon.OfflineVector)
        assertEquals(2, t2.tier)
        assertEquals("github", (t2 as ResolvedIcon.OfflineVector).spec.id)
        assertEquals(OfflineMatchSource.TITLE, t2.matchSource)
        assertEquals(0, networkCalls.get())

        // Tier 3 beats Tier 4, 5 when no Tier 1 or Tier 2 match exists
        val t3 = resolver.resolve(
            IconResolveRequest(
                title = "Internal Corp Portal",
                rawUrls = listOf("androidapp://com.example.internalcorp", "https://corp.example.org"),
                allowOnlineFaviconFetch = true,
            ),
        )
        assertTrue(t3 is ResolvedIcon.InstalledApp)
        assertEquals(3, t3.tier)
        assertEquals("com.example.internalcorp", (t3 as ResolvedIcon.InstalledApp).packageName)
        assertEquals(0, networkCalls.get())

        // Tier 4 runs ONLY when explicitly opted in and Tiers 1-3 miss
        val t4Disabled = resolver.resolve(
            IconResolveRequest(
                title = "Custom Selfhosted App",
                rawUrls = listOf("https://custom-site.example.org/login"),
                allowOnlineFaviconFetch = false,
            ),
        )
        assertTrue("Expected Tier 5 monogram when favicon disabled", t4Disabled is ResolvedIcon.Monogram)
        assertEquals(5, t4Disabled.tier)
        assertEquals("C", (t4Disabled as ResolvedIcon.Monogram).character)
        assertEquals(0, networkCalls.get())

        val t4Enabled = resolver.resolve(
            IconResolveRequest(
                title = "Custom Selfhosted App",
                rawUrls = listOf("https://custom-site.example.org/login"),
                allowOnlineFaviconFetch = true,
                onCacheToKdbxCustomIcon = { host, _ -> "kdbx-icon-$host" },
            ),
        )
        assertTrue(t4Enabled is ResolvedIcon.OnlineFavicon)
        assertEquals(4, t4Enabled.tier)
        assertEquals("custom-site.example.org", (t4Enabled as ResolvedIcon.OnlineFavicon).host)
        assertEquals("kdbx-icon-custom-site.example.org", t4Enabled.kdbxCustomIconUuid)
        assertEquals(1, networkCalls.get())
    }

    @Test
    fun tier5MonogramIsAlwaysSingleCharacterAndNeverTwoLetters() = runBlocking {
        val resolver = ThreeTierIconResolver(
            installedAppLookup = { _, _ -> null },
            onlineFaviconFetcher = { _, _ -> null },
        )

        val r1 = resolver.resolve(IconResolveRequest(title = "My Private Vault"))
        assertTrue(r1 is ResolvedIcon.Monogram)
        assertEquals(5, r1.tier)
        assertEquals("M", (r1 as ResolvedIcon.Monogram).character)
        assertEquals(1, r1.character.length)

        assertEquals("G", ThreeTierIconResolver.extractSingleMonogramChar("GH Portal"))
        assertEquals("招", ThreeTierIconResolver.extractSingleMonogramChar("招商内部系统"))
        assertEquals("V", ThreeTierIconResolver.extractSingleMonogramChar("   "))

        // Backward-compatible ResolvedIcon.None when title is omitted and URL is unknown
        val rNone = resolver.resolve(
            IconResolveRequest(
                rawUrls = listOf("https://unknown-private-saas.example.org"),
                allowOnlineFaviconFetch = false,
            ),
        )
        assertEquals(ResolvedIcon.None, rNone)
        assertFalse(IconResolveRequest(rawUrls = listOf("https://example.org")).allowOnlineFaviconFetch)
        assertNotNull(FaviconFetcher.extractSafeHttpsHost("https://custom-site.example.org"))
        assertNull(FaviconFetcher.extractSafeHttpsHost("android://com.example.app"))
    }
}
