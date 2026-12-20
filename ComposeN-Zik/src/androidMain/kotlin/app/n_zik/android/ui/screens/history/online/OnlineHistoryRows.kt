package app.n_zik.android.ui.screens.history.online

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import app.n_zik.android.components.ui.header.HeaderIconAction
import app.n_zik.android.components.ui.swipe.SwipeablePlaylistItem
import app.n_zik.android.components.ui.swipe.playlistSwipeDownload
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.enums.HistoryType
import app.n_zik.android.enums.PlaylistSwipeAction
import app.n_zik.android.models.Info
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.streaming.committedExplicitMarker
import app.n_zik.android.playback.services.streaming.isExplicitForPlayback
import app.n_zik.android.ui.items.SongItem
import app.n_zik.android.ui.items.SongItemPlaceholder
import app.n_zik.android.ui.screens.history.HistorySectionTitle
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.utils.asSong
import app.n_zik.innertube.requests.HistoryPage

internal fun MediaItem.visibleInOnlineHistory(parental: Boolean, stored: Map<String, Song>?): Boolean {
    if (!parental) return true
    if (stored == null) return false
    return isExplicitForPlayback(stored[mediaId]?.title?.committedExplicitMarker(), this) != true
}

internal fun HistoryType.showsHistorySort() = this == HistoryType.History

internal fun showEmptyHistory(loading: Boolean, failed: Boolean, searching: Boolean, noRows: Boolean) =
    noRows && !loading && !failed && !searching

@androidx.annotation.OptIn(UnstableApi::class)
internal fun historyDownloadState(state: Int?) =
    if (state == Download.STATE_COMPLETED) DownloadedStateMedia.DOWNLOADED
    else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED

internal class OnlineHistoryRow(val event: HistoryPage.Event, val mediaItem: MediaItem)

@kotlin.OptIn(ExperimentalFoundationApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
internal fun LazyListScope.onlineHistoryRows(
    sections: List<Pair<String, List<OnlineHistoryRow>>>,
    history: YouTubeHistoryState,
    forceShimmer: Boolean,
    contentAlpha: () -> Float,
    navController: NavController,
    downloadsMapState: () -> Map<String, Download>,
    storedOnlineHistorySongs: () -> Map<String, Song>,
    onlineHistoryCredits: () -> Map<String, List<Info>>,
    likeStatesMap: () -> Map<String, Boolean?>,
    playlistStatesMap: () -> Map<String, Boolean>,
    swipeLeftAction: () -> PlaylistSwipeAction,
    swipeRightAction: () -> PlaylistSwipeAction,
    onPlayNext: (MediaItem) -> Unit,
    onEnqueue: (MediaItem) -> Unit,
    onPlay: (MediaItem) -> Unit,
    recordQuery: () -> Unit,
    showSongMenu: (Song, MediaItem) -> Unit,
) {
    sections.forEach { (sectionTitle, sectionSongs) ->
        stickyHeader {
            HistorySectionTitle(
                title = sectionTitle,
                modifier = Modifier.graphicsLayer { if (!forceShimmer) alpha = contentAlpha() },
                shimmer = forceShimmer,
            )
        }

        items(
            items = sectionSongs,
            key = { "youtube-history-${it.event.position}" },
            contentType = { "youtube-history" },
        ) { row ->
            val mediaItem = row.mediaItem
            if (forceShimmer) {
                val song = mediaItem.asSong
                SongItemPlaceholder(title = song.title, artist = song.cleanArtistsText())
                return@items
            }
            Box(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .graphicsLayer { alpha = contentAlpha() }
            ) {
                val state = downloadsMapState()[mediaItem.mediaId]?.state ?: Download.STATE_STOPPED
                SwipeablePlaylistItem(
                    mediaItem = mediaItem,
                    onDownload = playlistSwipeDownload(mediaItem),
                    onPlayNext = {
                        onPlayNext(mediaItem)
                    },
                    onEnqueue = {
                        onEnqueue(mediaItem)
                    },
                    downloadStateParam = state,
                    downloadedStateMediaParam = historyDownloadState(state),
                    swipeLeftActionParam = swipeLeftAction(),
                    swipeRightActionParam = swipeRightAction()
                ) {
                    val historySong = resolveSongDisplayMetadata(
                        mediaItem.asSong, storedOnlineHistorySongs()[mediaItem.mediaId],
                    )
                    SongItem(
                        song = historySong,
                        observeStoredMetadata = false,
                        artistCredits = onlineHistoryCredits()[historySong.id].orEmpty(),
                        sourceMediaItem = { mediaItem },
                        isLiked = likeStatesMap()[mediaItem.asSong.id],
                        inPlaylist = playlistStatesMap()[mediaItem.asSong.id],
                        navController = navController,
                        trailingContent = {
                            if (history.page?.canRemove(row.event) == true && !history.didRefreshFail) {
                                HeaderIconAction(
                                    onClick = { history.requestRemoval(row.event, sectionTitle) },
                                    icon = R.drawable.trash,
                                    color = colorPalette().textSecondary,
                                    enabled = !history.isLoading,
                                    contentDescription = stringResource(R.string.history_youtube_remove),
                                )
                            }
                        },

                        onClick = {
                            recordQuery()
                            onPlay(mediaItem)
                        },
                        onLongClick = {
                            showSongMenu(historySong, mediaItem)
                        }
                    )
                }
            }
        }
    }
}
