package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.VaultTemplateContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3TemplatesAndFormTest {

    @Test
    fun cardNumberFormattingGroupsFourDigitsAndCapsAt19Digits() {
        assertEquals("4111 1111 1111 1234", VaultTemplateContract.formatCardNumberGrouped("4111-1111 1111-1234"))
        assertEquals("4111111111111234", VaultTemplateContract.normalizeCardNumberDigits("4111 1111 1111 1234"))
        assertEquals(19, VaultTemplateContract.normalizeCardNumberDigits("12345678901234567890123").length)
        assertEquals("", VaultTemplateContract.formatCardNumberGrouped("abcd"))
    }

    @Test
    fun kp2aUrlAndLegacyWebDomainRoundTripWithoutWritingWebDomain() {
        val fields = listOf(
            CustomFieldMeta("KP2A_URL_1", "https://backup.example.com", false),
            CustomFieldMeta("KP2A_URL_2", "androidapp://com.github.android", false),
            CustomFieldMeta("WebDomain", "legacy.example.org\napp.example.org", false),
            CustomFieldMeta("OtherField", "keep", false),
        )
        val (extraUrls, androidApps) = extractAndroidAppsAndExtraUrls(fields)
        assertEquals(listOf("https://backup.example.com", "legacy.example.org", "app.example.org"), extraUrls)
        assertEquals(listOf("com.github.android"), androidApps)

        val serialized = buildKp2aUrlCustomFields(extraUrls = extraUrls, androidPackages = androidApps)
        assertEquals("https://backup.example.com", serialized["KP2A_URL_1"])
        assertEquals("legacy.example.org", serialized["KP2A_URL_2"])
        assertEquals("app.example.org", serialized["KP2A_URL_3"])
        assertEquals("androidapp://com.github.android", serialized["KP2A_URL_4"])
        assertFalse(serialized.containsKey("WebDomain"))
    }

    @Test
    fun sshAndWifiTemplateKeysAreScopedToSubtypeOnly() {
        val raw = listOf(
            VaultTemplateContract.TEMPLATE_TYPE_KEY to VaultTemplateContract.TEMPLATE_SSH,
            VaultTemplateContract.SSH_HOST to "10.0.0.1",
            VaultTemplateContract.SSH_PORT to "2222",
            VaultTemplateContract.WIFI_SSID to "Office5G",
            "KP2A_URL_1" to "androidapp://com.termux",
            "WebDomain" to "ssh.internal",
            "Owner" to "DevOps",
        )
        val sshFiltered = filterEditableCustomFields(raw, EntryKind.Login, VaultTemplateContract.TEMPLATE_SSH)
        assertEquals(listOf(VaultTemplateContract.WIFI_SSID to "Office5G", "Owner" to "DevOps"), sshFiltered)

        val wifiFiltered = filterEditableCustomFields(raw, EntryKind.Login, VaultTemplateContract.TEMPLATE_WIFI)
        assertEquals(
            listOf(VaultTemplateContract.SSH_HOST to "10.0.0.1", VaultTemplateContract.SSH_PORT to "2222", "Owner" to "DevOps"),
            wifiFiltered,
        )
    }

    @Test
    fun entryExpiryDefaultsToNeverAndSupportsPresetsAndCustomCalendarDate() {
        val nowSec = 1_700_000_000L
        val (neverExp, neverTs) = resolveEntryExpiry(EXPIRY_OPTION_NEVER, null, nowSec)
        assertFalse(neverExp)
        assertNull(neverTs)

        val (presetExp, presetTs) = resolveEntryExpiry(90, null, nowSec)
        assertTrue(presetExp)
        assertEquals(nowSec + 90L * 86_400L, presetTs)

        val customEpochSec = 1_893_456_000L // 2030-01-01T00:00:00Z
        val (customExp, customTs) = resolveEntryExpiry(EXPIRY_OPTION_CUSTOM_DATE, customEpochSec, nowSec)
        assertTrue(customExp)
        assertEquals(customEpochSec, customTs)
        assertEquals("2030-01-01", formatExpiryDateIso(customEpochSec))
    }

    @Test
    fun passwordEntropyEstimatorDistinguishesWeakPatternsFromStrongAndPassphrases() {
        val common = PasswordEntropyEstimator.estimate("password")
        assertEquals(PasswordStrengthLevel.VERY_WEAK, common.level)
        assertTrue(common.warnings.contains("common_password"))

        val sequence = PasswordEntropyEstimator.estimate("qwerty12345")
        assertTrue(sequence.score <= 2)
        assertTrue(sequence.warnings.contains("keyboard_pattern") || sequence.warnings.contains("sequential_pattern"))

        val strongRandom = PasswordEntropyEstimator.estimate("X9#mK2!qL7@vP4&zR8*w")
        assertTrue(strongRandom.level == PasswordStrengthLevel.STRONG || strongRandom.level == PasswordStrengthLevel.VERY_STRONG)
        assertTrue(strongRandom.entropyBits >= 80.0)

        val passphrase = PasswordEntropyEstimator.estimate("Timber-Harbor-Quartz-Falcon42-Maple")
        assertTrue(passphrase.score >= 3)
        assertTrue(passphrase.entropyBits >= 60.0)
    }
}
