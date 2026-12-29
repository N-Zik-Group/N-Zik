package app.n_zik.android.feature.profiles.screen

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.system.exitProcess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.shortcuts.registerAppShortcuts
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.notifications.ensureProfileChannels
import app.n_zik.android.core.notifications.renameProfileChannels
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.data.backup.archive.ProfileStateArchive
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.ProfileNameChange
import app.n_zik.android.data.profiles.ProfileRegistry
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.FaceAvatar
import app.n_zik.android.data.profiles.preferences.ProfileFace
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.loadProfileFace
import app.n_zik.android.data.profiles.preferences.notifyProfileFaceChanged
import app.n_zik.android.data.profiles.preferences.profileDataSizes
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.profileLastUsed
import app.n_zik.android.data.profiles.preferences.profilePrefsFile
import app.n_zik.android.data.profiles.preferences.profileSharedItems
import app.n_zik.android.data.profiles.preferences.readProfileEntriesOrThrow
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName
import app.n_zik.android.data.profiles.runtime.executeRegisteredProfileSwitch
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageGeneration
import app.n_zik.android.design.toast.Toaster

/** Serializes profile actions against the last successful read of the profile registry. */
internal class ProfilePageActions(private val app: Context) {
    var page by mutableStateOf<ProfilePageState?>(null)
        private set
    var readFailed by mutableStateOf(false)
        private set
    var refresh by mutableStateOf(0)
        private set
    private var loadedVersion by mutableStateOf(-1)
    var rowActionInProgress by mutableStateOf(false)
        private set
    var showErrorPopup by mutableStateOf(false)

    fun invalidate() {
        refresh++
    }

    suspend fun load(context: Context, defaultName: String) {
        val version = refresh
        readFailed = false
        try {
            page = withContext(NzikDispatchers.DATA) {
                readPage(context, defaultName)
            }
            loadedVersion = version
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ProfilesScreen").w(error, "Could not read profile cards")
            readFailed = true
        }
    }

    private suspend fun readPage(context: Context, defaultName: String): ProfilePageState {
        val owners = DatabaseRestoreJournal.withProfileStorageMutation(app) {
            val ids = app.readProfileEntriesOrThrow().map { it.first }
            (listOf(DEFAULT_PROFILE_ID) + ids).map { id ->
                ProfileStorageIdentity(id, profileStorageGeneration(app, id))
            }
        }
        return ProfilePageState(
            activeId = getActiveProfile(context),
            hasState = ProfileStateArchive.hasState(context),
            rows = owners.map { owner ->
                val id = owner.id
                val displayName = resolveProfileDisplayName(
                    id,
                    context.profileDisplayName(id),
                    defaultName
                )
                val sizes = profileDataSizes(context, id)
                ProfileRow(
                    owner = owner,
                    displayName = displayName,
                    face = runCatching { loadProfileFace(context, id, defaultName) }
                        .getOrElse { ProfileFace(displayName, FaceAvatar.Initials(displayName)) },
                    lastUsed = context.profileLastUsed(id),
                    // Missing files render "No data".
                    dbSizeBytes = runCatching {
                        context.getDatabasePath(Database.fileNameForProfile(id)).length().takeIf { it > 0L }
                    }.getOrNull(),
                    settingsSizeBytes = runCatching { profilePrefsFile(context, id).length().takeIf { it > 0L } }.getOrNull(),
                    imagesSizeBytes = sizes.imagesBytes,
                    songCacheSizeBytes = sizes.songCacheBytes,
                    downloadsSizeBytes = sizes.downloadsBytes,
                    sharedItems = context.profileSharedItems(id),
                )
            },
        )
    }

    fun canUseProfileRows() = loadedVersion == refresh && !readFailed && !rowActionInProgress

    fun changeProfileName(operation: suspend () -> ProfileNameChange, created: Boolean = false, onSaved: () -> Unit) {
        if (!canUseProfileRows()) return
        rowActionInProgress = true
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            try {
                when (val result = operation()) {
                    is ProfileNameChange.Saved -> {
                        withContext(NzikDispatchers.DATA) {
                            registerAppShortcuts(app)
                            runCatching {
                                if (created) ensureProfileChannels(app, result.id)
                                else renameProfileChannels(app, result.id)
                            }.onFailure { Timber.tag("ProfilesScreen").w(it, "Could not update profile channels") }
                        }
                        if (!created) notifyProfileFaceChanged()
                        refresh++
                        onSaved()
                    }
                    ProfileNameChange.InvalidName -> showErrorPopup = true
                    ProfileNameChange.Unchanged -> onSaved()
                    ProfileNameChange.MissingProfile -> {
                        refresh++
                        Toaster.e(R.string.profile_save_failed)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ProfilesScreen").w(error, "Could not save profile name")
                Toaster.e(R.string.profile_save_failed)
            } finally {
                rowActionInProgress = false
            }
        }
    }

    fun delete(profile: ProfileRow) {
        if (!canUseProfileRows()) return
        rowActionInProgress = true
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            try {
                if (ProfileRegistry.delete(app, profile.owner)) {
                    withContext(NzikDispatchers.DATA) { registerAppShortcuts(app) }
                } else {
                    Toaster.e(R.string.profile_delete_failed)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (unavailable: RescueFiles.ActionUnavailableException) {
                Toaster.e(unavailable.messageRes)
            } catch (error: Exception) {
                Timber.tag("ProfilesScreen").w(error, "Could not delete profile")
                Toaster.e(R.string.profile_delete_failed)
            } finally {
                refresh++
                rowActionInProgress = false
            }
        }
    }

    fun switchTo(context: Context, target: ProfileStorageIdentity?) {
        if (!canUseProfileRows() || target == null) return
        rowActionInProgress = true
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            val switched = try {
                executeRegisteredProfileSwitch(target, app)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ProfilesScreen").w(error, "Could not switch profiles")
                // A failure after persisting the selection still requires a restart.
                getActiveProfile(app) == target.id
            }
            withContext(NzikDispatchers.UI) {
                if (switched) {
                    (context as? Activity)?.finishAffinity()
                    exitProcess(0)
                }
                refresh++
                rowActionInProgress = false
                Toaster.i(R.string.common_load_failed)
            }
        }
    }
}
