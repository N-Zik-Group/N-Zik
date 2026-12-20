package app.n_zik.android.components.import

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
import app.n_zik.android.components.dialog.common.RestartAppDialog
import app.n_zik.android.components.import.ImportFromFile
import app.n_zik.android.components.settings.accounts.GitHubAccount
import app.n_zik.android.components.ui.screens.profiles.plainProfilePrefs
import app.n_zik.android.components.ui.screens.profiles.profileSecurePrefs
import app.n_zik.android.core.backup.DatabaseRestoreJournal
import app.n_zik.android.core.backup.SettingsPreferencesBridge
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.profileStorageIdentity
import app.n_zik.android.core.rescue.RescueFiles
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.Languages
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.deferImportedAppLanguage
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.languageAppKey

class ImportSettings private constructor(
    launcher: ManagedActivityResultLauncher<Array<String>, Uri?>
): ImportFromFile(launcher) {

    companion object {

        /**
         * Imports a settings CSV into [profile]'s prefs: every row is routed to the
         * plain or the encrypted editor of that profile (the base profile keeps the
         * un-suffixed files). [profile] defaults to the active one for the callers
         * that import straight into the running app (migration, immediate imports).
         */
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

        /**
         * Opens the settings file at [uri] and imports it into [profile]'s prefs.
         * Throws when the source stream cannot be opened.
         */
        suspend fun importFile( context: Context, uri: Uri, profile: String ) {
            val inStream = context.contentResolver
                .openInputStream( uri )
                ?: error("Failed to open input stream for $uri")
            inStream.use { onImport( context, it, profile ) }
        }

        /**
         * @param onImportComplete immediate mode: the import runs straight into the
         *   active profile and this callback closes the flow (null = restart prompt)
         * @param onFilePicked deferred mode: the picked URI is only reported back —
         *   the import runs later, into the profile chosen in the target dialog
         */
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
