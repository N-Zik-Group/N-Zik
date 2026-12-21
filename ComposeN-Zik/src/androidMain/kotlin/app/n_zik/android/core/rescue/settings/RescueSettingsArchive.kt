package app.n_zik.android.core.rescue.settings

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.backup.archive.SettingsArchiveCredentials
import app.n_zik.android.data.backup.archive.SettingsPreferencesBridge
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.data.settings.proxyPasswordKey

internal object RescueSettingsArchive {
    private const val TAG = "RescueFiles"

    fun exportSettings(
        context: Context,
        uri: Uri,
        encryptedPrefsResult: Result<SharedPreferences>?,
        includeYtb: Boolean,
        includeDiscord: Boolean,
        includeLastfm: Boolean,
        includeProxy: Boolean,
        includeGitHub: Boolean,
        profile: String,
        expectedGeneration: String?,
    ): Result<RescueFiles.SettingsOutcome> = runCatching {
        fun snapshot(): Pair<List<Triple<String, String, Any>>, Boolean> {
            val prefs = profileDataPrefs(context, profile)
            val entries = SettingsPreferencesBridge.export(context, prefs, profile)
            val includeEncrypted = includeYtb || includeDiscord || includeLastfm || includeProxy || includeGitHub
            val encPrefs = encryptedPrefsResult?.getOrNull()
            if (includeEncrypted && encPrefs != null) {
                entries.addAll(
                    SettingsArchiveCredentials.buildCredentialExport(
                        encPrefs.all,
                        includeYtb,
                        includeDiscord,
                        includeLastfm,
                        includeProxy,
                        includeGitHub,
                        legacyProxyPassword = if (includeProxy) prefs.all[proxyPasswordKey] as? String else null,
                    ),
                )
            } else if (includeEncrypted) {
                Timber.tag(TAG).w("Cannot access encrypted preferences; exporting without credentials")
            }
            return entries to (includeEncrypted && encPrefs == null)
        }
        val (entries, encryptedSkipped) = if (expectedGeneration == null) snapshot()
        else DatabaseRestoreJournal.withProfileStorageMutation(context) {
            check(profileStorageIdentity(context, profile)?.generation == expectedGeneration) { "Export profile changed" }
            snapshot()
        }

        Timber.tag(TAG).d("Exporting %d settings entries", entries.size)
        context.contentResolver.openOutputStream(uri)?.use { outStream ->
            RescueSettingsCsv.write(outStream, entries)
            Timber.tag(TAG).i("Settings exported: %d entries", entries.size)
        } ?: error("Failed to open output stream for settings export")

        RescueFiles.SettingsOutcome(encryptedSkipped)
    }

    fun importSettings(
        context: Context,
        uri: Uri,
        profile: String,
        openEncryptedPreferences: () -> Result<SharedPreferences>?,
        checkSettingsCurrent: () -> Unit,
    ): Result<RescueFiles.SettingsOutcome> = runCatching {
        val target = checkNotNull(profileStorageIdentity(context, profile))
        val rows = context.contentResolver.openInputStream(uri)?.use { inStream ->
            RescueSettingsCsv.read(inStream)
        } ?: error("Failed to open input stream for settings import")

        if (rows.isEmpty()) throw RescueFiles.ActionUnavailableException(R.string.recovery_settings_file_empty)

        DatabaseRestoreJournal.withProfileStorageMutation(context) {
            checkSettingsCurrent()
            if (profileStorageIdentity(context, profile) != target) {
                throw RescueFiles.ActionUnavailableException(R.string.recovery_profile_changed_during_import)
            }
            val editor = profileDataPrefs(context, profile).edit()
            val encEditor = openEncryptedPreferences()?.getOrNull()?.edit()
            val glass = SettingsPreferencesBridge.readGlass(rows)
            val hasToolbarDefaults = SettingsPreferencesBridge.stageToolbarDefaults(rows, editor)
            val stats = RescueSettingRows.applySettingRows(rows, editor, encEditor, strictValues = false) { key, value ->
                SettingsPreferencesBridge.stageStorageRow(context, target, editor, key, value)
            }
            if (!RescueSettingRows.hasImportableSettings(rows, stats, hasSnapshots = glass != null || hasToolbarDefaults)) {
                if (stats.encryptedSkipped > 0) {
                    return@withProfileStorageMutation RescueFiles.SettingsOutcome(encryptedSkipped = true)
                }
                throw RescueFiles.ActionUnavailableException(R.string.recovery_no_importable_settings)
            }

            val glassEditor = glass?.let { SettingsPreferencesBridge.glassEditor(context, profile, it) }
            check(editor.commit()) { "Could not save the settings" }
            if (encEditor != null) {
                SettingsPreferencesBridge.commitCredentials(
                    encEditor, profileDataPrefs(context, profile), SettingsPreferencesBridge.replacesCookie(rows),
                )
            }
            check(glassEditor?.commit() ?: true) { "Could not save the Glass settings" }
            if (encEditor != null) {
                rows.lastOrNull { it.second == "githubBackupIdentity" && it.first.equals("string", ignoreCase = true) }?.third?.let { identity ->
                    GitHubAccount.restoreIdentity(context, identity, profile)
                }
            }
            Timber.tag(TAG).i(
                "Settings imported: %d entries (%d encrypted keys skipped)",
                stats.imported, stats.encryptedSkipped
            )
            RescueFiles.SettingsOutcome(stats.encryptedSkipped > 0)
        }
    }
}
