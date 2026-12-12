package app.n_zik.android.ui.screens.playlist

import androidx.media3.common.MediaItem
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.components.ui.CollectionSmartShuffle
import app.n_zik.android.components.ui.CollectionRecommendationSong
import app.n_zik.android.components.SongItem
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.enums.PlaylistSwipeAction
import app.n_zik.android.models.Song
import app.n_zik.android.ui.components.SwipeablePlaylistItem
import app.n_zik.android.utils.asMediaItem
import app.n_zik.innertube.Innertube

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OnlinePlaylistTrackRow(
    song: Song,
    sourceSong: Innertube.SongItem,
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
        mediaItem = sourceSong.asMediaItem,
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
            sourceMediaItem = { sourceSong.asMediaItem },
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
    smartShuffle: CollectionSmartShuffle,
    navController: NavController,
    itemSelector: ItemSelector<Song>,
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
    items(
        items = trackRows,
        key = PlaylistDisplayRow::key,
        contentType = { "song" },
    ) { row ->
        row.source.recommendation?.let { recommendation ->
            CollectionRecommendationSong(
                recommendation, smartShuffle, navController, itemSelector.isActive, Modifier.animateItem(),
                displaySong = row.song,
                playbackTracks = recommendationPlayback,
            )
            return@items
        }
        val ytSong = requireNotNull(row.source.original).value
        val song = row.song
        val queueAvailable = canQueueRow(ytSong)
        OnlinePlaylistTrackRow(
            song = song,
            sourceSong = ytSong,
            modifier = Modifier.animateItem(),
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
