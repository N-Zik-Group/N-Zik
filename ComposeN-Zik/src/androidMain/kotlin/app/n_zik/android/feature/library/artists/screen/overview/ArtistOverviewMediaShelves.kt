package app.n_zik.android.feature.library.artists.screen.overview

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.feature.library.artists.menu.OnlineArtistItemMenu
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistItemMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.player.video.menu.VideoItemMenu
import app.n_zik.android.app.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.feature.library.artists.screen.playback.ArtistPlaybackSource
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.AlbumItemPlaceholder
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.items.ArtistItemPlaceholder
import app.n_zik.android.design.items.PlaylistItem
import app.n_zik.android.design.items.PlaylistItemPlaceholder
import app.n_zik.android.design.items.VideoItem
import app.n_zik.android.design.items.VideoItemPlaceholder
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.innertube.Innertube

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
internal fun LazyListScope.artistOverviewMediaShelves(
    source: ArtistPlaybackSource,
    sectionTitle: String,
    sectionAlbums: List<Innertube.AlbumItem>,
    sectionPlaylists: List<Innertube.PlaylistItem>,
    sectionVideos: List<Innertube.VideoItem>,
    sectionArtists: List<Innertube.ArtistItem>,
    albumThumbnailSizeDp: Dp,
    albumThumbnailSizePx: Int,
    forceShimmer: Boolean,
    disableScrollingText: Boolean,
    navController: NavController,
    menuState: MenuState,
    hapticFeedback: HapticFeedback,
    binder: PlayerServiceModern.Binder?,
) {
    if (sectionAlbums.isNotEmpty()) {
        item(key = "artist-albums:${sectionTitle}") {
            LazyRow(modifier = Modifier.animateItem()) {
                items(
                    items = sectionAlbums,
                    key = Innertube.AlbumItem::key
                ) { album ->
                    if (forceShimmer) {
                        AlbumItemPlaceholder(
                            albumThumbnailSizeDp, alternative = true, title = album.title,
                            metadataLines = if (album.year.isNullOrBlank()) 0 else 1,
                            metadata = album.year?.let(::listOf),
                        )
                    } else AlbumItem(
                        album = album,
                        alternative = true,
                        thumbnailSizePx = albumThumbnailSizePx,
                        thumbnailSizeDp = albumThumbnailSizeDp,
                        disableScrollingText = disableScrollingText,
                        modifier = Modifier.animateItem().clip(uiRoundnessShape()).combinedClickable(
                            onClick = {
                                navController.navigate("${NavRoutes.album.name}/${album.key}")
                            },
                            onLongClick = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuState.display {
                                    OnlineAlbumItemMenu(
                                        navController = navController,
                                        album = album
                                    ).MenuComponent()
                                }
                            }
                        )
                    )
                }
            }
        }
    }

    if (sectionPlaylists.isNotEmpty()) {
        item(key = "artist-playlists:${sectionTitle}") {
            LazyRow(modifier = Modifier.animateItem()) {
                items(
                    items = sectionPlaylists,
                    key = Innertube.PlaylistItem::key
                ) { playlist ->
                    if (forceShimmer) {
                        PlaylistItemPlaceholder(
                            albumThumbnailSizeDp, alternative = true,
                            showTitle = playlist.title != null, title = playlist.title,
                            showChannel = playlist.channel?.name != null, channel = playlist.channel?.name,
                        )
                    } else PlaylistItem(
                        playlist = playlist,
                        alternative = true,
                        thumbnailSizePx = albumThumbnailSizePx,
                        thumbnailSizeDp = albumThumbnailSizeDp,
                        disableScrollingText = disableScrollingText,
                        modifier = Modifier.animateItem().clip(uiRoundnessShape()).combinedClickable(
                            onClick = { navController.navigate(onlinePlaylistRoute(playlist.key)) },
                            onLongClick = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuState.display {
                                    OnlinePlaylistItemMenu(
                                        navController = navController,
                                        playlist = playlist
                                    ).MenuComponent()
                                }
                            }
                        )
                    )
                }
            }
        }
    }

    if (sectionVideos.isNotEmpty()) {
        item(key = "artist-videos:${sectionTitle}") {
            val videoKeys = remember(sectionVideos) { sectionVideos.map(Innertube.VideoItem::key) }
            val videoLikeStatesMap by remember(videoKeys) {
                LikeStateManager.getLikeStates(videoKeys)
            }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
            LazyRow(modifier = Modifier.animateItem()) {
                items(
                    items = sectionVideos,
                    key = Innertube.VideoItem::key
                ) { video ->
                    if (forceShimmer) {
                        VideoItemPlaceholder(72.dp, 128.dp, alternative = true, video = video)
                    } else VideoItem(
                        video = video,
                        thumbnailHeightDp = 72.dp,
                        thumbnailWidthDp = 128.dp,
                        alternative = true,
                        likeState = videoLikeStatesMap[video.key],
                        disableScrollingText = disableScrollingText,
                        modifier = Modifier.animateItem().clip(uiRoundnessShape()).combinedClickable(
                            onLongClick = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuState.display {
                                    VideoItemMenu(
                                        navController = navController,
                                        mediaItem = source.tag(video.asMediaItem)
                                    ).MenuComponent()
                                }
                            },
                            onClick = {
                                binder?.stopRadio()
                                binder?.player?.forcePlay(source.tag(video.asMediaItem))
                            }
                        )
                    )
                }
            }
        }
    }

    if (sectionArtists.isNotEmpty()) {
        item(key = "artist-artists:${sectionTitle}") {
            LazyRow(modifier = Modifier.animateItem()) {
                items(
                    items = sectionArtists,
                    key = Innertube.ArtistItem::key
                ) { artist ->
                    if (forceShimmer) {
                        ArtistItemPlaceholder(
                            albumThumbnailSizeDp, alternative = true, title = artist.title,
                            showSubscribers = artist.subscribersCountText != null,
                            subscribers = artist.subscribersCountText,
                        )
                    } else ArtistItem(
                        artist = artist,
                        alternative = true,
                        thumbnailSizePx = albumThumbnailSizePx,
                        thumbnailSizeDp = albumThumbnailSizeDp,
                        disableScrollingText = disableScrollingText,
                        modifier = Modifier.animateItem().clip(uiRoundnessShape()).combinedClickable(
                            onClick = { navController.navigate("${NavRoutes.artist.name}/${artist.key}") },
                            onLongClick = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuState.display {
                                    OnlineArtistItemMenu(
                                        navController = navController,
                                        artist = artist
                                    ).MenuComponent()
                                }
                            }
                        )
                    )
                }
            }
        }
    }
}
