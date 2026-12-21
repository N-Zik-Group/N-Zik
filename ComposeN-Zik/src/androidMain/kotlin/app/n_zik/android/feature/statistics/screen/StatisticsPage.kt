package app.n_zik.android.feature.statistics.screen

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.map
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.menu.AlbumItemMenu
import app.n_zik.android.feature.library.artists.menu.LocalArtistItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.metadata.components.insights.RankedInsightsSongPlaceholder
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.design.buttons.text.ButtonsRow
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.design.swipe.playlistSwipeDownload
import app.n_zik.android.feature.library.options.MaxStatisticsItems
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.feature.library.options.StatisticsCategory
import app.n_zik.android.feature.library.options.StatisticsType
import app.n_zik.android.design.header.HeaderWithIcon
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.AlbumItemPlaceholder
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.items.ArtistItemPlaceholder
import app.n_zik.android.design.items.PlaylistItemPlaceholder
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.styling.px
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.data.youtube.actions.UpdateYoutubeAlbum
import app.n_zik.android.data.youtube.actions.UpdateYoutubeArtist
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.playback.controls.forcePlayAtIndex
import app.n_zik.android.core.formatting.formatAsTime
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.data.settings.maxStatisticsItemsCustomValueKey
import app.n_zik.android.data.settings.maxStatisticsItemsKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.data.settings.showStatsListeningTimeKey
import app.n_zik.android.data.settings.statisticsCategoryKey


@ExperimentalTextApi
@SuppressLint("SuspiciousIndentation")
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalComposeUiApi
@UnstableApi
@Composable
fun StatisticsPage(
    navController: NavController,
    statisticsType: StatisticsType,
    topContentInsetProvider: () -> Dp,
) {
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current

    val albumThumbnailSizeDp = 108.dp
    val albumThumbnailSizePx = albumThumbnailSizeDp.px
    val artistThumbnailSizeDp = 92.dp
    val artistThumbnailSizePx = artistThumbnailSizeDp.px
    val playlistThumbnailSizeDp = 108.dp
    val playlistThumbnailSizePx = playlistThumbnailSizeDp.px



    val showStatsListeningTime by rememberPreference(showStatsListeningTimeKey, true)
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    val context = LocalContext.current

    val thumbnailSizeDp = Dimensions.thumbnails.song
    val thumbnailSize = thumbnailSizeDp.px

    val maxStatisticsItems by rememberPreference( maxStatisticsItemsKey, MaxStatisticsItems.`10` )
    val maxStatisticsItemsCustomValue by rememberPreference( maxStatisticsItemsCustomValueKey, 10 )
    val from = remember( statisticsType ) { statisticsType.timeStampInMillis() }

    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)

    val limit = maxStatisticsItems.toInt(maxStatisticsItemsCustomValue)
    val data = collectStatisticsPageData(from, limit, parentalControlEnabled)
    val songs = data.songResults.orEmpty()
    val artists = data.artistResults.orEmpty()
    val albums = data.albumResults.orEmpty()
    val playlists = data.playlistResults.orEmpty()

    var statisticsCategory by rememberPreference(
        statisticsCategoryKey,
        StatisticsCategory.Songs
    )
    val buttonsList = listOf(
        StatisticsCategory.Songs to StatisticsCategory.Songs.text,
        StatisticsCategory.Artists to StatisticsCategory.Artists.text,
        StatisticsCategory.Albums to StatisticsCategory.Albums.text,
        StatisticsCategory.Playlists to StatisticsCategory.Playlists.text
    )
    val forceShimmer = forceLoadingShimmerPreview()
    val categoryLoading = when (statisticsCategory) {
        StatisticsCategory.Songs -> data.songResults == null
        StatisticsCategory.Artists -> data.artistResults == null
        StatisticsCategory.Albums -> data.albumResults == null
        StatisticsCategory.Playlists -> data.playlistResults == null
    }

    val rowFade = rememberShimmerRows(categoryLoading || forceShimmer, 0)
    val rowModifier = rowFade.modifier(0)

    Box(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
    ) {
        CompositionLocalProvider(LocalDownloadStatesMap provides data.downloadStatesMap) {
            val lazyGridState = rememberLazyGridState()
            LazyVerticalGrid(
                state = lazyGridState,
                columns = GridCells.Adaptive(
                    if(statisticsCategory == StatisticsCategory.Songs) 200.dp else playlistThumbnailSizeDp
                ),
                contentPadding = rememberPageChromeContentPadding(
                    base = PaddingValues(bottom = Dimensions.bottomSpacer),
                    topInsetProvider = topContentInsetProvider,
                ),
                modifier = Modifier
                    .background(colorPalette().background0)
                    .fillMaxSize()
            ) {

                item(
                    key = "header",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    HeaderWithIcon(
                        title = statisticsType.text,
                        iconId = statisticsType.iconId,
                        enabled = true,
                        showIcon = true,
                        modifier = Modifier,
                        onClick = {}
                    )
                }

                item(
                    key = "header_tabs",
                    span = { GridItemSpan(maxLineSpan) }
                ) {

                    ButtonsRow(
                        chips = buttonsList,
                        currentValue = statisticsCategory,
                        onValueUpdate = { statisticsCategory = it },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)
                    )

                }

                val isCurrentListEmpty = when (statisticsCategory) {
                    StatisticsCategory.Songs -> songs.isEmpty()
                    StatisticsCategory.Artists -> artists.isEmpty()
                    StatisticsCategory.Albums -> albums.isEmpty()
                    StatisticsCategory.Playlists -> playlists.isEmpty()
                }



                if (statisticsCategory == StatisticsCategory.Songs) {

                        if (showStatsListeningTime)
                            item(
                                key = "headerListeningTime",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                val title = data.distinctSongsPlayedCount?.let { count ->
                                    pluralStringResource(R.plurals.statistics_songs_heard_count, count, count)
                                }
                                val summary = data.totalPlayTimes?.let { duration ->
                                    stringResource(R.string.statistics_time_spent_format, formatAsTime(duration))
                                }
                                StatisticsListeningSummary(title, summary, forceShimmer)
                            }


                    items(
                        count = songs.count(),
                        key = { index -> if (forceShimmer) "stats-songs-preview:$index" else songs[index].id }
                    ) {
                        if (forceShimmer) {
                            LazyShimmer(rowFade) {
                                RankedInsightsSongPlaceholder(songs[it], it + 1)
                            }
                            return@items
                        }
                        val mediaItem = songs[it].asMediaItem
                        SwipeablePlaylistItem(
                            modifier = rowModifier,
                            mediaItem = mediaItem,
                            onDownload = playlistSwipeDownload(mediaItem),
                            onPlayNext = { binder?.player.playNextFromSwipe(mediaItem.fromSurface(PlaybackSurface.Statistics)) },
                            onEnqueue = { binder?.player?.enqueueFromSwipe(mediaItem.fromSurface(PlaybackSurface.Statistics)) }
                        ) {
                            SongItem(
                                song = songs[it],
                                sourceMediaItem = { mediaItem.fromSurface(PlaybackSurface.Statistics) },
                                isLiked = data.likeStatesMap[songs[it].id],
                                inPlaylist = data.playlistStatesMap[songs[it].id],
                                navController = navController,
                                onClick = {
                                    binder?.stopRadio()
                                    binder?.player?.forcePlayAtIndex(
                                        songs.map { it.asMediaItem.fromSurface(PlaybackSurface.Statistics) },
                                        it
                                    )
                                },
                                thumbnailOverlay = {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(thumbnailShape())
                                            .background(colorPalette().overlay)
                                    ) {
                                        BasicText(
                                            text = "${it + 1}",
                                            style = typography().s.semiBold.center.color(colorPalette().onOverlay),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }

                if (statisticsCategory == StatisticsCategory.Artists)
                    items(
                        count = artists.count(),
                        key = { index -> if (forceShimmer) "stats-artists-preview:$index" else artists[index].id },
                    ) {
                        if (forceShimmer) {
                            LazyShimmer(rowFade) {
                                val artist = artists[it]
                                RankedStatisticsCard(artistThumbnailSizeDp, artistThumbnailShape(), it + 1) {
                                    ArtistItemPlaceholder(artistThumbnailSizeDp, alternative = true, title = artist.name)
                                }
                            }
                            return@items
                        }

                        if (artists[it].thumbnailUrl.toString() == "null")
                            UpdateYoutubeArtist(artists[it].id)

                        ArtistItem(
                            artist = artists[it],
                            thumbnailSizePx = artistThumbnailSizePx,
                            thumbnailSizeDp = artistThumbnailSizeDp,
                            alternative = true,
                            bookmarkState = data.artistBookmarkStatesMap[artists[it].id],
                            observeBookmarkState = false,
                            modifier = rowModifier
                                .clip(uiRoundnessShape()).combinedClickable(
                                    onClick = {
                                        if (artists[it].id != "") {
                                            navController.navigate("${NavRoutes.artist.name}/${artists[it].id}")
                                        }
                                    },
                                    onLongClick = {
                                        menuState.display {
                                            LocalArtistItemMenu(navController = navController, artist = artists[it]).MenuComponent()
                                        }
                                    }
                                ),
                            disableScrollingText = disableScrollingText,
                            thumbnailOverlay = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(artistThumbnailShape())
                                        .background(colorPalette().overlay)
                                ) {
                                    BasicText(
                                        text = "${it + 1}",
                                        style = typography().s.semiBold.center.color(colorPalette().onOverlay),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                    )
                                }
                            }
                        )
                    }

                if (statisticsCategory == StatisticsCategory.Albums)
                    items(
                        count = albums.count(),
                        key = { index -> if (forceShimmer) "stats-albums-preview:$index" else albums[index].id },
                    ) {
                        if (forceShimmer) {
                            LazyShimmer(rowFade) {
                                val album = albums[it]
                                val authors = album.authorsText
                                RankedStatisticsCard(albumThumbnailSizeDp, thumbnailShape(), it + 1) {
                                    AlbumItemPlaceholder(
                                        albumThumbnailSizeDp, alternative = true, title = album.title,
                                        metadataLines = if (authors == null) 1 else 2,
                                        metadata = if (authors == null) listOf(album.year.orEmpty()) else listOf(authors, album.year.orEmpty()),
                                    )
                                }
                            }
                            return@items
                        }

                        if (albums[it].thumbnailUrl.toString() == "null")
                            UpdateYoutubeAlbum(albums[it].id)

                        AlbumItem(
                            album = albums[it],
                            thumbnailSizePx = albumThumbnailSizePx,
                            thumbnailSizeDp = albumThumbnailSizeDp,
                            alternative = true,
                            showAuthors = true,
                            bookmarkState = data.albumBookmarkStatesMap[albums[it].id],
                            observeBookmarkState = false,
                            modifier = rowModifier
                                .clip(uiRoundnessShape()).combinedClickable(
                                    onClick = {
                                        if (albums[it].id != "")
                                            navController.navigate("${NavRoutes.album.name}/${albums[it].id}")
                                    },
                                    onLongClick = {
                                        menuState.display {
                                            AlbumItemMenu(
                                                navController = navController,
                                                album = albums[it],
                                                binder = binder
                                            ).MenuComponent()
                                        }
                                    }
                                ),
                            disableScrollingText = disableScrollingText,
                            thumbnailOverlay = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(thumbnailShape())
                                        .background(colorPalette().overlay)
                                ) {
                                    BasicText(
                                        text = "${it + 1}",
                                        style = typography().s.semiBold.center.color(colorPalette().onOverlay),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                    )
                                }
                            }
                        )
                    }

                if (statisticsCategory == StatisticsCategory.Playlists) {
                    statisticsPlaylistRows(
                        rowFade,
                        rowModifier = rowModifier,
                        playlists = playlists,
                        playlistThumbnailSizeDp = playlistThumbnailSizeDp,
                        playlistThumbnailSizePx = playlistThumbnailSizePx,
                        forceShimmer = forceShimmer,
                        disableScrollingText = { disableScrollingText },
                        navController = navController,
                        menuState = menuState,
                    )
                }
                if (categoryLoading) {
                    items(limit.coerceIn(1, 8), key = { "stats-loading-${statisticsCategory.name}-$it" }) {
                        LazyShimmer(rowFade) {
                            when (statisticsCategory) {
                                StatisticsCategory.Songs -> RankedInsightsSongPlaceholder(null, it + 1)
                                StatisticsCategory.Artists ->
                                    RankedStatisticsCard(artistThumbnailSizeDp, artistThumbnailShape(), it + 1) {
                                        ArtistItemPlaceholder(artistThumbnailSizeDp, alternative = true)
                                    }
                                StatisticsCategory.Albums ->
                                    RankedStatisticsCard(albumThumbnailSizeDp, thumbnailShape(), it + 1) {
                                        AlbumItemPlaceholder(albumThumbnailSizeDp, alternative = true, metadataLines = 2)
                                    }
                                StatisticsCategory.Playlists ->
                                    RankedStatisticsCard(playlistThumbnailSizeDp, thumbnailShape(), it + 1) {
                                        PlaylistItemPlaceholder(playlistThumbnailSizeDp, alternative = true, showChannel = false)
                                    }
                            }
                        }
                    }
                } else if (isCurrentListEmpty) {
                    item(
                        key = "empty_state",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        Box(
                            modifier = rowModifier.fillMaxWidth().padding(top = 64.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(
                                text = stringResource(R.string.common_empty_items),
                                style = typography().m.semiBold.copy(
                                    color = colorPalette().textSecondary
                                )
                            )
                        }
                    }
                }
            }
        } // CompositionLocalProvider
    }
}

@Composable
internal fun RankedStatisticsCard(
    artworkSize: Dp,
    artworkShape: Shape,
    rank: Int,
    content: @Composable () -> Unit,
) {
    Box {
        content()
        Box(
            modifier = Modifier.align(Alignment.TopCenter)
                .padding(horizontal = 16.dp).padding(top = Dimensions.itemsVerticalPadding)
                .width(artworkSize).aspectRatio(1f).clip(artworkShape)
                .background(colorPalette().overlay),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                rank.toString(),
                style = typography().s.semiBold.center.color(colorPalette().onOverlay),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
