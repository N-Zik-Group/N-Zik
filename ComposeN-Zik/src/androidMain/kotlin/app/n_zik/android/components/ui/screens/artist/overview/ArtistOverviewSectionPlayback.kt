package app.n_zik.android.components.ui.screens.artist.overview

import androidx.compose.ui.util.fastAll
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import app.n_zik.android.models.Song
import app.n_zik.android.ui.screens.playlist.loading.MIX_CONTINUATION_BATCH_SIZE
import app.n_zik.android.ui.screens.playlist.loading.hasCompleteTracks
import app.n_zik.android.ui.screens.playlist.loading.isYouTubeMix
import app.n_zik.android.ui.screens.playlist.loading.loadPlaylistContinuations
import app.n_zik.android.ui.screens.playlist.loading.loadPlaylistFirstPage
import app.n_zik.android.ui.screens.playlist.loading.loadPublicPlaylistFallback
import app.n_zik.android.ui.screens.playlist.loading.shouldTryPublicFallback
import app.n_zik.android.ui.screens.playlist.loading.withCurrentPlaylistBrowse
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.media.asSong
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.ArtistSection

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
    val allMediaItems = mutableListOf<MediaItem>()
    matchingSongs?.mapTo(allMediaItems, Song::asMediaItem)
    val moreBrowseId = section.moreEndpoint?.browseId
    if (matchingSongs == null && moreBrowseId != null && section.items.fastAll { it is Innertube.SongItem }) {
        return playlistTracks(moreBrowseId, section.moreEndpoint?.params)
    }
    playableItems.forEach { item ->
        when (item) {
            is Innertube.SongItem -> item.asSong?.asMediaItem?.let { allMediaItems.add(it) }
            is Innertube.VideoItem -> allMediaItems.add(item.asMediaItem)
            is Innertube.AlbumItem -> {
                val album = YtMusic.getAlbum(item.key, canContinue = ownsBrowse).getOrElse {
                    if (it is CancellationException) throw it
                    return@forEach
                }
                if (album.songsComplete) album.songs.filter { !parentalControlEnabled() || !it.explicit }
                    .mapTo(allMediaItems) { it.asMediaItem }
            }
            is Innertube.PlaylistItem -> allMediaItems.addAll(playlistTracks(item.key))
            else -> {}
        }
    }
    if (!ownsBrowse()) throw CancellationException("Artist browse access changed")
    return allMediaItems
}
