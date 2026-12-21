package app.n_zik.android.feature.backup.importing.components

import java.io.InputStream

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.core.configuration.deferImportedAppLanguage
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.data.backup.archive.SettingsPreferencesBridge
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.plainProfilePrefs
import app.n_zik.android.data.profiles.preferences.profileSecurePrefs
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.settings.languageAppKey
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount

class ImportSettings private constructor(
    launcher: ManagedActivityResultLauncher<Array<String>, Uri?>
): ImportFromFile(launcher) {

    companion object {

        /** Routes each CSV entry to the plain or encrypted preferences of [profile]. */
        fun onImport( context: Context, inStream: InputStream, profile: String = getActiveProfile(context) ) {
            val target = checkNotNull(profileStorageIdentity(context, profile))
            prepare(context, inStream, target).install(context)
        }

        internal fun prepare(context: Context, uri: Uri, target: ProfileStorageIdentity): PreparedSettings =
            checkNotNull(context.contentResolver.openInputStream(uri)) { "Could not open the settings file" }
                .use { prepare(context, it, target) }

        private fun prepare(context: Context, input: InputStream, target: ProfileStorageIdentity): PreparedSettings {
            val rows = RescueFiles.readSettingsCsv(input)
            if (rows.isEmpty()) throw RescueFiles.ActionUnavailableException(R.string.recovery_settings_file_empty)
            val glass = SettingsPreferencesBridge.readGlass(rows)
            val plain = PendingSettingsEdits()
            val encrypted = PendingSettingsEdits()
            val storage = linkedMapOf<String, String>()
            val hasToolbarDefaults = SettingsPreferencesBridge.stageToolbarDefaults(rows, plain)
            val stats = RescueFiles.applySettingRows(rows, plain, encrypted, strictValues = true) { key, value ->
                // Validate every row, including values that a later duplicate would supersede.
                SettingsPreferencesBridge.stageStorageRow(context, target, PendingSettingsEdits(), key, value)
                storage[key] = value
            }
            if (!RescueFiles.hasImportableSettings(rows, stats, hasSnapshots = glass != null || hasToolbarDefaults)) {
                throw RescueFiles.ActionUnavailableException(R.string.recovery_no_importable_settings)
            }
            val github = rows.lastOrNull { it.second == "githubBackupIdentity" && it.first.equals("string", ignoreCase = true) }?.third
            val language = rows.lastOrNull { it.second == languageAppKey && it.first.equals("string", ignoreCase = true) }?.third
            return PreparedSettings(target, plain, encrypted, glass, storage, github, language, SettingsPreferencesBridge.replacesCookie(rows))
        }

        /** Throws if the settings stream at [uri] cannot be opened. */
        suspend fun importFile( context: Context, uri: Uri, profile: String ) {
            val inStream = context.contentResolver
                .openInputStream( uri )
                ?: error("Failed to open input stream for $uri")
            inStream.use { onImport( context, it, profile ) }
        }

        /** Immediate imports target the active profile and signal completion through [onImportComplete]. */
        @Composable
        operator fun invoke(
            context: Context,
            onImportComplete: (() -> Unit)? = null,
            onFilePicked: ((Uri) -> Unit)? = null,
            onCancelled: () -> Unit = {}
        ): ImportSettings {
            val coroutineScope = rememberCoroutineScope()
            return ImportSettings(
                rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri ->
                    Timber.tag("ImportSettings").d("File picker callback received, uri: $uri")
                    if (uri == null) {
                        onCancelled()
                        return@rememberLauncherForActivityResult
                    }

                    // Deferred mode: the caller keeps the URI and runs the import later,
                    // into the profile picked in the target dialog.
                    onFilePicked?.let { deferred ->
                        deferred(uri)
                        return@rememberLauncherForActivityResult
                    }

                    coroutineScope.launch(NzikDispatchers.DATA) {
                        runCatching {
                            importFile( context, uri, getActiveProfile(context) )

                            withContext(NzikDispatchers.UI) {
                                if (onImportComplete != null) {
                                    onImportComplete()
                                } else {
                                    RestartAppDialog.showDialog()
                                }
                            }
                        }.onFailure { e ->
                            Timber.tag("ImportSettings").e(e, "Import failed")
                            withContext(NzikDispatchers.UI) {
                                Toaster.e(R.string.backup_import_failed)
                            }
                        }
                    }
                }
            )
        }
    }

    override val supportedMimes: Array<String> = arrayOf(
        "text/csv",
        "text/comma-separated-values",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    )
}

/** Validated CSV changes that have not opened or mutated the destination stores. */
internal class PreparedSettings(
    private val target: ProfileStorageIdentity,
    private val plain: PendingSettingsEdits,
    private val encrypted: PendingSettingsEdits,
    private val glass: List<Pair<String, Any>>?,
    private val storage: Map<String, String>,
    private val github: String?,
    private val language: String?,
    private val replacesCookie: Boolean,
) {
    fun install(
        context: Context,
        onStart: (Int) -> Unit = {},
        onInstalled: (Int) -> Unit = {},
    ): Unit = DatabaseRestoreJournal.withProfileStorageMutation(context) {
        val profile = target.id
        check(profileStorageIdentity(context, profile) == target) { "The profile changed during settings import" }
        val plainEditor = plainProfilePrefs(context, profile).edit().also(plain::stageInto)
        storage.forEach { (key, value) ->
            SettingsPreferencesBridge.stageStorageRow(context, target, plainEditor, key, value)
        }
        fun commit(label: Int, write: () -> Unit) {
            onStart(label)
            write()
            onInstalled(label)
        }
        if (plain.hasChanges || storage.isNotEmpty()) {
            commit(R.string.settings_title) { check(plainEditor.commit()) { "Could not save settings" } }
        }
        if (encrypted.hasChanges) {
            commit(R.string.backup_restore_credentials) {
                val editor = profileSecurePrefs(context, profile).edit().also(encrypted::stageInto)
                SettingsPreferencesBridge.commitCredentials(editor, plainProfilePrefs(context, profile), replacesCookie)
            }
        }
        glass?.let {
            commit(R.string.backup_restore_glass_settings) {
                check(SettingsPreferencesBridge.glassEditor(context, profile, it).commit()) { "Could not save Glass settings" }
            }
        }
        github?.let {
            commit(R.string.backup_restore_github_identity) { GitHubAccount.restoreIdentity(context, it, profile) }
        }
        if (language != null && profile == getActiveProfile(context) && Database.isClosed) {
            Languages.entries.firstOrNull { it.name == language }?.let { context.deferImportedAppLanguage(profile, it) }
        }
    }
}

/** Records parsed edits without initializing the profile's preferences or Android Keystore. */
internal class PendingSettingsEdits : SharedPreferences.Editor {
    private val edits = mutableListOf<SharedPreferences.Editor.() -> Unit>()
    val hasChanges get() = edits.isNotEmpty()

    fun stageInto(editor: SharedPreferences.Editor) = edits.forEach { editor.it() }

    private fun record(edit: SharedPreferences.Editor.() -> Unit): PendingSettingsEdits = apply { edits.add(edit) }

    override fun putString(key: String, value: String?) = record { putString(key, value) }
    override fun putStringSet(key: String, values: MutableSet<String>?) = record { putStringSet(key, values) }
    override fun putInt(key: String, value: Int) = record { putInt(key, value) }
    override fun putLong(key: String, value: Long) = record { putLong(key, value) }
    override fun putFloat(key: String, value: Float) = record { putFloat(key, value) }
    override fun putBoolean(key: String, value: Boolean) = record { putBoolean(key, value) }
    override fun remove(key: String) = record { remove(key) }
    override fun clear() = record { clear() }
    override fun commit(): Boolean = error("Commit requires a destination editor")
    override fun apply(): Unit = error("Apply requires a destination editor")
}
