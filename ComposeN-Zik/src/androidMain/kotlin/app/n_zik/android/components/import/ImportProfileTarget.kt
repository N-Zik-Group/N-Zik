package app.n_zik.android.components.import

import app.n_zik.android.core.notifications.ensureProfileChannels

import android.content.Context
import android.net.Uri
import app.n_zik.android.utils.DEFAULT_PROFILE_ID
import app.n_zik.android.utils.currentProfileEntries
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.profileDisplayName
import app.n_zik.android.utils.readProfileIds
import app.n_zik.android.utils.resolveProfileDisplayName
import app.n_zik.android.utils.writeProfileEntriesOrThrow
import app.n_zik.android.utils.ytCookieExpiredKey
import app.n_zik.android.MainApplication
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.RestartAppDialog
import app.n_zik.android.core.backup.DatabaseBackup
import app.n_zik.android.core.backup.DatabaseRestoreJournal
import app.n_zik.android.core.backup.ProfileStateArchive
import app.n_zik.android.core.database.Database
import app.n_zik.android.components.settings.appearance.preview.ThemeCollectionImport
import app.n_zik.android.components.settings.appearance.preview.prepareSelectedThemeCollection
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.profileStorageGeneration
import app.n_zik.android.core.profiles.profileStorageIdentity
import app.n_zik.android.core.rescue.RescueFiles
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/** One row of the "import into which profile?" dialog: the stable [id], the name to show, whether it is the active profile, and whether it only exists in the picked file(s) — a profile carried by the import with no local profile yet. */
data class ProfileTargetOption(
    val id: String,
    val displayName: String,
    val isActive: Boolean,
    val fromFileTag: Boolean,
)

/**
 * Builds the import target list: every local profile (the base one first), plus every
 * profile carried by the picked file(s) that does not exist locally yet (offered as its
 * own row so the bundle can be imported as-is). [importedProfiles] is the `(id, display
 * name)` list read from the files being imported — the single database/settings tag for a
 * single/both import, or the full profile list of the state file for an all import — each
 * id already validated or absent ([RescueFiles.backupProfileTagOf] /
 * [app.n_zik.android.core.backup.ProfileStateArchive.readArchive]).
 */
fun buildProfileTargetOptions(
    context: Context,
    importedProfiles: List<Pair<String, String>>,
    defaultName: String
): List<ProfileTargetOption> {
    val localIds = (listOf(DEFAULT_PROFILE_ID) + context.readProfileIds()).distinct()
    val known = localIds.toMutableSet()
    // The base is always local, so it never gets its own "from the file" row — but when
    // the file explicitly carries the base's renamed name, the base row adopts it (that
//
    // is exactly what the base will be named after the import). The raw tag pair of a
    // single/both import (`id` offered as its own name) is excluded.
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

/**
 * "Import into which profile?" — rendered as a proper NZik dialog
 * ([app.n_zik.android.components.dialog.backup.ImportTargetProfileDialog]): a radio
 * list of the local profiles (the active one marked) plus the file-tag row when it is
 * unknown. The import button stays disabled until a profile is picked, so an import
 * can never run without an explicit target.
 */

/**
 * Runs the deferred import into the profile selected by the user.
 * into the profile chosen in [app.n_zik.android.components.dialog.backup.ImportTargetProfileDialog].
 *
 * All selected inputs are validated before applying any part. Writes stop on a failure
 * and the caller can retry the remaining parts. The active profile requests a restart
 * after a database replacement or settings publication.
 */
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

    /** The chain body, exposed as a suspend function so its control flow is testable — [start] only moves it off the UI thread. */
    internal suspend fun runChain(
        context: Context,
        target: String,
        databaseUri: Uri?,
        settingsUri: Uri?,
        stateUri: Uri?,
        onCompleted: () -> Unit,
        themes: ThemeCollectionImport? = null,
    ) {
        val importDb = databaseUri != null
        val importSettingsPart = settingsUri != null
        val isActive = target == getActiveProfile(context)

        val applied = linkedSetOf<Int>()
        var part = R.string.profile_title
        var writing = false
        var plainSettingsStarted = false
        val databaseLabel = R.string.backup_target_database_label
        val settingsLabel = R.string.settings_title
        val profilesLabel = R.string.backup_restore_profile_state
        val themesLabel = R.string.backup_restore_themes
        var failed = false
        runGuardedImport(
            onFailure = { e ->
                failed = true
                Timber.tag("ImportChain").e(e, "Import chain failed (target: %s, part: %d)", target, part)
                withContext(NzikDispatchers.UI) {
                    val name = context.getString(part)
                    val message = when {
                        applied.isNotEmpty() -> context.getString(
                            R.string.backup_restore_partial_failure, name,
                            applied.joinToString { context.getString(it) },
                        )
                        !writing && e is RescueFiles.ActionUnavailableException -> context.getString(e.messageRes)
                        !writing -> context.getString(R.string.backup_restore_invalid_part, name)
                        else -> context.getString(R.string.backup_restore_write_failure, name)
                    }
                    Toaster.e(message)
                }
            },
            isDatabaseClosed = { isActive && ((importDb && Database.isClosed) || plainSettingsStarted) },
            showRestartPrompt = { RestartAppDialog.showDialog() }
        ) {
            val existing = profileStorageIdentity(context, target)
            val owner = existing ?: ProfileStorageIdentity(target, profileStorageGeneration(context, target))
            val hasProfileContent = importDb || importSettingsPart || themes != null
            if (hasProfileContent && existing == null) RescueFiles.requireUnoccupiedProfileId(context, target)
            val settings = settingsUri?.let {
                part = settingsLabel
                ImportSettings.prepare(context, it, owner)
            }
            val state = stateUri?.let {
                part = profilesLabel
                RescueFiles.readProfileState(context, it).also { archive ->
                    ProfileStateArchive.validate(archive)
                    val currentIds = context.readProfileIds().toSet()
                    archive.entries.map { it.first }.filterNot(currentIds::contains).forEach { id ->
                        RescueFiles.requireUnoccupiedProfileId(context, id)
                    }
                }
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
                    writing = true
                    if (hasProfileContent) DatabaseRestoreJournal.withProfileStorageMutation(context) {
                        part = R.string.profile_title
                        check(profileStorageIdentity(context, target) == existing &&
                            profileStorageGeneration(context, target) == owner.generation) {
                            "The import target changed during validation"
                        }
                        if (existing == null) {
                            RescueFiles.requireUnoccupiedProfileId(context, target)
                            context.writeProfileEntriesOrThrow(
                                context.currentProfileEntries() + (target to context.profileDisplayName(target).orEmpty())
                            )
                            applied += part
                            ensureProfileChannels(context, target)
                        }
                    }
                    libraryBackup?.let {
                        part = databaseLabel
                        ImportDatabase.install(context, target, it, beforeReplace = {
                            check(profileStorageIdentity(context, target) == owner) { "The import target changed" }
                        }, onInstalled = { applied += databaseLabel })
                    }
                    settings?.let {
                        part = settingsLabel
                        it.install(context, onStart = { label ->
                            part = label
                            if (label == settingsLabel) plainSettingsStarted = true
                        }, onInstalled = { label -> applied += label })
                    }
                    themeBackup?.let {
                        part = themesLabel
                        val result = DatabaseRestoreJournal.withProfileStorageMutation(context) {
                            check(profileStorageIdentity(context, target) == owner) { "The import target changed" }
                            it.install().also { applied += themesLabel }
                        }
                        withContext(NzikDispatchers.UI) {
                            Toaster.s(context.getString(R.string.theme_backup_import_success, result.imported, result.skipped))
                        }
                    }
                    state?.let {
                        part = profilesLabel
                        val restored = ProfileStateArchive.apply(context, it, onInstalled = { applied += profilesLabel })
                        if (!hasProfileContent) withContext(NzikDispatchers.UI) {
                            notifyProfileStateImportComplete(context, restored)
                        }
                    }
                }
            }
        }
        if (failed) return

        withContext(NzikDispatchers.UI) {
            if (importDb && isActive) {
                // The active profile's live database was just replaced: reset the login
                // state so the app starts fresh after the restart (the same reset the
//
                // immediate import performs).
                resetLoginStateAfterDatabaseImport(context)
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
}

/** Resets the login state after a live database replacement: the imported database no longer matches the stored session, so the app starts unlogged — and the expired-cookie flag is dropped from the ACTIVE profile's own plain prefs (the per-profile store the flag is written and read in, never the base-only `preferences` file). */
internal fun resetLoginStateAfterDatabaseImport(context: Context) {
    MainApplication.cookieStatus = MainApplication.CookieStatus.NOT_LOGGED_IN
    context.preferences.edit().remove(ytCookieExpiredKey).apply()
}
