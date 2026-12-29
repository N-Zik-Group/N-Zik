package app.n_zik.android.feature.backup.importing.components

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.feature.settings.components.appearance.preview.archive.ThemeCollectionImport
import app.n_zik.android.components.settings.appearance.preview.archive.PreparedThemeCollection
import app.n_zik.android.components.settings.appearance.preview.archive.prepareSelectedThemeCollection
import app.n_zik.android.data.backup.database.DatabaseBackup
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.backup.archive.ProfileStateArchive
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.notifications.ensureProfileChannels
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageGeneration
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.archiveProfileEntries
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.readProfileIds
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName
import app.n_zik.android.data.profiles.preferences.writeProfileEntriesOrThrow

/** A local or imported destination identified by stable profile ID. */
data class ProfileTargetOption(
    val id: String,
    val displayName: String,
    val isActive: Boolean,
    val fromFileTag: Boolean,
)

/** Lists local profiles first and appends previously unknown destinations. */
fun buildProfileTargetOptions(
    context: Context,
    importedProfiles: List<Pair<String, String>>,
    defaultName: String
): List<ProfileTargetOption> {
    val localIds = (listOf(DEFAULT_PROFILE_ID) + context.readProfileIds()).distinct()
    val known = localIds.toMutableSet()
    // A raw file tag does not rename the base profile.
    val baseNameFromFile = importedProfiles
        .firstOrNull { it.first == DEFAULT_PROFILE_ID }
        ?.second
        ?.trim()
        ?.takeIf { it.isNotEmpty() && it != DEFAULT_PROFILE_ID }
    val options = localIds.mapTo(mutableListOf<ProfileTargetOption>()) { id ->
        ProfileTargetOption(
            id = id,
            displayName = if (id == DEFAULT_PROFILE_ID)
                baseNameFromFile ?: resolveProfileDisplayName(id, context.profileDisplayName(id), defaultName)
            else
                resolveProfileDisplayName(id, context.profileDisplayName(id), defaultName),
            isActive = id == getActiveProfile(context),
            fromFileTag = false,
        )
    }
    importedProfiles.forEach { (id, name) ->
        // `known.add` is true only for a profile not seen before (neither local nor
        // already offered), so duplicates are dropped and local rows are never shadowed.
        if (known.add(id)) {
            options += ProfileTargetOption(
                id = id,
                displayName = if (name.isNotBlank()) name else id,
                isActive = false,
                fromFileTag = true,
            )
        }
    }
    return options
}

/** Validates the selected inputs before publishing them in order. */
object ImportChainRunner {
    internal data class Operation(val id: String, val succeeded: Boolean? = null)

    private val mutableOperation = MutableStateFlow<Operation?>(null)
    internal val operation = mutableOperation.asStateFlow()

    internal fun start(
        context: Context,
        target: String,
        databaseUri: Uri?,
        settingsUri: Uri?,
        stateUri: Uri?,
        operationId: String,
        themes: ThemeCollectionImport? = null,
    ) {
        val running = Operation(operationId)
        val previous = mutableOperation.value
        if ((previous != null && previous.succeeded == null) || !mutableOperation.compareAndSet(previous, running)) {
            Toaster.i(R.string.backup_import_already_running)
            return
        }
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            var succeeded = false
            try {
                runChain(context.applicationContext, target, databaseUri, settingsUri, stateUri, { succeeded = true }, themes)
            } finally {
                mutableOperation.compareAndSet(running, running.copy(succeeded = succeeded))
            }
        }
    }

    internal suspend fun runChain(
        context: Context,
        target: String,
        databaseUri: Uri?,
        settingsUri: Uri?,
        stateUri: Uri?,
        onCompleted: () -> Unit,
        themes: ThemeCollectionImport? = null,
    ) {
        ImportSession(context, target).run(databaseUri, settingsUri, stateUri, onCompleted, themes)
    }
}

private class ImportSession(private val context: Context, private val target: String) {
    private val applied = linkedSetOf<Int>()
    private var part = R.string.profile_title
    private var writing = false
    private var plainSettingsStarted = false
    private val databaseLabel = R.string.backup_target_database_label
    private val settingsLabel = R.string.settings_title
    private val profilesLabel = R.string.backup_restore_profile_state
    private val themesLabel = R.string.backup_restore_themes

    suspend fun run(
        databaseUri: Uri?,
        settingsUri: Uri?,
        stateUri: Uri?,
        onCompleted: () -> Unit,
        themes: ThemeCollectionImport? = null,
    ) {
        val importDb = databaseUri != null
        val importSettingsPart = settingsUri != null
        val isActive = target == getActiveProfile(context)

        var failed = false
        runGuardedImport(
            onFailure = { e ->
                failed = true
                Timber.tag("ImportChain").e(e, "Import chain failed (target: %s, part: %d)", target, part)
                withContext(NzikDispatchers.UI) {
                    Toaster.e(failureMessage(e))
                }
            },
            isDatabaseClosed = { isActive && ((importDb && Database.isClosed) || plainSettingsStarted) },
            showRestartPrompt = { RestartAppDialog.showDialog() }
        ) {
            restore(databaseUri, settingsUri, stateUri, themes)

        }
        if (failed) return

        withContext(NzikDispatchers.UI) {
            finishImport(isActive, importDb, importSettingsPart, onCompleted)
        }
    }

    private suspend fun restore(
        databaseUri: Uri?,
        settingsUri: Uri?,
        stateUri: Uri?,
        themes: ThemeCollectionImport?,
    ) {
        val existing = profileStorageIdentity(context, target)
        val owner = existing ?: ProfileStorageIdentity(target, profileStorageGeneration(context, target))
        val hasProfileContent = databaseUri != null || settingsUri != null || themes != null
        if (hasProfileContent && existing == null) RescueFiles.requireUnoccupiedProfileId(context, target)
        val settings = settingsUri?.let {
            part = settingsLabel
            ImportSettings.prepare(context, it, owner)
        }
        val state = stateUri?.let {
            part = profilesLabel
            RescueFiles.readProfileState(context, it)
        }
        val preparedThemes = themes?.let {
            part = themesLabel
            prepareSelectedThemeCollection(context, target, it)
        }
        preparedThemes.use { themeBackup ->
            val preparedDatabase = databaseUri?.let {
                part = databaseLabel
                DatabaseBackup.prepareRestore(context, it, target)
            }
            preparedDatabase.use { libraryBackup ->
                DatabaseRestoreJournal.withProfileStorageMutation(context) {
                    prepareTarget(state, hasProfileContent, existing, owner)
                }
                libraryBackup?.let {
                    part = databaseLabel
                    ImportDatabase.install(context, target, it, beforeReplace = {
                        check(profileStorageIdentity(context, target) == owner) { "The import target changed" }
                    }, onInstalled = { applied += databaseLabel })
                }
                installSettings(settings)
                if (themeBackup != null) installThemes(themeBackup, owner)
                if (state != null) installProfileState(state, hasProfileContent)
            }
        }
    }

    private fun installSettings(settings: PreparedSettings?) {
        if (settings == null) return
        part = settingsLabel
        settings.install(context, onStart = { label ->
            part = label
            if (label == settingsLabel) plainSettingsStarted = true
        }, onInstalled = { label -> applied += label })
    }

    private suspend fun installThemes(backup: PreparedThemeCollection, owner: ProfileStorageIdentity) {
        part = themesLabel
        val result = DatabaseRestoreJournal.withProfileStorageMutation(context) {
            check(profileStorageIdentity(context, target) == owner) { "The import target changed" }
            backup.install().also { applied += themesLabel }
        }
        withContext(NzikDispatchers.UI) {
            Toaster.s(context.getString(R.string.theme_backup_import_success, result.imported, result.skipped))
        }
    }

    private suspend fun installProfileState(archive: ProfileStateArchive.Archive, hasProfileContent: Boolean) {
        part = profilesLabel
        val restored = ProfileStateArchive.apply(context, archive, onInstalled = { applied += profilesLabel })
        if (!hasProfileContent) withContext(NzikDispatchers.UI) {
            notifyProfileStateImportComplete(context, restored)
        }
    }

    private fun failureMessage(e: Throwable): String {
        val name = context.getString(part)
        return when {
            applied.isNotEmpty() -> context.getString(
                R.string.backup_restore_partial_failure, name,
                applied.joinToString { context.getString(it) },
            )
            !writing && e is RescueFiles.ActionUnavailableException -> context.getString(e.messageRes)
            !writing -> context.getString(R.string.backup_restore_invalid_part, name)
            else -> context.getString(R.string.backup_restore_write_failure, name)
        }
    }

    private fun prepareTarget(
        state: ProfileStateArchive.Archive?,
        hasProfileContent: Boolean,
        existing: ProfileStorageIdentity?,
        owner: ProfileStorageIdentity,
    ) {
        if (state != null || (hasProfileContent && existing == null)) {
            part = profilesLabel
            ProfileStateArchive.preflight(context, state, target.takeIf { hasProfileContent && existing == null })
        }
        writing = true
        if (!hasProfileContent) return
        part = R.string.profile_title
        check(profileStorageIdentity(context, target) == existing &&
            profileStorageGeneration(context, target) == owner.generation) {
            "The import target changed during validation"
        }
        if (existing == null) {
            RescueFiles.requireUnoccupiedProfileId(context, target)
            context.writeProfileEntriesOrThrow(
                context.archiveProfileEntries().toList() + (target to context.profileDisplayName(target).orEmpty())
            )
            applied += part
            ensureProfileChannels(context, target)
        }
    }

    private fun finishImport(isActive: Boolean, importDb: Boolean, importSettingsPart: Boolean, onCompleted: () -> Unit) {
        if (importDb && isActive) {
            resetLoginStateAfterDatabaseImport()
        }
        onCompleted()
        if (importDb || importSettingsPart) {
            if (isActive) {
                RestartAppDialog.showDialog()
            } else {
                val name = resolveProfileDisplayName(
                    target,
                    context.profileDisplayName(target),
                    context.getString(R.string.profile_base_name)
                )
                Toaster.i(context.getString(R.string.backup_import_completed_profile, name))
            }
        }
    }
}

// Expiry belongs to the persisted cookie and changes only after credential publication.
internal fun resetLoginStateAfterDatabaseImport() {
    MainApplication.cookieStatus = MainApplication.CookieStatus.NOT_LOGGED_IN
}
