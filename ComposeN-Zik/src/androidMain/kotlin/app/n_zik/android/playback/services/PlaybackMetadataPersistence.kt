package app.n_zik.android.playback.services

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import timber.log.Timber

import app.n_zik.android.components.song.isArtistIdForSong
import app.n_zik.android.core.database.Database
import app.n_zik.android.utils.durationTextToMillis
import app.n_zik.android.utils.formatAsDuration
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.isGenericReleaseChannel

internal suspend fun persistCurrentPlaybackMetadata(item: MediaItem) {
    // Seed metadata before the resolver can insert a placeholder for its foreign keys.
    val artwork = Database.prepareArtworkForInsert(item)
    Database.transaction {
        insertIgnore(item, autoFix = true, preparedArtwork = artwork, reconcileExistingIdentity = false)
    }

    try {
        val songId = item.mediaId
        if (songId.startsWith("local:") || songId.length != 11) return

        val albumId = item.mediaMetadata.extras?.getString("albumId")
        val hasAlbum = !albumId.isNullOrBlank() ||
            Database.albumTable.findBySongIdDirect(songId) != null
        val hasArtist = Database.artistTable.findBySongIdDirect(songId)
            .any { isArtistIdForSong(it.id, local = false) && !isGenericReleaseChannel(it.name) }
        if (!hasAlbum || !hasArtist) upsertSongInfo(songId, albumId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.tag("auto_fix").e(e, "Error in background auto-fix")
    }
}

internal suspend fun backfillStoredPlaybackDuration(
    context: Context,
    profile: String,
    id: String,
    durationMs: Long,
) {
    if (getActiveProfile(context) != profile ||
        Database.FILE_NAME != Database.fileNameForProfile(profile)
    ) return
    val songs = Database.songTable
    val song = songs.findByIdDirect(id) ?: return
    if ((song.durationText?.let(::durationTextToMillis) ?: 0L) > 0L) return
    songs.updateDurationIfUnchanged(id, song.durationText, formatAsDuration(durationMs))
}
