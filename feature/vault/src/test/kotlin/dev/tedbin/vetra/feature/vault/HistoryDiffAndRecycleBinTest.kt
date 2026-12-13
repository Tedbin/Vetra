package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.HistoryEntryDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryDiffAndRecycleBinTest {

    private fun sampleSummary(
        uuid: String = "e-1",
        title: String = "Current Title",
        urls: List<String> = listOf("https://new.example.com"),
        tags: List<String> = listOf("work", "prod"),
        updatedAtEpochSec: Long = 1_700_000_000L,
    ): EntrySummary = EntrySummary(
        uuid = uuid,
        groupUuid = "g-1",
        kind = EntryKind.Login,
        title = title,
        subtitle = "alice",
        urls = urls,
        tags = tags,
        isFavorite = false,
        hasTotp = false,
        hasPasskey = false,
        hasAttachments = false,
        iconKey = "globe",
        updatedAtEpochSec = updatedAtEpochSec,
    )

    private fun sampleDetail(
        summary: EntrySummary = sampleSummary(),
        username: String = "alice@new.dev",
        notes: String = "Updated note",
        customFields: List<CustomFieldMeta> = emptyList(),
    ): EntryDetail = EntryDetail(
        summary = summary,
        username = username,
        notes = notes,
        customFields = customFields,
        attachments = emptyList(),
        historyTimestampsEpochSec = listOf(1_699_000_000L),
        createdAtEpochSec = 1_690_000_000L,
    )

    @Test
    fun computeHistoryFieldDiffsDetectsAddedRemovedModifiedAndSensitiveFlags() {
        val oldEntry = HistoryEntryDetail(
            timestampEpochSec = 1_699_000_000L,
            title = "Old Title",
            username = "alice@new.dev",
            notes = "Old note",
            urls = emptyList(),
            tags = listOf("legacy"),
            customFields = listOf(
                CustomFieldMeta("RemovedPlain", "bye", false),
                CustomFieldMeta("SecretPin", null, true),
                CustomFieldMeta("VETRA_BLOCK_ORDER", "credentials,notes", false),
            ),
            hasPassword = true,
        )
        val current = sampleDetail(
            customFields = listOf(
                CustomFieldMeta("AddedPlain", "hello", false),
                CustomFieldMeta("AddedSecret", null, true),
                CustomFieldMeta("VETRA_BLOCK_ORDER", "notes,credentials", false),
            ),
        )

        val diffs = computeHistoryFieldDiffs(
            oldEntry = oldEntry,
            currentEntry = current,
            passwordChangedHint = true,
        )
        val byKey = diffs.associateBy { it.fieldKey }

        assertEquals(HistoryDiffChangeType.MODIFIED, byKey["title"]?.changeType)
        assertNull(byKey["username"])
        assertEquals(HistoryDiffChangeType.MODIFIED, byKey["password"]?.changeType)
        assertTrue(byKey["password"]?.isSensitive == true)
        assertEquals(MASKED_SECRET_BULLETS, byKey["password"]?.oldValue)
        assertEquals(HistoryDiffChangeType.ADDED, byKey["urls"]?.changeType)
        assertEquals(HistoryDiffChangeType.MODIFIED, byKey["tags"]?.changeType)
        assertEquals(HistoryDiffChangeType.MODIFIED, byKey["notes"]?.changeType)
        assertEquals(HistoryDiffChangeType.REMOVED, byKey["custom:RemovedPlain"]?.changeType)
        assertFalse(byKey["custom:RemovedPlain"]?.isSensitive == true)
        assertEquals(HistoryDiffChangeType.ADDED, byKey["custom:AddedPlain"]?.changeType)
        assertEquals(HistoryDiffChangeType.REMOVED, byKey["custom:SecretPin"]?.changeType)
        assertTrue(byKey["custom:SecretPin"]?.isSensitive == true)
        assertEquals(HistoryDiffChangeType.ADDED, byKey["custom:AddedSecret"]?.changeType)
        assertTrue(byKey["custom:AddedSecret"]?.isSensitive == true)
        assertNull(byKey["custom:VETRA_BLOCK_ORDER"])
    }

    @Test
    fun buildHistoryCopyDraftPreservesHistoricalFieldsAndAppendsSuffix() {
        val current = sampleDetail()
        val history = HistoryEntryDetail(
            timestampEpochSec = 1_699_000_000L,
            title = "GitHub",
            username = "old_user",
            notes = "old notes",
            urls = listOf("https://github.com"),
            tags = listOf("dev"),
            customFields = listOf(
                CustomFieldMeta("Region", "ap-sg", false),
                CustomFieldMeta("HiddenToken", null, true),
            ),
            hasPassword = true,
        )
        val pwd = "old-secret".encodeToByteArray()

        val draft = buildHistoryCopyDraft(current, history, pwd)
        assertEquals("g-1", draft.groupUuid)
        assertEquals(EntryKind.Login, draft.kind)
        assertEquals("GitHub (History Copy)", draft.title)
        assertEquals("old_user", draft.username)
        assertEquals("old notes", draft.notes)
        assertEquals(listOf("https://github.com"), draft.urls)
        assertEquals(listOf("dev"), draft.tags)
        assertEquals(mapOf("Region" to "ap-sg"), draft.plainCustomFields)
        assertTrue(draft.passwordUtf8.contentEquals(pwd))
        assertFalse(draft.isFavorite)
        assertFalse(draft.preserveUnlistedProtectedFields)
    }

    @Test
    fun clampAndComputeRemainingRetentionDaysEnforcesBoundsAndCountdown() {
        assertEquals(7, clampRecycleBinRetentionDays(1))
        assertEquals(30, clampRecycleBinRetentionDays(30))
        assertEquals(90, clampRecycleBinRetentionDays(365))

        val daySec = 86_400L
        val deletedAtSec = 1_700_000_000L
        assertEquals(30, computeRemainingRetentionDays(deletedAtSec, 30, deletedAtSec * 1000L))
        assertEquals(3, computeRemainingRetentionDays(deletedAtSec, 30, (deletedAtSec + 27 * daySec) * 1000L))
        assertEquals(1, computeRemainingRetentionDays(deletedAtSec, 30, (deletedAtSec + 29 * daySec + 100L) * 1000L))
        assertEquals(0, computeRemainingRetentionDays(deletedAtSec, 30, (deletedAtSec + 30 * daySec) * 1000L))
        assertEquals(0, computeRemainingRetentionDays(deletedAtSec, 30, (deletedAtSec + 45 * daySec) * 1000L))
    }

    @Test
    fun findExpiredRecycleBinEntriesReturnsOnlyExpiredItems() {
        val daySec = 86_400L
        val nowSec = 1_700_000_000L
        val nowMs = nowSec * 1000L
        val entries = listOf(
            sampleSummary(uuid = "fresh", updatedAtEpochSec = nowSec - 2 * daySec),
            sampleSummary(uuid = "borderline", updatedAtEpochSec = nowSec - 13 * daySec),
            sampleSummary(uuid = "expired-exact", updatedAtEpochSec = nowSec - 14 * daySec),
            sampleSummary(uuid = "expired-old", updatedAtEpochSec = nowSec - 40 * daySec),
        )
        val expired = findExpiredRecycleBinEntries(entries, retentionDays = 14, nowEpochMillis = nowMs)
        assertEquals(listOf("expired-exact", "expired-old"), expired.map { it.uuid })
    }
}
