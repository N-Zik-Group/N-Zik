package app.n_zik.android.feature.library.albums.screen.tracks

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
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.collection.CollectionRecommendationSong
import app.n_zik.android.design.collection.CollectionRetryStatus
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.CollectionTrackRow
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.swipe.SwipeableContent
import app.n_zik.android.feature.library.options.AlbumSwipeAction
import app.n_zik.android.models.Song
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholders
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.helpers.ui.align
import app.n_zik.android.design.helpers.ui.semiBold

internal fun AlbumSwipeAction.trackIcon(bookmarkIcon: Int): Int? =
    if (this == AlbumSwipeAction.Bookmark) bookmarkIcon else getStateIcon(null)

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
    bookmark: MenuIcon,
    swipeLeftAction: AlbumSwipeAction,
    swipeRightAction: AlbumSwipeAction,
    onPlayNext: (MediaItem) -> Unit,
    onEnqueue: (MediaItem) -> Unit,
    rowFade: ShimmerRows = ShimmerRows(null, 0),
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
        LazyShimmer(rowFade) { SongItemPlaceholders(count = 4, showThumbnail = false) }
    } else itemsIndexed(
        items = trackRows,
        key = { _, track -> track.key { it.value.id } }
    ) { rowIndex, row ->
        row.recommendation?.let { recommendation ->
            CollectionRecommendationSong(
                recommendation, smartShuffle, navController, itemSelector.isActive, rowFade.modifier(rowIndex).animateItem(fadeInSpec = null),
            ) { playbackTracks() }
            return@itemsIndexed
        }
        val (visibleIndex, track) = requireNotNull(row.original)
        val (index, song) = track
        if (forceSongPlaceholders) {
            AlbumTrackPlaceholder(index + 1, song)
            return@itemsIndexed
        }

        fun swipe(action: AlbumSwipeAction) {
            when (action) {
                AlbumSwipeAction.PlayNext -> onPlayNext(albumMediaItem(song))
                AlbumSwipeAction.Enqueue -> onEnqueue(albumMediaItem(song))
                AlbumSwipeAction.Bookmark -> bookmark.onShortClick()
                AlbumSwipeAction.NoAction -> Unit
            }
        }

        SwipeableContent(
            swipeToLeftIcon = swipeLeftAction.trackIcon(bookmark.iconId),
            swipeToRightIcon = swipeRightAction.trackIcon(bookmark.iconId),
            onSwipeToLeft = { swipe(swipeLeftAction) },
            onSwipeToRight = { swipe(swipeRightAction) },
            modifier = rowFade.modifier(rowIndex).animateItem(fadeInSpec = null),
        ) {
            SongItem(
                song = song,
                isLiked = isLiked(song.id),
                inPlaylist = inPlaylist(song.id),
                itemSelector = itemSelector,
                navController = navController,
                sourceMediaItem = { albumMediaItem(song) },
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
