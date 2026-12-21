package app.n_zik.android.data.backup.archive

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

import app.n_zik.android.core.coil.cache.PROFILE_IMAGE_CACHE_CUSTOM_MB
import app.n_zik.android.core.debug.CRASH_CLEAN_BOOT_STREAK_KEY
import app.n_zik.android.core.debug.CRASH_LAST_SEEN_COUNT_KEY
import app.n_zik.android.core.maintenance.MaintenanceStateStore
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.core.rescue.settings.RescueSettingsCsv
import app.n_zik.android.data.backup.BackupManager
import app.n_zik.android.data.migration.RemovedSettingsMigration
import app.n_zik.android.data.ondevice.DEVICE_LIBRARY_ENABLED_KEY
import app.n_zik.android.data.ondevice.SCAN_DEVICE_LIBRARY_ON_STARTUP_KEY
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.ProfileCacheLocationMigration
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.profileDownloadSpanBytes
import app.n_zik.android.data.settings.allowMobileDownloadsKey
import app.n_zik.android.data.settings.audioQualityFormatKey
import app.n_zik.android.data.settings.closeWithBackButtonKey
import app.n_zik.android.data.settings.coilDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.exoPlayerCacheLocationKey
import app.n_zik.android.data.settings.exoPlayerCustomCacheKey
import app.n_zik.android.data.settings.exoPlayerDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.data.settings.followAndroidDataSaverKey
import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.isConnectionMeteredEnabledKey
import app.n_zik.android.data.settings.isKeepScreenOnEnabledKey
import app.n_zik.android.data.settings.isProxyEnabledKey
import app.n_zik.android.data.settings.keepPlayerMinimizedKey
import app.n_zik.android.data.settings.languageAppKey
import app.n_zik.android.data.settings.logDebugEnabledKey
import app.n_zik.android.data.settings.mbCircuitFailuresKey
import app.n_zik.android.data.settings.mbCircuitOpenUntilKey
import app.n_zik.android.data.settings.options.ExoPlayerCacheLocation
import app.n_zik.android.data.settings.options.ExoPlayerDiskDownloadCacheMaxSize
import app.n_zik.android.data.settings.persistentQueueKey
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey
import app.n_zik.android.data.settings.proxyHostnameKey
import app.n_zik.android.data.settings.proxyModeKey
import app.n_zik.android.data.settings.proxyPasswordEncryptedKey
import app.n_zik.android.data.settings.proxyPasswordKey
import app.n_zik.android.data.settings.proxyPortKey
import app.n_zik.android.data.settings.proxyUsernameKey
import app.n_zik.android.data.settings.regionOverrideKey
import app.n_zik.android.data.settings.saveDataWhileRoamingKey
import app.n_zik.android.data.settings.showTopActionsBarKey
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.data.settings.useVolumeKeysToChangeSongKey
import app.n_zik.android.data.settings.ytCookieExpiredKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.glass.policy.validGlassPreferenceValue
import app.n_zik.android.design.glass.profile.GlassProfilePreferences
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.feature.settings.components.appearance.preview.format.portablePlainSettingTypes
import app.n_zik.android.feature.settings.components.appearance.preview.format.stockLibraryToolbarKeys
import app.n_zik.android.feature.settings.components.appearance.preview.format.stockSortMenuKeys
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.dialog.player.MiniPlayerButtonsSettingsDialog
import app.n_zik.android.feature.settings.dialog.player.PlayerActionBarSettingsDialog

/** Separate typed CSV record: its key can also exist in normal settings without collision. */
internal object SettingsPreferencesBridge {
    const val GLASS_PREFERENCES = GlassProfilePreferences.LEGACY_NAME
    private const val GLASS_RECORD_TYPE = "NzikGlassPreferencesV2"
    private const val TOOLBAR_DEFAULTS_RECORD_TYPE = "NzikToolbarDefaultsV1"
    private const val TOOLBAR_DEFAULTS_KEY = "toolbars"
    private val playerVisibilityKeys by lazy {
        (PlayerActionBarSettingsDialog.visibilityPreferenceKeys() + showTopActionsBarKey).toSet()
    }
    private val trackedDefaultKeys by lazy {
        (stockLibraryToolbarKeys() + stockSortMenuKeys() + ToolbarSurface.entries.flatMap { it.preferenceKeys } +
            MiniPlayerButtonsSettingsDialog.preferenceKeys() + playerVisibilityKeys +
            listOf(playerActionBarButtonOrderKey, playerActionBarTopSlotsKey, glassEnabledKey)).toSet()
    }

    fun export(context: Context, plain: SharedPreferences, profileId: String = getActiveProfile(context)): MutableList<Triple<String, String, Any>> {
        val entries = plain.all.mapNotNull { (key, value) ->
            if (key == ytCookieExpiredKey) return@mapNotNull null
            if (ThemeStoreLibrary.isPublicationPreference(key)) {
                return@mapNotNull RescueSettingsCsv.publicationRecord(key, value)
            }
            if (SettingsArchiveCredentials.isCredential(key) || RemovedSettingsMigration.isRemovedKey(key) ||
                ProfileCacheLocationMigration.isRequestKey(key) ||
                MaintenanceStateStore.isStorageCleanupKey(key) || ThemeStoreLibrary.isDownloadPreference(key)
            ) return@mapNotNull null
            value?.let { Triple(it::class.simpleName ?: "null", key, it) }
        }.toMutableList()
        val snapshot = JSONArray()
        GlassProfilePreferences.preferences(context, profileId).all.forEach { (key, value) ->
            if (value != null && !SettingsArchiveCredentials.isCredential(key)) snapshot.put(JSONArray().put(value::class.simpleName).put(key).put(value))
        }
        // Carry an empty snapshot too, so a fresh/default store restores without stale overrides.
        entries.add(Triple(GLASS_RECORD_TYPE, GLASS_PREFERENCES, snapshot.toString()))
        val savedKeys = entries.mapTo(hashSetOf()) { it.second }
        entries.add(Triple(TOOLBAR_DEFAULTS_RECORD_TYPE, TOOLBAR_DEFAULTS_KEY, JSONArray((trackedDefaultKeys - savedKeys).sorted()).toString()))
        return entries
    }

    /** Validates the whole namespace before staging replacement; old CSVs do not touch it. */
    fun stageGlass(context: Context, rows: List<Triple<String, String, String>>, profileId: String = getActiveProfile(context)): SharedPreferences.Editor? =
        readGlass(rows)?.let { glassEditor(context, profileId, it) }

    fun readGlass(rows: List<Triple<String, String, String>>): List<Pair<String, Any>>? {
        val records = rows.filter { isGlassRecord(it.first) }
        if (records.isEmpty()) return null
        require(records.size == 1 && records.single().second == GLASS_PREFERENCES) { "Invalid Glass settings record" }
        val snapshot = JSONArray(records.single().third)
        return (0 until snapshot.length()).map { index ->
            val entry = snapshot.getJSONArray(index)
            require(entry.length() == 3) { "Invalid Glass setting" }
            val type = entry.getString(0)
            val key = entry.getString(1)
            val value = entry.getString(2)
            val parsed: Any = when (type.lowercase()) {
                "string" -> value
                "int", "integer" -> value.toInt()
                "long" -> value.toLong()
                "float" -> value.toFloat().also { require(it.isFinite()) }
                "boolean" -> value.toBooleanStrict()
                else -> error("Unsupported Glass setting type")
            }
            require(validGlassPreferenceValue(key, parsed)) { "Invalid Glass setting value type" }
            key to parsed
        }
    }

    fun glassEditor(context: Context, profileId: String, values: List<Pair<String, Any>>): SharedPreferences.Editor =
        GlassProfilePreferences.preferences(context, profileId).edit().clear().apply {
            values.forEach { (key, value) ->
                when (value) {
                    is String -> putString(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is Boolean -> putBoolean(key, value)
                }
            }
        }

    fun stageToolbarDefaults(rows: List<Triple<String, String, String>>, editor: SharedPreferences.Editor): Boolean {
        val records = rows.filter { it.first == TOOLBAR_DEFAULTS_RECORD_TYPE }
        if (records.isEmpty()) return false
        require(records.size == 1 && records.single().second == TOOLBAR_DEFAULTS_KEY) { "Invalid toolbar defaults record" }
        val snapshot = JSONArray(records.single().third)
        val suppliedKeys = rows.filterNot { isSnapshotRecord(it.first) }.mapTo(hashSetOf()) { it.second }
        val defaults = (0 until snapshot.length()).map { snapshot.getString(it) }
        require(defaults.distinct().size == defaults.size && defaults.none { it in suppliedKeys }) {
            "Conflicting toolbar defaults record"
        }
        defaults.filter { it in trackedDefaultKeys }.forEach(editor::remove)
        return true
    }

    fun commitCredentials(
        credentials: SharedPreferences.Editor,
        plain: SharedPreferences,
        replacesCookie: Boolean,
    ) {
        check(credentials.commit()) { "Could not save credentials" }
        if (replacesCookie) check(plain.edit().remove(ytCookieExpiredKey).commit()) { "Could not reset session state" }
    }

    fun replacesCookie(rows: List<Triple<String, String, String>>): Boolean =
        rows.any { it.second == ytCookieKey && it.first.equals("string", ignoreCase = true) }

    private val startupTypes = buildMap {
        listOf(
            BackupManager.PREF_DB_CHANGE, BackupManager.PREF_PRE_INSTALL, BackupManager.PREF_INCLUDE_YTB,
            BackupManager.PREF_INCLUDE_DISCORD, BackupManager.PREF_INCLUDE_LASTFM, BackupManager.PREF_INCLUDE_GITHUB,
            BackupManager.PREF_INCLUDE_PROXY,
            DEVICE_LIBRARY_ENABLED_KEY, SCAN_DEVICE_LIBRARY_ON_STARTUP_KEY, fullOfflineModeKey,
            allowMobileDownloadsKey, followAndroidDataSaverKey, isConnectionMeteredEnabledKey,
            saveDataWhileRoamingKey, isProxyEnabledKey, useLoginForBrowseKey, logDebugEnabledKey,
            isKeepScreenOnEnabledKey, closeWithBackButtonKey, hideStatusBarKey, keepPlayerMinimizedKey,
            useVolumeKeysToChangeSongKey, persistentQueueKey,
        ).forEach { put(it, "boolean") }
        listOf(
            BackupManager.PREF_URI, languageAppKey, audioQualityFormatKey, regionOverrideKey, proxyModeKey, proxyHostnameKey,
            proxyUsernameKey, exoPlayerCacheLocationKey, exoPlayerDiskDownloadCacheMaxSizeKey,
            exoPlayerDiskCacheMaxSizeKey, coilDiskCacheMaxSizeKey,
        ).forEach { put(it, "string") }
        listOf(
            BackupManager.PREF_INTERVAL, BackupManager.PREF_TARGET, BackupManager.PREF_MAX_BACKUPS,
            BackupManager.PREF_CUSTOM_INTERVAL_VALUE, BackupManager.PREF_CUSTOM_INTERVAL_UNIT,
            CRASH_CLEAN_BOOT_STREAK_KEY, CRASH_LAST_SEEN_COUNT_KEY,
            proxyPortKey, mbCircuitFailuresKey, exoPlayerCustomCacheKey, PROFILE_IMAGE_CACHE_CUSTOM_MB,
        ).forEach { put(it, "int") }
        put(mbCircuitOpenUntilKey, "long")
    }

    /** Rejects incompatible CSV declarations before they can cause a type error when the setting is read. */
    fun validatePlainRow(type: String, key: String, value: String) {
        val calendarRange = BackupManager.calendarPreferenceRange(key)
        val expected = when {
            calendarRange != null -> "int"
            key == BackupManager.PREF_ENABLED -> "boolean"
            key in playerVisibilityKeys -> "boolean"
            else -> startupTypes[key] ?: portablePlainSettingTypes[key] ?: return
        }
        validateScalar(type, expected, value)
        if (calendarRange != null) {
            require(value.toIntOrNull()?.let { it in calendarRange } == true) { "Invalid backup schedule value" }
        }
    }

    fun validateScalar(type: String, expected: String, value: String) {
        val actual = type.lowercase().let { if (it == "integer") "int" else it }
        require(actual == expected) { "Incompatible preference type" }
        when (expected) {
            "boolean" -> require(value.lowercase().toBooleanStrictOrNull() != null)
            "int" -> require(value.toIntOrNull() != null)
            "long" -> require(value.toLongOrNull() != null)
            "float" -> require(value.toFloatOrNull()?.isFinite() == true)
        }
    }

    fun isGlassRecord(type: String): Boolean = type == GLASS_RECORD_TYPE

    fun isSnapshotRecord(type: String): Boolean = isGlassRecord(type) || type == TOOLBAR_DEFAULTS_RECORD_TYPE

    fun stageStorageRow(
        context: Context,
        target: ProfileStorageIdentity,
        editor: SharedPreferences.Editor,
        key: String,
        value: String,
    ) {
        when (key) {
            exoPlayerCacheLocationKey -> ProfileCacheLocationMigration.stageRequest(
                profileDataPrefs(context, target.id), editor, target, ExoPlayerCacheLocation.valueOf(value),
            )
            exoPlayerDiskDownloadCacheMaxSizeKey -> {
                val limit = ExoPlayerDiskDownloadCacheMaxSize.valueOf(value)
                val maximum = if (limit == ExoPlayerDiskDownloadCacheMaxSize.Disabled) 0L else limit.bytes
                check(limit == ExoPlayerDiskDownloadCacheMaxSize.Unlimited ||
                    profileDownloadSpanBytes(context, target.id) <= maximum
                ) { "The imported download limit would hide existing offline audio" }
                editor.putString(key, limit.name)
            }
        }
    }

    fun isStorageSetting(key: String): Boolean =
        key == exoPlayerCacheLocationKey || key == exoPlayerDiskDownloadCacheMaxSizeKey

    fun normalizeStorageRows(rows: List<Triple<String, String, String>>): List<Triple<String, String, String>> {
        val hasEncryptedProxy = rows.any { it.second == proxyPasswordEncryptedKey }
        val accepted = rows.filterNot { (_, key) ->
            (hasEncryptedProxy && key == proxyPasswordKey) ||
                key == ytCookieExpiredKey || ProfileCacheLocationMigration.isRequestKey(key) ||
                MaintenanceStateStore.isStorageCleanupKey(key) ||
                ThemeStoreLibrary.isDownloadPreference(key) ||
                key.startsWith("downloads_paused_") ||
                key.startsWith("share_downloads_") || key.startsWith("share_media_cache_") ||
                key.startsWith("share_images_") || key.startsWith("share_waveforms_")
        }.map { row ->
            if (row.second == proxyPasswordKey) row.copy(second = proxyPasswordEncryptedKey) else row
        }
        if (accepted.any { it.second == PROFILE_IMAGE_CACHE_CUSTOM_MB }) return accepted
        val legacy = accepted.lastOrNull { it.second == exoPlayerCustomCacheKey } ?: return accepted
        return accepted + Triple(legacy.first, PROFILE_IMAGE_CACHE_CUSTOM_MB, legacy.third)
    }
}
