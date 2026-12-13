package dev.tedbin.vetra.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConflictMergeCenterTest {

    @Test
    fun `pure access time and usage count differences are ignored as pseudo-conflicts`() {
        val local = EntryVersionSnapshot(
            entryUuid = "uuid-1",
            displayTitle = "GitHub",
            fields = mapOf(
                "Title" to EntryFieldSnapshot("Title", "GitHub", ConflictFieldCategory.TITLE),
                "Password" to EntryFieldSnapshot("Password", "same-secret", ConflictFieldCategory.PASSWORD, true),
                "lastAccessTime" to EntryFieldSnapshot("lastAccessTime", "2026-12-13T10:00:00Z"),
                "LastAccessTime" to EntryFieldSnapshot("LastAccessTime", "2026-12-13T10:00:00Z"),
                "usageCount" to EntryFieldSnapshot("usageCount", "12"),
                "UsageCount" to EntryFieldSnapshot("UsageCount", "12"),
            ),
        )
        val external = EntryVersionSnapshot(
            entryUuid = "uuid-1",
            displayTitle = "GitHub",
            fields = mapOf(
                "Title" to EntryFieldSnapshot("Title", "GitHub", ConflictFieldCategory.TITLE),
                "Password" to EntryFieldSnapshot("Password", "same-secret", ConflictFieldCategory.PASSWORD, true),
                "lastAccessTime" to EntryFieldSnapshot("lastAccessTime", "2026-12-13T11:30:00Z"),
                "LastAccessTime" to EntryFieldSnapshot("LastAccessTime", "2026-12-13T11:30:00Z"),
                "usageCount" to EntryFieldSnapshot("usageCount", "15"),
                "UsageCount" to EntryFieldSnapshot("UsageCount", "15"),
            ),
        )

        assertNull(ConflictMergeEngine.analyzeEntryConflict(local, external))
        assertTrue(ConflictMergeEngine.analyzeConflicts(listOf(local), listOf(external)).isEmpty())
    }

    @Test
    fun `real field diffs are extracted with sensitivity flags while pseudo-conflicts are recorded as ignored`() {
        val local = EntryVersionSnapshot(
            entryUuid = "uuid-2",
            displayTitle = "Cloud",
            fields = mapOf(
                "Title" to EntryFieldSnapshot("Title", "Cloud Local"),
                "UserName" to EntryFieldSnapshot("UserName", "alice@local"),
                "Password" to EntryFieldSnapshot("Password", "local-pass"),
                "otp" to EntryFieldSnapshot("otp", "otpauth://totp/local"),
                "ApiSecret" to EntryFieldSnapshot("ApiSecret", "tok-local", ConflictFieldCategory.PROTECTED_CUSTOM_FIELD, true),
                "LastAccessTime" to EntryFieldSnapshot("LastAccessTime", "100"),
                "UsageCount" to EntryFieldSnapshot("UsageCount", "3"),
            ),
        )
        val external = EntryVersionSnapshot(
            entryUuid = "uuid-2",
            displayTitle = "Cloud",
            fields = mapOf(
                "Title" to EntryFieldSnapshot("Title", "Cloud External"),
                "UserName" to EntryFieldSnapshot("UserName", "alice@local"),
                "Password" to EntryFieldSnapshot("Password", "ext-pass"),
                "otp" to EntryFieldSnapshot("otp", "otpauth://totp/ext"),
                "ApiSecret" to EntryFieldSnapshot("ApiSecret", "tok-ext", ConflictFieldCategory.PROTECTED_CUSTOM_FIELD, true),
                "LastAccessTime" to EntryFieldSnapshot("LastAccessTime", "200"),
                "UsageCount" to EntryFieldSnapshot("UsageCount", "8"),
            ),
        )

        val item = requireNotNull(ConflictMergeEngine.analyzeEntryConflict(local, external))
        assertEquals(setOf("LastAccessTime", "UsageCount"), item.ignoredPseudoConflictKeys)
        assertEquals(setOf("Title", "Password", "otp", "ApiSecret"), item.diffs.map { it.fieldKey }.toSet())

        val byKey = item.diffs.associateBy { it.fieldKey }
        assertFalse(byKey.getValue("Title").isSensitive)
        assertTrue(byKey.getValue("Password").isSensitive)
        assertTrue(byKey.getValue("otp").isSensitive)
        assertTrue(byKey.getValue("ApiSecret").isSensitive)
    }

    @Test
    fun `sensitive fields default to masked and remain forced masked during screen recording`() {
        assertEquals(
            ConflictMergeEngine.MASKED_PLACEHOLDER,
            ConflictMergeEngine.maskValue("s3cr3t", isSensitive = true, isRevealed = false, isScreenRecordingActive = false),
        )
        assertEquals(
            "s3cr3t",
            ConflictMergeEngine.maskValue("s3cr3t", isSensitive = true, isRevealed = true, isScreenRecordingActive = false),
        )
        assertEquals(
            ConflictMergeEngine.MASKED_PLACEHOLDER,
            ConflictMergeEngine.maskValue("s3cr3t", isSensitive = true, isRevealed = true, isScreenRecordingActive = true),
        )
        assertEquals(
            "https://example.com",
            ConflictMergeEngine.maskValue("https://example.com", isSensitive = false, isRevealed = false, isScreenRecordingActive = true),
        )
    }

    @Test
    fun `applyFieldResolutions merges mixed local and external selections and handles field removal`() {
        val local = EntryVersionSnapshot(
            entryUuid = "uuid-3",
            displayTitle = "Bank",
            fields = mapOf(
                "Title" to EntryFieldSnapshot("Title", "Bank Local", ConflictFieldCategory.TITLE),
                "Password" to EntryFieldSnapshot("Password", "pw-local", ConflictFieldCategory.PASSWORD, true),
                "Notes" to EntryFieldSnapshot("Notes", "local-note", ConflictFieldCategory.NOTES),
                "LocalOnlyTag" to EntryFieldSnapshot("LocalOnlyTag", "temp"),
            ),
        )
        val external = EntryVersionSnapshot(
            entryUuid = "uuid-3",
            displayTitle = "Bank",
            fields = mapOf(
                "Title" to EntryFieldSnapshot("Title", "Bank External", ConflictFieldCategory.TITLE),
                "Password" to EntryFieldSnapshot("Password", "pw-ext", ConflictFieldCategory.PASSWORD, true),
                "Notes" to EntryFieldSnapshot("Notes", "ext-note", ConflictFieldCategory.NOTES),
                "URL" to EntryFieldSnapshot("URL", "https://bank.example", ConflictFieldCategory.URL),
            ),
        )

        val conflict = ConflictMergeEngine.analyzeEntryConflict(local, external)
        assertNotNull(conflict)
        val resolved = ConflictMergeEngine.applyFieldResolutions(
            conflict = conflict!!,
            choices = mapOf(
                "Title" to ConflictResolutionChoice.KEEP_LOCAL,
                "Password" to ConflictResolutionChoice.USE_EXTERNAL,
                "Notes" to ConflictResolutionChoice.KEEP_LOCAL,
                "URL" to ConflictResolutionChoice.USE_EXTERNAL,
                "LocalOnlyTag" to ConflictResolutionChoice.USE_EXTERNAL,
            ),
        )

        assertEquals("Bank Local", resolved.mergedFields["Title"]?.value)
        assertEquals("pw-ext", resolved.mergedFields["Password"]?.value)
        assertEquals("local-note", resolved.mergedFields["Notes"]?.value)
        assertEquals("https://bank.example", resolved.mergedFields["URL"]?.value)
        assertNull("Selecting external when field absent in external removes it", resolved.mergedFields["LocalOnlyTag"])
    }
}
