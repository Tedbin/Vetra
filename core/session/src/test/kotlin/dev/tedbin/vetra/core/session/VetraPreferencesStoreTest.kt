package dev.tedbin.vetra.core.session

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VetraPreferencesStoreTest {

    @Test
    fun defaults_areSafeAndCompleteOnFreshStore() {
        val prefs = InMemorySharedPreferences()
        val store = VetraPreferencesStore(prefs)
        val snapshot = store.read()

        assertEquals(VetraSecurityPreferences.DEFAULT_VAULT_SORT_ORDER, snapshot.vaultSortOrder)
        assertEquals(VetraSecurityPreferences.DEFAULT_VAULT_GROUP_MODE, snapshot.vaultGroupMode)
        assertEquals(VetraSecurityPreferences.DEFAULT_VAULT_LIST_DENSITY, snapshot.vaultListDensity)
        assertEquals(VetraSecurityPreferences.DEFAULT_DOCK_TAB_IDS, snapshot.dockTabIds)
        assertEquals(listOf("VAULT", "AUTHENTICATOR", "WALLET", "NOTES", "SETTINGS"), snapshot.dockTabIds)
        assertFalse(snapshot.solidHighContrastMode)
        assertFalse(snapshot.onboardingCompleted)
        assertEquals(VetraSecurityPreferences.DEFAULT_LAYOUT_PRESET, snapshot.layoutPreset)
        assertEquals(30, snapshot.recycleBinRetentionDays)
        assertFalse(snapshot.immediateFlushEnabled)
        assertFalse(snapshot.authenticatorTwoColumn)
        assertFalse(snapshot.authenticatorLiveNotificationEnabled)
        assertFalse(snapshot.authenticatorUnifiedProgressBar)
        assertEquals(VetraSecurityPreferences.CARD_CONTENT_SHOW_ALL, snapshot.vaultCardContentMode)
        assertEquals(100, snapshot.uiScalePercent)
        assertEquals("LIGHT", snapshot.hapticsLevelName)
        assertFalse(snapshot.reduceMotionEnabled)
        assertNull(snapshot.catppuccinFlavorName)
        assertNull(snapshot.seedColorName)
        assertEquals("", snapshot.appLocaleTag)
        assertEquals(snapshot, store.preferences.value)
    }

    @Test
    fun coldStart_restoresAllM5T4PreferencesExactly() {
        val backing = InMemorySharedPreferences()
        val firstRunStore = VetraPreferencesStore(backing)

        firstRunStore.updateVaultListPreferences(
            sortOrder = "TITLE_ASC",
            groupMode = "CATEGORY",
            listDensity = "COMPACT",
        )
        firstRunStore.updateDockTabIds(
            listOf("VAULT", "WALLET", "NOTES", "STEAM", "GENERATOR", "SETTINGS"),
        )
        firstRunStore.updateOnboarding(
            completed = true,
            layoutPreset = "WALLET_NOTES",
        )
        firstRunStore.updateRecycleBinRetentionDays(45)
        firstRunStore.updateImmediateFlushEnabled(true)
        firstRunStore.updateAuthenticatorPreferences(
            twoColumn = true,
            liveNotificationEnabled = true,
            unifiedProgressBar = true,
        )
        firstRunStore.updateVaultDisplayFlags(
            showListQuickCopy = false,
            cardContentMode = VetraSecurityPreferences.CARD_CONTENT_TITLE_USERNAME,
        )
        firstRunStore.updateDisplayAndMotion(
            uiScalePercent = 110,
            hapticsLevelName = "STRONG",
            reduceMotionEnabled = true,
            catppuccinFlavorName = "MOCHA",
            seedColorName = "SAPPHIRE",
            appLocaleTag = "zh-CN",
            solidHighContrastMode = true,
        )

        val coldStartStore = VetraPreferencesStore(backing)
        val restored = coldStartStore.read()

        assertEquals("TITLE_ASC", restored.vaultSortOrder)
        assertEquals("CATEGORY", restored.vaultGroupMode)
        assertEquals("COMPACT", restored.vaultListDensity)
        assertEquals(listOf("VAULT", "WALLET", "NOTES", "STEAM", "GENERATOR", "SETTINGS"), restored.dockTabIds)
        assertTrue(restored.solidHighContrastMode)
        assertTrue(restored.onboardingCompleted)
        assertEquals("WALLET_NOTES", restored.layoutPreset)
        assertEquals(45, restored.recycleBinRetentionDays)
        assertTrue(restored.immediateFlushEnabled)
        assertTrue(restored.authenticatorTwoColumn)
        assertTrue(restored.authenticatorLiveNotificationEnabled)
        assertTrue(restored.authenticatorUnifiedProgressBar)
        assertFalse(restored.showListQuickCopy)
        assertEquals(VetraSecurityPreferences.CARD_CONTENT_TITLE_USERNAME, restored.vaultCardContentMode)
        assertEquals(110, restored.uiScalePercent)
        assertEquals("STRONG", restored.hapticsLevelName)
        assertTrue(restored.reduceMotionEnabled)
        assertEquals("MOCHA", restored.catppuccinFlavorName)
        assertEquals("SAPPHIRE", restored.seedColorName)
        assertEquals("zh-CN", restored.appLocaleTag)
        assertEquals("zh-CN", restored.languageTag)
        assertEquals(restored, coldStartStore.preferences.value)
    }

    @Test
    fun dockTabSanitization_enforcesTwoToSixBoundsAndDropsLegacyTabs() {
        val backing = InMemorySharedPreferences()
        val store = VetraPreferencesStore(backing)

        store.updateDockTabIds(listOf("steam", "UNKNOWN", "PASSKEY", "TOOLS", "STEAM", "wallet"))
        assertEquals(listOf("VAULT", "STEAM", "WALLET", "SETTINGS"), VetraPreferencesStore(backing).read().dockTabIds)

        store.updateDockTabIds(listOf("VAULT", "SETTINGS"))
        val minimal = VetraPreferencesStore(backing).read().dockTabIds
        assertEquals(2, minimal.size)
        assertEquals(listOf("VAULT", "SETTINGS"), minimal)

        store.updateDockTabIds(
            listOf("VAULT", "AUTHENTICATOR", "WALLET", "NOTES", "STEAM", "GENERATOR", "SETTINGS"),
        )
        val clamped = VetraPreferencesStore(backing).read().dockTabIds
        assertEquals(6, clamped.size)
        assertTrue("VAULT" in clamped && "SETTINGS" in clamped)

        assertFalse(VetraSecurityPreferences.isValidDockTabCount(1))
        assertTrue(VetraSecurityPreferences.isValidDockTabCount(2))
        assertTrue(VetraSecurityPreferences.isValidDockTabCount(5))
        assertTrue(VetraSecurityPreferences.isValidDockTabCount(6))
        assertFalse(VetraSecurityPreferences.isValidDockTabCount(7))
    }

    @Test
    fun solidHighContrastMode_persistsViaAppearanceAndDedicatedUpdater() {
        val backing = InMemorySharedPreferences()
        val store = VetraPreferencesStore(backing)

        store.updateSolidHighContrastMode(true)
        assertTrue(VetraPreferencesStore(backing).read().solidHighContrastMode)

        store.updateAppearance(solidHighContrastMode = false)
        assertFalse(VetraPreferencesStore(backing).read().solidHighContrastMode)
    }

    @Test
    fun boundsAndClearing_clampRetentionAndUiScaleAndClearNullablePalettes() {
        val backing = InMemorySharedPreferences()
        val store = VetraPreferencesStore(backing)

        store.updateRecycleBinRetentionDays(1)
        assertEquals(7, store.preferences.value.recycleBinRetentionDays)

        store.updateRecycleBinRetentionDays(365)
        assertEquals(90, store.preferences.value.recycleBinRetentionDays)

        store.updateDisplayAndMotion(
            uiScalePercent = 88,
            hapticsLevelName = "INVALID",
            catppuccinFlavorName = "LATTE",
            seedColorName = "PEACH",
        )
        assertEquals(90, store.preferences.value.uiScalePercent)
        assertEquals("LIGHT", store.preferences.value.hapticsLevelName)
        assertEquals("LATTE", store.preferences.value.catppuccinFlavorName)
        assertEquals("PEACH", store.preferences.value.seedColorName)

        store.updateDisplayAndMotion(
            clearCatppuccinFlavor = true,
            clearSeedColor = true,
        )
        val afterClear = VetraPreferencesStore(backing).read()
        assertNull(afterClear.catppuccinFlavorName)
        assertNull(afterClear.seedColorName)
    }

    @Test
    fun autoBackupAndVaultDisplayFlagsPersistAndClamp() {
        val store = VetraPreferencesStore(InMemorySharedPreferences())
        val defaults = store.read()
        assertFalse(defaults.autoBackupEnabled)
        assertEquals(1, defaults.autoBackupIntervalDays)
        assertEquals(7, defaults.autoBackupMaxRetainedCount)
        assertTrue(defaults.autoBackupRequireCharging)
        assertTrue(defaults.showListQuickCopy)
        assertFalse(defaults.allowOnlineFaviconFetch)

        store.updateAutoBackup(enabled = true, intervalDays = 7, maxRetainedCount = 99, requireCharging = false)
        store.updateVaultDisplayFlags(
            showListQuickCopy = false,
            allowOnlineFaviconFetch = true,
            cardContentMode = VetraSecurityPreferences.CARD_CONTENT_TITLE_ONLY,
        )

        val updated = store.read()
        assertTrue(updated.autoBackupEnabled)
        assertEquals(7, updated.autoBackupIntervalDays)
        assertEquals(30, updated.autoBackupMaxRetainedCount)
        assertFalse(updated.autoBackupRequireCharging)
        assertFalse(updated.showListQuickCopy)
        assertTrue(updated.allowOnlineFaviconFetch)
        assertEquals(VetraSecurityPreferences.CARD_CONTENT_TITLE_ONLY, updated.vaultCardContentMode)
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)
        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = InMemoryEditor(data)
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
    }

    private class InMemoryEditor(
        private val backing: LinkedHashMap<String, Any?>,
    ) : SharedPreferences.Editor {
        private val pending = LinkedHashMap<String, Any?>()
        private val removals = HashSet<String>()
        private var clearAll = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
            if (key != null) {
                if (value == null) removals.add(key) else pending[key] = value
            }
        }

        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
            if (key != null) {
                if (values == null) removals.add(key) else pending[key] = values.toSet()
            }
        }

        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }

        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }

        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }

        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }

        override fun remove(key: String?): SharedPreferences.Editor = apply {
            if (key != null) {
                removals.add(key)
                pending.remove(key)
            }
        }

        override fun clear(): SharedPreferences.Editor = apply {
            clearAll = true
            pending.clear()
            removals.clear()
        }

        override fun commit(): Boolean {
            apply()
            return true
        }

        override fun apply() {
            if (clearAll) backing.clear()
            removals.forEach { backing.remove(it) }
            backing.putAll(pending)
        }
    }
}
