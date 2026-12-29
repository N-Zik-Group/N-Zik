package app.n_zik.android.playback.services.metadata

import android.database.sqlite.SQLiteConstraintException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import timber.log.Timber

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.models.Format
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.streaming.STREAM_RESOLVER_TAG

/** Retries once if the parent song has not been committed yet. */
internal suspend fun saveFormatSafe(
    format: Format,
    isCurrent: () -> Boolean,
    createPlaceholder: Boolean = false,
    fromCompletedDownload: Boolean = false,
) {
    val owner = boundProcessStorageIdentity()
    fun canWrite() = boundProcessStorageIdentity() == owner && isCurrent()
    fun ownsFormat(previous: Format?) = fromCompletedDownload || MyDownloadHelper.ownsPlaybackFormatPublication(
        format.songId,
        expected = null,
        allowUninitializedIndex = previous?.downloadQuality == null,
    )
    for (attempt in 0..1) {
        try {
            publishFormat(format, createPlaceholder, fromCompletedDownload, ::canWrite, ::ownsFormat)
            return
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: SQLiteConstraintException) {
            if (attempt != 0 || !canWrite()) throw e
            Timber.tag(STREAM_RESOLVER_TAG).w("Foreign key constraint failed for songId ${format.songId}. Retrying in 5 s...")
            delay(5_000)
        } catch (e: Exception) {
            Timber.tag(STREAM_RESOLVER_TAG).e(e, "Error saving format for ${format.songId}")
            return
        }
    }
}

private suspend fun publishFormat(
    format: Format,
    createPlaceholder: Boolean,
    fromCompletedDownload: Boolean,
    canWrite: () -> Boolean,
    ownsFormat: (Format?) -> Boolean,
) {
    Database.awaitWriteBatch(retries = 1) {
        transaction {
            if (!canWrite()) return@transaction
            val previous = formatTable.findBySongIdDirect(format.songId)
            if (!canWrite() || !ownsFormat(previous)) return@transaction
            if (createPlaceholder && songTable.countById(format.songId) == 0) {
                songTable.insertIgnore(Song.makePlaceholder(format.songId))
            }
            val updated = if (fromCompletedDownload) format else format.copy(downloadQuality = null)
            formatTable.upsert(updated)
            if (!canWrite() || !ownsFormat(previous)) {
                throw CancellationException("The audio format is no longer current")
            }
        }
    }
}
