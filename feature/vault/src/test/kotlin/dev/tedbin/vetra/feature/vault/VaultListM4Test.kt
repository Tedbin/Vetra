package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultListM4Test {

    private fun sampleEntry(
        uuid: String,
        title: String,
        kind: EntryKind = EntryKind.Login,
        subtitle: String = "",
        urls: List<String> = emptyList(),
    ) = EntrySummary(
        uuid = uuid,
        groupUuid = "g1",
        kind = kind,
        title = title,
        subtitle = subtitle,
        urls = urls,
        tags = emptyList(),
        isFavorite = false,
        hasTotp = false,
        hasPasskey = false,
        hasAttachments = false,
        iconKey = null,
        updatedAtEpochSec = 1_700_000_000L,
    )

    @Test
    fun resolveVaultEmptyStateSeparatesThreeStatesStrictly() {
        assertEquals(
            VaultEmptyStateKind.EMPTY_RECYCLE_BIN,
            resolveVaultEmptyState(
                isRecycleBinSelected = true,
                searchQuery = "foo",
                selectedKind = EntryKind.Login,
                selectedTag = "work",
                favoritesOnly = true,
            ),
        )
        assertEquals(
            VaultEmptyStateKind.NO_SEARCH_OR_FILTER_MATCH,
            resolveVaultEmptyState(
                isRecycleBinSelected = false,
                searchQuery = "github",
                selectedKind = null,
                selectedTag = null,
                favoritesOnly = false,
            ),
        )
        assertEquals(
            VaultEmptyStateKind.NO_SEARCH_OR_FILTER_MATCH,
            resolveVaultEmptyState(
                isRecycleBinSelected = false,
                searchQuery = "",
                selectedKind = EntryKind.BankCard,
                selectedTag = null,
                favoritesOnly = false,
            ),
        )
        assertEquals(
            VaultEmptyStateKind.EMPTY_VAULT,
            resolveVaultEmptyState(
                isRecycleBinSelected = false,
                searchQuery = "  ",
                selectedKind = null,
                selectedTag = null,
                favoritesOnly = false,
            ),
        )
    }

    @Test
    fun privacyFormatterMasksBankCardLastFourAndSecureNotes() {
        val card = sampleEntry("c1", "Chase Sapphire", EntryKind.BankCard, subtitle = "4111 1111 1111 9876")
        assertEquals(
            "•••• 9876",
            VaultListPrivacyFormatter.formatEntryListSubtitle(card, "Protected note content"),
        )
        val shortCard = sampleEntry("c2", "Debit", EntryKind.BankCard, subtitle = "12")
        assertEquals(
            "•••• ••••",
            VaultListPrivacyFormatter.formatEntryListSubtitle(shortCard, "Protected note content"),
        )
        val note = sampleEntry("n1", "Recovery Codes", EntryKind.SecureNote, subtitle = "secret-code-123")
        assertEquals(
            "Protected note content",
            VaultListPrivacyFormatter.formatEntryListSubtitle(note, "Protected note content"),
        )
        val login = sampleEntry("l1", "GitHub", EntryKind.Login, subtitle = "alice@example.com")
        assertEquals(
            "alice@example.com",
            VaultListPrivacyFormatter.formatEntryListSubtitle(login, "Protected note content"),
        )
    }

    @Test
    fun pullToSearchPhysicsAppliesDampingAndClampsProgress() {
        val damped = PullToSearchPhysics.applyDamping(currentPx = 0f, deltaY = 100f, thresholdPx = 100f)
        assertEquals(55f, damped, 0.01f)
        val capped = PullToSearchPhysics.applyDamping(currentPx = 120f, deltaY = 200f, thresholdPx = 100f)
        assertEquals(135f, capped, 0.01f)
        assertEquals(1f, PullToSearchPhysics.progress(capped, 100f), 0.001f)
        assertEquals(0.55f, PullToSearchPhysics.progress(damped, 100f), 0.001f)
    }

    @Test
    fun smartStackingGroupsDuplicateDomainsAndMapsAlphabetIndices() {
        val e1 = sampleEntry("1", "Apple ID", urls = listOf("https://www.apple.com"))
        val e2 = sampleEntry("2", "GitHub Personal", urls = listOf("https://www.github.com/login"))
        val e3 = sampleEntry("3", "GitHub Work", urls = listOf("github.com/org"))
        val e4 = sampleEntry("4", "Zoho Mail", urls = listOf("https://mail.zoho.com"))

        assertEquals("github.com", normalizeEntryDomain(e2))
        assertEquals("github.com", normalizeEntryDomain(e3))
        assertNull(normalizeEntryDomain(sampleEntry("5", "NoUrl")))

        val collapsed = buildSmartStackedItems(
            entries = listOf(e1, e2, e3, e4),
            expandedDomains = emptySet(),
            enableStacking = true,
        )
        assertEquals(3, collapsed.size)
        assertTrue(collapsed[1] is VaultListSlot.DomainStack)
        assertEquals(0, resolveAlphabetTargetLazyIndex(collapsed, 'A'))
        assertEquals(1, resolveAlphabetTargetLazyIndex(collapsed, 'G'))
        assertEquals(2, resolveAlphabetTargetLazyIndex(collapsed, 'Z'))

        val expanded = buildSmartStackedItems(
            entries = listOf(e1, e2, e3, e4),
            expandedDomains = setOf("github.com"),
            enableStacking = true,
        )
        // Lazy indices: 0=Apple, 1=GitHub stack header, 2=GitHub Personal, 3=GitHub Work, 4=Zoho
        assertEquals(4, resolveAlphabetTargetLazyIndex(expanded, 'Z'))
        assertEquals(6, resolveAlphabetTargetLazyIndex(expanded, 'Z', leadingItemOffset = 2))

        val grouped = listOf(
            EntryKind.Login to listOf(e1, e2),
            EntryKind.BankCard to listOf(e4),
        )
        // 0=Login hdr, 1=Apple, 2=GitHub, 3=BankCard hdr, 4=Zoho
        assertEquals(4, resolveGroupedAlphabetLazyIndex(grouped, 'Z'))
    }
}
