package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.EntryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.CharBuffer

class EntryEditM3eTest {

    @Test
    fun defaultAndCustomBlockOrderRoundTripsCleanly() {
        val loginDefault = defaultEntryBlockOrder(EntryKind.Login)
        assertEquals(
            listOf(
                EntryContentBlock.CREDENTIALS,
                EntryContentBlock.TOTP,
                EntryContentBlock.URLS,
                EntryContentBlock.NOTES,
                EntryContentBlock.CUSTOM_FIELDS,
            ),
            loginDefault,
        )
        assertNull(serializeEntryBlockOrder(loginDefault, EntryKind.Login))

        val reordered = reorderEntryBlocks(loginDefault, fromIndex = 0, toIndex = 3)
        val serialized = serializeEntryBlockOrder(reordered, EntryKind.Login)
        assertEquals("totp,urls,notes,credentials,custom_fields", serialized)
        assertEquals(reordered, parseEntryBlockOrder(serialized, EntryKind.Login))
    }

    @Test
    fun parseBlockOrderIgnoresUnknownIdsAndAppendsMissingDefaults() {
        val parsed = parseEntryBlockOrder("notes, unknown_block, custom_fields", EntryKind.Login)
        assertEquals(
            listOf(
                EntryContentBlock.NOTES,
                EntryContentBlock.CUSTOM_FIELDS,
                EntryContentBlock.CREDENTIALS,
                EntryContentBlock.TOTP,
                EntryContentBlock.URLS,
            ),
            parsed,
        )
    }

    @Test
    fun moveUpDownAndVisibleSubsetReorderPreserveFullOrder() {
        val initial = defaultEntryBlockOrder(EntryKind.Login)
        val movedDown = moveEntryBlockDown(initial, EntryContentBlock.CREDENTIALS)
        assertEquals(EntryContentBlock.TOTP, movedDown[0])
        assertEquals(EntryContentBlock.CREDENTIALS, movedDown[1])
        assertEquals(initial, moveEntryBlockUp(movedDown, EntryContentBlock.CREDENTIALS))

        val visible = listOf(EntryContentBlock.CREDENTIALS, EntryContentBlock.NOTES, EntryContentBlock.CUSTOM_FIELDS)
        val subsetReordered = reorderVisibleBlocksInFullOrder(initial, visible, fromVisibleIndex = 0, toVisibleIndex = 2)
        assertEquals(EntryContentBlock.CUSTOM_FIELDS, subsetReordered[3])
        assertEquals(EntryContentBlock.CREDENTIALS, subsetReordered[4])
    }

    @Test
    fun blockOrderMetadataKeyIsAlwaysFilteredFromCustomFields() {
        val raw = listOf(
            VETRA_BLOCK_ORDER_KEY to "notes,credentials",
            "Department" to "Security",
            "Bank Name" to "Chase",
        )
        val loginFiltered = filterEditableCustomFields(raw, EntryKind.Login)
        assertEquals(listOf("Department" to "Security", "Bank Name" to "Chase"), loginFiltered)

        val cardFiltered = filterEditableCustomFields(raw, EntryKind.BankCard)
        assertEquals(listOf("Department" to "Security"), cardFiltered)
    }

    @Test
    fun reorderingBlocksTriggersUnsavedChangesDetection() {
        val base = EntryEditFormSnapshot(
            kind = EntryKind.Login, groupUuid = "root", isFavorite = false, iconKey = null,
            expiryDaysOption = 0, title = "GitHub", username = "alice", urlsMultiline = "",
            tagsCsv = "", notes = "", noteMarkdown = false, clearExistingTotp = false,
            cardHolder = "", cardExpiry = "", cardBrand = "", cardBank = "", cardBilling = "",
            docType = "", fullName = "", issuingCountry = "", issuingAuthority = "",
            issueDate = "", birthDate = "", customFields = emptyList(),
            blockOrder = defaultEntryBlockOrder(EntryKind.Login),
        )
        assertFalse(hasUnsavedEntryChanges(base, base))

        val reordered = base.copy(blockOrder = moveEntryBlockDown(base.blockOrder, EntryContentBlock.CREDENTIALS))
        assertTrue(hasUnsavedEntryChanges(base, reordered))
    }

    @Test
    fun titleAndCustomFieldKeyValidationCoverAllErrorCases() {
        assertEquals(EntryTitleError.REQUIRED, validateEntryTitle("   "))
        assertNull(validateEntryTitle("My Login"))

        assertEquals(
            CustomFieldKeyError.EMPTY,
            validateCustomFieldKey(" ", EntryKind.Login, emptyList(), emptyList()),
        )
        assertEquals(
            CustomFieldKeyError.RESERVED,
            validateCustomFieldKey(VETRA_BLOCK_ORDER_KEY, EntryKind.Login, emptyList(), emptyList()),
        )
        assertEquals(
            CustomFieldKeyError.RESERVED,
            validateCustomFieldKey("CardNumber", EntryKind.BankCard, emptyList(), emptyList()),
        )
        assertNull(
            validateCustomFieldKey("Bank Name", EntryKind.Login, emptyList(), emptyList()),
        )
        assertEquals(
            CustomFieldKeyError.DUPLICATE,
            validateCustomFieldKey("recovery", EntryKind.Login, listOf("Recovery"), emptyList()),
        )
        assertEquals(
            CustomFieldKeyError.DUPLICATE,
            validateCustomFieldKey("pin_code", EntryKind.Login, emptyList(), listOf("PIN_CODE")),
        )
    }

    @Test
    fun formValidationCombinesTitleAndTotpChecks() {
        val bad = validateEntryEditForm(title = "", totpInput = "not-valid!", clearExistingTotp = false)
        assertFalse(bad.isValid)
        assertNotNull(bad.titleError)
        assertNotNull(bad.totpError)

        val clearedTotp = validateEntryEditForm(title = "Acme", totpInput = "not-valid!", clearExistingTotp = true)
        assertTrue(clearedTotp.isValid)
    }

    @Test
    fun charSequenceTotpValidationAvoidsStringConversionAndHandlesBuffers() {
        val validUriBuf = StringBuilder("  otpauth://totp/Vetra:alice?secret=JBSWY3DPEHPK3PXP&issuer=Vetra  ")
        assertNull(validateTotpUriOrSecret(validUriBuf))

        val validBase32Buf = CharBuffer.wrap("JBSW Y3DP-EHPK 3PXP====")
        assertNull(validateTotpUriOrSecret(validBase32Buf))

        val validPercentPaddedUri = CharBuffer.wrap("otpauth://totp/Test?secret=JBSWY3DPEHPK3PXP%3D%3D")
        assertNull(validateTotpUriOrSecret(validPercentPaddedUri))

        val invalidScheme = StringBuilder("https://example.com/?secret=JBSWY3DPEHPK3PXP")
        assertEquals(EntryTotpError.INVALID_FORMAT, validateTotpUriOrSecret(invalidScheme))

        val missingSecret = CharBuffer.wrap("otpauth://totp/Vetra:alice?issuer=Vetra")
        assertEquals(EntryTotpError.INVALID_FORMAT, validateTotpUriOrSecret(missingSecret))

        val shortBase32 = StringBuilder("JBSW")
        assertEquals(EntryTotpError.INVALID_FORMAT, validateTotpUriOrSecret(shortBase32))

        val invalidBase32Digit = CharBuffer.wrap("JBSWY3DP1890ABCD")
        assertEquals(EntryTotpError.INVALID_FORMAT, validateTotpUriOrSecret(invalidBase32Digit))

        val blankBuf = StringBuilder("   ")
        assertNull(validateTotpUriOrSecret(blankBuf))
    }
}
