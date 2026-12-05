package app.n_zik.android.ui.screens.statistics

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavController
import timber.log.Timber

import app.n_zik.android.cleanPrefix
import app.n_zik.android.colorPalette
import app.n_zik.android.components.menu.playlist.LocalPlaylistItemMenu
import app.n_zik.android.components.navigation.onlinePlaylistRoute
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.thumbnailShape
import app.n_zik.android.typography
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.ui.items.ItemArtworkPlaceholder
import app.n_zik.android.ui.items.PlaylistItem
import app.n_zik.android.ui.items.PlaylistItemPlaceholder
import app.n_zik.android.ui.items.rememberPlaylistSongThumbnails
import app.n_zik.android.ui.styling.onOverlay
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.center
import app.n_zik.android.utils.color
import app.n_zik.android.utils.semiBold

@OptIn(ExperimentalFoundationApi::class)
internal fun LazyGridScope.statisticsPlaylistRows(
    playlists: List<PlaylistPreview>,
    playlistThumbnailSizeDp: Dp,
    playlistThumbnailSizePx: Int,
    forceShimmer: Boolean,
    disableScrollingText: () -> Boolean,
    navController: NavController,
    menuState: MenuState,
) {
    items(
        count = playlists.count(),
        key = { index -> playlists[index].playlist.id },
    ) {
        if (forceShimmer) {
            RankedStatisticsCard(playlistThumbnailSizeDp, thumbnailShape(), it + 1) {
                PlaylistItemPlaceholder(
                    playlistThumbnailSizeDp, alternative = true, showChannel = false,
                    title = playlists[it].playlist.name,
                )
            }
            return@items
        }
        val thumbnails = rememberPlaylistSongThumbnails(
            playlists[it].playlist.id,
            playlistThumbnailSizePx / 2,
        )

        PlaylistItem(
            thumbnailContent = {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Base ThumbnailRenderer contract: four covers render
                    // the two-by-two collage, one to three a single
                    // full-size cover, zero nothing.
                    if (thumbnails == null) {
                        ItemArtworkPlaceholder(playlistThumbnailSizeDp, card = true, shape = thumbnailShape())
                    } else if (thumbnails.size in 1..3) {
                        ImageCacheFactory.AsyncImage(
                            shape = null,
                            thumbnailUrl = thumbnails.first(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            onError = {error ->
                                Timber.tag("StatisticsPage").e("Failed AsyncImage in PlaylistItem ${error.result.throwable.javaClass.simpleName}")
                            }
                        )
                    } else if (thumbnails.size >= 4) {
                        // The quadrants are sized from the actual container
                        // (like the base ThumbnailRenderer): the card can be
                        // wider than playlistThumbnailSizeDp, a fixed Dp
                        // left visible gaps around the four covers.
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                        ) {
                            val halfWidth = maxWidth / 2
                            val halfHeight = maxHeight / 2
                            listOf(
                                Alignment.TopStart,
                                Alignment.TopEnd,
                                Alignment.BottomStart,
                                Alignment.BottomEnd
                            ).forEachIndexed { index, alignment ->
                                val thumbnail = thumbnails.getOrNull(index)
                                if (thumbnail != null)
                                    ImageCacheFactory.AsyncImage(
                                        shape = null,
                                        thumbnailUrl = thumbnail,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .align(alignment)
                                            .size(halfWidth, halfHeight),
                                        onError = {error ->
                                            Timber.tag("StatisticsPage").e("Failed AsyncImage 1 in PlaylistItem ${error.result.throwable.javaClass.simpleName}")
                                        }
                                    )
                            }
                        }
                    }
                }
            },
                // Rank number as caller overlay: sits on top of the
                // base composable's dark scrim instead of carrying
                // its own (avoids a double scrim).
                thumbnailOverlay = {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = "${it + 1}",
                            style = typography().s.semiBold.center.color(colorPalette().onOverlay),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                songCount = playlists[it].songCount,
                name = playlists[it].playlist.name,
                channelName = null,
                thumbnailSizeDp = playlistThumbnailSizeDp,
                alternative = true,
                isYoutubePlaylist = playlists[it].playlist.isYoutubePlaylist,
                modifier = Modifier
                .clip(uiRoundnessShape()).combinedClickable(
                    onClick = {
                        val playlistId: String = playlists[it].playlist.id.toString()
                        if ( playlistId.isEmpty() ) return@combinedClickable    // Fail-safe??

                        val pBrowseId: String = cleanPrefix(playlists[it].playlist.browseId ?: "")
                        val route: String =
                            if ( pBrowseId.isNotEmpty() )
                                onlinePlaylistRoute(pBrowseId)
                            else
                                "${NavRoutes.localPlaylist.name}/$playlistId"

                        navController.navigate(route = route)
                    },
                    onLongClick = {
                        menuState.display {
                            LocalPlaylistItemMenu(
                                navController = navController,
                                playlistPreview = playlists[it]
                            ).MenuComponent()
                        }
                    }
                ),
            disableScrollingText = disableScrollingText()
        )
    }
}
