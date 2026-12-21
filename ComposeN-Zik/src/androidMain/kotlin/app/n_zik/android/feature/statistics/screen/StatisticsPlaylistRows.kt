package app.n_zik.android.feature.statistics.screen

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
import app.n_zik.android.feature.library.playlists.menu.local.LocalPlaylistItemMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerFade
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.design.items.ItemArtworkPlaceholder
import app.n_zik.android.design.items.PlaylistItem
import app.n_zik.android.design.items.PlaylistItemPlaceholder
import app.n_zik.android.design.items.rememberPlaylistSongThumbnails
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.design.helpers.ui.semiBold

@OptIn(ExperimentalFoundationApi::class)
internal fun LazyGridScope.statisticsPlaylistRows(
    rowFade: ShimmerRows,
    rowModifier: Modifier,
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
        key = { index -> if (forceShimmer) "stats-playlist-preview:$index" else playlists[index].playlist.id },
    ) {
        if (forceShimmer) {
            LazyShimmer(rowFade) {
                RankedStatisticsCard(playlistThumbnailSizeDp, thumbnailShape(), it + 1) {
                    PlaylistItemPlaceholder(
                        playlistThumbnailSizeDp, alternative = true, showChannel = false,
                        title = playlists[it].playlist.name,
                    )
                }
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
                    if (thumbnails != null && thumbnails.size in 1..3) {
                        ImageCacheFactory.AsyncImage(
                            shape = null,
                            thumbnailUrl = thumbnails.first(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            onError = {error ->
                                Timber.tag("StatisticsPage").e("Failed AsyncImage in PlaylistItem ${error.result.throwable.javaClass.simpleName}")
                            }
                        )
                    } else if (thumbnails != null && thumbnails.size >= 4) {
                        // Size quadrants from the measured card width to avoid seams.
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
                    ShimmerFade(thumbnails == null) {
                        ItemArtworkPlaceholder(playlistThumbnailSizeDp, card = true, shape = thumbnailShape())
                    }
                }
            },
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
            modifier = rowModifier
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
