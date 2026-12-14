package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultBatch2ListTest {

    private fun entry(
        uuid: String = "u1",
        title: String = "",
        subtitle: String = "",
        urls: List<String> = emptyList(),
        kind: EntryKind = EntryKind.Login,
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
    fun resolveEntryDisplayTitle_prefersTrimmedTitle() {
        val item = entry(title = "  GitHub  ", subtitle = "alice@example.com", urls = listOf("https://github.com"))
        assertEquals("GitHub", resolveEntryDisplayTitle(item, "未命名条目"))
    }

    @Test
    fun resolveEntryDisplayTitle_fallsBackToUsernameWhenTitleBlank() {
        val item = entry(title = "   ", subtitle = "alice@example.com", urls = listOf("https://github.com"))
        assertEquals("alice@example.com", resolveEntryDisplayTitle(item, "未命名条目"))
        assertEquals('A', entryAlphabetBucket(resolveEntryDisplayTitle(item, "未命名条目")))
    }

    @Test
    fun resolveEntryDisplayTitle_fallsBackToUrlHostWhenTitleAndUsernameBlank() {
        val item = entry(title = "", subtitle = "  ", urls = listOf("https://www.proton.me/pass"))
        assertEquals("proton.me", resolveEntryDisplayTitle(item, "未命名条目"))
        assertEquals('P', entryAlphabetBucket(resolveEntryDisplayTitle(item, "未命名条目")))
    }

    @Test
    fun resolveEntryDisplayTitle_fallsBackToUnnamedWhenAllBlank() {
        val item = entry(title = "  ", subtitle = "", urls = emptyList())
        assertEquals("未命名条目", resolveEntryDisplayTitle(item, "未命名条目"))
        assertEquals("Untitled Entry", resolveEntryDisplayTitle(item, "Untitled Entry"))
    }

    @Test
    fun shouldShowRecentVaultSwitcher_hidesSingleVaultToAvoidDuplicatePill() {
        assertFalse(shouldShowRecentVaultSwitcher(emptyList()))
        assertFalse(
            shouldShowRecentVaultSwitcher(
                listOf(RecentVaultItem("v1", "main.kdbx", "SAF", isSafBacked = true, lastOpenedEpochMs = 100L)),
            ),
        )
        assertTrue(
            shouldShowRecentVaultSwitcher(
                listOf(
                    RecentVaultItem("v1", "main.kdbx", "SAF", isSafBacked = true, lastOpenedEpochMs = 200L),
                    RecentVaultItem("v2", "work.kdbx", "LOCAL", isSafBacked = false, lastOpenedEpochMs = 100L),
                ),
            ),
        )
    }

    @Test
    fun resolveVaultListEndPaddingDp_adds24dpOnlyWhenAlphabetRailVisible() {
        assertEquals(0, resolveVaultListEndPaddingDp(0))
        assertEquals(0, resolveVaultListEndPaddingDp(1))
        assertEquals(24, resolveVaultListEndPaddingDp(2))
        assertEquals(24, resolveVaultListEndPaddingDp(12))
    }
}
