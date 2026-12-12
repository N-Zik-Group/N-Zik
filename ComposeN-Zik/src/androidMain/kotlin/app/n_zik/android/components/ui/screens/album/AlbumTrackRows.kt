package app.n_zik.android.components.ui.screens.album

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.components.SongItem
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.components.ui.CollectionRecommendationSong
import app.n_zik.android.components.ui.CollectionSmartShuffle
import app.n_zik.android.components.ui.CollectionTrackRow
import app.n_zik.android.components.ui.screens.CollectionRetryStatus
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.enums.PlaylistSwipeAction
import app.n_zik.android.models.Song
import app.n_zik.android.typography
import app.n_zik.android.ui.components.SwipeablePlaylistItem
import app.n_zik.android.ui.items.SongItemPlaceholders
import app.n_zik.android.utils.align
import app.n_zik.android.utils.semiBold

@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.albumTrackRows(
    showTitle: Boolean,
    initialSongsLoading: Boolean,
    forceSongPlaceholders: Boolean,
    trackRows: List<CollectionTrackRow<IndexedValue<Song>>>,
    sectionTextModifier: Modifier,
    smartShuffle: CollectionSmartShuffle,
    itemSelector: ItemSelector<Song>,
    navController: NavController,
    browseId: String,
    albumTitle: () -> String?,
    thumbnailSizeDp: Dp,
    albumMediaItem: (Song) -> MediaItem,
    playbackTracks: () -> List<MediaItem>,
    isLiked: (String) -> Boolean?,
    inPlaylist: (String) -> Boolean?,
    downloadState: (String) -> Int,
    downloadedState: (String) -> DownloadedStateMedia,
    swipeLeftAction: () -> PlaylistSwipeAction,
    swipeRightAction: () -> PlaylistSwipeAction,
    onPlayNext: (MediaItem) -> Unit,
    onEnqueue: (MediaItem) -> Unit,
    onPlay: (Int) -> Unit,
) {
    if (showTitle) item("songsTitle") {
        BasicText(
            text = stringResource(R.string.library_songs_title),
            style = typography().m.semiBold.align(TextAlign.Start),
            modifier = sectionTextModifier.fillMaxWidth().animateItem()
        )
    }

    if (initialSongsLoading) item("album-songs-preview") {
        SongItemPlaceholders(count = 4, showThumbnail = false)
    } else itemsIndexed(
        items = trackRows,
        key = { _, track -> track.key { it.value.id } }
    ) { _, row ->
        row.recommendation?.let { recommendation ->
            CollectionRecommendationSong(
                recommendation, smartShuffle, navController, itemSelector.isActive, Modifier.animateItem(),
            ) { playbackTracks() }
            return@itemsIndexed
        }
        val (visibleIndex, track) = requireNotNull(row.original)
        val (index, song) = track
        if (forceSongPlaceholders) {
            AlbumTrackPlaceholder(index + 1, song)
            return@itemsIndexed
        }

        SwipeablePlaylistItem(
            mediaItem = albumMediaItem(song),
            modifier = Modifier.animateItem(),
            onPlayNext = {
                onPlayNext(albumMediaItem(song))
            },
            onEnqueue = { onEnqueue(albumMediaItem(song)) },
            downloadStateParam = downloadState(song.id),
            downloadedStateMediaParam = downloadedState(song.id),
            swipeLeftActionParam = swipeLeftAction(),
            swipeRightActionParam = swipeRightAction()
        ) {
            SongItem(
                song = song,
                isLiked = isLiked(song.id),
                inPlaylist = inPlaylist(song.id),
                itemSelector = itemSelector,
                navController = navController,
                playbackAlbumId = browseId,
                playbackAlbumTitle = albumTitle(),
                showThumbnail = false,

                thumbnailOverlay = {
                    AlbumTrackNumber(index + 1, thumbnailSizeDp)
                },
                onClick = { onPlay(visibleIndex) }
            )
        }
    }

}

internal fun LazyListScope.albumIncompleteStatus(availableTracks: Int, onRetry: () -> Unit) {
    item("album_load_incomplete") {
        CollectionRetryStatus(
            message = pluralStringResource(R.plurals.album_load_incomplete, availableTracks, availableTracks),
            onRetry = onRetry,
        )
    }
}
