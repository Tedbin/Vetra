package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryDetailM3eTest {

    private fun sampleDetail(
        kind: EntryKind,
        customFields: List<CustomFieldMeta>,
        hasPasskey: Boolean = false,
        hasTotp: Boolean = false,
    ): EntryDetail = EntryDetail(
        summary = EntrySummary(
            uuid = "u-1",
            groupUuid = "g-1",
            kind = kind,
            title = "Sample",
            subtitle = "",
            urls = emptyList(),
            tags = emptyList(),
            isFavorite = false,
            hasTotp = hasTotp,
            hasPasskey = hasPasskey,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_700_000_000L,
        ),
        username = "alice",
        notes = "note",
        customFields = customFields,
        attachments = emptyList(),
        historyTimestampsEpochSec = emptyList(),
        createdAtEpochSec = 1_700_000_000L,
    )

    @Test
    fun parseBlockOrderAlignsWithDefaultDetailBlockOrderAcrossAllKinds() {
        assertEquals(
            listOf(
                EntryDetailBlockId.CREDENTIALS,
                EntryDetailBlockId.TOTP,
                EntryDetailBlockId.URLS,
                EntryDetailBlockId.NOTES,
                EntryDetailBlockId.CUSTOM_FIELDS,
                EntryDetailBlockId.SPECIAL_DATA,
            ),
            parseBlockOrder(emptyList(), EntryKind.Login),
        )
        assertEquals(
            defaultDetailBlockOrder(EntryKind.BankCard),
            parseBlockOrder(emptyList(), EntryKind.BankCard),
        )
        assertEquals(
            defaultDetailBlockOrder(EntryKind.IdentityDoc),
            parseBlockOrder(emptyList(), EntryKind.IdentityDoc),
        )
        assertEquals(
            EntryDetailBlockId.NOTES,
            parseBlockOrder(emptyList(), EntryKind.SecureNote).first(),
        )
    }

    @Test
    fun parseBlockOrderRespectsCustomOrderForBankCardIdentityDocAndSecureNote() {
        val custom = listOf(CustomFieldMeta(BLOCK_ORDER_FIELD_KEY, "custom_fields,notes,credentials", false))
        for (kind in listOf(EntryKind.BankCard, EntryKind.IdentityDoc, EntryKind.SecureNote)) {
            val order = parseBlockOrder(custom, kind)
            assertEquals(EntryDetailBlockId.CUSTOM_FIELDS, order[0])
            assertEquals(EntryDetailBlockId.NOTES, order[1])
            assertEquals(EntryDetailBlockId.CREDENTIALS, order[2])
            assertTrue(order.contains(EntryDetailBlockId.SPECIAL_DATA))
        }
    }

    @Test
    fun loginEntryKeepsBankAndDocNamedCustomFieldsWhileBankCardFiltersOwnStructuredKeys() {
        val fields = listOf(
            CustomFieldMeta("Bank Name", "DBS", false),
            CustomFieldMeta("Card Holder", "Alice", false),
            CustomFieldMeta("DocType", "Passport", false),
            CustomFieldMeta("VETRA_BLOCK_ORDER", "credentials,notes", false),
            CustomFieldMeta("MonicaItemType", "login", false),
            CustomFieldMeta("CustomNote", "keep-me", false),
        )
        val loginVisible = filterVisibleDetailCustomFields(sampleDetail(EntryKind.Login, fields)).map { it.key }
        assertEquals(listOf("Bank Name", "Card Holder", "DocType", "CustomNote"), loginVisible)

        val bankVisible = filterVisibleDetailCustomFields(sampleDetail(EntryKind.BankCard, fields)).map { it.key }
        assertEquals(listOf("DocType", "CustomNote"), bankVisible)
    }

    @Test
    fun technicalCustomFieldsArePartitionedForDefaultCollapsedSubgroup() {
        val fields = listOf(
            CustomFieldMeta("otp", null, true),
            CustomFieldMeta("TimeOtp-Secret-Base32", null, true),
            CustomFieldMeta("TimeOtp-Period", "30", false),
            CustomFieldMeta("TOTP Seed", null, true),
            CustomFieldMeta("TOTP Settings", "30;6", false),
            CustomFieldMeta("MonicaLocalId", "42", false),
            CustomFieldMeta("RecoveryEmail", "backup@example.com", false),
        )

        val withTotp = partitionDetailCustomFields(sampleDetail(EntryKind.Login, fields, hasTotp = true))
        assertEquals(listOf("RecoveryEmail"), withTotp.regularFields.map { it.key })
        assertEquals(
            listOf("otp", "TimeOtp-Secret-Base32", "TimeOtp-Period", "TOTP Seed", "TOTP Settings", "MonicaLocalId"),
            withTotp.technicalFields.map { it.key },
        )

        val withoutTotp = partitionDetailCustomFields(sampleDetail(EntryKind.Login, fields, hasTotp = false))
        assertEquals(listOf("MonicaLocalId"), withoutTotp.technicalFields.map { it.key })
        assertTrue(withoutTotp.regularFields.any { it.key == "otp" })
        assertTrue(withoutTotp.regularFields.any { it.key == "RecoveryEmail" })

        assertTrue(isTechnicalCustomFieldKey("MonicaLocalId", hasParsedTotp = false))
        assertTrue(isTechnicalCustomFieldKey("otp", hasParsedTotp = true))
        assertTrue(isTechnicalCustomFieldKey("TimeOtp-Algorithm", hasParsedTotp = true))
        assertTrue(isTechnicalCustomFieldKey("TOTP Settings", hasParsedTotp = true))
        assertFalse(isTechnicalCustomFieldKey("TOTP Settings", hasParsedTotp = false))
        assertFalse(isTechnicalCustomFieldKey("RecoveryEmail", hasParsedTotp = true))
    }

    @Test
    fun passkeyUnderlyingFieldsAreHiddenFromCustomFieldsAndExtractedToPasskeyInfoCard() {
        val fields = listOf(
            CustomFieldMeta("KPEX_PASSKEY_CREDENTIAL_ID", null, true),
            CustomFieldMeta("KPEX_PASSKEY_PRIVATE_KEY_PEM", null, true),
            CustomFieldMeta("KPEX_PASSKEY_RELYING_PARTY", "github.com", false),
            CustomFieldMeta("KPEX_PASSKEY_USERNAME", "octocat", false),
            CustomFieldMeta("KPEX_PASSKEY_USER_HANDLE", null, true),
            CustomFieldMeta("KPEX_PASSKEY_USER_DISPLAY_NAME", "Octo Cat", false),
            CustomFieldMeta("KPEX_PASSKEY_ORIGIN", "https://github.com", false),
            CustomFieldMeta("KPEX_PASSKEY_FLAG_BE", "0", false),
            CustomFieldMeta("KPEX_PASSKEY_FLAG_BS", "1", false),
            CustomFieldMeta("Passkey", "", false),
            CustomFieldMeta("Monica Passkey Data", """{"legacy":true}""", false),
            CustomFieldMeta("UserCustomTag", "visible", false),
        )
        val detail = sampleDetail(EntryKind.Passkey, fields, hasPasskey = true)
        val visible = filterVisibleDetailCustomFields(detail).map { it.key }
        assertEquals(listOf("UserCustomTag"), visible)

        val (specialBlocks, consumed) = extractSpecialReadonlyBlocks(fields, reservedCustomFieldKeysFor(EntryKind.Passkey))
        assertTrue(specialBlocks.isEmpty())
        assertTrue(consumed.isEmpty())

        val info = extractPasskeyDetailInfo(detail)
        assertNotNull(info)
        val nonNull = info!!
        assertEquals("github.com", nonNull.rpId)
        assertEquals("octocat", nonNull.username)
        assertEquals(1_700_000_000L, nonNull.createdAtEpochSec)
        assertFalse(nonNull.backupEligible)
        assertFalse(nonNull.backupState)
        assertTrue(nonNull.advancedFields.any { it.key == "KPEX_PASSKEY_CREDENTIAL_ID" && it.isProtected })
    }

    @Test
    fun splitMultiLineUrlsPreservesCommasAndDeduplicates() {
        val input = listOf(
            "https://example.com/a,b?x=1,2\nhttps://other.test/path",
            "https://example.com/a,b?x=1,2\r\n  ",
        )
        assertEquals(
            listOf("https://example.com/a,b?x=1,2", "https://other.test/path"),
            splitMultiLineUrls(input),
        )
    }

    @Test
    fun normalizeLaunchableHttpUrlBlocksDangerousSchemesAndAllowsHttpHttps() {
        assertEquals("https://example.com/login", normalizeLaunchableHttpUrl("https://example.com/login"))
        assertEquals("http://192.168.1.1:8080", normalizeLaunchableHttpUrl("http://192.168.1.1:8080"))
        assertEquals("https://github.com/Tedbin", normalizeLaunchableHttpUrl("github.com/Tedbin"))
        assertNull(normalizeLaunchableHttpUrl("javascript:alert(1)"))
        assertNull(normalizeLaunchableHttpUrl("file:///etc/passwd"))
        assertNull(normalizeLaunchableHttpUrl("intent://scan/#Intent;end"))
        assertNull(normalizeLaunchableHttpUrl("content://com.example/secret"))
        assertNull(normalizeLaunchableHttpUrl("https://"))
    }

    @Test
    fun extractSpecialReadonlyBlocksParsesWifiSshAiAndGenericJson() {
        val fields = listOf(
            CustomFieldMeta("monica_wifi_data", """{"ssid":"Home5G","password":"wifi-secret","security":"WPA3"}""", false),
            CustomFieldMeta("monica_ssh_private_key", null, true),
            CustomFieldMeta("monica_ai_key", "sk-test-123", false),
            CustomFieldMeta("extra_meta", """{"region":"sg","token":"tok-1"}""", false),
            CustomFieldMeta("plain_field", "hello", false),
        )
        val (blocks, consumed) = extractSpecialReadonlyBlocks(fields, reservedCustomFieldKeysFor(EntryKind.Login))
        assertEquals(4, blocks.size)
        assertEquals(setOf("monica_wifi_data", "monica_ssh_private_key", "monica_ai_key", "extra_meta"), consumed)
        val wifiBlock = blocks.first { it.kind == SpecialReadonlyKind.WIFI }
        assertTrue(wifiBlock.fields.first { it.label == "password" }.isSensitive)
        assertFalse(wifiBlock.fields.first { it.label == "ssid" }.isSensitive)
    }

    @Test
    fun canEncodeCode128ValidatesAsciiSingleLineAndLength() {
        assertTrue(canEncodeCode128("ABC-123_!@#"))
        assertFalse(canEncodeCode128(""))
        assertFalse(canEncodeCode128("line1\nline2"))
        assertFalse(canEncodeCode128("中文测试"))
        assertFalse(canEncodeCode128("a".repeat(121)))
    }
}
