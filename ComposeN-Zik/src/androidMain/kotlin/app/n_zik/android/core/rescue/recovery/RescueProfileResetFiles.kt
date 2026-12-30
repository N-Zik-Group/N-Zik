package app.n_zik.android.core.rescue.recovery

import app.n_zik.android.core.rescue.files.RescueDatabaseFiles
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.core.rescue.files.moveRescueFileReplacing

import java.io.File
import android.content.Context
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.glass.profile.GlassProfilePreferences
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.coversDir
import app.n_zik.android.data.profiles.storage.downloadsDir
import app.n_zik.android.data.profiles.storage.privateProfileMediaPaths
import app.n_zik.android.data.profiles.storage.profileIndexDbFile
import app.n_zik.android.data.profiles.preferences.profileSharedItems
import app.n_zik.android.data.profiles.storage.profileStorageGeneration
import app.n_zik.android.data.profiles.storage.waveformsDir
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.clearProfileFaceEntries
import app.n_zik.android.data.profiles.preferences.currentProfileEntries
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.profileLastUsed
import app.n_zik.android.data.profiles.preferences.readProfileIds
import app.n_zik.android.data.profiles.preferences.saveProfileDisplayName
import app.n_zik.android.data.profiles.preferences.saveProfileLastUsed
import app.n_zik.android.data.profiles.preferences.writeProfileEntries
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot

internal object RescueProfileResetFiles {
    /** Database file name for [profileId]. The base profile uses data.db. */
    private fun profileDatabaseName(profileId: String): String =
        "data${if (profileId != DEFAULT_PROFILE_ID) "_$profileId" else ""}.db"

    /** Locates the reset backup for the current profile generation. */
    fun profileBackupDir(context: Context, profileId: String): File {
        val generation = profileStorageGeneration(context, profileId)
        val name = if (generation == "legacy") profileId else "generation-$generation"
        return context.filesDir.canonicalFile.resolve("${RescueFiles.RESCUE_BACKUPS_DIR}/profiles/$name")
    }

    /** True when [profileId] carries a backup from a previous reset. */
    fun hasProfileBackup(context: Context, profileId: String): Boolean =
        (profileId == DEFAULT_PROFILE_ID || profileId in context.readProfileIds()) &&
            profileBackupDir(context, profileId).let {
                it.list()?.isNotEmpty() == true || ProfileResetSnapshot.hasInterruptedRestore(it)
            }

    fun profileResetPaths(context: Context, profileId: String): Map<String, File> = buildMap {
        val database = context.getDatabasePath(profileDatabaseName(profileId))
        val databaseDir = checkNotNull(database.parentFile).canonicalFile
        RescueDatabaseFiles.fileSuffixes.forEach { suffix ->
            val name = database.name + suffix
            put(name, databaseDir.resolve(name))
        }
        val sharedPrefsDir = File(context.applicationInfo.dataDir, RescueFiles.SHARED_PREFS_DIR).canonicalFile
        val suffix = if (profileId == DEFAULT_PROFILE_ID) "" else "_$profileId"
        listOf("preferences$suffix", "secure_preferences$suffix", GlassProfilePreferences.fileName(profileId),
            "github_account_profile_$profileId").forEach { name ->
            put("$name.xml", sharedPrefsDir.resolve("$name.xml"))
            put("$name.xml.bak", sharedPrefsDir.resolve("$name.xml.bak"))
        }
        put("profile", context.filesDir.canonicalFile.resolve("profiles/$profileId"))
        putAll(privateProfileMediaPaths(context, profileId))
    }

    fun faceEntries(context: Context, profileId: String): String =
        "name=${context.profileDisplayName(profileId).orEmpty()}\n" +
            "lastUsed=${context.profileLastUsed(profileId) ?: 0L}\n"

    private fun restoreFaceEntries(context: Context, profileId: String, entries: File) {
        if (!entries.isFile) return
        var name = ""
        var lastUsed = 0L
        entries.forEachLine { line ->
            when {
                line.startsWith("name=") -> name = line.removePrefix("name=")
                line.startsWith("lastUsed=") -> lastUsed = line.removePrefix("lastUsed=").toLongOrNull() ?: 0L
            }
        }
        context.clearProfileFaceEntries(profileId)
        if (name.isNotEmpty()) context.saveProfileDisplayName(profileId, name)
        if (lastUsed > 0L) context.saveProfileLastUsed(profileId, lastUsed)
    }

    /** Restores the current profile generation from its verified or legacy reset backup. */
    fun restoreProfileData(context: Context, profileId: String) {
        val backup = profileBackupDir(context, profileId)
        if (!RescueFiles.hasProfileBackup(context, profileId)) {
            throw RescueFiles.ActionUnavailableException(R.string.recovery_no_backup)
        }

        if (ProfileResetSnapshot.isVerifiedSnapshot(backup) || ProfileResetSnapshot.hasInterruptedRestore(backup)) {
            restoreSnapshot(context, profileId, backup)
            return
        }

        val suffix = if (profileId == DEFAULT_PROFILE_ID) "" else "_$profileId"

        // The database: swap with the live one (a profile used since the reset had a
        // fresh database - it becomes the new backup).
        val backupDb = File(backup, profileDatabaseName(profileId))
        if (backupDb.exists()) {
            RescueFiles.swapDatabaseFiles(context.getDatabasePath(profileDatabaseName(profileId)), backupDb)
        }

        restoreLegacyPreferences(context, profileId, backup, suffix)

        // The face files: the backed-up dir replaces the live one.
        val backupFace = File(backup, "profile")
        if (backupFace.exists()) {
            val faceDir = File(context.filesDir, "profiles/$profileId")
            runCatching { faceDir.deleteRecursively() }
            faceDir.parentFile?.mkdirs()
            check(backupFace.renameTo(faceDir)) { "Could not restore the face files of $profileId" }
        }

        // The face entries - re-applied to the store.
        restoreFaceEntries(context, profileId, File(backup, "face_entries.txt"))

        restoreSeparateData(context, profileId, backup)
    }

    private fun restoreSnapshot(context: Context, profileId: String, backup: File) {
        ProfileResetSnapshot(backup).restore(
            profileResetPaths(context, profileId), { faceEntries(context, profileId) },
            missingAsAbsent = setOf(
                "github_account_profile_$profileId.xml",
                "github_account_profile_$profileId.xml.bak",
                "playlist-thumbnails",
            ),
        ) {
            restoreFaceEntries(context, profileId, it)
            check(context.writeProfileEntries(context.currentProfileEntries())) {
                "Could not update the profile registry after restore"
            }
        }
    }

    private fun restoreLegacyPreferences(context: Context, profileId: String, backup: File, suffix: String) {
        // The settings XMLs replace the live ones (fresh default files created since
        // the reset are overwritten, like the database is swapped).
        val sharedPrefsDir = File(context.applicationInfo.dataDir, RescueFiles.SHARED_PREFS_DIR)
        listOf("preferences$suffix", "secure_preferences$suffix", GlassProfilePreferences.fileName(profileId)).forEach { name ->
            val src = File(backup, "$name.xml")
            if (src.exists()) moveRescueFileReplacing(src, File(sharedPrefsDir, "$name.xml"))
        }
        // Older snapshots omitted the identity; let the restored encrypted account rebuild it.
        listOf(".xml", ".xml.bak").forEach { extension ->
            val name = "github_account_profile_$profileId$extension"
            val source = File(backup, name)
            val target = File(sharedPrefsDir, name)
            if (source.exists()) moveRescueFileReplacing(source, target) else ProfileResetSnapshot.deleteVerifiedTree(target)
        }
    }

    private fun restoreSeparateData(context: Context, profileId: String, backup: File) {
        // Shared items stay parked in the backup until the profile owns them again.
        if (profileId != DEFAULT_PROFILE_ID) {
            val shared = context.profileSharedItems(profileId)
            fun swapBackedDir(backupEntry: String, item: ProfileDataItem, live: File?) {
                if (live == null || item in shared) return
                val backed = File(backup, backupEntry)
                if (backed.exists()) swapDataDir(live, backed)
            }
            swapBackedDir("downloads", ProfileDataItem.DOWNLOADS, downloadsDir(context, profileId))
            swapBackedDir("covers", ProfileDataItem.IMAGES, coversDir(context, profileId))
            swapBackedDir("waveforms", ProfileDataItem.WAVEFORMS, waveformsDir(context, profileId))
            if (ProfileDataItem.DOWNLOADS !in shared || ProfileDataItem.MEDIA_CACHE !in shared) {
                val liveIndex = profileIndexDbFile(context, profileId)
                val backedIndex = File(backup, liveIndex.name)
                if (backedIndex.exists()) swapProfileIndex(liveIndex, backedIndex)
            }
        }
    }

    /** Replaces the destination tree. A partial failure is propagated to the caller. */
    private fun moveDirReplacing(from: File, to: File) {
        if (to.exists()) check(to.deleteRecursively()) { "Cannot replace ${to.absolutePath}" }
        if (from.renameTo(to)) return
        from.copyRecursively(to, overwrite = true)
        check(from.deleteRecursively()) { "Cannot remove ${from.absolutePath} after copying it" }
    }

    /** Parks the live tree before moving the backup, so a failed rename keeps a recovery copy. */
    fun swapDataDir(live: File, backupDir: File) {
        // The backup dir is per-profile, so the entry name alone is a unique
        // (and filesystem-safe) parking slot.
        val parked = File(backupDir.parentFile, "${backupDir.name}.swap")
        try {
            if (live.exists()) moveDirReplacing(live, parked)
            moveDirReplacing(backupDir, live)
            if (parked.exists()) moveDirReplacing(parked, backupDir)
        } catch (e: Exception) {
            if (parked.exists() && !live.exists()) {
                runCatching { moveDirReplacing(parked, live) }
                    .onFailure { Timber.tag("RescueFiles").e("Could not put the parked data dir back: %s", it.javaClass.simpleName) }
            }
            throw e
        }
    }

    private fun swapProfileIndex(live: File, backupDb: File) = RescueDatabaseFiles.swapDatabaseFiles(
        live = live,
        backup = backupDb,
        parked = File(backupDb.parentFile, "${live.name}.swap"),
        rollbackFailureMessage = "Could not put the parked profile index back: %s",
    )
}
