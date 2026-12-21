package app.n_zik.android.feature.library.playlists.screen.tracks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.design.collection.CollectionRecommendationSong
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.models.Song
import app.n_zik.android.design.items.SongItem
import app.n_zik.innertube.Innertube

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OnlinePlaylistTrackRow(
    song: Song,
    sourceItem: MediaItem,
    modifier: Modifier,
    onPlayNext: () -> Unit,
    onDownload: () -> Unit,
    onEnqueue: () -> Unit,
    downloadState: Int,
    downloadedState: DownloadedStateMedia,
    swipeLeftAction: PlaylistSwipeAction,
    swipeRightAction: PlaylistSwipeAction,
    isLiked: Boolean?,
    inPlaylist: Boolean?,
    itemSelector: ItemSelector<Song>,
    navController: NavController,
    onClick: () -> Unit,
) {
    SwipeablePlaylistItem(
        mediaItem = sourceItem,
        modifier = modifier,
        onPlayNext = onPlayNext,
        onDownload = onDownload,
        onEnqueue = onEnqueue,
        downloadStateParam = downloadState,
        downloadedStateMediaParam = downloadedState,
        swipeLeftActionParam = swipeLeftAction,
        swipeRightActionParam = swipeRightAction,
    ) {
        SongItem(
            song = song,
            observeStoredMetadata = false,
            isLiked = isLiked,
            inPlaylist = inPlaylist,
            sourceMediaItem = { sourceItem },
            itemSelector = itemSelector,
            navController = navController,
            onClick = onClick,
        )
    }
}

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.onlinePlaylistTrackRows(
    trackRows: List<PlaylistDisplayRow>,
    rowFade: ShimmerRows,
    smartShuffle: CollectionSmartShuffle,
    navController: NavController,
    itemSelector: ItemSelector<Song>,
    playbackItem: (Innertube.SongItem) -> MediaItem,
    recommendationPlayback: () -> List<MediaItem>,
    canQueueRow: (Innertube.SongItem) -> Boolean,
    queueRow: (Innertube.SongItem, Boolean) -> Unit,
    onDownload: (Innertube.SongItem) -> Unit,
    downloadState: (String) -> Int,
    downloadedState: (String) -> DownloadedStateMedia,
    swipeLeftAction: () -> PlaylistSwipeAction,
    swipeRightAction: () -> PlaylistSwipeAction,
    isLiked: (String) -> Boolean?,
    inPlaylist: (String) -> Boolean?,
    onClick: (Song, Innertube.SongItem, Int) -> Unit,
) {
    itemsIndexed(
        items = trackRows,
        key = { _, row -> row.key },
        contentType = { _, _ -> "song" },
    ) { index, row ->
        row.source.recommendation?.let { recommendation ->
            CollectionRecommendationSong(
                recommendation, smartShuffle, navController, itemSelector.isActive, Modifier.animateItem(fadeInSpec = null).then(rowFade.modifier(index)),
                displaySong = row.song,
                playbackTracks = recommendationPlayback,
            )
            return@itemsIndexed
        }
        val ytSong = requireNotNull(row.source.original).value
        val song = row.song
        val queueAvailable = canQueueRow(ytSong)
        OnlinePlaylistTrackRow(
            song = song,
            sourceItem = playbackItem(ytSong),
            modifier = Modifier.animateItem(fadeInSpec = null).then(rowFade.modifier(index)),
            onPlayNext = { queueRow(ytSong, true) },
            onDownload = { onDownload(ytSong) },
            onEnqueue = { queueRow(ytSong, false) },
            downloadState = downloadState(ytSong.key),
            downloadedState = downloadedState(ytSong.key),
            swipeLeftAction = swipeLeftAction().withQueueAvailability(queueAvailable),
            swipeRightAction = swipeRightAction().withQueueAvailability(queueAvailable),
            isLiked = isLiked(ytSong.key),
            inPlaylist = inPlaylist(ytSong.key),
            itemSelector = itemSelector,
            navController = navController,
            onClick = { onClick(song, ytSong, row.occurrence) },
        )
    }
}
