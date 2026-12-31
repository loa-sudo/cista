package com.cista.app.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

enum class CistaThemePreset(val displayName: String, val accentHex: Long) {
    STUDIO_NEUTRAL("Estudio Neutro", 0xFFB84F10L),
    NOSTALGIA_DSI("Nostalgia DSi", 0xFFB84F10L),
    EDITORIAL_CLAY("Arcilla Editorial", 0xFFA84326L),
    DRAGONFLY_FOREST("Bosque Libélula", 0xFF1E6B4BL),
    OLED_NIGHT("Noche OLED", 0xFF000000L),
    OCEAN_SLATE("Océano Pizarra", 0xFF1E5A8AL),
    MATERIAL_YOU("Material You", 0xFF5A6578L);

    // Backward-compatible aliases so v1.1.0 UI call sites compile unchanged before M3/M5.
    val label: String get() = displayName
    val previewHex: Long get() = accentHex

    companion object {
        fun fromStoredName(raw: String?): CistaThemePreset = when (raw) {
            "TERRACOTTA" -> EDITORIAL_CLAY // graceful migration from v1.1.0
            else -> entries.firstOrNull { it.name == raw } ?: STUDIO_NEUTRAL
        }
    }
}

enum class AppearanceMode(val label: String) {
    SYSTEM("Automático"),
    LIGHT("Claro"),
    DARK("Oscuro");

    companion object {
        fun fromStoredName(raw: String?): AppearanceMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

enum class AlbumViewMode(val label: String) {
    MESA("Mesa"),
    GRID("Cuadrícula");

    companion object {
        fun fromStoredName(raw: String?): AlbumViewMode =
            entries.firstOrNull { it.name == raw } ?: MESA
    }
}

typealias CistaConfig = TelegramConfig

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
    val themePreset: CistaThemePreset = CistaThemePreset.STUDIO_NEUTRAL,
    val appearanceMode: AppearanceMode = AppearanceMode.SYSTEM,
    val gridColumns: Int = DEFAULT_GRID_COLUMNS,
    val albumDefaultViewMode: AlbumViewMode = AlbumViewMode.MESA,
    val hdCloudPreviewsEnabled: Boolean = true,
    val hdPreviewBudgetMb: Int = DEFAULT_HD_PREVIEW_BUDGET_MB,
    val mesaBackdropTextureEnabled: Boolean = true,
    val secretsLoaded: Boolean = true,
    val hasStoredCredentials: Boolean = false
) {
    val isConfigured: Boolean
        get() = (botToken.isNotBlank() && chatId.isNotBlank()) ||
            (!secretsLoaded && hasStoredCredentials)

    val isTelegramConfigured: Boolean
        get() = isConfigured

    val autoBackupFolders: Set<String>
        get() = autoBackupFoldersCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    fun normalized(): TelegramConfig = copy(
        gridColumns = gridColumns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS),
        hdPreviewBudgetMb = hdPreviewBudgetMb.coerceIn(MIN_HD_PREVIEW_BUDGET_MB, MAX_HD_PREVIEW_BUDGET_MB)
    )

    companion object {
        const val MIN_GRID_COLUMNS = 2
        const val MAX_GRID_COLUMNS = 5
        const val DEFAULT_GRID_COLUMNS = 3

        const val MIN_HD_PREVIEW_BUDGET_MB = 100
        const val MAX_HD_PREVIEW_BUDGET_MB = 500
        const val DEFAULT_HD_PREVIEW_BUDGET_MB = 300
    }
}

/**
 * Split preference store that keeps all non-secret UI/app preferences in fast plain
 * [SharedPreferences] (`cista_ui_prefs`) for zero-jank cold start and pinch-zoom, while
 * lazily initializing and accessing [EncryptedSharedPreferences] (`cista_secure_config`)
 * strictly off the Main Thread for Telegram credentials (`botToken`, `chatId`, `selectedTopicId`).
 */
class SecureConfigStore internal constructor(
    private val plainPrefs: SharedPreferences,
    private val securePrefsFactory: () -> SharedPreferences,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    autoPreloadSecrets: Boolean = true
) {

    constructor(context: Context) : this(
        plainPrefs = context.applicationContext.getSharedPreferences(PLAIN_PREFS_NAME, Context.MODE_PRIVATE),
        securePrefsFactory = { createEncryptedPrefs(context.applicationContext) },
        ioDispatcher = Dispatchers.IO,
        autoPreloadSecrets = true
    )

    private data class SecretSnapshot(
        val botToken: String,
        val chatId: String,
        val selectedTopicId: Int?
    )

    private data class LegacyNonSecretSnapshot(
        val botUsername: String?,
        val chatTitle: String?,
        val chatType: String?,
        val isForum: Boolean?,
        val selectedTopicName: String?,
        val pinnedIndexMessageId: Long?,
        val lastIndexSyncAt: Long?,
        val includeGpsInCaption: Boolean?,
        val autoBackupWifiEnabled: Boolean?,
        val autoBackupWifiOnly: Boolean?,
        val autoBackupChargingOnly: Boolean?,
        val autoBackupFoldersCsv: String?,
        val autoBackupScheduleEnabled: Boolean?,
        val autoBackupStartMinutes: Int?,
        val autoBackupEndMinutes: Int?,
        val biometricLockEnabled: Boolean?,
        val largeFileWarningMb: Int?,
        val themePresetRaw: String?,
        val appearanceModeRaw: String?,
        val gridColumns: Int?
    )

    private val storeScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val stateLock = Any()
    private val securePrefsInitLock = Any()
    private val secretIoMutex = Mutex()
    private val preloadStarted = AtomicBoolean(false)
    private val secretsReadyDeferred = CompletableDeferred<Unit>()

    @Volatile
    private var cachedSecurePrefs: SharedPreferences? = null

    // Guarded by stateLock
    private var secretsWrittenByUser = false
    private var telegramBindingCleared = false
    private var pendingSecrets: SecretSnapshot? = null
    private var pendingSecretJob: Job? = null

    private val needsInitialSecureLoad: Boolean
    private val _secretsLoaded: MutableStateFlow<Boolean>
    val secretsLoaded: StateFlow<Boolean>

    private val _config: MutableStateFlow<TelegramConfig>
    val config: StateFlow<TelegramConfig>

    init {
        val legacyMigrated = plainPrefs.getBoolean(KEY_LEGACY_MIGRATED, false)
        val hasStoredCreds = plainPrefs.getBoolean(KEY_HAS_TELEGRAM_CREDENTIALS, false)
        val hasAnySecrets = plainPrefs.getBoolean(KEY_HAS_ANY_SECRETS, hasStoredCreds)
        needsInitialSecureLoad = !legacyMigrated || hasStoredCreds || hasAnySecrets

        val initiallyLoaded = !needsInitialSecureLoad
        _secretsLoaded = MutableStateFlow(initiallyLoaded)
        secretsLoaded = _secretsLoaded.asStateFlow()

        _config = MutableStateFlow(readPlainConfig(secretsLoaded = initiallyLoaded))
        config = _config.asStateFlow()

        if (initiallyLoaded) {
            preloadStarted.set(true)
            secretsReadyDeferred.complete(Unit)
        } else if (autoPreloadSecrets) {
            startPreloadIfNeeded()
        }
    }

    fun currentConfig(): TelegramConfig = _config.value

    suspend fun awaitSecretsLoaded(): TelegramConfig {
        startPreloadIfNeeded()
        secretsReadyDeferred.await()
        while (true) {
            val job = synchronized(stateLock) { pendingSecretJob } ?: break
            job.join()
        }
        return _config.value
    }

    suspend fun ensureSecretsLoaded(): TelegramConfig = awaitSecretsLoaded()

    fun update(transform: (TelegramConfig) -> TelegramConfig) {
        synchronized(stateLock) {
            val prev = _config.value
            val normalizedNext = transform(prev).normalized()
            val secretsChanged = normalizedNext.botToken != prev.botToken ||
                normalizedNext.chatId != prev.chatId ||
                normalizedNext.selectedTopicId != prev.selectedTopicId

            val finalNext = if (secretsChanged) {
                val hasCreds = normalizedNext.botToken.isNotBlank() && normalizedNext.chatId.isNotBlank()
                normalizedNext.copy(
                    secretsLoaded = true,
                    hasStoredCredentials = hasCreds
                )
            } else {
                normalizedNext.copy(
                    secretsLoaded = prev.secretsLoaded,
                    hasStoredCredentials = prev.hasStoredCredentials
                )
            }

            val editor = plainPrefs.edit()
            var plainDirty = writeChangedPlainKeys(prev, finalNext, editor)

            if (secretsChanged) {
                secretsWrittenByUser = true
                if (finalNext.botToken.isNotBlank() || finalNext.chatId.isNotBlank()) {
                    telegramBindingCleared = false
                }
                val hasCreds = finalNext.hasStoredCredentials
                val hasAnySec = finalNext.botToken.isNotBlank() ||
                    finalNext.chatId.isNotBlank() ||
                    finalNext.selectedTopicId != null
                editor.putBoolean(KEY_HAS_TELEGRAM_CREDENTIALS, hasCreds)
                editor.putBoolean(KEY_HAS_ANY_SECRETS, hasAnySec)
                plainDirty = true
            }

            if (plainDirty) {
                editor.apply()
            }

            _config.value = finalNext

            if (secretsChanged) {
                _secretsLoaded.value = true
                pendingSecrets = SecretSnapshot(
                    botToken = finalNext.botToken,
                    chatId = finalNext.chatId,
                    selectedTopicId = finalNext.selectedTopicId
                )
                schedulePendingSecretsFlushLocked()
            }
        }
    }

    fun clearTelegramBinding() {
        synchronized(stateLock) {
            val prev = _config.value
            val couldHaveSecretsOnDisk = !plainPrefs.getBoolean(KEY_LEGACY_MIGRATED, false) ||
                plainPrefs.getBoolean(KEY_HAS_TELEGRAM_CREDENTIALS, false) ||
                plainPrefs.getBoolean(KEY_HAS_ANY_SECRETS, false) ||
                cachedSecurePrefs != null ||
                prev.botToken.isNotBlank() ||
                prev.chatId.isNotBlank() ||
                prev.selectedTopicId != null

            secretsWrittenByUser = true
            telegramBindingCleared = true

            val finalNext = prev.copy(
                botToken = "",
                botUsername = "",
                chatId = "",
                chatTitle = "",
                chatType = "",
                isForum = false,
                selectedTopicId = null,
                selectedTopicName = null,
                pinnedIndexMessageId = null,
                secretsLoaded = true,
                hasStoredCredentials = false
            ).normalized()

            plainPrefs.edit().apply {
                putString(KEY_BOT_USERNAME, "")
                putString(KEY_CHAT_TITLE, "")
                putString(KEY_CHAT_TYPE, "")
                putBoolean(KEY_IS_FORUM, false)
                remove(KEY_TOPIC_NAME)
                putLong(KEY_PINNED_INDEX_MSG_ID, -1L)
                putBoolean(KEY_HAS_TELEGRAM_CREDENTIALS, false)
                putBoolean(KEY_HAS_ANY_SECRETS, false)
            }.apply()

            _config.value = finalNext
            _secretsLoaded.value = true

            if (couldHaveSecretsOnDisk) {
                pendingSecrets = SecretSnapshot(
                    botToken = "",
                    chatId = "",
                    selectedTopicId = null
                )
                schedulePendingSecretsFlushLocked()
            }
        }
    }

    private fun startPreloadIfNeeded() {
        if (!preloadStarted.compareAndSet(false, true)) return
        storeScope.launch {
            loadAndMigrateSecretsInternal()
        }
    }

    private fun getOrInitSecurePrefs(): SharedPreferences {
        cachedSecurePrefs?.let { return it }
        return synchronized(securePrefsInitLock) {
            cachedSecurePrefs ?: securePrefsFactory().also { cachedSecurePrefs = it }
        }
    }

    private suspend fun loadAndMigrateSecretsInternal() {
        try {
            secretIoMutex.withLock {
                val sec = getOrInitSecurePrefs()
                val loadedToken = sec.getString(KEY_BOT_TOKEN, "").orEmpty()
                val loadedChatId = sec.getString(KEY_CHAT_ID, "").orEmpty()
                val loadedTopicId = sec.getInt(KEY_TOPIC_ID, -1).takeIf { it > 0 }

                val needsLegacyMigration = !plainPrefs.getBoolean(KEY_LEGACY_MIGRATED, false)
                val legacySnapshot = if (needsLegacyMigration) readLegacyNonSecretSnapshot(sec) else null
                var migratedAnyLegacyKey = false

                synchronized(stateLock) {
                    val plainEditor = plainPrefs.edit()
                    var plainDirty = false

                    if (needsLegacyMigration && legacySnapshot != null) {
                        if (applyLegacySnapshotLocked(legacySnapshot, plainEditor)) {
                            migratedAnyLegacyKey = true
                            plainDirty = true
                        }
                        plainEditor.putBoolean(KEY_LEGACY_MIGRATED, true)
                        plainDirty = true
                    }

                    val effectiveToken: String
                    val effectiveChatId: String
                    val effectiveTopicId: Int?
                    val effectiveHasCreds: Boolean

                    if (secretsWrittenByUser) {
                        val current = _config.value
                        effectiveToken = current.botToken
                        effectiveChatId = current.chatId
                        effectiveTopicId = current.selectedTopicId
                        effectiveHasCreds = effectiveToken.isNotBlank() && effectiveChatId.isNotBlank()
                    } else {
                        effectiveToken = loadedToken
                        effectiveChatId = loadedChatId
                        effectiveTopicId = loadedTopicId
                        effectiveHasCreds = loadedToken.isNotBlank() && loadedChatId.isNotBlank()
                        val hasAnySec = loadedToken.isNotBlank() ||
                            loadedChatId.isNotBlank() ||
                            loadedTopicId != null

                        if (!plainPrefs.contains(KEY_HAS_TELEGRAM_CREDENTIALS) ||
                            plainPrefs.getBoolean(KEY_HAS_TELEGRAM_CREDENTIALS, false) != effectiveHasCreds
                        ) {
                            plainEditor.putBoolean(KEY_HAS_TELEGRAM_CREDENTIALS, effectiveHasCreds)
                            plainDirty = true
                        }
                        if (!plainPrefs.contains(KEY_HAS_ANY_SECRETS) ||
                            plainPrefs.getBoolean(KEY_HAS_ANY_SECRETS, false) != hasAnySec
                        ) {
                            plainEditor.putBoolean(KEY_HAS_ANY_SECRETS, hasAnySec)
                            plainDirty = true
                        }
                    }

                    if (plainDirty) {
                        plainEditor.apply()
                    }

                    val refreshedPlain = readPlainConfig(secretsLoaded = true)
                    _config.value = refreshedPlain.copy(
                        botToken = effectiveToken,
                        chatId = effectiveChatId,
                        selectedTopicId = effectiveTopicId,
                        secretsLoaded = true,
                        hasStoredCredentials = effectiveHasCreds
                    ).normalized()
                }

                if (needsLegacyMigration) {
                    // Durability barrier on IO before pruning legacy non-secret keys from encrypted prefs
                    plainPrefs.edit().putBoolean(KEY_LEGACY_MIGRATED, true).commit()
                    if (migratedAnyLegacyKey || hasAnyLegacyNonSecretKey(sec)) {
                        sec.edit().apply {
                            LEGACY_NON_SECRET_KEYS.forEach { remove(it) }
                        }.commit()
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            synchronized(stateLock) {
                val current = _config.value
                if (!secretsWrittenByUser) {
                    plainPrefs.edit()
                        .putBoolean(KEY_HAS_TELEGRAM_CREDENTIALS, false)
                        .putBoolean(KEY_HAS_ANY_SECRETS, false)
                        .apply()
                    _config.value = current.copy(
                        botToken = "",
                        chatId = "",
                        selectedTopicId = null,
                        secretsLoaded = true,
                        hasStoredCredentials = false
                    ).normalized()
                } else {
                    _config.value = current.copy(secretsLoaded = true).normalized()
                }
            }
        } finally {
            _secretsLoaded.value = true
            secretsReadyDeferred.complete(Unit)
        }
    }

    private fun schedulePendingSecretsFlushLocked() {
        if (pendingSecretJob?.isActive == true) return
        pendingSecretJob = storeScope.launch {
            flushPendingSecretsToDisk()
        }
    }

    private suspend fun flushPendingSecretsToDisk() {
        var drainedCleanly = false
        try {
            while (true) {
                val snapshot = synchronized(stateLock) {
                    val next = pendingSecrets
                    if (next == null) {
                        pendingSecretJob = null
                        drainedCleanly = true
                        null
                    } else {
                        pendingSecrets = null
                        next
                    }
                } ?: break

                secretIoMutex.withLock {
                    try {
                        val sec = getOrInitSecurePrefs()
                        sec.edit().apply {
                            if (snapshot.botToken.isBlank()) {
                                remove(KEY_BOT_TOKEN)
                            } else {
                                putString(KEY_BOT_TOKEN, snapshot.botToken)
                            }
                            if (snapshot.chatId.isBlank()) {
                                remove(KEY_CHAT_ID)
                            } else {
                                putString(KEY_CHAT_ID, snapshot.chatId)
                            }
                            if (snapshot.selectedTopicId == null) {
                                remove(KEY_TOPIC_ID)
                            } else {
                                putInt(KEY_TOPIC_ID, snapshot.selectedTopicId)
                            }
                        }.commit()
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        // Best-effort persistence if KeyStore fails; in-memory state remains consistent.
                    }
                }
            }
        } finally {
            if (!drainedCleanly) {
                synchronized(stateLock) {
                    pendingSecretJob = null
                }
            }
        }
    }

    private fun readPlainConfig(secretsLoaded: Boolean): TelegramConfig {
        val pinnedId = plainPrefs.getLong(KEY_PINNED_INDEX_MSG_ID, -1L).takeIf { it > 0L }
        val lastSync = plainPrefs.getLong(KEY_LAST_INDEX_SYNC, -1L).takeIf { it > 0L }
        val themeName = plainPrefs.getString(KEY_THEME_PRESET, null)
        val appearanceName = plainPrefs.getString(KEY_APPEARANCE_MODE, null)
        val albumViewName = plainPrefs.getString(KEY_ALBUM_DEFAULT_VIEW_MODE, null)
        val hasStoredCreds = plainPrefs.getBoolean(KEY_HAS_TELEGRAM_CREDENTIALS, false)

        return TelegramConfig(
            botUsername = plainPrefs.getString(KEY_BOT_USERNAME, "").orEmpty(),
            chatTitle = plainPrefs.getString(KEY_CHAT_TITLE, "").orEmpty(),
            chatType = plainPrefs.getString(KEY_CHAT_TYPE, "").orEmpty(),
            isForum = plainPrefs.getBoolean(KEY_IS_FORUM, false),
            selectedTopicName = plainPrefs.getString(KEY_TOPIC_NAME, null),
            pinnedIndexMessageId = pinnedId,
            lastIndexSyncAt = lastSync,
            includeGpsInCaption = plainPrefs.getBoolean(KEY_INCLUDE_GPS, false),
            autoBackupWifiEnabled = plainPrefs.getBoolean(KEY_AUTO_BACKUP_WIFI, false),
            autoBackupWifiOnly = plainPrefs.getBoolean(KEY_AUTO_BACKUP_WIFI_ONLY, true),
            autoBackupChargingOnly = plainPrefs.getBoolean(KEY_AUTO_BACKUP_CHARGING_ONLY, false),
            autoBackupFoldersCsv = plainPrefs.getString(KEY_AUTO_BACKUP_FOLDERS, "").orEmpty(),
            autoBackupScheduleEnabled = plainPrefs.getBoolean(KEY_AUTO_BACKUP_SCHED_ENABLED, false),
            autoBackupStartMinutes = plainPrefs.getInt(KEY_AUTO_BACKUP_START_MIN, 23 * 60),
            autoBackupEndMinutes = plainPrefs.getInt(KEY_AUTO_BACKUP_END_MIN, 6 * 60),
            biometricLockEnabled = plainPrefs.getBoolean(KEY_BIOMETRIC_LOCK, false),
            largeFileWarningMb = plainPrefs.getInt(KEY_LARGE_FILE_WARN_MB, 500),
            themePreset = CistaThemePreset.fromStoredName(themeName),
            appearanceMode = AppearanceMode.fromStoredName(appearanceName),
            gridColumns = plainPrefs.getInt(KEY_GRID_COLUMNS, TelegramConfig.DEFAULT_GRID_COLUMNS),
            albumDefaultViewMode = AlbumViewMode.fromStoredName(albumViewName),
            hdCloudPreviewsEnabled = plainPrefs.getBoolean(KEY_HD_CLOUD_PREVIEWS_ENABLED, true),
            hdPreviewBudgetMb = plainPrefs.getInt(
                KEY_HD_PREVIEW_BUDGET_MB,
                TelegramConfig.DEFAULT_HD_PREVIEW_BUDGET_MB
            ),
            mesaBackdropTextureEnabled = plainPrefs.getBoolean(KEY_MESA_BACKDROP_TEXTURE_ENABLED, true),
            secretsLoaded = secretsLoaded,
            hasStoredCredentials = hasStoredCreds
        ).normalized()
    }

    private fun writeChangedPlainKeys(
        prev: TelegramConfig,
        next: TelegramConfig,
        editor: SharedPreferences.Editor
    ): Boolean {
        var changed = false
        if (prev.botUsername != next.botUsername) {
            editor.putString(KEY_BOT_USERNAME, next.botUsername)
            changed = true
        }
        if (prev.chatTitle != next.chatTitle) {
            editor.putString(KEY_CHAT_TITLE, next.chatTitle)
            changed = true
        }
        if (prev.chatType != next.chatType) {
            editor.putString(KEY_CHAT_TYPE, next.chatType)
            changed = true
        }
        if (prev.isForum != next.isForum) {
            editor.putBoolean(KEY_IS_FORUM, next.isForum)
            changed = true
        }
        if (prev.selectedTopicName != next.selectedTopicName) {
            if (next.selectedTopicName == null) {
                editor.remove(KEY_TOPIC_NAME)
            } else {
                editor.putString(KEY_TOPIC_NAME, next.selectedTopicName)
            }
            changed = true
        }
        if (prev.pinnedIndexMessageId != next.pinnedIndexMessageId) {
            editor.putLong(KEY_PINNED_INDEX_MSG_ID, next.pinnedIndexMessageId ?: -1L)
            changed = true
        }
        if (prev.lastIndexSyncAt != next.lastIndexSyncAt) {
            editor.putLong(KEY_LAST_INDEX_SYNC, next.lastIndexSyncAt ?: -1L)
            changed = true
        }
        if (prev.includeGpsInCaption != next.includeGpsInCaption) {
            editor.putBoolean(KEY_INCLUDE_GPS, next.includeGpsInCaption)
            changed = true
        }
        if (prev.autoBackupWifiEnabled != next.autoBackupWifiEnabled) {
            editor.putBoolean(KEY_AUTO_BACKUP_WIFI, next.autoBackupWifiEnabled)
            changed = true
        }
        if (prev.autoBackupWifiOnly != next.autoBackupWifiOnly) {
            editor.putBoolean(KEY_AUTO_BACKUP_WIFI_ONLY, next.autoBackupWifiOnly)
            changed = true
        }
        if (prev.autoBackupChargingOnly != next.autoBackupChargingOnly) {
            editor.putBoolean(KEY_AUTO_BACKUP_CHARGING_ONLY, next.autoBackupChargingOnly)
            changed = true
        }
        if (prev.autoBackupFoldersCsv != next.autoBackupFoldersCsv) {
            editor.putString(KEY_AUTO_BACKUP_FOLDERS, next.autoBackupFoldersCsv)
            changed = true
        }
        if (prev.autoBackupScheduleEnabled != next.autoBackupScheduleEnabled) {
            editor.putBoolean(KEY_AUTO_BACKUP_SCHED_ENABLED, next.autoBackupScheduleEnabled)
            changed = true
        }
        if (prev.autoBackupStartMinutes != next.autoBackupStartMinutes) {
            editor.putInt(KEY_AUTO_BACKUP_START_MIN, next.autoBackupStartMinutes)
            changed = true
        }
        if (prev.autoBackupEndMinutes != next.autoBackupEndMinutes) {
            editor.putInt(KEY_AUTO_BACKUP_END_MIN, next.autoBackupEndMinutes)
            changed = true
        }
        if (prev.biometricLockEnabled != next.biometricLockEnabled) {
            editor.putBoolean(KEY_BIOMETRIC_LOCK, next.biometricLockEnabled)
            changed = true
        }
        if (prev.largeFileWarningMb != next.largeFileWarningMb) {
            editor.putInt(KEY_LARGE_FILE_WARN_MB, next.largeFileWarningMb)
            changed = true
        }
        if (prev.themePreset != next.themePreset) {
            editor.putString(KEY_THEME_PRESET, next.themePreset.name)
            changed = true
        }
        if (prev.appearanceMode != next.appearanceMode) {
            editor.putString(KEY_APPEARANCE_MODE, next.appearanceMode.name)
            changed = true
        }
        if (prev.gridColumns != next.gridColumns) {
            editor.putInt(KEY_GRID_COLUMNS, next.gridColumns)
            changed = true
        }
        if (prev.albumDefaultViewMode != next.albumDefaultViewMode) {
            editor.putString(KEY_ALBUM_DEFAULT_VIEW_MODE, next.albumDefaultViewMode.name)
            changed = true
        }
        if (prev.hdCloudPreviewsEnabled != next.hdCloudPreviewsEnabled) {
            editor.putBoolean(KEY_HD_CLOUD_PREVIEWS_ENABLED, next.hdCloudPreviewsEnabled)
            changed = true
        }
        if (prev.hdPreviewBudgetMb != next.hdPreviewBudgetMb) {
            editor.putInt(KEY_HD_PREVIEW_BUDGET_MB, next.hdPreviewBudgetMb)
            changed = true
        }
        if (prev.mesaBackdropTextureEnabled != next.mesaBackdropTextureEnabled) {
            editor.putBoolean(KEY_MESA_BACKDROP_TEXTURE_ENABLED, next.mesaBackdropTextureEnabled)
            changed = true
        }
        return changed
    }

    private fun readLegacyNonSecretSnapshot(sec: SharedPreferences): LegacyNonSecretSnapshot {
        return LegacyNonSecretSnapshot(
            botUsername = if (sec.contains(KEY_BOT_USERNAME)) sec.getString(KEY_BOT_USERNAME, "").orEmpty() else null,
            chatTitle = if (sec.contains(KEY_CHAT_TITLE)) sec.getString(KEY_CHAT_TITLE, "").orEmpty() else null,
            chatType = if (sec.contains(KEY_CHAT_TYPE)) sec.getString(KEY_CHAT_TYPE, "").orEmpty() else null,
            isForum = if (sec.contains(KEY_IS_FORUM)) sec.getBoolean(KEY_IS_FORUM, false) else null,
            selectedTopicName = if (sec.contains(KEY_TOPIC_NAME)) sec.getString(KEY_TOPIC_NAME, null) else null,
            pinnedIndexMessageId = if (sec.contains(KEY_PINNED_INDEX_MSG_ID)) sec.getLong(KEY_PINNED_INDEX_MSG_ID, -1L) else null,
            lastIndexSyncAt = if (sec.contains(KEY_LAST_INDEX_SYNC)) sec.getLong(KEY_LAST_INDEX_SYNC, -1L) else null,
            includeGpsInCaption = if (sec.contains(KEY_INCLUDE_GPS)) sec.getBoolean(KEY_INCLUDE_GPS, false) else null,
            autoBackupWifiEnabled = if (sec.contains(KEY_AUTO_BACKUP_WIFI)) sec.getBoolean(KEY_AUTO_BACKUP_WIFI, false) else null,
            autoBackupWifiOnly = if (sec.contains(KEY_AUTO_BACKUP_WIFI_ONLY)) sec.getBoolean(KEY_AUTO_BACKUP_WIFI_ONLY, true) else null,
            autoBackupChargingOnly = if (sec.contains(KEY_AUTO_BACKUP_CHARGING_ONLY)) sec.getBoolean(KEY_AUTO_BACKUP_CHARGING_ONLY, false) else null,
            autoBackupFoldersCsv = if (sec.contains(KEY_AUTO_BACKUP_FOLDERS)) sec.getString(KEY_AUTO_BACKUP_FOLDERS, "").orEmpty() else null,
            autoBackupScheduleEnabled = if (sec.contains(KEY_AUTO_BACKUP_SCHED_ENABLED)) sec.getBoolean(KEY_AUTO_BACKUP_SCHED_ENABLED, false) else null,
            autoBackupStartMinutes = if (sec.contains(KEY_AUTO_BACKUP_START_MIN)) sec.getInt(KEY_AUTO_BACKUP_START_MIN, 23 * 60) else null,
            autoBackupEndMinutes = if (sec.contains(KEY_AUTO_BACKUP_END_MIN)) sec.getInt(KEY_AUTO_BACKUP_END_MIN, 6 * 60) else null,
            biometricLockEnabled = if (sec.contains(KEY_BIOMETRIC_LOCK)) sec.getBoolean(KEY_BIOMETRIC_LOCK, false) else null,
            largeFileWarningMb = if (sec.contains(KEY_LARGE_FILE_WARN_MB)) sec.getInt(KEY_LARGE_FILE_WARN_MB, 500) else null,
            themePresetRaw = if (sec.contains(KEY_THEME_PRESET)) sec.getString(KEY_THEME_PRESET, null) else null,
            appearanceModeRaw = if (sec.contains(KEY_APPEARANCE_MODE)) sec.getString(KEY_APPEARANCE_MODE, null) else null,
            gridColumns = if (sec.contains(KEY_GRID_COLUMNS)) sec.getInt(KEY_GRID_COLUMNS, TelegramConfig.DEFAULT_GRID_COLUMNS) else null
        )
    }

    private fun applyLegacySnapshotLocked(
        snapshot: LegacyNonSecretSnapshot,
        editor: SharedPreferences.Editor
    ): Boolean {
        var changed = false

        if (!telegramBindingCleared) {
            snapshot.botUsername?.let {
                if (!plainPrefs.contains(KEY_BOT_USERNAME)) {
                    editor.putString(KEY_BOT_USERNAME, it)
                    changed = true
                }
            }
            snapshot.chatTitle?.let {
                if (!plainPrefs.contains(KEY_CHAT_TITLE)) {
                    editor.putString(KEY_CHAT_TITLE, it)
                    changed = true
                }
            }
            snapshot.chatType?.let {
                if (!plainPrefs.contains(KEY_CHAT_TYPE)) {
                    editor.putString(KEY_CHAT_TYPE, it)
                    changed = true
                }
            }
            snapshot.isForum?.let {
                if (!plainPrefs.contains(KEY_IS_FORUM)) {
                    editor.putBoolean(KEY_IS_FORUM, it)
                    changed = true
                }
            }
            snapshot.selectedTopicName?.let {
                if (!plainPrefs.contains(KEY_TOPIC_NAME)) {
                    editor.putString(KEY_TOPIC_NAME, it)
                    changed = true
                }
            }
            snapshot.pinnedIndexMessageId?.let {
                if (!plainPrefs.contains(KEY_PINNED_INDEX_MSG_ID)) {
                    editor.putLong(KEY_PINNED_INDEX_MSG_ID, it)
                    changed = true
                }
            }
        }

        snapshot.lastIndexSyncAt?.let {
            if (!plainPrefs.contains(KEY_LAST_INDEX_SYNC)) {
                editor.putLong(KEY_LAST_INDEX_SYNC, it)
                changed = true
            }
        }
        snapshot.includeGpsInCaption?.let {
            if (!plainPrefs.contains(KEY_INCLUDE_GPS)) {
                editor.putBoolean(KEY_INCLUDE_GPS, it)
                changed = true
            }
        }
        snapshot.autoBackupWifiEnabled?.let {
            if (!plainPrefs.contains(KEY_AUTO_BACKUP_WIFI)) {
                editor.putBoolean(KEY_AUTO_BACKUP_WIFI, it)
                changed = true
            }
        }
        snapshot.autoBackupWifiOnly?.let {
            if (!plainPrefs.contains(KEY_AUTO_BACKUP_WIFI_ONLY)) {
                editor.putBoolean(KEY_AUTO_BACKUP_WIFI_ONLY, it)
                changed = true
            }
        }
        snapshot.autoBackupChargingOnly?.let {
            if (!plainPrefs.contains(KEY_AUTO_BACKUP_CHARGING_ONLY)) {
                editor.putBoolean(KEY_AUTO_BACKUP_CHARGING_ONLY, it)
                changed = true
            }
        }
        snapshot.autoBackupFoldersCsv?.let {
            if (!plainPrefs.contains(KEY_AUTO_BACKUP_FOLDERS)) {
                editor.putString(KEY_AUTO_BACKUP_FOLDERS, it)
                changed = true
            }
        }
        snapshot.autoBackupScheduleEnabled?.let {
            if (!plainPrefs.contains(KEY_AUTO_BACKUP_SCHED_ENABLED)) {
                editor.putBoolean(KEY_AUTO_BACKUP_SCHED_ENABLED, it)
                changed = true
            }
        }
        snapshot.autoBackupStartMinutes?.let {
            if (!plainPrefs.contains(KEY_AUTO_BACKUP_START_MIN)) {
                editor.putInt(KEY_AUTO_BACKUP_START_MIN, it)
                changed = true
            }
        }
        snapshot.autoBackupEndMinutes?.let {
            if (!plainPrefs.contains(KEY_AUTO_BACKUP_END_MIN)) {
                editor.putInt(KEY_AUTO_BACKUP_END_MIN, it)
                changed = true
            }
        }
        snapshot.biometricLockEnabled?.let {
            if (!plainPrefs.contains(KEY_BIOMETRIC_LOCK)) {
                editor.putBoolean(KEY_BIOMETRIC_LOCK, it)
                changed = true
            }
        }
        snapshot.largeFileWarningMb?.let {
            if (!plainPrefs.contains(KEY_LARGE_FILE_WARN_MB)) {
                editor.putInt(KEY_LARGE_FILE_WARN_MB, it)
                changed = true
            }
        }
        snapshot.themePresetRaw?.let {
            if (!plainPrefs.contains(KEY_THEME_PRESET)) {
                editor.putString(KEY_THEME_PRESET, CistaThemePreset.fromStoredName(it).name)
                changed = true
            }
        }
        snapshot.appearanceModeRaw?.let {
            if (!plainPrefs.contains(KEY_APPEARANCE_MODE)) {
                editor.putString(KEY_APPEARANCE_MODE, AppearanceMode.fromStoredName(it).name)
                changed = true
            }
        }
        snapshot.gridColumns?.let {
            if (!plainPrefs.contains(KEY_GRID_COLUMNS)) {
                editor.putInt(
                    KEY_GRID_COLUMNS,
                    it.coerceIn(TelegramConfig.MIN_GRID_COLUMNS, TelegramConfig.MAX_GRID_COLUMNS)
                )
                changed = true
            }
        }
        return changed
    }

    private fun hasAnyLegacyNonSecretKey(sec: SharedPreferences): Boolean =
        LEGACY_NON_SECRET_KEYS.any { sec.contains(it) }

    companion object {
        const val PLAIN_PREFS_NAME = "cista_ui_prefs"
        const val SECURE_PREFS_NAME = "cista_secure_config"
        const val SECURE_FALLBACK_PREFS_NAME = "cista_config_fallback"

        internal const val KEY_BOT_TOKEN = "bot_token"
        internal const val KEY_BOT_USERNAME = "bot_username"
        internal const val KEY_CHAT_ID = "chat_id"
        internal const val KEY_CHAT_TITLE = "chat_title"
        internal const val KEY_CHAT_TYPE = "chat_type"
        internal const val KEY_IS_FORUM = "is_forum"
        internal const val KEY_TOPIC_ID = "topic_id"
        internal const val KEY_TOPIC_NAME = "topic_name"
        internal const val KEY_PINNED_INDEX_MSG_ID = "pinned_index_msg_id"
        internal const val KEY_LAST_INDEX_SYNC = "last_index_sync"
        internal const val KEY_INCLUDE_GPS = "include_gps"
        internal const val KEY_AUTO_BACKUP_WIFI = "auto_backup_wifi"
        internal const val KEY_AUTO_BACKUP_WIFI_ONLY = "auto_backup_wifi_only"
        internal const val KEY_AUTO_BACKUP_CHARGING_ONLY = "auto_backup_charging_only"
        internal const val KEY_AUTO_BACKUP_FOLDERS = "auto_backup_folders"
        internal const val KEY_AUTO_BACKUP_SCHED_ENABLED = "auto_backup_sched_enabled"
        internal const val KEY_AUTO_BACKUP_START_MIN = "auto_backup_start_min"
        internal const val KEY_AUTO_BACKUP_END_MIN = "auto_backup_end_min"
        internal const val KEY_BIOMETRIC_LOCK = "biometric_lock"
        internal const val KEY_LARGE_FILE_WARN_MB = "large_file_warn_mb"
        internal const val KEY_THEME_PRESET = "theme_preset"
        internal const val KEY_APPEARANCE_MODE = "appearance_mode"
        internal const val KEY_GRID_COLUMNS = "grid_columns"

        internal const val KEY_ALBUM_DEFAULT_VIEW_MODE = "album_default_view_mode"
        internal const val KEY_HD_CLOUD_PREVIEWS_ENABLED = "hd_cloud_previews_enabled"
        internal const val KEY_HD_PREVIEW_BUDGET_MB = "hd_preview_budget_mb"
        internal const val KEY_MESA_BACKDROP_TEXTURE_ENABLED = "mesa_backdrop_texture_enabled"

        internal const val KEY_HAS_TELEGRAM_CREDENTIALS = "has_telegram_credentials"
        internal const val KEY_HAS_ANY_SECRETS = "has_any_secrets"
        internal const val KEY_LEGACY_MIGRATED = "legacy_v1_migrated"

        internal val LEGACY_NON_SECRET_KEYS = listOf(
            KEY_BOT_USERNAME,
            KEY_CHAT_TITLE,
            KEY_CHAT_TYPE,
            KEY_IS_FORUM,
            KEY_TOPIC_NAME,
            KEY_PINNED_INDEX_MSG_ID,
            KEY_LAST_INDEX_SYNC,
            KEY_INCLUDE_GPS,
            KEY_AUTO_BACKUP_WIFI,
            KEY_AUTO_BACKUP_WIFI_ONLY,
            KEY_AUTO_BACKUP_CHARGING_ONLY,
            KEY_AUTO_BACKUP_FOLDERS,
            KEY_AUTO_BACKUP_SCHED_ENABLED,
            KEY_AUTO_BACKUP_START_MIN,
            KEY_AUTO_BACKUP_END_MIN,
            KEY_BIOMETRIC_LOCK,
            KEY_LARGE_FILE_WARN_MB,
            KEY_THEME_PRESET,
            KEY_APPEARANCE_MODE,
            KEY_GRID_COLUMNS
        )

        private fun openEncryptedPrefs(appContext: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                appContext,
                SECURE_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }

        private fun createEncryptedPrefs(appContext: Context): SharedPreferences {
            return try {
                openEncryptedPrefs(appContext)
            } catch (_: Throwable) {
                // Recover from corrupted EncryptedSharedPreferences XML or reset KeyStore key
                // without touching the legacy fallback file.
                runCatching { appContext.deleteSharedPreferences(SECURE_PREFS_NAME) }
                try {
                    openEncryptedPrefs(appContext)
                } catch (_: Throwable) {
                    appContext.getSharedPreferences(SECURE_FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
                }
            }
        }
    }
}
