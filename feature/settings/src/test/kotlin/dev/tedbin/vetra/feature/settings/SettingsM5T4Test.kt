package dev.tedbin.vetra.feature.settings

import androidx.compose.ui.graphics.Color
import dev.tedbin.vetra.core.designsystem.VetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsM5T4Test {

    @Test
    fun onboardingWizard_hasSevenStepsAndDistinctPresetOutputs() {
        assertEquals(7, ONBOARDING_TOTAL_STEPS)
        assertEquals(4, OnboardingLayoutPreset.entries.size)

        val minimal = buildOnboardingResult(
            preset = OnboardingLayoutPreset.MINIMAL_PASSWORD,
            themeMode = VetraThemeMode.DARK,
            hapticsLevel = VetraHapticsLevel.STRONG,
            reduceMotionEnabled = true,
        )
        assertEquals(listOf("VAULT", "SETTINGS"), minimal.dockTabIds)
        assertEquals("COMPACT", minimal.vaultListDensity)
        assertEquals("ALL", minimal.vaultGroupMode)
        assertEquals(VetraThemeMode.DARK, minimal.themeMode)
        assertEquals(VetraHapticsLevel.STRONG, minimal.hapticsLevel)
        assertTrue(minimal.reduceMotionEnabled)

        val gaming = buildOnboardingResult(OnboardingLayoutPreset.GAMING_SECURITY)
        assertTrue("STEAM" in gaming.dockTabIds)
        assertTrue("GENERATOR" in gaming.dockTabIds)
        assertEquals("CATEGORY", gaming.vaultGroupMode)

        val wallet = buildOnboardingResult(OnboardingLayoutPreset.WALLET_NOTES)
        assertTrue("WALLET" in wallet.dockTabIds)
        assertTrue("NOTES" in wallet.dockTabIds)
        assertEquals("COMFORTABLE", wallet.vaultListDensity)
    }

    @Test
    fun dockCustomizationRules_enforcesRequiredTabsTwoToSixLimitAndReordering() {
        val defaults = DockCustomizationRules.resetToDefault()
        assertEquals(VetraSecurityPreferences.DEFAULT_DOCK_TAB_IDS, defaults)
        assertEquals(5, defaults.size)
        assertEquals(DockValidationState.VALID, DockCustomizationRules.validate(defaults))
        assertTrue(DockCustomizationRules.canSave(defaults))

        assertNull(VetraDockModule.fromId(VetraSecurityPreferences.DOCK_PASSKEY))
        assertNull(VetraDockModule.fromId(VetraSecurityPreferences.DOCK_TOOLS))
        assertEquals(VetraDockModule.GENERATOR, VetraDockModule.fromId(VetraSecurityPreferences.DOCK_GENERATOR))

        val afterDisableVault = DockCustomizationRules.toggleModule(defaults, "VAULT", enabled = false)
        assertTrue("VAULT" in afterDisableVault)
        val afterDisableSettings = DockCustomizationRules.toggleModule(defaults, "SETTINGS", enabled = false)
        assertTrue("SETTINGS" in afterDisableSettings)

        val minimalTwo = DockCustomizationRules.toggleModule(
            DockCustomizationRules.toggleModule(
                DockCustomizationRules.toggleModule(defaults, "AUTHENTICATOR", enabled = false),
                "WALLET",
                enabled = false,
            ),
            "NOTES",
            enabled = false,
        )
        assertEquals(2, minimalTwo.size)
        assertEquals(DockValidationState.VALID, DockCustomizationRules.validate(minimalTwo))
        assertTrue(DockCustomizationRules.canSave(minimalTwo))

        val withGenerator = DockCustomizationRules.toggleModule(defaults, "GENERATOR", enabled = true)
        assertEquals(6, withGenerator.size)
        assertEquals(DockValidationState.VALID, DockCustomizationRules.validate(withGenerator))
        val movedUp = DockCustomizationRules.moveModule(withGenerator, "GENERATOR", delta = -1)
        assertEquals(withGenerator.indexOf("GENERATOR") - 1, movedUp.indexOf("GENERATOR"))

        val tooMany = DockCustomizationRules.toggleModule(movedUp, "STEAM", enabled = true)
        assertEquals(7, tooMany.size)
        assertEquals(DockValidationState.TOO_MANY, DockCustomizationRules.validate(tooMany))
        assertFalse(DockCustomizationRules.canSave(tooMany))
    }

    @Test
    fun formatReadableSafUri_decodesPercentEncodingAndBuildsHierarchy() {
        assertNull(formatReadableSafUri(null))
        assertNull(formatReadableSafUri("   "))

        assertEquals(
            "Primary storage / Documents / vault.kdbx",
            formatReadableSafUri("content://com.android.externalstorage.documents/document/primary%3ADocuments%2Fvault.kdbx"),
        )
        assertEquals(
            "Primary storage / Documents / Vetra / my vault+2026.kdbx",
            formatReadableSafUri(
                "content://com.android.externalstorage.documents/tree/primary%3ADocuments/document/primary%3ADocuments%2FVetra%2Fmy%20vault+2026.kdbx",
            ),
        )
        assertEquals(
            "Primary storage / Download / backup.kdbx",
            formatReadableSafUri("content://com.android.providers.downloads.documents/document/raw%3A%2Fstorage%2Femulated%2F0%2FDownload%2Fbackup.kdbx"),
        )
        assertEquals(
            "Primary storage / Documents / Work / team.kdbx",
            formatReadableSafUri("content://com.android.externalstorage.documents/document/home%3AWork%2Fteam.kdbx"),
        )
        assertEquals(
            "1234-5678 / Backups / vault.kdbx",
            formatReadableSafUri("content://com.android.externalstorage.documents/document/1234-5678%3ABackups%2Fvault.kdbx"),
        )
    }

    @Test
    fun settingsGlobalSearch_filtersBilingualKeywordsAndHighlightsSpans() {
        val entries = listOf(
            SettingsSearchEntry(
                id = "dock",
                title = "自定义底栏模块",
                subtitle = "已启用 5 个标签",
                keywords = listOf("dock", "bottom", "底栏"),
            ),
            SettingsSearchEntry(
                id = "flush",
                title = "Immediate cross-device flush",
                subtitle = "Write SAF changes immediately",
                keywords = listOf("sync", "saf", "刷盘"),
            ),
            SettingsSearchEntry(
                id = "permissions",
                title = "分组权限与能力诊断",
                subtitle = "Autofill, passkeys, battery",
                keywords = listOf("permission", "battery", "权限"),
            ),
        )

        val cnMatches = filterSettingsSearchEntries(entries, "底栏")
        assertEquals(listOf("dock"), cnMatches.map { it.id })

        val enMatches = filterSettingsSearchEntries(entries, "SAF")
        assertEquals(listOf("flush"), enMatches.map { it.id })

        val highlighted = buildHighlightedSettingsText(
            text = "Immediate cross-device flush",
            highlightQuery = "flush",
            highlightBackground = Color.Yellow,
            highlightTextColor = Color.Black,
        )
        assertEquals(1, highlighted.spanStyles.size)
        val span = highlighted.spanStyles.first()
        assertEquals("flush", highlighted.text.substring(span.start, span.end))
    }

    @Test
    fun permissionDiagnostics_producesAllFourRequiredGroups() {
        val grouped = buildPermissionDiagnosticEntries(
            PermissionDiagnosticsSnapshot(
                autofillEnabled = true,
                credentialManagerSupported = true,
                notificationsEnabled = false,
                liveUpdatesReady = false,
                safUriPersisted = true,
                ignoringBatteryOptimizations = false,
                biometricHardwareAvailable = true,
                biometricEnrolled = true,
                nfcSupported = true,
                nfcEnabled = false,
                usbHostSupported = true,
            ),
        )
        assertEquals(4, grouped.size)
        assertTrue(grouped[PermissionDiagnosticGroup.CREDENTIALS_AND_AUTOFILL]!!.size == 2)
        assertTrue(grouped[PermissionDiagnosticGroup.NOTIFICATIONS_AND_LIVE_UPDATES]!!.size == 2)
        assertTrue(grouped[PermissionDiagnosticGroup.STORAGE_AND_BACKGROUND_SYNC]!!.size == 2)
        assertTrue(grouped[PermissionDiagnosticGroup.BIOMETRIC_AND_HARDWARE_SECURITY]!!.size == 3)
    }
}
