package app.n_zik.android.core.backup

import android.content.Context
import android.content.SharedPreferences
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.exoPlayerCustomCacheKey
import app.n_zik.android.enums.ExoPlayerCacheLocation
import app.n_zik.android.enums.ExoPlayerDiskDownloadCacheMaxSize
import app.n_zik.android.utils.exoPlayerCacheLocationKey
import app.n_zik.android.utils.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.components.glass.GlassProfilePreferences
import app.n_zik.android.components.settings.appearance.preview.ThemeStoreLibrary
import app.n_zik.android.core.migration.RemovedSettingsMigration
import app.n_zik.android.core.maintenance.MaintenanceStateStore
import app.n_zik.android.core.coil.PROFILE_IMAGE_CACHE_CUSTOM_MB
import app.n_zik.android.core.profiles.ProfileCacheLocationMigration
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.profileDataPrefs
import app.n_zik.android.core.profiles.profileDownloadSpanBytes
import app.n_zik.android.components.glass.validGlassPreferenceValue
import app.n_zik.android.components.dialog.settings.MiniPlayerButtonsSettingsDialog
import app.n_zik.android.components.dialog.settings.PlayerActionBarSettingsDialog
import app.n_zik.android.components.glass.glassEnabledKey
import app.n_zik.android.components.settings.appearance.preview.portablePlainSettingTypes
import app.n_zik.android.components.settings.appearance.preview.stockLibraryToolbarKeys
import app.n_zik.android.components.settings.appearance.preview.stockSortMenuKeys
import app.n_zik.android.components.settings.ui.ToolbarSurface
import app.n_zik.android.themed.n_zik.screen.player.playerActionBarTopSlotsKey
import app.n_zik.android.utils.playerActionBarButtonOrderKey
import app.n_zik.android.utils.persistentQueueKey
import app.n_zik.android.utils.showTopActionsBarKey
import app.n_zik.android.utils.proxyPasswordEncryptedKey
import app.n_zik.android.utils.proxyPasswordKey
import org.json.JSONArray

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
            if (key == proxyPasswordKey || key == proxyPasswordEncryptedKey || RemovedSettingsMigration.isRemovedKey(key) ||
                ProfileCacheLocationMigration.isRequestKey(key) ||
                MaintenanceStateStore.isStorageCleanupKey(key) || ThemeStoreLibrary.isDownloadPreference(key)
            ) return@mapNotNull null
            value?.let { Triple(it::class.simpleName ?: "null", key, it) }
        }.toMutableList()
        val snapshot = JSONArray()
        GlassProfilePreferences.preferences(context, profileId).all.forEach { (key, value) ->
            if (value != null) snapshot.put(JSONArray().put(value::class.simpleName).put(key).put(value))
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

    /** Rejects incompatible CSV declarations before they can cause a type error when the setting is read. */
    fun validatePlainRow(type: String, key: String, value: String) {
        val calendarRange = BackupManager.calendarPreferenceRange(key)
        val expected = when {
            calendarRange != null -> "int"
            key == BackupManager.PREF_ENABLED -> "boolean"
            key == persistentQueueKey || key in playerVisibilityKeys -> "boolean"
            else -> portablePlainSettingTypes[key] ?: return
        }
        val actual = type.lowercase().let { if (it == "integer") "int" else it }
        require(actual == expected) { "Incompatible type for a portable preference" }
        if (calendarRange != null) {
            require(value.toIntOrNull()?.let { it in calendarRange } == true) { "Invalid backup schedule value" }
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
        val accepted = rows.filterNot { (_, key) ->
            ProfileCacheLocationMigration.isRequestKey(key) || MaintenanceStateStore.isStorageCleanupKey(key) ||
                ThemeStoreLibrary.isDownloadPreference(key) ||
                key.startsWith("downloads_paused_") ||
                key.startsWith("share_downloads_") || key.startsWith("share_media_cache_") ||
                key.startsWith("share_images_") || key.startsWith("share_waveforms_")
        }
        if (accepted.any { it.second == PROFILE_IMAGE_CACHE_CUSTOM_MB }) return accepted
        val legacy = accepted.lastOrNull { it.second == exoPlayerCustomCacheKey } ?: return accepted
        return accepted + Triple(legacy.first, PROFILE_IMAGE_CACHE_CUSTOM_MB, legacy.third)
    }
}
