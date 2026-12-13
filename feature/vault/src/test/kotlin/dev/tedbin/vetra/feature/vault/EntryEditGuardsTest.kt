package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.EntryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryEditGuardsTest {

    @Test
    fun loginEntryPreservesBankCardAndIdentityKeys() {
        val raw = listOf(
            "PIN" to "1234",
            "Bank Name" to "Chase",
            "CardNumber" to "4111",
            "DocType" to "Passport",
            "VETRA_NOTE_FORMAT" to "markdown",
            "MonicaItemType" to "login",
            "RecoveryEmail" to "user@example.com",
        )
        val filtered = filterEditableCustomFields(raw, EntryKind.Login)
        assertEquals(
            listOf(
                "PIN" to "1234",
                "Bank Name" to "Chase",
                "CardNumber" to "4111",
                "DocType" to "Passport",
                "VETRA_NOTE_FORMAT" to "markdown",
                "RecoveryEmail" to "user@example.com",
            ),
            filtered,
        )
    }

    @Test
    fun bankCardEntryFiltersBankCardAndMonicaMetadataKeysOnly() {
        val raw = listOf(
            "CardHolder" to "Jane",
            "PIN" to "4321",
            "Bank Name" to "HSBC",
            "MonicaIsFavorite" to "1",
            "DocType" to "KeepMe",
            "SupportPhone" to "800-555-0100",
        )
        val filtered = filterEditableCustomFields(raw, EntryKind.BankCard)
        assertEquals(
            listOf(
                "DocType" to "KeepMe",
                "SupportPhone" to "800-555-0100",
            ),
            filtered,
        )
    }

    @Test
    fun identityDocEntryFiltersOnlyIdentityKeysAndMonicaMetadata() {
        val raw = listOf(
            "DocType" to "Passport",
            "DocFullName" to "Jane Doe",
            "PIN" to "9999",
            "MonicaItemNotes" to "meta",
        )
        val filtered = filterEditableCustomFields(raw, EntryKind.IdentityDoc)
        assertEquals(listOf("PIN" to "9999"), filtered)
    }

    @Test
    fun secureNoteEntryFiltersOnlyNoteFormatAndMonicaMetadata() {
        val raw = listOf(
            "VETRA_NOTE_FORMAT" to "markdown",
            "MonicaItemData" to "{}",
            "PIN" to "0000",
        )
        val filtered = filterEditableCustomFields(raw, EntryKind.SecureNote)
        assertEquals(listOf("PIN" to "0000"), filtered)
    }

    @Test
    fun dirtyDetectionReturnsFalseWhenUnchangedAndReverted() {
        val initial = sampleSnapshot()
        assertFalse(hasUnsavedEntryChanges(initial, initial.copy()))
        val modified = initial.copy(title = "Edited Title")
        assertTrue(hasUnsavedEntryChanges(initial, modified))
        val reverted = modified.copy(title = initial.title)
        assertFalse(hasUnsavedEntryChanges(initial, reverted))
    }

    @Test
    fun dirtyDetectionTriggersOnPendingSecretOrCustomFieldDraft() {
        val initial = sampleSnapshot()
        assertTrue(hasUnsavedEntryChanges(initial, initial.copy(hasPendingSecretInput = true)))
        assertTrue(hasUnsavedEntryChanges(initial, initial.copy(newFieldKey = "BackupCode")))
        assertTrue(hasUnsavedEntryChanges(initial, initial.copy(customFields = listOf("Env" to "Prod"))))
    }

    private fun sampleSnapshot() = EntryEditFormSnapshot(
        kind = EntryKind.Login,
        groupUuid = "root",
        isFavorite = false,
        iconKey = null,
        expiryDaysOption = 0,
        title = "GitHub",
        username = "alice",
        urlsMultiline = "https://github.com",
        tagsCsv = "dev",
        notes = "",
        noteMarkdown = false,
        clearExistingTotp = false,
        cardHolder = "",
        cardExpiry = "",
        cardBrand = "",
        cardBank = "",
        cardBilling = "",
        docType = "",
        fullName = "",
        issuingCountry = "",
        issuingAuthority = "",
        issueDate = "",
        birthDate = "",
        customFields = emptyList(),
    )
}
