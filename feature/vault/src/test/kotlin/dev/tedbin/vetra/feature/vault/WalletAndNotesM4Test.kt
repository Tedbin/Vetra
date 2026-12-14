package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WalletAndNotesM4Test {

    private fun sampleDetail(
        uuid: String,
        title: String,
        kind: EntryKind,
        subtitle: String = "",
        notes: String = "",
        tags: List<String> = emptyList(),
        plainFields: Map<String, String> = emptyMap(),
    ) = EntryDetail(
        summary = EntrySummary(
            uuid = uuid,
            groupUuid = "g1",
            kind = kind,
            title = title,
            subtitle = subtitle,
            urls = emptyList(),
            tags = tags,
            isFavorite = false,
            hasTotp = false,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_700_000_000L,
        ),
        username = "",
        notes = notes,
        customFields = plainFields.map { (k, v) -> CustomFieldMeta(k, v, isProtected = false) },
        attachments = emptyList(),
        historyTimestampsEpochSec = emptyList(),
        createdAtEpochSec = 1_700_000_000L,
    )

    @Test
    fun classifyWalletCardCategoryRoutesAllBuiltInAndExtensionSlots() {
        assertEquals(
            WalletCardCategory.BANK_CARD,
            classifyWalletCardCategory(sampleDetail("1", "Visa", EntryKind.BankCard).summary),
        )
        assertEquals(
            WalletCardCategory.IDENTITY_DOC,
            classifyWalletCardCategory(sampleDetail("2", "Passport", EntryKind.IdentityDoc).summary),
        )
        assertEquals(
            WalletCardCategory.MEMBERSHIP,
            classifyWalletCardCategory(sampleDetail("3", "Costco", EntryKind.BankCard, tags = listOf("membership")).summary),
        )
        assertEquals(
            WalletCardCategory.LOYALTY,
            classifyWalletCardCategory(sampleDetail("4", "Miles", EntryKind.BankCard, tags = listOf("loyalty")).summary),
        )
        assertEquals(
            WalletCardCategory.BOARDING_PASS,
            classifyWalletCardCategory(sampleDetail("5", "SQ12", EntryKind.IdentityDoc, tags = listOf("boarding")).summary),
        )
    }

    @Test
    fun expiryParsingAndExpiringAlertsWorkForMonthYearAndIsoDates() {
        val today = LocalDate.of(2026, 6, 15).toEpochDay()
        val expiredCard = sampleDetail("c1", "Expired Visa", EntryKind.BankCard, plainFields = mapOf("CardExpiry" to "05/26"))
        val soonDoc = sampleDetail("d1", "Passport", EntryKind.IdentityDoc, plainFields = mapOf("DocExpiryDate" to "2026-07-01"))
        val validCard = sampleDetail("c2", "Long Valid", EntryKind.BankCard, plainFields = mapOf("Expiry Date" to "12/2030"))

        val expiredInfo = parseCardOrDocExpiry(expiredCard, todayEpochDay = today)
        assertNotNull(expiredInfo)
        assertEquals(WalletExpiryStatus.EXPIRED, expiredInfo!!.status)

        val soonInfo = parseCardOrDocExpiry(soonDoc, todayEpochDay = today)
        assertNotNull(soonInfo)
        assertEquals(WalletExpiryStatus.EXPIRING_SOON, soonInfo!!.status)
        assertEquals(16L, soonInfo.daysRemaining)

        val alerts = collectExpiringWalletAlerts(listOf(validCard, soonDoc, expiredCard), todayEpochDay = today)
        assertEquals(listOf("c1", "d1"), alerts.map { it.entryUuid })
    }

    @Test
    fun extractMaskedLastFourPrefersExplicitOrSubtitleDigits() {
        val card = sampleDetail("c1", "Card", EntryKind.BankCard, subtitle = "**** 4242")
        assertEquals("•••• •••• •••• 4242", extractMaskedLastFour(card))
        val emptyCard = sampleDetail("c2", "Card", EntryKind.BankCard, subtitle = "Visa")
        assertEquals("•••• •••• •••• ••••", extractMaskedLastFour(emptyCard))
        val doc = sampleDetail("d1", "Passport", EntryKind.IdentityDoc, plainFields = mapOf("DocLast4" to "E123"))
        assertEquals("•••• •••• E123", extractMaskedDocLastFour(doc))
        val emptyDoc = sampleDetail("d2", "ID", EntryKind.IdentityDoc, subtitle = "ID")
        assertEquals("•••• ••••", extractMaskedDocLastFour(emptyDoc))
    }

    @Test
    fun commonMarkParserAndNoteFiltersHandleTasksInlineTokensAndTags() {
        val md = """
            # Recovery Plan
            - [x] Export KDBX4 backup
            - [ ] Verify **offline** `SHA-256` and [docs](https://example.com)
            > Keep offline
            ---
            ```sh
            sha256sum vault.kdbx
            ```
        """.trimIndent()

        val blocks = parseCommonMarkBlocks(md)
        assertTrue(blocks[0] is CommonMarkBlock.Heading)
        assertTrue(blocks[1] is CommonMarkBlock.TaskItem && (blocks[1] as CommonMarkBlock.TaskItem).checked)
        assertTrue(blocks[2] is CommonMarkBlock.TaskItem && !(blocks[2] as CommonMarkBlock.TaskItem).checked)
        assertTrue(blocks.any { it is CommonMarkBlock.Quote })
        assertTrue(blocks.any { it is CommonMarkBlock.HorizontalRule })
        assertTrue(blocks.any { it is CommonMarkBlock.CodeBlock })

        val tokens = parseInlineMarkdownTokens("Verify **offline** `SHA-256` and [docs](https://example.com)")
        assertTrue(tokens.any { it is InlineMarkdownToken.Bold && it.text == "offline" })
        assertTrue(tokens.any { it is InlineMarkdownToken.Code && it.text == "SHA-256" })
        assertTrue(tokens.any { it is InlineMarkdownToken.Link && it.label == "docs" })

        val progress = countMarkdownTasks(md)
        assertEquals(MarkdownTaskProgress(completed = 1, total = 2), progress)

        val n1 = sampleDetail("n1", "Backup Checklist", EntryKind.SecureNote, notes = md, tags = listOf("ops"))
        val n2 = sampleDetail("n2", "Shopping", EntryKind.SecureNote, notes = "Milk", tags = listOf("home"))
        assertEquals(listOf("n1"), filterSecureNotes(listOf(n1, n2), query = "sha-256", selectedTag = "ops").map { it.summary.uuid })
    }
}
