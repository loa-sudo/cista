package com.cista.app.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CistaThemePreset(val label: String, val previewHex: Long) {
    TERRACOTTA("Terracota", 0xFFC45B3B),
    DRAGONFLY_FOREST("Bosque Libélula", 0xFF2F7D5B),
    OLED_NIGHT("Noche OLED", 0xFF000000),
    OCEAN_SLATE("Océano Pizarra", 0xFF2D6A9F),
    MATERIAL_YOU("Material You", 0xFF6750A4)
}

enum class AppearanceMode(val label: String) {
    SYSTEM("Automático"),
    LIGHT("Claro"),
    DARK("Oscuro")
}

data class TelegramConfig(
    val botToken: String = "",
    val botUsername: String = "",
    val chatId: String = "",
    val chatTitle: String = "",
    val chatType: String = "",
    val isForum: Boolean = false,
    val selectedTopicId: Int? = null,
    val selectedTopicName: String? = null,
    val pinnedIndexMessageId: Long? = null,
    val lastIndexSyncAt: Long? = null,
    val includeGpsInCaption: Boolean = false,
    val autoBackupWifiEnabled: Boolean = false,
    val autoBackupWifiOnly: Boolean = true,
    val autoBackupChargingOnly: Boolean = false,
    val autoBackupFoldersCsv: String = "",
    val autoBackupScheduleEnabled: Boolean = false,
    val autoBackupStartMinutes: Int = 23 * 60, // 23:00
    val autoBackupEndMinutes: Int = 6 * 60,    // 06:00
    val biometricLockEnabled: Boolean = false,
    val largeFileWarningMb: Int = 500,
    val themePreset: CistaThemePreset = CistaThemePreset.TERRACOTTA,
    val appearanceMode: AppearanceMode = AppearanceMode.SYSTEM,
    val gridColumns: Int = 3
) {
    val isConfigured: Boolean
        get() = botToken.isNotBlank() && chatId.isNotBlank()

    val autoBackupFolders: Set<String>
        get() = autoBackupFoldersCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
}

class SecureConfigStore(context: Context) {

    private val prefs: SharedPreferences = createPrefs(context)
    private val _config = MutableStateFlow(readConfig())
    val config: StateFlow<TelegramConfig> = _config.asStateFlow()

    private fun createPrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "cista_secure_config",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            context.getSharedPreferences("cista_config_fallback", Context.MODE_PRIVATE)
        }
    }

    private fun readConfig(): TelegramConfig {
        val topicId = prefs.getInt(KEY_TOPIC_ID, -1).takeIf { it > 0 }
        val pinnedId = prefs.getLong(KEY_PINNED_INDEX_MSG_ID, -1L).takeIf { it > 0L }
        val lastSync = prefs.getLong(KEY_LAST_INDEX_SYNC, -1L).takeIf { it > 0L }
        val themeName = prefs.getString(KEY_THEME_PRESET, CistaThemePreset.TERRACOTTA.name)
        val appearanceName = prefs.getString(KEY_APPEARANCE_MODE, AppearanceMode.SYSTEM.name)
        return TelegramConfig(
            botToken = prefs.getString(KEY_BOT_TOKEN, "").orEmpty(),
            botUsername = prefs.getString(KEY_BOT_USERNAME, "").orEmpty(),
            chatId = prefs.getString(KEY_CHAT_ID, "").orEmpty(),
            chatTitle = prefs.getString(KEY_CHAT_TITLE, "").orEmpty(),
            chatType = prefs.getString(KEY_CHAT_TYPE, "").orEmpty(),
            isForum = prefs.getBoolean(KEY_IS_FORUM, false),
            selectedTopicId = topicId,
            selectedTopicName = prefs.getString(KEY_TOPIC_NAME, null),
            pinnedIndexMessageId = pinnedId,
            lastIndexSyncAt = lastSync,
            includeGpsInCaption = prefs.getBoolean(KEY_INCLUDE_GPS, false),
            autoBackupWifiEnabled = prefs.getBoolean(KEY_AUTO_BACKUP_WIFI, false),
            autoBackupWifiOnly = prefs.getBoolean(KEY_AUTO_BACKUP_WIFI_ONLY, true),
            autoBackupChargingOnly = prefs.getBoolean(KEY_AUTO_BACKUP_CHARGING_ONLY, false),
            autoBackupFoldersCsv = prefs.getString(KEY_AUTO_BACKUP_FOLDERS, "").orEmpty(),
            autoBackupScheduleEnabled = prefs.getBoolean(KEY_AUTO_BACKUP_SCHED_ENABLED, false),
            autoBackupStartMinutes = prefs.getInt(KEY_AUTO_BACKUP_START_MIN, 23 * 60),
            autoBackupEndMinutes = prefs.getInt(KEY_AUTO_BACKUP_END_MIN, 6 * 60),
            biometricLockEnabled = prefs.getBoolean(KEY_BIOMETRIC_LOCK, false),
            largeFileWarningMb = prefs.getInt(KEY_LARGE_FILE_WARN_MB, 500),
            themePreset = runCatching { CistaThemePreset.valueOf(themeName.orEmpty()) }
                .getOrDefault(CistaThemePreset.TERRACOTTA),
            appearanceMode = runCatching { AppearanceMode.valueOf(appearanceName.orEmpty()) }
                .getOrDefault(AppearanceMode.SYSTEM),
            gridColumns = prefs.getInt(KEY_GRID_COLUMNS, 3).coerceIn(2, 5)
        )
    }

    fun update(transform: (TelegramConfig) -> TelegramConfig) {
        val next = transform(_config.value)
        prefs.edit().apply {
            putString(KEY_BOT_TOKEN, next.botToken)
            putString(KEY_BOT_USERNAME, next.botUsername)
            putString(KEY_CHAT_ID, next.chatId)
            putString(KEY_CHAT_TITLE, next.chatTitle)
            putString(KEY_CHAT_TYPE, next.chatType)
            putBoolean(KEY_IS_FORUM, next.isForum)
            putInt(KEY_TOPIC_ID, next.selectedTopicId ?: -1)
            putString(KEY_TOPIC_NAME, next.selectedTopicName)
            putLong(KEY_PINNED_INDEX_MSG_ID, next.pinnedIndexMessageId ?: -1L)
            putLong(KEY_LAST_INDEX_SYNC, next.lastIndexSyncAt ?: -1L)
            putBoolean(KEY_INCLUDE_GPS, next.includeGpsInCaption)
            putBoolean(KEY_AUTO_BACKUP_WIFI, next.autoBackupWifiEnabled)
            putBoolean(KEY_AUTO_BACKUP_WIFI_ONLY, next.autoBackupWifiOnly)
            putBoolean(KEY_AUTO_BACKUP_CHARGING_ONLY, next.autoBackupChargingOnly)
            putString(KEY_AUTO_BACKUP_FOLDERS, next.autoBackupFoldersCsv)
            putBoolean(KEY_AUTO_BACKUP_SCHED_ENABLED, next.autoBackupScheduleEnabled)
            putInt(KEY_AUTO_BACKUP_START_MIN, next.autoBackupStartMinutes)
            putInt(KEY_AUTO_BACKUP_END_MIN, next.autoBackupEndMinutes)
            putBoolean(KEY_BIOMETRIC_LOCK, next.biometricLockEnabled)
            putInt(KEY_LARGE_FILE_WARN_MB, next.largeFileWarningMb)
            putString(KEY_THEME_PRESET, next.themePreset.name)
            putString(KEY_APPEARANCE_MODE, next.appearanceMode.name)
            putInt(KEY_GRID_COLUMNS, next.gridColumns.coerceIn(2, 5))
        }.apply()
        _config.value = next
    }

    fun clearTelegramBinding() {
        update {
            it.copy(
                botToken = "",
                botUsername = "",
                chatId = "",
                chatTitle = "",
                chatType = "",
                isForum = false,
                selectedTopicId = null,
                selectedTopicName = null,
                pinnedIndexMessageId = null
            )
        }
    }

    companion object {
        private const val KEY_BOT_TOKEN = "bot_token"
        private const val KEY_BOT_USERNAME = "bot_username"
        private const val KEY_CHAT_ID = "chat_id"
        private const val KEY_CHAT_TITLE = "chat_title"
        private const val KEY_CHAT_TYPE = "chat_type"
        private const val KEY_IS_FORUM = "is_forum"
        private const val KEY_TOPIC_ID = "topic_id"
        private const val KEY_TOPIC_NAME = "topic_name"
        private const val KEY_PINNED_INDEX_MSG_ID = "pinned_index_msg_id"
        private const val KEY_LAST_INDEX_SYNC = "last_index_sync"
        private const val KEY_INCLUDE_GPS = "include_gps"
        private const val KEY_AUTO_BACKUP_WIFI = "auto_backup_wifi"
        private const val KEY_AUTO_BACKUP_WIFI_ONLY = "auto_backup_wifi_only"
        private const val KEY_AUTO_BACKUP_CHARGING_ONLY = "auto_backup_charging_only"
        private const val KEY_AUTO_BACKUP_FOLDERS = "auto_backup_folders"
        private const val KEY_AUTO_BACKUP_SCHED_ENABLED = "auto_backup_sched_enabled"
        private const val KEY_AUTO_BACKUP_START_MIN = "auto_backup_start_min"
        private const val KEY_AUTO_BACKUP_END_MIN = "auto_backup_end_min"
        private const val KEY_BIOMETRIC_LOCK = "biometric_lock"
        private const val KEY_LARGE_FILE_WARN_MB = "large_file_warn_mb"
        private const val KEY_THEME_PRESET = "theme_preset"
        private const val KEY_APPEARANCE_MODE = "appearance_mode"
        private const val KEY_GRID_COLUMNS = "grid_columns"
    }
}
