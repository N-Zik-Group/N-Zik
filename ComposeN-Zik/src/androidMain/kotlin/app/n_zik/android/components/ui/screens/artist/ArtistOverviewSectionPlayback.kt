package app.n_zik.android.components.ui.screens.artist

import androidx.compose.ui.util.fastAll
import androidx.media3.common.MediaItem
import app.n_zik.android.models.Song
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.asSong
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.ArtistSection

internal suspend fun loadArtistSectionPlaybackItems(
    section: ArtistSection,
    matchingSongs: List<Song>?,
    playableItems: List<Innertube.Item>,
): List<MediaItem> {
    val allMediaItems = mutableListOf<MediaItem>()
    matchingSongs?.mapTo(allMediaItems, Song::asMediaItem)
    val moreBrowseId = section.moreEndpoint?.browseId
    if (matchingSongs == null && moreBrowseId != null && section.items.fastAll { it is Innertube.SongItem }) {
        YtMusic.getPlaylist(moreBrowseId).getOrNull()?.songs?.map { it.asMediaItem }?.let { allMediaItems.addAll(it) }
    }
    if (allMediaItems.isEmpty() || matchingSongs != null) {
        playableItems.forEach { item ->
            when (item) {
                is Innertube.SongItem -> item.asSong?.asMediaItem?.let { allMediaItems.add(it) }
                is Innertube.VideoItem -> allMediaItems.add(item.asMediaItem)
                is Innertube.AlbumItem -> YtMusic.getAlbum(item.key).getOrNull()?.songs?.map { it.asMediaItem }?.let { allMediaItems.addAll(it) }
                is Innertube.PlaylistItem -> YtMusic.getPlaylist(item.key).getOrNull()?.songs?.map { it.asMediaItem }?.let { allMediaItems.addAll(it) }
                else -> {}
            }
        }
    }
    return allMediaItems
}
