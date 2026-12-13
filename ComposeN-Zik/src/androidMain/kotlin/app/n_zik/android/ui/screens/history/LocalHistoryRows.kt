package app.n_zik.android.ui.screens.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.components.SongItem
import app.n_zik.android.core.database.ext.EventWithSong
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.enums.PlaylistSwipeAction
import app.n_zik.android.models.Song
import app.n_zik.android.ui.components.SwipeablePlaylistItem
import app.n_zik.android.ui.components.playlistSwipeDownload
import app.n_zik.android.ui.items.SongItemPlaceholder
import app.n_zik.android.utils.asMediaItem

@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.localHistoryRows(
    events: Map<out String?, List<EventWithSong>>,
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
            if (forceShimmer) {
                SongItemPlaceholder(title = event.song.title, artist = event.song.cleanArtistsText())
                return@items
            }
            Box(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .graphicsLayer { alpha = contentAlpha() }
            ) {
                val mediaItem = event.song.asMediaItem
                SwipeablePlaylistItem(
                    mediaItem = mediaItem,
                    onDownload = playlistSwipeDownload(mediaItem),
                    onPlayNext = {
                        onPlayNext(mediaItem)
                    },
                    onEnqueue = {
                        onEnqueue(mediaItem)
                    },
                    downloadStateParam = downloadState(event.song.id),
                    downloadedStateMediaParam = downloadedState(event.song.id),
                    swipeLeftActionParam = swipeLeftAction(),
                    swipeRightActionParam = swipeRightAction()
                ) {
                    SongItem(
                        song = event.song,
                        isLiked = isLiked(event.song.id),
                        inPlaylist = inPlaylist(event.song.id),
                        navController = navController,
                        modifier = Modifier,

                        onClick = {
                            onPlay(event.song)
                        }
                    )
                }
            }
        }
    }
}
