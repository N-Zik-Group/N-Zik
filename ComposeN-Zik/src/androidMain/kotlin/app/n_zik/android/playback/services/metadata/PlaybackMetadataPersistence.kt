package app.n_zik.android.playback.services.metadata

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import timber.log.Timber

import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.session.sessionArtistTrackId
import app.n_zik.android.playback.services.streaming.upsertSongInfo
import app.n_zik.android.feature.library.songs.components.isArtistIdForSong
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.core.formatting.formatAsDuration
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.core.media.isGenericReleaseChannel
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.core.coroutines.NzikDispatchers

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

internal fun persistMissingPlaybackDuration(
    context: Context,
    player: Player,
    scope: CoroutineScope,
) {
    val item = player.currentMediaItem ?: return
    if (item.isLocal || ListenTogetherPlayerBridge.isListenTogetherItem(item) || player.isCurrentMediaItemLive) return
    val declaredDuration = item.mediaMetadata.extras?.getString("durationText")
    if (declaredDuration != null && durationTextToMillis(declaredDuration) > 0) return
    val durationMs = player.duration
    if (durationMs < 1000) return
    val id = item.sessionArtistTrackId()
    val profile = getActiveProfile(context)
    scope.launch(NzikDispatchers.DATA) {
        backfillStoredPlaybackDuration(context, profile, id, durationMs)
    }
}
