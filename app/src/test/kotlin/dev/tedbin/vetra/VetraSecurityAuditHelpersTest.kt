package dev.tedbin.vetra

import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VetraSecurityAuditHelpersTest {

    @Test
    fun filterActiveHttpUuidsExcludesIgnoredEntries() {
        val active = filterActiveHttpUuids(
            reportedHttpUuids = listOf("u1", "u2", "u3"),
            ignoredHttpUuids = setOf("u2"),
        )
        assertEquals(listOf("u1", "u3"), active)
    }

    @Test
    fun buildIgnoreHttpEntryDraftSetsAuditIgnoreMarkerAndPreservesProtectedFields() {
        val detail = EntryDetail(
            summary = EntrySummary(
                uuid = "u-http",
                groupUuid = "g-root",
                kind = EntryKind.Login,
                title = "Legacy Portal",
                subtitle = "alice",
                urls = listOf("http://legacy.example.com"),
                tags = listOf("work"),
                isFavorite = true,
                hasTotp = false,
                hasPasskey = false,
                hasAttachments = false,
                iconKey = "globe",
                updatedAtEpochSec = 1_781_524_800L,
            ),
            username = "alice",
            notes = "keep note",
            customFields = listOf(
                CustomFieldMeta("Region", "sg", isProtected = false),
                CustomFieldMeta("ApiSecret", null, isProtected = true),
            ),
            attachments = emptyList(),
            historyTimestampsEpochSec = emptyList(),
            createdAtEpochSec = 1_781_524_800L,
        )

        val draft = buildIgnoreHttpEntryDraft(detail)
        assertEquals("1", draft.plainCustomFields[AUDIT_IGNORE_HTTP_FIELD_KEY])
        assertEquals("sg", draft.plainCustomFields["Region"])
        assertNull(draft.plainCustomFields["ApiSecret"])
        assertTrue(draft.preserveUnlistedProtectedFields)
        assertEquals(listOf("http://legacy.example.com"), draft.urls)
        assertTrue(draft.isFavorite)
    }

    @Test
    fun canIgnoreHttpAuditEntryDisablesActionOnReadOnlyLegacyKdbx3() {
        assertTrue(canIgnoreHttpAuditEntry(isHttpMetric = true, isReadOnlyLegacyKdbx3 = false))
        assertFalse(canIgnoreHttpAuditEntry(isHttpMetric = true, isReadOnlyLegacyKdbx3 = true))
        assertFalse(canIgnoreHttpAuditEntry(isHttpMetric = false, isReadOnlyLegacyKdbx3 = false))
    }
}
