package app.n_zik.android.core.rescue.settings

import android.content.SharedPreferences
import timber.log.Timber

import app.n_zik.android.core.rescue.files.RescueFiles.SettingsImportStats
import app.n_zik.android.data.backup.archive.SettingsArchiveCredentials
import app.n_zik.android.data.backup.archive.SettingsPreferencesBridge
import app.n_zik.android.data.migration.RemovedSettingsMigration
import app.n_zik.android.data.settings.accounts.parseGitHubBackupIdentity
import app.n_zik.android.data.settings.ytAuthUserKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.data.settings.ytDataSyncIdKey
import app.n_zik.android.data.settings.ytVisitorDataKey
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary

internal object RescueSettingRows {
    private const val TAG = "RescueFiles"

    fun hasImportableSettings(
        rows: List<Triple<String, String, String>>,
        stats: SettingsImportStats,
        hasSnapshots: Boolean,
    ): Boolean = stats.imported > 0 || hasSnapshots ||
        rows.any { RemovedSettingsMigration.isRemovedKey(it.second) }

    /**
     * Stages [rows] into the editors: credential keys go to [encryptedEditor], everything else to
     * [plainEditor]. Credential keys are skipped (never written to plain preferences) when
     * [encryptedEditor] is null. Nothing is committed here.
     */
    fun applySettingRows(
        rows: List<Triple<String, String, String>>,
        plainEditor: SharedPreferences.Editor,
        encryptedEditor: SharedPreferences.Editor?,
        strictValues: Boolean,
        stageStorage: (String, String) -> Unit,
    ): SettingsImportStats {
        var imported = 0
        var encryptedSkipped = 0
        RemovedSettingsMigration.stageRemoval(plainEditor)
        val importedStrings = rows.mapNotNullTo(mutableSetOf()) { (type, key) ->
            if (type.equals("string", ignoreCase = true)) key else null
        }
        val sessionRoutingKeys = setOf(ytDataSyncIdKey, ytAuthUserKey)

        SettingsPreferencesBridge.normalizeStorageRows(rows).forEach { (type, key, value) ->
            if (type == RescueSettingsCsv.PUBLICATIONS) {
                plainEditor.putStringSet(key, RescueSettingsCsv.publicationIds(key, value))
                imported++
                return@forEach
            }
            if (skipLegacyRow(type, key, sessionRoutingKeys, importedStrings)) return@forEach
            if (SettingsPreferencesBridge.isStorageSetting(key)) {
                SettingsPreferencesBridge.validatePlainRow(type, key, value)
                stageStorage(key, value)
                imported++
                return@forEach
            }
            val targetEditor = if (key in SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS) {
                if (encryptedEditor == null) {
                    encryptedSkipped++
                    Timber.tag(TAG).d("Skipping encrypted key '%s' (keystore unavailable)", key)
                    return@forEach
                }
                SettingsPreferencesBridge.validateScalar(type, SettingsArchiveCredentials.scalarType(key), value)
                encryptedEditor
            } else {
                SettingsPreferencesBridge.validatePlainRow(type, key, value)
                plainEditor
            }
            if (key == "githubBackupIdentity") {
                require(type.equals("string", ignoreCase = true) && parseGitHubBackupIdentity(value) != null) {
                    "Invalid GitHub identity"
                }
            }

            runCatching {
                if (stageScalar(targetEditor, type, key, value, strictValues, importedStrings, sessionRoutingKeys)) imported++
            }.onFailure { e ->
                // Neither the value nor the exception message: NumberFormatException quotes the
                // input, and the value may be a credential (cookie, token).
                Timber.tag(TAG).e("Failed to import key '%s' (type=%s): %s", key, type, e.javaClass.simpleName)
                if (strictValues) throw IllegalArgumentException("Invalid typed setting")
            }
        }

        return SettingsImportStats(imported, encryptedSkipped)
    }

    private fun skipLegacyRow(
        type: String,
        key: String,
        sessionRoutingKeys: Set<String>,
        importedStrings: Set<String>,
    ): Boolean {
        if (ThemeStoreLibrary.isPublicationPreference(key)) {
            // Older exporters used implementation names and ambiguous Set.toString() values.
            require(type.endsWith("Set"))
            return true
        }
        if (SettingsPreferencesBridge.isSnapshotRecord(type)) return true
        if (RemovedSettingsMigration.isRemovedKey(key)) return true
        return key in sessionRoutingKeys && ytCookieKey !in importedStrings
    }

    private fun stageScalar(
        targetEditor: SharedPreferences.Editor,
        type: String,
        key: String,
        value: String,
        strictValues: Boolean,
        importedStrings: Set<String>,
        sessionRoutingKeys: Set<String>,
    ): Boolean {
        when (type.lowercase()) {
            "string" -> {
                if (key == ytCookieKey) {
                    (sessionRoutingKeys + ytVisitorDataKey)
                        .filterNot(importedStrings::contains)
                        .forEach(targetEditor::remove)
                }
                targetEditor.putString(key, value)
            }
            "int", "integer" -> targetEditor.putInt(key, value.toInt())
            "long" -> targetEditor.putLong(key, value.toLong())
            "float" -> targetEditor.putFloat(key, value.toFloat().also { if (strictValues) require(it.isFinite()) })
            "boolean" -> targetEditor.putBoolean(key, if (strictValues) value.lowercase().toBooleanStrict() else value.toBoolean())
            else -> {
                Timber.tag(TAG).w("Unknown type '%s' for key '%s', skipping", type, key)
                return false
            }
        }
        return true
    }
}
