package com.cista.app

import android.content.SharedPreferences
import com.cista.app.data.local.AlbumViewMode
import com.cista.app.data.local.AppearanceMode
import com.cista.app.data.local.CistaConfig
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.data.local.SecureConfigStore
import com.cista.app.data.local.TelegramConfig
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException
import java.util.concurrent.atomic.AtomicInteger

class SecureConfigStoreTest {

    @Test
    fun themePresetContractHasSevenEntriesWithExpectedLabelsAndAccents() {
        val entries = CistaThemePreset.entries
        assertEquals(7, entries.size)

        val expected = listOf(
            Triple(CistaThemePreset.STUDIO_NEUTRAL, "Estudio Neutro", 0xFFB84F10L),
            Triple(CistaThemePreset.NOSTALGIA_DSI, "Nostalgia DSi", 0xFFB84F10L),
            Triple(CistaThemePreset.EDITORIAL_CLAY, "Arcilla Editorial", 0xFFA84326L),
            Triple(CistaThemePreset.DRAGONFLY_FOREST, "Bosque Libélula", 0xFF1E6B4BL),
            Triple(CistaThemePreset.OLED_NIGHT, "Noche OLED", 0xFF000000L),
            Triple(CistaThemePreset.OCEAN_SLATE, "Océano Pizarra", 0xFF1E5A8AL),
            Triple(CistaThemePreset.MATERIAL_YOU, "Material You", 0xFF5A6578L)
        )

        expected.forEachIndexed { index, (preset, name, accent) ->
            assertEquals(preset, entries[index])
            assertEquals(name, preset.displayName)
            assertEquals(accent, preset.accentHex)
            // Backward-compatible aliases
            assertEquals(name, preset.label)
            assertEquals(accent, preset.previewHex)
        }
    }

    @Test
    fun themePresetFromStoredNameMigratesLegacyTerracottaAndHandlesUnknowns() {
        assertEquals(CistaThemePreset.EDITORIAL_CLAY, CistaThemePreset.fromStoredName("TERRACOTTA"))
        assertEquals(CistaThemePreset.STUDIO_NEUTRAL, CistaThemePreset.fromStoredName(null))
        assertEquals(CistaThemePreset.STUDIO_NEUTRAL, CistaThemePreset.fromStoredName(""))
        assertEquals(CistaThemePreset.STUDIO_NEUTRAL, CistaThemePreset.fromStoredName("UNKNOWN_PRESET"))

        CistaThemePreset.entries.forEach { preset ->
            assertEquals(preset, CistaThemePreset.fromStoredName(preset.name))
        }
    }

    @Test
    fun albumViewModeAndAppearanceModeContractsAndDefaults() {
        assertEquals(listOf(AlbumViewMode.MESA, AlbumViewMode.GRID), AlbumViewMode.entries)
        assertEquals("Mesa", AlbumViewMode.MESA.label)
        assertEquals("Cuadrícula", AlbumViewMode.GRID.label)
        assertEquals(AlbumViewMode.MESA, AlbumViewMode.fromStoredName(null))
        assertEquals(AlbumViewMode.MESA, AlbumViewMode.fromStoredName("INVALID"))
        assertEquals(AlbumViewMode.GRID, AlbumViewMode.fromStoredName("GRID"))
        assertEquals(AlbumViewMode.MESA, AlbumViewMode.fromStoredName("MESA"))

        assertEquals(AppearanceMode.SYSTEM, AppearanceMode.fromStoredName(null))
        assertEquals(AppearanceMode.SYSTEM, AppearanceMode.fromStoredName("INVALID"))
        AppearanceMode.entries.forEach { mode ->
            assertEquals(mode, AppearanceMode.fromStoredName(mode.name))
        }
    }

    @Test
    fun configDefaultsAndClampingEnforcedEverywhere() = runTest {
        val defaults: CistaConfig = TelegramConfig()
        assertEquals(CistaThemePreset.STUDIO_NEUTRAL, defaults.themePreset)
        assertEquals(AlbumViewMode.MESA, defaults.albumDefaultViewMode)
        assertTrue(defaults.hdCloudPreviewsEnabled)
        assertEquals(300, defaults.hdPreviewBudgetMb)
        assertTrue(defaults.mesaBackdropTextureEnabled)
        assertEquals(3, defaults.gridColumns)
        assertFalse(defaults.isConfigured)
        assertFalse(defaults.isTelegramConfigured)

        // normalized() clamping
        val lowClamped = defaults.copy(gridColumns = 0, hdPreviewBudgetMb = 20).normalized()
        assertEquals(2, lowClamped.gridColumns)
        assertEquals(100, lowClamped.hdPreviewBudgetMb)

        val highClamped = defaults.copy(gridColumns = 12, hdPreviewBudgetMb = 2048).normalized()
        assertEquals(5, highClamped.gridColumns)
        assertEquals(500, highClamped.hdPreviewBudgetMb)

        // readPlainConfig() clamping on pre-existing out-of-range plain values
        val plain = InMemorySharedPreferences().apply {
            edit()
                .putBoolean(SecureConfigStore.KEY_LEGACY_MIGRATED, true)
                .putInt(SecureConfigStore.KEY_GRID_COLUMNS, 99)
                .putInt(SecureConfigStore.KEY_HD_PREVIEW_BUDGET_MB, 50)
                .apply()
        }
        val store = SecureConfigStore(
            plainPrefs = plain,
            securePrefsFactory = { error("Should not open encrypted prefs") },
            ioDispatcher = StandardTestDispatcher(testScheduler),
            autoPreloadSecrets = true
        )
        assertEquals(5, store.currentConfig().gridColumns)
        assertEquals(100, store.currentConfig().hdPreviewBudgetMb)

        // update() clamps both in-memory StateFlow and persisted plainPrefs
        store.update { it.copy(gridColumns = 1, hdPreviewBudgetMb = 999) }
        assertEquals(2, store.config.value.gridColumns)
        assertEquals(500, store.config.value.hdPreviewBudgetMb)
        assertEquals(2, plain.getInt(SecureConfigStore.KEY_GRID_COLUMNS, -1))
        assertEquals(500, plain.getInt(SecureConfigStore.KEY_HD_PREVIEW_BUDGET_MB, -1))
    }

    @Test
    fun uiOnlyUpdatesNeverOpenEncryptedPrefsAndPersistAcrossRestarts() = runTest {
        val plain = InMemorySharedPreferences().apply {
            edit().putBoolean(SecureConfigStore.KEY_LEGACY_MIGRATED, true).apply()
        }
        val secureFactoryCalls = AtomicInteger(0)
        val secure = InMemorySharedPreferences()

        val store = SecureConfigStore(
            plainPrefs = plain,
            securePrefsFactory = {
                secureFactoryCalls.incrementAndGet()
                secure
            },
            ioDispatcher = StandardTestDispatcher(testScheduler),
            autoPreloadSecrets = true
        )

        assertTrue(store.secretsLoaded.value)
        assertEquals(0, secureFactoryCalls.get())

        store.update {
            it.copy(
                gridColumns = 4,
                themePreset = CistaThemePreset.NOSTALGIA_DSI,
                albumDefaultViewMode = AlbumViewMode.GRID,
                hdCloudPreviewsEnabled = false,
                hdPreviewBudgetMb = 450,
                mesaBackdropTextureEnabled = false,
                appearanceMode = AppearanceMode.DARK,
                biometricLockEnabled = true
            )
        }
        testScheduler.advanceUntilIdle()
        store.awaitSecretsLoaded()

        assertEquals(0, secureFactoryCalls.get())

        // Re-instantiate on same plainPrefs: all UI prefs persist, still zero encrypted prefs calls
        val restarted = SecureConfigStore(
            plainPrefs = plain,
            securePrefsFactory = {
                secureFactoryCalls.incrementAndGet()
                secure
            },
            ioDispatcher = StandardTestDispatcher(testScheduler),
            autoPreloadSecrets = true
        )
        val cfg = restarted.awaitSecretsLoaded()
        assertEquals(0, secureFactoryCalls.get())
        assertEquals(4, cfg.gridColumns)
        assertEquals(CistaThemePreset.NOSTALGIA_DSI, cfg.themePreset)
        assertEquals(AlbumViewMode.GRID, cfg.albumDefaultViewMode)
        assertFalse(cfg.hdCloudPreviewsEnabled)
        assertEquals(450, cfg.hdPreviewBudgetMb)
        assertFalse(cfg.mesaBackdropTextureEnabled)
        assertEquals(AppearanceMode.DARK, cfg.appearanceMode)
        assertTrue(cfg.biometricLockEnabled)
    }

    @Test
    fun coldStartOnboardingGateAndNonBlockingPreload() = runTest {
        val plain = InMemorySharedPreferences().apply {
            edit()
                .putBoolean(SecureConfigStore.KEY_LEGACY_MIGRATED, true)
                .putBoolean(SecureConfigStore.KEY_HAS_TELEGRAM_CREDENTIALS, true)
                .putBoolean(SecureConfigStore.KEY_HAS_ANY_SECRETS, true)
                .putString(SecureConfigStore.KEY_BOT_USERNAME, "cista_bot")
                .putString(SecureConfigStore.KEY_CHAT_TITLE, "Archivo Familiar")
                .apply()
        }
        val secure = InMemorySharedPreferences().apply {
            edit()
                .putString(SecureConfigStore.KEY_BOT_TOKEN, "123456:SECRET_TOKEN")
                .putString(SecureConfigStore.KEY_CHAT_ID, "-100999888777")
                .putInt(SecureConfigStore.KEY_TOPIC_ID, 42)
                .apply()
        }
        val secureFactoryCalls = AtomicInteger(0)

        val store = SecureConfigStore(
            plainPrefs = plain,
            securePrefsFactory = {
                secureFactoryCalls.incrementAndGet()
                secure
            },
            ioDispatcher = StandardTestDispatcher(testScheduler),
            autoPreloadSecrets = false
        )

        // Frame 1: zero Keystore calls, returning user NOT sent to onboarding
        assertEquals(0, secureFactoryCalls.get())
        assertFalse(store.secretsLoaded.value)
        assertTrue(store.config.value.isConfigured)
        assertTrue(store.config.value.isTelegramConfigured)
        assertEquals("cista_bot", store.config.value.botUsername)
        assertEquals("", store.config.value.botToken)

        // Pinch-zoom edit before secrets finish loading must NOT touch EncryptedSharedPreferences
        store.update { it.copy(gridColumns = 4) }
        assertEquals(0, secureFactoryCalls.get())
        assertEquals(4, store.config.value.gridColumns)
        assertTrue(store.config.value.isConfigured)

        // Hydrate secrets off Main Thread
        val loaded = store.awaitSecretsLoaded()
        assertEquals(1, secureFactoryCalls.get())
        assertTrue(store.secretsLoaded.value)
        assertTrue(loaded.isConfigured)
        assertEquals("123456:SECRET_TOKEN", loaded.botToken)
        assertEquals("-100999888777", loaded.chatId)
        assertEquals(42, loaded.selectedTopicId)
        // User's pre-hydration UI edit is preserved
        assertEquals(4, loaded.gridColumns)
    }

    @Test
    fun secretIsolationStoresCredentialsOnlyInSecurePrefs() = runTest {
        val plain = InMemorySharedPreferences().apply {
            edit().putBoolean(SecureConfigStore.KEY_LEGACY_MIGRATED, true).apply()
        }
        val secure = InMemorySharedPreferences()

        val store = SecureConfigStore(
            plainPrefs = plain,
            securePrefsFactory = { secure },
            ioDispatcher = StandardTestDispatcher(testScheduler),
            autoPreloadSecrets = true
        )

        store.update {
            it.copy(
                botToken = "999:TOP_SECRET",
                botUsername = "my_cista_bot",
                chatId = "-100123456",
                chatTitle = "Mi Nube",
                selectedTopicId = 7,
                selectedTopicName = "Fotos"
            )
        }
        testScheduler.advanceUntilIdle()
        val cfg = store.awaitSecretsLoaded()

        assertTrue(cfg.isConfigured)
        // Secrets strictly in securePrefs, NEVER in plainPrefs
        assertEquals("999:TOP_SECRET", secure.getString(SecureConfigStore.KEY_BOT_TOKEN, null))
        assertEquals("-100123456", secure.getString(SecureConfigStore.KEY_CHAT_ID, null))
        assertEquals(7, secure.getInt(SecureConfigStore.KEY_TOPIC_ID, -1))
        assertFalse(plain.contains(SecureConfigStore.KEY_BOT_TOKEN))
        assertFalse(plain.contains(SecureConfigStore.KEY_CHAT_ID))
        assertFalse(plain.contains(SecureConfigStore.KEY_TOPIC_ID))

        // Non-secret metadata + credential presence flag strictly in plainPrefs
        assertTrue(plain.getBoolean(SecureConfigStore.KEY_HAS_TELEGRAM_CREDENTIALS, false))
        assertEquals("my_cista_bot", plain.getString(SecureConfigStore.KEY_BOT_USERNAME, null))
        assertEquals("Mi Nube", plain.getString(SecureConfigStore.KEY_CHAT_TITLE, null))
        assertEquals("Fotos", plain.getString(SecureConfigStore.KEY_TOPIC_NAME, null))
        assertFalse(secure.contains(SecureConfigStore.KEY_BOT_USERNAME))
        assertFalse(secure.contains(SecureConfigStore.KEY_CHAT_TITLE))
    }

    @Test
    fun oneTimeLegacyV1MigrationPreservesPreMigrationUiEditAndPrunesEncryptedStore() = runTest {
        val plain = InMemorySharedPreferences() // empty on v1.1.0 -> v1.2.0 upgrade
        val legacySecure = InMemorySharedPreferences().apply {
            edit()
                .putString(SecureConfigStore.KEY_BOT_TOKEN, "777:LEGACY_TOKEN")
                .putString(SecureConfigStore.KEY_BOT_USERNAME, "legacy_bot")
                .putString(SecureConfigStore.KEY_CHAT_ID, "-100777")
                .putString(SecureConfigStore.KEY_CHAT_TITLE, "Backup v1.1")
                .putString(SecureConfigStore.KEY_CHAT_TYPE, "supergroup")
                .putBoolean(SecureConfigStore.KEY_IS_FORUM, true)
                .putInt(SecureConfigStore.KEY_TOPIC_ID, 15)
                .putString(SecureConfigStore.KEY_TOPIC_NAME, "Cámara")
                .putLong(SecureConfigStore.KEY_PINNED_INDEX_MSG_ID, 888L)
                .putLong(SecureConfigStore.KEY_LAST_INDEX_SYNC, 1_700_000_000_000L)
                .putBoolean(SecureConfigStore.KEY_INCLUDE_GPS, true)
                .putBoolean(SecureConfigStore.KEY_AUTO_BACKUP_WIFI, true)
                .putBoolean(SecureConfigStore.KEY_AUTO_BACKUP_WIFI_ONLY, false)
                .putBoolean(SecureConfigStore.KEY_AUTO_BACKUP_CHARGING_ONLY, true)
                .putString(SecureConfigStore.KEY_AUTO_BACKUP_FOLDERS, "Camera,Screenshots")
                .putBoolean(SecureConfigStore.KEY_AUTO_BACKUP_SCHED_ENABLED, true)
                .putInt(SecureConfigStore.KEY_AUTO_BACKUP_START_MIN, 22 * 60)
                .putInt(SecureConfigStore.KEY_AUTO_BACKUP_END_MIN, 7 * 60)
                .putBoolean(SecureConfigStore.KEY_BIOMETRIC_LOCK, true)
                .putInt(SecureConfigStore.KEY_LARGE_FILE_WARN_MB, 750)
                .putString(SecureConfigStore.KEY_THEME_PRESET, "TERRACOTTA")
                .putString(SecureConfigStore.KEY_APPEARANCE_MODE, "DARK")
                .putInt(SecureConfigStore.KEY_GRID_COLUMNS, 2)
                .apply()
        }

        val store = SecureConfigStore(
            plainPrefs = plain,
            securePrefsFactory = { legacySecure },
            ioDispatcher = StandardTestDispatcher(testScheduler),
            autoPreloadSecrets = false
        )

        // Pre-migration UI edit on gridColumns MUST win over legacy grid_columns = 2
        // while NOT blocking migration of theme_preset ("TERRACOTTA") and other legacy keys.
        store.update { it.copy(gridColumns = 5) }

        val migrated = store.awaitSecretsLoaded()

        assertEquals(CistaThemePreset.EDITORIAL_CLAY, migrated.themePreset)
        assertEquals(AppearanceMode.DARK, migrated.appearanceMode)
        assertEquals(5, migrated.gridColumns) // user's newer edit wins!
        assertTrue(migrated.biometricLockEnabled)
        assertTrue(migrated.includeGpsInCaption)
        assertTrue(migrated.autoBackupWifiEnabled)
        assertFalse(migrated.autoBackupWifiOnly)
        assertTrue(migrated.autoBackupChargingOnly)
        assertEquals(setOf("Camera", "Screenshots"), migrated.autoBackupFolders)
        assertTrue(migrated.autoBackupScheduleEnabled)
        assertEquals(22 * 60, migrated.autoBackupStartMinutes)
        assertEquals(7 * 60, migrated.autoBackupEndMinutes)
        assertEquals(750, migrated.largeFileWarningMb)
        assertEquals("legacy_bot", migrated.botUsername)
        assertEquals("Backup v1.1", migrated.chatTitle)
        assertEquals("supergroup", migrated.chatType)
        assertTrue(migrated.isForum)
        assertEquals("Cámara", migrated.selectedTopicName)
        assertEquals(888L, migrated.pinnedIndexMessageId)
        assertEquals(1_700_000_000_000L, migrated.lastIndexSyncAt)
        assertEquals("777:LEGACY_TOKEN", migrated.botToken)
        assertEquals("-100777", migrated.chatId)
        assertEquals(15, migrated.selectedTopicId)
        assertTrue(migrated.isConfigured)

        // Plain prefs committed migration flag & durability barrier executed
        assertTrue(plain.getBoolean(SecureConfigStore.KEY_LEGACY_MIGRATED, false))
        assertTrue(plain.getBoolean(SecureConfigStore.KEY_HAS_TELEGRAM_CREDENTIALS, false))
        assertTrue(plain.commitCount >= 1)

        // All 20 legacy non-secret keys pruned from encrypted prefs; 3 secret keys preserved
        SecureConfigStore.LEGACY_NON_SECRET_KEYS.forEach { key ->
            assertFalse("Expected $key pruned from encrypted prefs", legacySecure.contains(key))
        }
        assertEquals("777:LEGACY_TOKEN", legacySecure.getString(SecureConfigStore.KEY_BOT_TOKEN, null))
        assertEquals("-100777", legacySecure.getString(SecureConfigStore.KEY_CHAT_ID, null))
        assertEquals(15, legacySecure.getInt(SecureConfigStore.KEY_TOPIC_ID, -1))
    }

    @Test
    fun secretWriteBeforeInitialLoadWinsOverStaleDiskSecrets() = runTest {
        val plain = InMemorySharedPreferences().apply {
            edit()
                .putBoolean(SecureConfigStore.KEY_LEGACY_MIGRATED, true)
                .putBoolean(SecureConfigStore.KEY_HAS_TELEGRAM_CREDENTIALS, true)
                .putBoolean(SecureConfigStore.KEY_HAS_ANY_SECRETS, true)
                .apply()
        }
        val secure = InMemorySharedPreferences().apply {
            edit()
                .putString(SecureConfigStore.KEY_BOT_TOKEN, "old-token")
                .putString(SecureConfigStore.KEY_CHAT_ID, "-100old")
                .putInt(SecureConfigStore.KEY_TOPIC_ID, 9)
                .apply()
        }

        val store = SecureConfigStore(
            plainPrefs = plain,
            securePrefsFactory = { secure },
            ioDispatcher = StandardTestDispatcher(testScheduler),
            autoPreloadSecrets = false
        )

        // User saves fresh credentials before initial preload has run
        store.update {
            it.copy(
                botToken = "fresh-token",
                chatId = "-100fresh",
                selectedTopicId = 55
            )
        }

        val cfg = store.awaitSecretsLoaded()
        assertEquals("fresh-token", cfg.botToken)
        assertEquals("-100fresh", cfg.chatId)
        assertEquals(55, cfg.selectedTopicId)
        assertTrue(cfg.isConfigured)

        // Disk also has fresh credentials (never clobbered by stale disk values)
        assertEquals("fresh-token", secure.getString(SecureConfigStore.KEY_BOT_TOKEN, null))
        assertEquals("-100fresh", secure.getString(SecureConfigStore.KEY_CHAT_ID, null))
        assertEquals(55, secure.getInt(SecureConfigStore.KEY_TOPIC_ID, -1))
    }

    @Test
    fun clearTelegramBindingBeforeInitialLoadClearsMemoryAndDisk() = runTest {
        val plain = InMemorySharedPreferences().apply {
            edit()
                .putBoolean(SecureConfigStore.KEY_HAS_TELEGRAM_CREDENTIALS, true)
                .putBoolean(SecureConfigStore.KEY_HAS_ANY_SECRETS, true)
                .putString(SecureConfigStore.KEY_BOT_USERNAME, "old_bot")
                .putString(SecureConfigStore.KEY_CHAT_TITLE, "Old Channel")
                .apply()
        }
        val secure = InMemorySharedPreferences().apply {
            edit()
                .putString(SecureConfigStore.KEY_BOT_TOKEN, "old-token")
                .putString(SecureConfigStore.KEY_CHAT_ID, "-100old")
                .putInt(SecureConfigStore.KEY_TOPIC_ID, 9)
                .putString(SecureConfigStore.KEY_BOT_USERNAME, "legacy_old_bot")
                .apply()
        }

        val store = SecureConfigStore(
            plainPrefs = plain,
            securePrefsFactory = { secure },
            ioDispatcher = StandardTestDispatcher(testScheduler),
            autoPreloadSecrets = false
        )

        assertTrue(store.config.value.isConfigured)
        store.clearTelegramBinding()

        // Immediate memory update
        assertFalse(store.config.value.isConfigured)
        assertEquals("", store.config.value.botToken)
        assertEquals("", store.config.value.chatId)
        assertEquals("", store.config.value.botUsername)
        assertEquals("", store.config.value.chatTitle)
        assertNull(store.config.value.selectedTopicId)

        // After IO completes, encrypted prefs have secrets removed & stale metadata not restored
        val finalCfg = store.awaitSecretsLoaded()
        assertFalse(finalCfg.isConfigured)
        assertEquals("", finalCfg.botToken)
        assertEquals("", finalCfg.chatId)
        assertEquals("", finalCfg.botUsername)
        assertFalse(secure.contains(SecureConfigStore.KEY_BOT_TOKEN))
        assertFalse(secure.contains(SecureConfigStore.KEY_CHAT_ID))
        assertFalse(secure.contains(SecureConfigStore.KEY_TOPIC_ID))
        assertFalse(plain.getBoolean(SecureConfigStore.KEY_HAS_TELEGRAM_CREDENTIALS, true))
    }

    @Test
    fun keyStoreFailureAndMissingSecretsReconcileSafely() = runTest {
        // (a) Broken KeyStore / GeneralSecurityException does not crash or hang awaitSecretsLoaded
        val plainA = InMemorySharedPreferences().apply {
            edit()
                .putBoolean(SecureConfigStore.KEY_LEGACY_MIGRATED, true)
                .putBoolean(SecureConfigStore.KEY_HAS_TELEGRAM_CREDENTIALS, true)
                .putBoolean(SecureConfigStore.KEY_HAS_ANY_SECRETS, true)
                .apply()
        }
        val failingStore = SecureConfigStore(
            plainPrefs = plainA,
            securePrefsFactory = { throw GeneralSecurityException("KeyStore key invalidated") },
            ioDispatcher = StandardTestDispatcher(testScheduler),
            autoPreloadSecrets = true
        )
        val reconciledA = failingStore.awaitSecretsLoaded()
        assertTrue(failingStore.secretsLoaded.value)
        assertFalse(reconciledA.isConfigured)
        assertFalse(plainA.getBoolean(SecureConfigStore.KEY_HAS_TELEGRAM_CREDENTIALS, true))

        // (b) Stale has_telegram_credentials=true with empty encrypted prefs reconciles cleanly
        val plainB = InMemorySharedPreferences().apply {
            edit()
                .putBoolean(SecureConfigStore.KEY_LEGACY_MIGRATED, true)
                .putBoolean(SecureConfigStore.KEY_HAS_TELEGRAM_CREDENTIALS, true)
                .putBoolean(SecureConfigStore.KEY_HAS_ANY_SECRETS, true)
                .apply()
        }
        val emptySecure = InMemorySharedPreferences()
        val missingStore = SecureConfigStore(
            plainPrefs = plainB,
            securePrefsFactory = { emptySecure },
            ioDispatcher = StandardTestDispatcher(testScheduler),
            autoPreloadSecrets = true
        )
        val reconciledB = missingStore.awaitSecretsLoaded()
        assertTrue(missingStore.secretsLoaded.value)
        assertFalse(reconciledB.isConfigured)
        assertFalse(plainB.getBoolean(SecureConfigStore.KEY_HAS_TELEGRAM_CREDENTIALS, true))
        assertFalse(plainB.getBoolean(SecureConfigStore.KEY_HAS_ANY_SECRETS, true))
    }

    /**
     * Thread-safe pure-JVM SharedPreferences double for deterministic unit testing.
     */
    private class InMemorySharedPreferences : SharedPreferences {
        private val lock = Any()
        private val map = LinkedHashMap<String, Any?>()
        private val listeners = LinkedHashSet<SharedPreferences.OnSharedPreferenceChangeListener>()

        @Volatile
        var writeCount: Int = 0
            private set

        @Volatile
        var commitCount: Int = 0
            private set

        override fun getAll(): MutableMap<String, *> = synchronized(lock) { LinkedHashMap(map) }

        override fun getString(key: String?, defValue: String?): String? =
            synchronized(lock) { (map[key] as? String) ?: defValue }

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            synchronized(lock) { (map[key] as? Set<String>)?.toMutableSet() ?: defValues }

        override fun getInt(key: String?, defValue: Int): Int =
            synchronized(lock) { (map[key] as? Int) ?: defValue }

        override fun getLong(key: String?, defValue: Long): Long =
            synchronized(lock) { (map[key] as? Long) ?: defValue }

        override fun getFloat(key: String?, defValue: Float): Float =
            synchronized(lock) { (map[key] as? Float) ?: defValue }

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            synchronized(lock) { (map[key] as? Boolean) ?: defValue }

        override fun contains(key: String?): Boolean =
            synchronized(lock) { map.containsKey(key) }

        override fun edit(): SharedPreferences.Editor = EditorImpl()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
            if (listener != null) synchronized(lock) { listeners.add(listener) }
        }

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
            if (listener != null) synchronized(lock) { listeners.remove(listener) }
        }

        private inner class EditorImpl : SharedPreferences.Editor {
            private val staged = LinkedHashMap<String, Any?>()
            private var clearRequested = false
            private val removed = LinkedHashSet<String>()

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key == null) return@apply
                if (value == null) {
                    removed.add(key)
                    staged.remove(key)
                } else {
                    removed.remove(key)
                    staged[key] = value
                }
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key == null) return@apply
                if (values == null) {
                    removed.add(key)
                    staged.remove(key)
                } else {
                    removed.remove(key)
                    staged[key] = values.toSet()
                }
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) {
                    removed.remove(key)
                    staged[key] = value
                }
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) {
                    removed.remove(key)
                    staged[key] = value
                }
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) {
                    removed.remove(key)
                    staged[key] = value
                }
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) {
                    removed.remove(key)
                    staged[key] = value
                }
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) {
                    staged.remove(key)
                    removed.add(key)
                }
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearRequested = true
                staged.clear()
                removed.clear()
            }

            override fun commit(): Boolean {
                applyChanges(isCommit = true)
                return true
            }

            override fun apply() {
                applyChanges(isCommit = false)
            }

            private fun applyChanges(isCommit: Boolean) {
                val changedKeys = LinkedHashSet<String>()
                val snapshotListeners: List<SharedPreferences.OnSharedPreferenceChangeListener>
                synchronized(lock) {
                    if (clearRequested) {
                        changedKeys.addAll(map.keys)
                        map.clear()
                    }
                    removed.forEach { key ->
                        if (map.remove(key) != null) changedKeys.add(key)
                    }
                    staged.forEach { (key, value) ->
                        map[key] = value
                        changedKeys.add(key)
                    }
                    writeCount++
                    if (isCommit) commitCount++
                    snapshotListeners = listeners.toList()
                }
                snapshotListeners.forEach { listener ->
                    changedKeys.forEach { key -> listener.onSharedPreferenceChanged(this@InMemorySharedPreferences, key) }
                }
            }
        }
    }
}
