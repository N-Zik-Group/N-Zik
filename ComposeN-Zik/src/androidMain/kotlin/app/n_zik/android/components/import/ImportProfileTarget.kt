package app.n_zik.android.components.import

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.components.settings.appearance.preview.archive.ThemeCollectionImport
import app.n_zik.android.components.settings.appearance.preview.archive.prepareSelectedThemeCollection
import app.n_zik.android.core.backup.DatabaseBackup
import app.n_zik.android.core.backup.DatabaseRestoreJournal
import app.n_zik.android.core.backup.archive.ProfileStateArchive
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.notifications.ensureProfileChannels
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.profileStorageGeneration
import app.n_zik.android.core.profiles.profileStorageIdentity
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.core.profiles.DEFAULT_PROFILE_ID
import app.n_zik.android.core.profiles.archiveProfileEntries
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.profiles.getActiveProfile
import app.n_zik.android.core.profiles.profileDisplayName
import app.n_zik.android.core.profiles.readProfileIds
import app.n_zik.android.core.profiles.resolveProfileDisplayName
import app.n_zik.android.core.profiles.writeProfileEntriesOrThrow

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
                        if (state != null || (hasProfileContent && existing == null)) {
                            part = profilesLabel
                            ProfileStateArchive.preflight(context, state, target.takeIf { hasProfileContent && existing == null })
                        }
                        writing = true
                        if (!hasProfileContent) return@withProfileStorageMutation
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
}

// Expiry belongs to the persisted cookie and changes only after credential publication.
internal fun resetLoginStateAfterDatabaseImport() {
    MainApplication.cookieStatus = MainApplication.CookieStatus.NOT_LOGGED_IN
}
