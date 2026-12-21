package app.n_zik.android.feature.history.screen.local

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.design.swipe.playlistSwipeDownload
import app.n_zik.android.data.database.ext.EventWithSong
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.models.Song
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.feature.history.screen.list.HistorySectionTitle
import app.n_zik.android.feature.history.screen.activity.HistoryActivity
import app.n_zik.android.feature.history.screen.activity.historyActivityRows
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface

@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.localHistoryRows(
    events: Map<out String?, List<EventWithSong>>,
    activity: List<HistoryActivity>?,
    expanded: Set<String>,
    toggle: (String) -> Unit,
    forceShimmer: Boolean,
    contentAlpha: () -> Float,
    navController: NavController,
    isLiked: (String) -> Boolean?,
    inPlaylist: (String) -> Boolean?,
    downloadState: (String) -> Int,
    downloadedState: (String) -> DownloadedStateMedia,
    swipeLeftAction: () -> PlaylistSwipeAction,
    swipeRightAction: () -> PlaylistSwipeAction,
    onPlayNext: (MediaItem) -> Unit,
    onEnqueue: (MediaItem) -> Unit,
    onPlay: (Song) -> Unit,
) {
    val songRow: @Composable LazyItemScope.(Song) -> Unit = songRow@{ song ->
        if (forceShimmer) {
            SongItemPlaceholder(title = song.title, artist = song.cleanArtistsText())
            return@songRow
        }
        Box(
            modifier = Modifier
                .then(if (activity == null) Modifier.animateItem() else Modifier)
                .fillMaxWidth()
                .graphicsLayer { alpha = contentAlpha() }
        ) {
            val mediaItem = song.asMediaItem.fromSurface(PlaybackSurface.History)
            SwipeablePlaylistItem(
                mediaItem = mediaItem,
                onDownload = playlistSwipeDownload(mediaItem),
                onPlayNext = {
                    onPlayNext(mediaItem)
                },
                onEnqueue = {
                    onEnqueue(mediaItem)
                },
                downloadStateParam = downloadState(song.id),
                downloadedStateMediaParam = downloadedState(song.id),
                swipeLeftActionParam = swipeLeftAction(),
                swipeRightActionParam = swipeRightAction()
            ) {
                SongItem(
                    song = song,
                    sourceMediaItem = { mediaItem },
                    isLiked = isLiked(song.id),
                    inPlaylist = inPlaylist(song.id),
                    navController = navController,
                    modifier = Modifier,

                    onClick = {
                        onPlay(song)
                    }
                )
            }
        }
    }
    if (activity != null) {
        historyActivityRows(activity, expanded, toggle, forceShimmer, songRow)
        return
    }
    events.forEach { (headerStr, details) ->
        if (headerStr != "") stickyHeader {
            HistorySectionTitle(
                title = headerStr ?: stringResource(R.string.common_unknown),
                modifier = Modifier.graphicsLayer { if (!forceShimmer) alpha = contentAlpha() },
                shimmer = forceShimmer,
            )
        }

        items(
            items = details,
            key = { it.event.id }
        ) { event ->
            songRow(event.song)
        }
    }
}
