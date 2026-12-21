package app.n_zik.android.feature.library.playlists.actions

import android.content.Context
import android.net.Uri
import app.n_zik.android.design.image.ownedCoverMutationMutex
import app.n_zik.android.design.image.saveOwnedImage
import app.n_zik.android.design.image.restoreOwnedCover
import app.n_zik.android.design.image.writeOwnedImageAtomically
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.findPlaylistThumbnail
import app.n_zik.android.data.profiles.storage.ownedPlaylistThumbnail
import app.n_zik.android.data.profiles.storage.playlistThumbnailName
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Replaces the profile's playlist thumbnail after the cover dialog confirms its draft. */
internal suspend fun savePlaylistThumbnail(
    context: Context,
    uri: Uri,
    thumbnailName: String,
    owner: ProfileStorageIdentity? = ProfileWorkOwner.capture(context),
    isCurrentTarget: () -> Boolean = { true },
    save: (Context, Uri, String, String) -> Uri? = { app, source, directory, name ->
        owner?.let { saveOwnedImage(app, source, directory, name, it.id) }
    },
): Uri? {
    if (owner == null || !playlistThumbnailName.matches(thumbnailName) || !isCurrentTarget()) return null
    return ownedCoverMutationMutex.withLock {
        withContext(NzikDispatchers.DATA) {
            val operation = currentCoroutineContext()
            try {
                DatabaseRestoreJournal.withProfileStorageMutation(context) {
                    if (!ProfileWorkOwner.isBound(context, owner) || !isCurrentTarget()) return@withProfileStorageMutation null
                    val target = ownedPlaylistThumbnail(context, owner.id, thumbnailName)
                    val directory = checkNotNull(target.parentFile).relativeTo(context.filesDir.canonicalFile)
                    val previousBytes = target.takeIf { it.exists() }?.readBytes()
                    var committed = false
                    try {
                        val saved = save(context, uri, directory.invariantSeparatorsPath, target.name)
                            ?: return@withProfileStorageMutation null
                        clearPlaylistThumbnailCache(target.absolutePath, saved.toString())
                        operation.ensureActive()
                        if (!ProfileWorkOwner.isBound(context, owner) || !isCurrentTarget()) return@withProfileStorageMutation null
                        committed = true
                        saved
                    } finally {
                        if (!committed) {
                            runCatching {
                                restoreOwnedCover(target, previousBytes)
                                clearPlaylistThumbnailCache(target.absolutePath, Uri.fromFile(target).toString())
                            }.onFailure { Timber.tag("PlaylistThumbnail").e(it, "Could not restore playlist thumbnail") }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("PlaylistThumbnail").e(error, "Could not apply playlist thumbnail")
                null
            }
        }
    }
}

internal suspend fun resetPlaylistThumbnail(context: Context, owner: ProfileStorageIdentity, playlistId: Long): Boolean =
    ownedCoverMutationMutex.withLock {
        withContext(NzikDispatchers.DATA) {
            try {
                DatabaseRestoreJournal.withProfileStorageMutation(context) {
                    if (!ProfileWorkOwner.isBound(context, owner) || findPlaylistThumbnail(context, playlistId, owner.id) == null) {
                        return@withProfileStorageMutation false
                    }
                    val target = ownedPlaylistThumbnail(context, owner.id, "playlist_$playlistId")
                    writeOwnedImageAtomically(target) { }
                    ArtworkRevisions.invalidateFile(target)
                    clearPlaylistThumbnailCache(target.absolutePath, Uri.fromFile(target).toString())
                    true
                }
            } catch (error: Exception) {
                Timber.tag("PlaylistThumbnail").e(error, "Could not remove playlist thumbnail")
                false
            }
        }
    }

private fun clearPlaylistThumbnailCache(path: String, uri: String) {
    for (quality in ImageCacheFactory.NetworkQuality.entries) {
        ImageCacheFactory.clearCacheForKey(path, quality)
        ImageCacheFactory.clearCacheForKey(uri, quality)
    }
}
