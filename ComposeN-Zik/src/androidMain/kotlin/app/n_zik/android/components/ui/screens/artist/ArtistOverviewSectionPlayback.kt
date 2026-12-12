package app.n_zik.android.components.ui.screens.artist

import androidx.compose.ui.util.fastAll
import androidx.media3.common.MediaItem
import app.n_zik.android.models.Song
import app.n_zik.android.ui.screens.playlist.loadPlaylistContinuations
import app.n_zik.android.ui.screens.playlist.loadPlaylistFirstPage
import app.n_zik.android.ui.screens.playlist.loadPublicPlaylistFallback
import app.n_zik.android.ui.screens.playlist.shouldTryPublicFallback
import app.n_zik.android.ui.screens.playlist.withCurrentPlaylistBrowse
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.asSong
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.ArtistSection
import kotlinx.coroutines.CancellationException

internal suspend fun loadArtistSectionPlaybackItems(
    section: ArtistSection,
    matchingSongs: List<Song>?,
    playableItems: List<Innertube.Item>,
    parentalControlEnabled: () -> Boolean,
    ownsBrowse: () -> Boolean,
): List<MediaItem> {
    suspend fun playlistTracks(id: String, params: String? = null): List<MediaItem> {
        val firstPage = withCurrentPlaylistBrowse(ownsBrowse) { loadPlaylistFirstPage(id, browseParams = params) }.getOrElse {
            if (it is CancellationException) throw it
            return emptyList()
        }
        val primary = loadPlaylistContinuations(firstPage, requestAllowed = ownsBrowse)
        val page = if (primary.shouldTryPublicFallback) loadPublicPlaylistFallback(
            id, primary, requestAllowed = ownsBrowse,
        ) else primary
        return page.songs.filter { !parentalControlEnabled() || !it.explicit && it.key !in page.songsRatingUnknownIds }
            .map { it.asMediaItem }
    }
    val allMediaItems = mutableListOf<MediaItem>()
    matchingSongs?.mapTo(allMediaItems, Song::asMediaItem)
    val moreBrowseId = section.moreEndpoint?.browseId
    if (matchingSongs == null && moreBrowseId != null && section.items.fastAll { it is Innertube.SongItem }) {
        allMediaItems.addAll(playlistTracks(moreBrowseId, section.moreEndpoint?.params))
    }
    if (allMediaItems.isEmpty() || matchingSongs != null) {
        playableItems.forEach { item ->
            when (item) {
                is Innertube.SongItem -> item.asSong?.asMediaItem?.let { allMediaItems.add(it) }
                is Innertube.VideoItem -> allMediaItems.add(item.asMediaItem)
                is Innertube.AlbumItem -> YtMusic.getAlbum(item.key).getOrNull()?.songs?.map { it.asMediaItem }?.let { allMediaItems.addAll(it) }
                is Innertube.PlaylistItem -> allMediaItems.addAll(playlistTracks(item.key))
                else -> {}
            }
        }
    }
    return allMediaItems
}
