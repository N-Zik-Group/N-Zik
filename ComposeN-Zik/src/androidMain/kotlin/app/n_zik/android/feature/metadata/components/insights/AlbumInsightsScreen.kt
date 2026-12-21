// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.feature.metadata.components.insights

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.metadata.components.metadata.KeywordChips
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.AlbumItemPlaceholder
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.settings.Preference.HOME_ALBUM_ITEM_SIZE
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.core.media.withHistorySource

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumInsightsScreen(
    navController: NavController,
    albumId: String,
    albumArtistId: String? = null,
) {
    val viewModel: AlbumInsightsViewModel = viewModel(factory = AlbumInsightsViewModel)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current
    val gridItemSize = ItemSize.init(HOME_ALBUM_ITEM_SIZE)

    LaunchedEffect(albumId, albumArtistId) {
        viewModel.loadAlbum(albumId, albumArtistId)
    }

    val songIds = remember(state.tracks) { state.tracks.map { it.id } }
    val likeStatesMap by remember(songIds) {
        LikeStateManager.getLikeStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val playlistStatesMap by remember(songIds) {
        PlaylistStateManager.getPlaylistStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    val forceShimmer = forceLoadingShimmerPreview()
    ShimmerSlot(state.isLoading, placeholder = {
        Box(
            Modifier.fillMaxSize()
                .padding(rememberPageChromeContentPadding()),
        ) {
            AlbumHeader(album = null, artist = null, onArtistClick = null)
        }
    }) {
        val album = state.album
        if (album == null) {
            // Missing DB row (edge case): a centered message instead of a blank screen.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorPalette().background0),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    text = stringResource(R.string.common_load_failed),
                    style = typography().m.secondary.center
                )
            }
            return@ShimmerSlot
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(colorPalette().background0),
            contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer))
        ) {
            item(key = "header") {
                AlbumHeader(
                    album = album,
                    artist = state.artist,
                    onArtistClick = state.artist?.id?.let { id ->
                        { navController.navigate("artist/$id") }
                    }
                )
            }

            val bio = album.wikipediaInfo?.takeIf { it.isNotBlank() } ?: album.description?.takeIf { it.isNotBlank() }
            if (bio != null) {
                item(key = "info") {
                    InfoCard(title = stringResource(R.string.common_information_title), icon = R.drawable.information) {
                        InsightsText(
                            text = bio,
                            style = typography().xs
                        )
                    }
                }
            }

            val keywords = album.keywords
            if (keywords.isNotEmpty()) {
                item(key = "keywords") {
                    InfoCard(title = stringResource(R.string.metadata_musicbrainz_insights_tags_genres), icon = R.drawable.sparkles) {
                        KeywordChips(keywords)
                    }
                }
            }

            if (album.rating != null) {
                item(key = "rating") {
                    InfoCard(title = stringResource(R.string.metadata_musicbrainz_insights_popularity), icon = R.drawable.star_brilliant) {
                        RatingBar(rating = album.rating, votes = album.ratingVotes)
                    }
                }
            }

            state.stats?.let { stats ->
                if (stats.tracksCount > 0) {
                    item(key = "stats") {
                        InfoCard(title = stringResource(R.string.metadata_musicbrainz_insights_your_listening), icon = R.drawable.equalizer) {
                            AlbumStatsRow(stats)
                        }
                    }
                }
            }

            if (state.tracks.isNotEmpty()) {
                item(key = "tracks") {
                    InfoCard(
                        title = stringResource(R.string.metadata_musicbrainz_stat_songs),
                        icon = R.drawable.musical_notes
                    ) {
                        state.tracks.forEachIndexed { index, song ->
                            val mediaItem = song.asMediaItem.withHistorySource(
                                "album", album.id, album.cleanTitle(), album.thumbnailUrl,
                            )
                            if (forceShimmer) RankedInsightsSongPlaceholder(song, index + 1) else InsightsSwipeableSongItem(
                                mediaItem = mediaItem,
                                onPlayNext = {
                                    binder?.player.playNextFromSwipe(mediaItem)
                                }
                            ) {
                                SongItem(
                                    sourceMediaItem = { mediaItem },
                                    song = song,
                                    isLiked = likeStatesMap[song.id],
                                    inPlaylist = playlistStatesMap[song.id],
                                    navController = navController,
                                    showThumbnail = true,
                                    backgroundColor = Color.Transparent,
                                    thumbnailOverlay = {
                                        RankedInsightsArtworkOverlay(index + 1, Modifier.fillMaxSize())
                                    },
                                    onClick = {
                                        binder?.stopRadio()
                                        binder?.player?.forcePlay(mediaItem)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (state.topTracks.isNotEmpty()) {
                item(key = "top_songs") {
                    InfoCard(
                        title = stringResource(R.string.metadata_musicbrainz_insights_top_songs),
                        icon = R.drawable.musical_notes
                    ) {
                        state.topTracks.forEachIndexed { index, song ->
                            val mediaItem = song.asMediaItem.withHistorySource(
                                "album", album.id, album.cleanTitle(), album.thumbnailUrl,
                            )
                            if (forceShimmer) RankedInsightsSongPlaceholder(song, index + 1) else InsightsSwipeableSongItem(
                                mediaItem = mediaItem,
                                onPlayNext = {
                                    binder?.player.playNextFromSwipe(mediaItem)
                                }
                            ) {
                                SongItem(
                                    sourceMediaItem = { mediaItem },
                                    song = song,
                                    isLiked = likeStatesMap[song.id],
                                    inPlaylist = playlistStatesMap[song.id],
                                    navController = navController,
                                    showThumbnail = true,
                                    backgroundColor = Color.Transparent,
                                    thumbnailOverlay = {
                                        RankedInsightsArtworkOverlay(index + 1, Modifier.fillMaxSize())
                                    },
                                    onClick = {
                                        binder?.stopRadio()
                                        binder?.player?.forcePlay(mediaItem)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (state.otherAlbums.isNotEmpty()) {
                item(key = "other_albums") {
                    InfoCard(title = stringResource(R.string.metadata_musicbrainz_insights_other_albums), icon = R.drawable.album) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            items(state.otherAlbums, key = { it.id }) { otherAlbum ->
                                if (forceShimmer) {
                                    AlbumItemPlaceholder(
                                        thumbnailSizeDp = gridItemSize.size.dp, alternative = true,
                                        metadataLines = listOf(otherAlbum.authorsText, otherAlbum.year).count { !it.isNullOrBlank() },
                                    )
                                } else AlbumItem(
                                    album = otherAlbum,
                                    thumbnailSizePx = gridItemSize.size.px,
                                    thumbnailSizeDp = gridItemSize.size.dp,
                                    alternative = true,
                                    showAuthors = true,
                                    showInfo = true,
                                    yearCentered = true,
                                    disableScrollingText = false,
                                    modifier = Modifier
                                        .clip(uiRoundnessShape())
                                        .combinedClickable(
                                            onClick = {
                                                navController.navigate("album/${otherAlbum.id}")
                                            },
                                            onLongClick = {
                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.display {
                                                    OnlineAlbumItemMenu(
                                                        navController = navController,
                                                        album = otherAlbum.toInnertube()
                                                    ).MenuComponent()
                                                }
                                            }
                                        ),
                                    thumbnailOverlay = {
                                        Box(modifier = Modifier.fillMaxSize()) {
                                            otherAlbum.rating?.let { rating ->
                                                Row(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                                        .background(Color.Black.copy(alpha = 0.6f))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Icon(
                                                        painter = painterResource(R.drawable.star_brilliant),
                                                        contentDescription = null,
                                                        tint = Color(0xFFFFC107),
                                                        modifier = Modifier.size(10.dp)
                                                    )
                                                    BasicText(
                                                        text = String.format("%.1f", rating),
                                                        style = typography().xxs.semiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (state.singlesAndEps.isNotEmpty()) {
                item(key = "singles_and_eps") {
                    InfoCard(title = stringResource(R.string.metadata_musicbrainz_insights_singles_eps), icon = R.drawable.album) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            items(state.singlesAndEps, key = { it.id }) { single ->
                                if (forceShimmer) {
                                    AlbumItemPlaceholder(
                                        thumbnailSizeDp = gridItemSize.size.dp, alternative = true,
                                        metadataLines = listOf(single.authorsText, single.year).count { !it.isNullOrBlank() },
                                    )
                                } else AlbumItem(
                                    album = single,
                                    thumbnailSizePx = gridItemSize.size.px,
                                    thumbnailSizeDp = gridItemSize.size.dp,
                                    alternative = true,
                                    showAuthors = true,
                                    showInfo = true,
                                    yearCentered = true,
                                    disableScrollingText = false,
                                    modifier = Modifier
                                        .clip(uiRoundnessShape())
                                        .combinedClickable(
                                            onClick = {
                                                navController.navigate("album/${single.id}")
                                            },
                                            onLongClick = {
                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.display {
                                                    OnlineAlbumItemMenu(
                                                        navController = navController,
                                                        album = single.toInnertube()
                                                    ).MenuComponent()
                                                }
                                            }
                                        ),
                                    thumbnailOverlay = {
                                        Box(modifier = Modifier.fillMaxSize()) {
                                            single.rating?.let { rating ->
                                                Row(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                                        .background(Color.Black.copy(alpha = 0.6f))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Icon(
                                                        painter = painterResource(R.drawable.star_brilliant),
                                                        contentDescription = null,
                                                        tint = Color(0xFFFFC107),
                                                        modifier = Modifier.size(10.dp)
                                                    )
                                                    BasicText(
                                                        text = String.format("%.1f", rating),
                                                        style = typography().xxs.semiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (state.externalLinks.isNotEmpty() || album.wikipediaUrl != null || album.mbId != null) {
                item(key = "links") {
                    InfoCard(title = stringResource(R.string.metadata_musicbrainz_insights_links), icon = R.drawable.link) {
                        album.wikipediaUrl?.let {
                            ExternalLinkRow(
                                stringResource(R.string.metadata_musicbrainz_wikipedia),
                                it,
                                R.drawable.globe
                            )
                        }
                        album.mbId?.let {
                            ExternalLinkRow(
                                stringResource(R.string.metadata_musicbrainz_title),
                                "https://musicbrainz.org/release-group/$it",
                                R.drawable.globe
                            )
                        }
                        state.externalLinks.forEach { link ->
                            ExternalLinkRow(
                                link.platform,
                                link.url
                            )
                        }
                    }
                }
            }
        }
    }
}
