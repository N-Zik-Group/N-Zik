package app.n_zik.android.data.profiles.storage

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

import android.content.Context
import timber.log.Timber

import app.n_zik.android.data.profiles.preferences.getActiveProfile


internal object ScopedTemporaryFiles {
    const val IMAGE_EDITOR = "image_edit"
    const val REWIND_CAPTURE = "shared_rewind"
    const val PRIVATE_ARTWORK = "nzik-profile-artwork"
    const val PUBLIC_ARTWORK = "nzik-installation-artwork"

    private const val SABR_AUDIO = "nzik-sabr-staging"
    private val sabrStageName = Regex("capture_[0-9]+\\.part")
    private val sabrResumeName = Regex("resume_[0-9a-f]{64}[.]part([.]index)?")
    private val sabrResumeId = Regex("[0-9a-f]{64}")
    private val activeSabrStages = mutableSetOf<File>()

    private val activeImageEdits = ConcurrentHashMap.newKeySet<String>()

    fun retainImageEdit(id: String) { activeImageEdits.add(id) }

    fun releaseImageEdit(id: String) { activeImageEdits.remove(id) }

    fun isAbandonedImageEdit(file: File): Boolean =
        file.name !in activeImageEdits &&
            runCatching { UUID.fromString(file.name).toString() == file.name }.getOrDefault(false)

    private val artworkName = Regex("artwork_[-0-9]+\\.jpg")
    private val maximumAge = TimeUnit.HOURS.toMillis(24)

    fun activeOwner(context: Context): ProfileStorageIdentity =
        checkNotNull(profileStorageIdentity(context, getActiveProfile(context))) { "The profile storage is no longer available" }

    fun directory(context: Context, namespace: String, owner: ProfileStorageIdentity): File =
        context.cacheDir.canonicalFile.resolve("$namespace/${owner.id}/${owner.generation}")

    fun publicArtwork(context: Context): File =
        context.cacheDir.canonicalFile.resolve(PUBLIC_ARTWORK)

    fun isExpiredArtwork(file: File, now: Long = System.currentTimeMillis()): Boolean =
        artworkName.matches(file.name) && file.lastModified() in 1L until now - maximumAge

    /** Allocates an unindexed file under the owning profile and storage generation. */
    @Synchronized
    fun createSabrStage(directory: File): SabrStage {
        if (directory.canonicalFile != directory.absoluteFile ||
            !directory.isDirectory && !directory.mkdirs() && !directory.isDirectory
        ) throw IOException("Could not create temporary SABR storage")
        val file = File.createTempFile("capture_", ".part", directory)
        activeSabrStages.add(file)
        return SabrStage(file)
    }

    @Synchronized
    fun openDownloadStage(directory: File, id: String): SabrStage {
        require(sabrResumeId.matches(id))
        val file = requireWritableDirectory(directory).resolve("resume_$id.part")
        if (file.absoluteFile != file.canonicalFile || !activeSabrStages.add(file)) {
            throw IOException("SABR download stage unavailable")
        }
        return SabrStage(file)
    }

    fun sabrDirectory(context: Context, owner: ProfileStorageIdentity): File =
        directory(context, SABR_AUDIO, owner)

    /** Removes stages from earlier runs while the main process holds the library lease. */
    @Synchronized
    fun cleanAbandonedSabrStages(context: Context) {
        val root = context.cacheDir.canonicalFile.resolve(SABR_AUDIO)
        val cutoff = System.currentTimeMillis() - maximumAge
        for (profile in root.sabrChildren()) {
            for (generation in profile.sabrChildren()) {
                for (file in generation.sabrChildren()) {
                    if (sabrResumeName.matches(file.name) &&
                        file.isFile && file.lastModified() < cutoff &&
                        File(file.path.removeSuffix(".index")) !in activeSabrStages
                    ) deleteSabrStage(file)
                    if (sabrStageName.matches(file.name) && file.isFile && file !in activeSabrStages) {
                        deleteSabrStage(file)
                    }
                }
            }
        }
    }

    private fun File.sabrChildren(): List<File> =
        if (canonicalFile == absoluteFile && isDirectory) listFiles().orEmpty().toList() else emptyList()

    private fun deleteSabrStage(file: File) {
        if (file.canonicalFile == file.absoluteFile && !file.delete() && file.exists()) {
            Timber.tag("SabrCapture").w("Unable to remove a temporary SABR file")
        }
    }

    internal class SabrStage(val file: File) : Closeable {
        fun retainForResume() {
            synchronized(ScopedTemporaryFiles) { activeSabrStages.remove(file) }
        }

        override fun close() {
            synchronized(ScopedTemporaryFiles) {
                if (activeSabrStages.remove(file)) deleteSabrStage(file)
            }
        }
    }

    fun requireWritableDirectory(directory: File): File {
        check(directory.canonicalFile == directory.absoluteFile) { "Unexpected temporary storage path" }
        check(directory.isDirectory || directory.mkdirs()) { "Could not create temporary storage" }
        return directory
    }
}
