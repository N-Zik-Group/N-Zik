package app.n_zik.android.feature.library.artists.screen.overview

import androidx.compose.ui.util.fastAll
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.data.youtube.playlist.MIX_CONTINUATION_BATCH_SIZE
import app.n_zik.android.data.youtube.playlist.hasCompleteTracks
import app.n_zik.android.data.youtube.playlist.isYouTubeMix
import app.n_zik.android.data.youtube.playlist.loadPlaylistContinuations
import app.n_zik.android.data.youtube.playlist.loadPlaylistFirstPage
import app.n_zik.android.data.youtube.playlist.loadPublicPlaylistFallback
import app.n_zik.android.data.youtube.playlist.shouldTryPublicFallback
import app.n_zik.android.data.youtube.playlist.withCurrentPlaylistBrowse
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.artist.ArtistSection

internal suspend fun loadArtistSectionPlaybackItems(
    section: ArtistSection,
    matchingSongs: List<Song>?,
    playableItems: List<Innertube.Item>,
    parentalControlEnabled: () -> Boolean,
    ownsBrowse: () -> Boolean,
): List<MediaItem> {
    val allMediaItems = mutableListOf<MediaItem>()
    matchingSongs?.mapTo(allMediaItems, Song::asMediaItem)
    val moreBrowseId = section.moreEndpoint?.browseId
    if (matchingSongs == null && moreBrowseId != null && section.items.fastAll { it is Innertube.SongItem }) {
        return playlistTracks(moreBrowseId, section.moreEndpoint?.params, ownsBrowse, parentalControlEnabled)
    }
    playableItems.forEach { item ->
        when (item) {
            is Innertube.SongItem -> allMediaItems.add(item.asSong.asMediaItem)
            is Innertube.VideoItem -> allMediaItems.add(item.asMediaItem)
            is Innertube.AlbumItem -> {
                val album = YtMusic.getAlbum(item.key, canContinue = ownsBrowse).getOrElse {
                    if (it is CancellationException) throw it
                    return@forEach
                }
                if (album.songsComplete) album.songs.filter { !parentalControlEnabled() || !it.explicit }
                    .mapTo(allMediaItems) { it.asMediaItem }
            }
            is Innertube.PlaylistItem -> allMediaItems.addAll(playlistTracks(item.key, null, ownsBrowse, parentalControlEnabled))
            else -> {}
        }
    }
    if (!ownsBrowse()) throw CancellationException("Artist browse access changed")
    return allMediaItems
}

private suspend fun playlistTracks(
    id: String,
    params: String?,
    ownsBrowse: () -> Boolean,
    parentalControlEnabled: () -> Boolean,
): List<MediaItem> {
    val firstPage = withCurrentPlaylistBrowse(ownsBrowse) { loadPlaylistFirstPage(id, browseParams = params) }.getOrElse {
        if (it is CancellationException) throw it
        return emptyList()
    }
    val mix = isYouTubeMix(id)
    val primary = loadPlaylistContinuations(
        firstPage, maxPages = if (mix) MIX_CONTINUATION_BATCH_SIZE else null, requestAllowed = ownsBrowse,
    )
    val page = if (primary.shouldTryPublicFallback) loadPublicPlaylistFallback(
        id, primary, requestAllowed = ownsBrowse,
    ) else primary
    if (!mix && !page.hasCompleteTracks) return emptyList()
    return page.songs.filter { !parentalControlEnabled() || !it.explicit && it.key !in page.songsRatingUnknownIds }
        .map { it.asMediaItem }
}
