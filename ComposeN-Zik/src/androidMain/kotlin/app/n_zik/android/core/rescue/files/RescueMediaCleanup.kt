package app.n_zik.android.core.rescue.files

import java.io.File
import android.content.Context
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.preferences.isLegacyStorageShared
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.profiles.preferences.readProfileIds
import app.n_zik.android.data.profiles.storage.resolveProfileDataDirNames
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot
import app.n_zik.android.data.downloads.utils.cleanup.InactiveDownloadCleanup

/** Plans and clears closed media stores under the caller's Rescue mutation lock. */
internal object RescueMediaCleanup {
    private const val STREAMING_CACHE_DIR = "exoplayer"
    private const val IMAGE_CACHE_DIR = "coil"

    fun clearCache(context: Context): Int {
        check(ProfileDataItem.ALL.none { item ->
            item != ProfileDataItem.WAVEFORMS && isLegacyStorageShared(context, DEFAULT_PROFILE_ID, item)
        }) { "A legacy cache is still shared and protected" }
        val imageTargets = cacheTargets(
            context.cacheDir.canonicalFile,
            context.filesDir.canonicalFile,
            profileImageCaches(context),
            includeStreaming = false,
        )
        imageTargets.forEach(ProfileResetSnapshot::validateTree)
        val streamingFiles = cleanClosedMedia(context, InactiveDownloadCleanup.Kind.STREAMING)
        return streamingFiles + imageTargets.sumOf(::deleteRescueDirectory)
    }

    fun deleteDownloads(context: Context): Int =
        cleanClosedMedia(context, InactiveDownloadCleanup.Kind.DOWNLOADS)

    /** Both physical image cache roots of every registered non-base profile. */
    private fun profileImageCaches(context: Context): List<File> =
        context.readProfileIds().flatMap { id ->
            val names = resolveProfileDataDirNames(id, emptySet())
            listOf(context.cacheDir.canonicalFile, context.filesDir.canonicalFile).map { root ->
                root.resolve(names.imageCacheDir)
            }
        }

    /** Clears only recognized cache roots. Older unattributed files are retained. */
    internal fun clearCacheDirs(
        cacheDir: File,
        filesDir: File,
        profileCacheDirs: List<File> = emptyList(),
        includeStreaming: Boolean = true,
    ): Int = cacheTargets(cacheDir, filesDir, profileCacheDirs, includeStreaming).let { targets ->
        targets.forEach(ProfileResetSnapshot::validateTree)
        targets.sumOf(::deleteRescueDirectory)
    }

    private fun cacheTargets(
        cacheDir: File,
        filesDir: File,
        profileCacheDirs: List<File>,
        includeStreaming: Boolean,
    ): List<File> {
        val bases = listOf(cacheDir.canonicalFile, filesDir.canonicalFile).distinct()
        val known = bases.flatMap { base ->
            buildList {
                add(base.resolve(IMAGE_CACHE_DIR))
                if (includeStreaming) add(base.resolve(STREAMING_CACHE_DIR))
            }
        }
        return (known + profileCacheDirs).distinct()
    }

    private fun cleanClosedMedia(context: Context, kind: InactiveDownloadCleanup.Kind): Int {
        val plans = (listOf(DEFAULT_PROFILE_ID) + context.readProfileIds()).distinct().map { id ->
            val profile = checkNotNull(profileStorageIdentity(context, id))
            checkNotNull(InactiveDownloadCleanup.capture(context, profile, kind, allowSelected = true)) {
                "The selected media store is shared or could not be verified"
            }
        }
        var files = 0
        plans.forEach { plan ->
            check(InactiveDownloadCleanup.execute(context, plan, allowSelected = true)) {
                "The selected media store changed after $files files were cleared"
            }
            files += plan.displayedFiles.count { '/' in it }
        }
        return files
    }
}
