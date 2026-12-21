package app.n_zik.android.components.ui.screens.home.library

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.withContext

import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.podcastEpisodeFallback
import app.n_zik.android.core.ondevice.scanDeviceLibrary
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatchedImport
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.media.withHistorySource
import app.n_zik.android.utils.media.withPodcastSourceFallback
import app.n_zik.android.components.ui.screens.home.screen.HomeSongAction
import app.n_zik.android.components.ui.screens.home.screen.loadHomeParentItems

internal fun captureHomeLibraryTracks(
    context: Context,
    targets: List<PlaylistPreview>,
    selectionActive: Boolean,
    deviceOnly: Boolean,
): (suspend () -> List<Pair<Song, Playlist?>>)? {
    val ids = targets.map { it.playlist.id }
    val playlists = targets.associate { it.playlist.id to it.playlist }
    if (selectionActive && ids.isEmpty()) return null
    return {
        val eligible = if (deviceOnly) context.scanDeviceLibrary().songIds else emptySet()
        loadHomeParentItems(
            ids, Database.songPlaylistMapTable::songsForHomePlaylists,
            include = { _, song -> !deviceOnly || (song.isLocal && song.id in eligible) },
        ) { playlistId, song ->
            song to playlists[playlistId]
        }
    }
}

internal fun homeLibraryActionSongs(tracks: List<Pair<Song, Playlist?>>, forPlayback: Boolean): List<Pair<Song, Playlist?>> =
    if (forPlayback) tracks.filterNot { it.first.isUnmatchedImport } else tracks

@UnstableApi
internal fun HomeSongAction<Pair<Song, Playlist?>>.captureHomeLibraryMediaItems(
    forPlayback: Boolean,
): (suspend () -> List<MediaItem>?)? {
    val load = snapshot() ?: return null
    return {
        withContext(NzikDispatchers.DATA) {
            load()?.let { homeLibraryActionSongs(it, forPlayback) }?.map { (song, playlist) ->
                val item = song.asMediaItem.withPodcastSourceFallback(playlist.podcastEpisodeFallback())
                if (forPlayback && playlist != null) {
                    item.withHistorySource("playlist", playlist.id.toString(), playlist.cleanName())
                } else item
            }
        }
    }
}
