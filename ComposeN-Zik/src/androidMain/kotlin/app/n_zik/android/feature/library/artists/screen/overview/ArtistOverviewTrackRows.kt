package app.n_zik.android.feature.library.artists.screen.overview

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.Modifier
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.design.collection.CollectionRecommendationSong
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.CollectionTrackRow
import app.n_zik.android.feature.library.artists.screen.playback.ArtistPlaybackSource
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.design.swipe.playlistSwipeDownload
import app.n_zik.android.models.Song
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.core.media.asMediaItem

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
internal fun LazyListScope.artistOverviewTrackRows(
    source: ArtistPlaybackSource,
    sectionTitle: String,
    trackRows: List<CollectionTrackRow<IndexedValue<Song>>>,
    smartShuffle: CollectionSmartShuffle,
    navController: NavController,
    itemSelector: ItemSelector<Song>,
    forceShimmer: Boolean,
    likeState: (String) -> Boolean?,
    playlistState: (String) -> Boolean?,
    playbackTracks: () -> List<MediaItem>,
    onPlayNext: (Song) -> Unit,
    onEnqueue: (Song) -> Unit,
    onTrackClick: (Int) -> Unit,
) {
    itemsIndexed(
        items = trackRows,
        key = { _, row -> row.key { "artist-song:" + sectionTitle + ":" + it.index } },
    ) { _, row ->
        row.recommendation?.let { recommendation ->
            CollectionRecommendationSong(
                recommendation, smartShuffle, navController, itemSelector.isActive, Modifier.animateItem(),
                playbackTracks = playbackTracks,
            )
            return@itemsIndexed
        }
        val (index, track) = requireNotNull(row.original)
        val song = track.value
        if (forceShimmer) {
            SongItemPlaceholder(title = song.cleanTitle(), artist = song.cleanArtistsText())
            return@itemsIndexed
        }
        val mediaItem = source.tag(song.asMediaItem)
        SwipeablePlaylistItem(
            mediaItem = mediaItem,
            onDownload = playlistSwipeDownload(mediaItem),
            modifier = Modifier.animateItem(),
            onPlayNext = { onPlayNext(song) },
            onEnqueue = { onEnqueue(song) },
        ) {
            SongItem(
                song = song,
                sourceMediaItem = { mediaItem },
                observeStoredMetadata = false,
                isLiked = likeState(song.id),
                inPlaylist = playlistState(song.id),
                itemSelector = itemSelector,
                navController = navController,
                showThumbnail = true,
                onClick = { onTrackClick(index) }
            )
        }
    }
}
