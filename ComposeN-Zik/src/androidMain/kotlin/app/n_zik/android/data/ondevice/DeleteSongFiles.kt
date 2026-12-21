package app.n_zik.android.data.ondevice

import java.io.File
import java.io.IOException
import android.content.ContentUris
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.isLocal

internal fun evictSongCache(evict: () -> Unit) {
    try {
        evict()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("DeleteSongDialog").w("Unable to evict cached audio (%s)", error.javaClass.simpleName)
    }
}

internal class LocalSongDeletionException : IOException("Local audio file deletion could not be verified")

internal fun deleteLocalSongFile(song: Song) {
    val mediaStoreId = song.id.removePrefix(LOCAL_KEY_PREFIX).toLongOrNull()
        ?.takeIf { song.id.startsWith(LOCAL_KEY_PREFIX) && it > 0 }
        ?: throw LocalSongDeletionException()
    val resolver = appContext().contentResolver
    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaStoreId)
    val path = resolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
    val audioFile = path?.takeIf(String::isNotBlank)?.let(::File)?.takeIf(File::isAbsolute)?.canonicalFile
        ?: throw LocalSongDeletionException()
    confirmLocalSongDeletion(
        deleteMediaRow = { resolver.delete(uri, null, null) },
        isFileAbsent = {
            try {
                Os.lstat(audioFile.path)
                false
            } catch (error: ErrnoException) {
                error.errno == OsConstants.ENOENT
            }
        },
    )
}

internal fun confirmLocalSongDeletion(deleteMediaRow: () -> Int, isFileAbsent: () -> Boolean) {
    // MediaStore can remove the row even if its physical file deletion fails.
    if (deleteMediaRow() != 1 || !isFileAbsent()) throw LocalSongDeletionException()
}

/**
 * Deletes the backing file of a local [song] on [NzikDispatchers.DATA]; no-op for non-local songs.
 * [delete] is injectable so the dispatch can be verified without MediaStore.
 */
internal suspend fun deleteSongFiles(song: Song, delete: (Song) -> Unit = ::deleteLocalSongFile) {
    if (song.isLocal) {
        withContext(NzikDispatchers.DATA) { delete(song) }
    }
}
