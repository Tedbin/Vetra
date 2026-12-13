package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryDetailM3eTest {

    private fun sampleDetail(
        kind: EntryKind,
        customFields: List<CustomFieldMeta>,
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
            hasTotp = false,
            hasPasskey = false,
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
