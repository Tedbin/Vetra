package dev.tedbin.vetra.feature.settings

import dev.tedbin.vetra.core.designsystem.VetraUiScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsSubpagesTest {

    @Test
    fun customFieldTemplates_jsonRoundTripPreservesAllTypesAndMasking() {
        val original = listOf(
            PresetCustomFieldTemplate("t1", "Recovery Email", PresetCustomFieldType.EMAIL, defaultMasked = false),
            PresetCustomFieldTemplate("t2", "Support PIN", PresetCustomFieldType.HIDDEN, defaultMasked = true),
            PresetCustomFieldTemplate("t3", "Backup Phone", PresetCustomFieldType.PHONE, defaultMasked = true),
            PresetCustomFieldTemplate("t4", "Expiry Date", PresetCustomFieldType.DATE, defaultMasked = false),
            PresetCustomFieldTemplate("t5", "Account Tier", PresetCustomFieldType.TEXT, defaultMasked = false),
        )
        val encoded = SettingsSubpagePreferences.serializeTemplates(original)
        val decoded = SettingsSubpagePreferences.deserializeTemplates(encoded)
        assertEquals(original, decoded)
        assertTrue(SettingsSubpagePreferences.deserializeTemplates(null).isEmpty())
        assertTrue(SettingsSubpagePreferences.deserializeTemplates("not-json").isEmpty())
    }

    @Test
    fun interfaceScaleHelpers_computeEquivalentDpiAndMapDiscreteUiScale() {
        assertEquals(420, SettingsSubpagePreferences.computeEquivalentDpi(420, 100))
        assertEquals(357, SettingsSubpagePreferences.computeEquivalentDpi(420, 85))
        assertEquals(483, SettingsSubpagePreferences.computeEquivalentDpi(420, 115))
        assertEquals(357, SettingsSubpagePreferences.computeEquivalentDpi(420, 50))
        assertEquals(483, SettingsSubpagePreferences.computeEquivalentDpi(420, 200))

        assertEquals(VetraUiScale.COMPACT, SettingsSubpagePreferences.mapPercentToUiScale(85))
        assertEquals(VetraUiScale.COMPACT, SettingsSubpagePreferences.mapPercentToUiScale(95))
        assertEquals(VetraUiScale.STANDARD, SettingsSubpagePreferences.mapPercentToUiScale(100))
        assertEquals(VetraUiScale.LARGE, SettingsSubpagePreferences.mapPercentToUiScale(105))
        assertEquals(VetraUiScale.LARGE, SettingsSubpagePreferences.mapPercentToUiScale(115))
    }

    @Test
    fun installedAppsFilter_ordersExcludedFirstAndMatchesLabelOrPackage() {
        val apps = listOf(
            InstalledAppEntry("com.example.zeta", "Zeta Bank", null),
            InstalledAppEntry("com.example.alpha", "Alpha Mail", null),
            InstalledAppEntry("org.browser.beta", "Beta Browser", null),
        )
        val ordered = filterInstalledApps(apps, "", excludedPackages = setOf("com.example.zeta"))
        assertEquals(
            listOf("com.example.zeta", "com.example.alpha", "org.browser.beta"),
            ordered.map { it.packageName },
        )

        val pkgMatch = filterInstalledApps(apps, "browser", excludedPackages = emptySet())
        assertEquals(listOf("org.browser.beta"), pkgMatch.map { it.packageName })

        val labelMatch = filterInstalledApps(apps, "ALPHA", excludedPackages = emptySet())
        assertEquals(listOf("com.example.alpha"), labelMatch.map { it.packageName })
    }

    @Test
    fun ossDependenciesCatalog_hasUniqueIdsAndCoversCoreStack() {
        val ids = VETRA_OSS_DEPENDENCIES.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.contains("compose"))
        assertTrue(ids.contains("argon2_rustcrypto"))
        assertTrue(ids.contains("uniffi"))
        assertTrue(ids.contains("jna"))
        assertFalse(ids.isEmpty())
    }
}
