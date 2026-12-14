package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.iconloader.IconResolveRequest
import dev.tedbin.vetra.core.iconloader.ResolvedIcon
import dev.tedbin.vetra.core.iconloader.ThreeTierIconResolver
import dev.tedbin.vetra.core.model.CustomFieldMeta
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3Round1Fix2Test {

    @Test
    fun collectEntryDetailUrls_mergesPrimaryUrlsAndPlainFacetCustomFieldsOnly() {
        val rawUrls = listOf(
            "https://github.com/login\nandroidapp://com.github.android",
            "https://github.com/login",
        )
        val customFields = listOf(
            CustomFieldMeta(
                key = "KP2A_URL_1",
                isProtected = false,
                plainValue = "android://aabbcc@com.example.bank/",
            ),
            CustomFieldMeta(
                key = "ProtectedSecret",
                isProtected = true,
                plainValue = "androidapp://com.secret.ignored",
            ),
            CustomFieldMeta(
                key = "RegularNote",
                isProtected = false,
                plainValue = "https://not-a-facet.example.com",
            ),
        )

        val collected = collectEntryDetailUrls(rawUrls, customFields)
        assertEquals(
            listOf(
                "https://github.com/login",
                "androidapp://com.github.android",
                "android://aabbcc@com.example.bank/",
            ),
            collected,
        )
        assertTrue(EntryFacetAppResolver.isFacetUri("androidapp://com.github.android"))
        assertTrue(EntryFacetAppResolver.isFacetUri("android://aabbcc@com.example.bank/"))
        assertFalse(EntryFacetAppResolver.isFacetUri("https://github.com/login"))
    }

    @Test
    fun threeTierIconResolver_defaultsOfflineAndNeverCallsOnlineFetcherWhenDisabled() = runTest {
        var onlineCalls = 0
        val resolver = ThreeTierIconResolver(
            installedAppLookup = { _, _ -> null },
            onlineFaviconFetcher = { _, _ ->
                onlineCalls++
                null
            },
        )

        val offlineHit = resolver.resolve(
            IconResolveRequest(
                rawUrls = listOf("https://github.com/Tedbin/Vetra"),
                allowOnlineFaviconFetch = false,
            ),
        )
        assertTrue(offlineHit is ResolvedIcon.OfflineVector)
        assertEquals("github", (offlineHit as ResolvedIcon.OfflineVector).spec.id)
        assertEquals(0, onlineCalls)

        val unknownMiss = resolver.resolve(
            IconResolveRequest(
                rawUrls = listOf("https://unknown-private-intranet.example"),
                allowOnlineFaviconFetch = false,
            ),
        )
        assertEquals(ResolvedIcon.None, unknownMiss)
        assertEquals(0, onlineCalls)
    }

    @Test
    fun vaultQuickCopyConfig_defaultsEnabledAndSupportsToggle() {
        val defaultCfg = VaultQuickCopyConfig()
        assertTrue(defaultCfg.enabled)

        var copiedUser: String? = null
        val customCfg = VaultQuickCopyConfig(
            enabled = false,
            onCopyUsername = { copiedUser = it.subtitle },
        )
        assertFalse(customCfg.enabled)
        assertEquals(null, copiedUser)
    }
}
