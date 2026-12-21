package app.n_zik.android.core.rescue.recovery

import java.io.File
import java.io.IOException

import android.content.Context
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.core.coil.cache.ProfileArtworkCache
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.core.notifications.deleteProfileChannels
import app.n_zik.android.core.rescue.files.RescueDatabaseFiles
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.core.rescue.files.deleteRescueDirectory
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.profiles.preferences.clearProfileFaceEntries
import app.n_zik.android.data.profiles.preferences.clearProfileShareFlags
import app.n_zik.android.data.profiles.preferences.currentProfileEntries
import app.n_zik.android.data.profiles.preferences.evictProfileSecurePrefs
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.isProfileIdSafe
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.profiles.preferences.readProfileIds
import app.n_zik.android.data.profiles.preferences.writeProfileEntries
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.invalidateProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.isProcessStorageProfile
import app.n_zik.android.data.profiles.storage.profileIndexDbFile
import app.n_zik.android.data.profiles.storage.profileStorageGeneration
import app.n_zik.android.data.profiles.storage.resolveProfileDataDirNames
import app.n_zik.android.data.settings.clearEncryptedPreferencesCache
import app.n_zik.android.design.glass.profile.GlassProfilePreferences
import app.n_zik.android.feature.library.songs.dialog.lyrics.LyricsEditorDrafts

internal object RescueProfileOperations {
    private const val TAG = "RescueFiles"

    fun deleteRegisteredProfile(context: Context, id: String, allowSelected: Boolean): Boolean =
        DatabaseRestoreJournal.withProfileStorageMutation(context) {
            if (id == DEFAULT_PROFILE_ID || id !in context.readProfileIds() ||
                (!allowSelected && isProcessStorageProfile(context, id))
            ) return@withProfileStorageMutation false
            if (ProfileResetSnapshot.hasPendingOperation(context.filesDir.resolve("${RescueFiles.RESCUE_BACKUPS_DIR}/profiles"))) {
                throw RescueFiles.ActionUnavailableException(R.string.recovery_finish_pending_profile_operation)
            }
            val directory = profileDeletionDirectory(context)
            check(directory.canonicalFile == directory && (directory.isDirectory || directory.mkdirs()))
            val marker = directory.resolve(id)
            check(marker.isFile || marker.createNewFile()) { "Could not record the profile deletion" }
            finishProfileDeletion(context, marker)
            true
        }

    /** Called under the storage lock before opening or registering profiles. */
    fun resumeProfileDeletions(context: Context, beforeStorageBound: Boolean) {
        val directory = profileDeletionDirectory(context)
        if (!directory.exists()) return
        check(directory.canonicalFile == directory && directory.isDirectory)
        checkNotNull(directory.listFiles()).sortedBy { it.name }.forEach { marker ->
            check(beforeStorageBound || !isProcessStorageProfile(context, marker.name)) {
                "Cannot finish deleting the bound profile"
            }
            finishProfileDeletion(context, marker)
        }
    }

    private fun profileDeletionDirectory(context: Context): File =
        context.filesDir.canonicalFile.resolve("profile-deletions")

    private fun finishProfileDeletion(context: Context, marker: File) {
        val id = marker.name
        check(id != DEFAULT_PROFILE_ID && id.isNotBlank() && isProfileIdSafe(id))
        check(marker.canonicalFile == marker && marker.isFile)
        if (id == getActiveProfile(context)) {
            check(context.profilePreferences.edit().putString(activeProfileKey, DEFAULT_PROFILE_ID).commit()) {
                "Could not detach the profile selected for deletion"
            }
        }
        val paths = profileDeletionPaths(context, id)
        paths.forEach(ProfileResetSnapshot::validateTree)
        deleteProfileSettingsFiles(context, id)
        paths.forEach(ProfileResetSnapshot::deleteVerifiedTree)
        context.clearProfileShareFlags(id)
        context.clearProfileFaceEntries(id)
        if (id in context.readProfileIds()) {
            invalidateProfileStorageIdentity(context, id)
            check(context.writeProfileEntries(context.currentProfileEntries().filterNot { it.first == id })) {
                "Could not update $PROFILE_NAMES_FILE_NAME"
            }
        }
        runCatching { deleteProfileChannels(context, id) }
            .onFailure { Timber.tag(TAG).w(it, "Could not purge profile notification channels") }
        check(marker.delete()) { "Could not complete the profile deletion" }
    }

    fun requireUnoccupiedProfileId(context: Context, id: String) {
        check(profileDeletionPaths(context, id).all { !it.exists() && it.canonicalFile == it }) {
            "The imported profile ID already owns unregistered data"
        }
    }

    private fun profileDeletionPaths(context: Context, id: String): List<File> =
        RescueProfileResetFiles.profileResetPaths(context, id).values.toList() + profileRegenerableCachePaths(context, id)

    private fun profileRegenerableCachePaths(context: Context, id: String): List<File> {
        val owner = ProfileStorageIdentity(id, profileStorageGeneration(context, id))
        val preferences = File(context.applicationInfo.dataDir, RescueFiles.SHARED_PREFS_DIR).canonicalFile
        return NetworkClientFactory.profileCacheRoots(context).map { root ->
            NetworkClientFactory.profileCacheDirectory(root, id)
        } + ProfileArtworkCache.profileMetadataFiles(owner).map(preferences::resolve)
    }

    fun resetProfiles(context: Context, ids: List<String>): Int {
        val toReset = ids.distinct()
        if (toReset.isNotEmpty()) {
            toReset.forEach { id ->
                check(id == DEFAULT_PROFILE_ID || id in context.readProfileIds()) { "Profile no longer exists" }
                check(GlassProfilePreferences.preferences(context, id).edit().commit()) { "Could not flush Glass settings" }
                val paths = RescueProfileResetFiles.profileResetPaths(context, id)
                val caches = profileRegenerableCachePaths(context, id)
                caches.forEach(ProfileResetSnapshot::validateTree)
                ProfileResetSnapshot(RescueProfileResetFiles.profileBackupDir(context, id)).reset(
                    paths,
                    { RescueProfileResetFiles.faceEntries(context, id) },
                ) {
                    // Keep regenerable data out of the backup and retry its purge while the reset is pending.
                    caches.forEach(ProfileResetSnapshot::deleteVerifiedTree)
                    deleteProfileSettingsFiles(context, id)
                    if (id != DEFAULT_PROFILE_ID) {
                        context.clearProfileShareFlags(id)
                    }
                    context.clearProfileFaceEntries(id)
                    check(context.writeProfileEntries(context.currentProfileEntries())) {
                        "Could not update the profile registry after reset"
                    }
                }
            }
        }
        Timber.tag(TAG).i("Reset %d profile(s) to factory state", toReset.size)
        return toReset.size
    }

    /** True when [profileId] carries a backup from a previous reset. */
    fun hasProfileBackup(context: Context, profileId: String): Boolean =
        RescueProfileResetFiles.hasProfileBackup(context, profileId)

    /** Lists registered profiles with a reset backup. */
    fun profileBackupIds(context: Context): Set<String> =
        (context.readProfileIds() + DEFAULT_PROFILE_ID).filterTo(mutableSetOf()) {
            hasProfileBackup(context, it)
        }

    fun restoreProfiles(context: Context, ids: List<String>, beforeRestore: () -> Unit): Int {
        val toRestore = ids.distinct()
            .filter { hasProfileBackup(context, it) }
        if (toRestore.isNotEmpty()) {
            beforeRestore()
            toRestore.forEach { id -> RescueProfileResetFiles.restoreProfileData(context, id) }
            // The restored display names are back in the store: mirror them again
            // in the names file.
            if (!context.writeProfileEntries(context.currentProfileEntries())) {
                throw IOException("Could not update $PROFILE_NAMES_FILE_NAME")
            }
        }
        Timber.tag(TAG).i("Restored %d profile(s) from their reset backups", toRestore.size)
        return toRestore.size
    }

    private fun deleteProfileSettingsFiles(context: Context, profileId: String) {
        try {
            GlassProfilePreferences.delete(context, profileId)
            val suffix = if (profileId == DEFAULT_PROFILE_ID) "" else "_$profileId"
            listOf(
                "preferences$suffix",
                "secure_preferences$suffix",
                "github_account_profile_$profileId",
                LyricsEditorDrafts.preferencesName(profileId),
            ).forEach { name ->
                if (!context.deleteSharedPreferences(name)) {
                    Timber.tag(TAG).w("Could not delete %s.xml (it may be missing)", name)
                }
            }
        } finally {
            evictProfileSecurePrefs(profileId)
            clearEncryptedPreferencesCache()
        }
    }

    /** Removes only the profile's own data, including stale data from before a sharing change. */
    fun deleteProfileDataFiles(context: Context, profileId: String): Int {
        if (profileId == DEFAULT_PROFILE_ID) return 0
        val own = resolveProfileDataDirNames(profileId, emptySet())
        var deletedCount = 0
        // A location change may have left owned files in either root.
        listOf(own.downloadsDir, own.mediaCacheDir, own.imageCacheDir).forEach { name ->
            deletedCount += deleteRescueDirectory(File(context.cacheDir, name))
            deletedCount += deleteRescueDirectory(File(context.filesDir, name))
        }
        deletedCount += deleteRescueDirectory(File(context.filesDir, own.coversDir))
        deletedCount += deleteRescueDirectory(File(context.filesDir, own.waveformsDir))
        // The suffixed index can remain after a profile switches both caches to shared storage.
        deletedCount += RescueDatabaseFiles.deleteWithSideFiles(profileIndexDbFile(context, profileId))
        return deletedCount
    }
}
