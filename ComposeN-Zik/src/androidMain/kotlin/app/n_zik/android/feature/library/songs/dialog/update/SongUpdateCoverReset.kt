package app.n_zik.android.feature.library.songs.dialog.update

import java.io.File
import java.io.IOException
import android.content.Context
import android.net.Uri
import timber.log.Timber
import app.n_zik.android.design.image.OWNED_COVER_EXTENSION_PATTERN
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.coversDir
import app.n_zik.android.data.profiles.preferences.isLegacyStorageShared
import app.n_zik.android.data.profiles.preferences.getActiveProfile

/** Removes only the active profile's song-owned cover after a provider cover refresh. */
internal object SongUpdateCoverReset {
    fun reset(context: Context, songId: String, previousUrl: String?, requestProfile: String, refreshedUrl: String? = null) {
        if (getActiveProfile(context) != requestProfile) return
        if (isLegacyStorageShared(context, requestProfile, ProfileDataItem.IMAGES)) {
            throw IOException("The historical shared cover directory is still protected")
        }
        val directory = coversDir(context, requestProfile).canonicalFile
        val previous = previousUrl?.let(::cleanPrefix)
        val previousPath = previous?.let { Uri.parse(it).path }
        val previousExtension = previousPath?.let { File(it).extension }
        val file = ownedCover(directory, songId, previousExtension ?: "jpg")
        if (file == null) {
            Timber.tag("Database").w("update cover reset refused invalid song id")
            return
        }
        val ownedFileExisted = file.exists()
        if (ownedFileExisted && !file.delete()) {
            throw IOException("Could not remove song-owned cover")
        }
        val keys = setOfNotNull(
            previousUrl?.let(::cleanPrefix), refreshedUrl?.let(::cleanPrefix),
            file.absolutePath.takeIf { ownedFileExisted }, Uri.fromFile(file).toString().takeIf { ownedFileExisted },
        )
        ImageCacheFactory.refreshArtworkSourcesOrThrow(keys, requestProfile)
    }

    // Never treat a URL or an arbitrary stored local path as a deletion target.
    internal fun ownedCover(directory: File, songId: String, extension: String = "jpg"): File? {
        if (songId.isBlank() || songId.any { it == '/' || it == '\\' }) return null
        val suffix = extension.takeIf { it in OWNED_COVER_EXTENSION_PATTERN.split('|') } ?: "jpg"
        val parent = directory.canonicalFile
        val filename = "cover_$songId.$suffix"
        return File(parent, filename).canonicalFile.takeIf { it.parentFile == parent && it.name == filename }
    }
}
