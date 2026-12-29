package app.n_zik.android.feature.home.screen.feed.sections

import java.util.Locale
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.localHomeSection
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.items.ArtistItemPlaceholder
import app.n_zik.android.design.items.PlaylistItem
import app.n_zik.android.design.items.PlaylistItemPlaceholder
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.items.clipMediaItem
import app.n_zik.android.design.loading.ShimmerHost
import app.n_zik.android.design.menu.entries.SelectionMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.bold
import app.n_zik.android.design.styling.center
import app.n_zik.android.design.styling.color
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.enums.Countries
import app.n_zik.android.feature.home.screen.loading.ProgressiveShelfItem
import app.n_zik.android.feature.home.screen.loading.ShelfPlaceholder
import app.n_zik.android.feature.home.screen.playback.playbackCards
import app.n_zik.android.feature.home.screen.playback.remainingShelfItems
import app.n_zik.android.feature.home.screen.playback.shelfTracks
import app.n_zik.android.feature.library.artists.menu.OnlineArtistItemMenu
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistItemMenu
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.innertube.Innertube

@Composable
private fun RankedChartRow(
    index: Int,
    rankWidth: Dp,
    contentWidth: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(start = homeItemInset),
    ) {
        BasicText(
            text = "${index + 1}",
            style = typography().l.bold.center.color(colorPalette().text),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(rankWidth),
        )
        Box(Modifier.width(contentWidth)) { content() }
    }
}

/** Displays country charts with independent loading states for each card. */
@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun ChartsSection(
    showCharts: Boolean,
    chartsPageInit: Innertube.ChartsPage?,
    selectedCountryCode: Countries,
    onCountryChange: (Countries) -> Unit,
    navController: NavController,
    onPlaylistClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    endPaddingValues: PaddingValues,
    playlistThumbnailSizeDp: Dp,
    songThumbnailSizeDp: Dp,
    disableScrollingText: Boolean,
    parentalControlEnabled: Boolean,
    displayedSectionTitles: MutableSet<String>,
    itemInHorizontalGridWidth: Dp,
    forcePlaceholder: Boolean = false,
) {
    val binder = LocalPlayerServiceBinder.current
    val rankDigits = maxOf(chartsPageInit?.songs?.size ?: 0, chartsPageInit?.artists?.size ?: 0, 9)
        .toString().length
    val textMeasurer = rememberTextMeasurer()
    val rankStyle = typography().l.bold
    val rankWidth = with(LocalDensity.current) {
        ('0'..'9').maxOf { digit ->
            textMeasurer.measure(digit.toString().repeat(rankDigits), style = rankStyle).size.width
        }.toDp()
    }
    val menuState = LocalMenuState.current
    if (showCharts) {
        displayedSectionTitles.add("Charts")
        ShimmerHost {
            HomeSectionTitle(
                historySection = localHomeSection("charts:${selectedCountryCode.name}"),
                tracks = if (forcePlaceholder || chartsPageInit == null) null else { ->
                    shelfTracks(chartsPageInit.playbackCards())
                },
                title = stringResource(R.string.recommendations_charts_country_format, stringResource(R.string.recommendations_charts_title), selectedCountryCode.displayLabel()),
                onClick = {
                    menuState.display {
                        SelectionMenu(
                            title = stringResource(R.string.recommendations_charts_title),
                            choices = Countries.entries,
                            selectedChoice = selectedCountryCode,
                            label = { it.displayLabel() },
                            icon = { R.drawable.arrow_right },
                        ) { country ->
                            onCountryChange(country)
                            menuState.hide()
                        }
                    }
                },
                verticalPadding = 12.dp,
            )

            ChartPlaylists(
                chartsPageInit, navController, onPlaylistClick, endPaddingValues,
                playlistThumbnailSizeDp, disableScrollingText, forcePlaceholder, menuState,
            )

            ChartSongs(
                chartsPageInit, navController, endPaddingValues, parentalControlEnabled,
                itemInHorizontalGridWidth, forcePlaceholder, rankWidth, binder,
            )

            ChartArtists(
                chartsPageInit, navController, onArtistClick, endPaddingValues,
                songThumbnailSizeDp, disableScrollingText, forcePlaceholder, rankWidth, menuState,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
private fun ChartPlaylists(
    chartsPageInit: Innertube.ChartsPage?,
    navController: NavController,
    onPlaylistClick: (String) -> Unit,
    endPaddingValues: PaddingValues,
    playlistThumbnailSizeDp: Dp,
    disableScrollingText: Boolean,
    forcePlaceholder: Boolean,
    menuState: MenuState,
) {
    chartsPageInit?.playlists.orEmpty().let { playlists ->
        if (forcePlaceholder || playlists.isNotEmpty()) {
            val chartPlaylistKeys = remember(playlists) { playlists.map { it.key } }
            val chartPlaylistBookmarkStatesMap by remember(chartPlaylistKeys) {
                BookmarkStateManager.getPlaylistBookmarkStates(chartPlaylistKeys)
            }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

            val distinctPlaylists = remember(playlists) { playlists.distinctBy { it.key } }
            LazyRow(contentPadding = endPaddingValues) {
                items(
                    count = if (forcePlaceholder && distinctPlaylists.isEmpty()) 5 else distinctPlaylists.size,
                    key = { index -> distinctPlaylists.getOrNull(index)?.key ?: "chart-playlist-$index" },
                    contentType = { "playlist" },
                ) { index ->
                    val playlist = distinctPlaylists.getOrNull(index)
                    val placeholder: @Composable () -> Unit = {
                        PlaylistItemPlaceholder(
                            playlistThumbnailSizeDp,
                            alternative = true,
                            showChannel = !playlist?.channel?.name.isNullOrBlank(),
                            showTitle = playlist == null || !playlist.title.isNullOrBlank(),
                            title = playlist?.title,
                            channel = playlist?.channel?.name,
                        )
                    }
                    if (forcePlaceholder || playlist == null) {
                        ShelfPlaceholder(placeholder)
                    } else ProgressiveShelfItem(
                        playlist.key,
                        modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                        placeholder = placeholder,
                    ) {
                        PlaylistItem(
                            playlist = playlist,
                            thumbnailSizeDp = playlistThumbnailSizeDp,
                            alternative = true,
                            showSongsCount = false,
                            isBookmarked = chartPlaylistBookmarkStatesMap[playlist.key],
                            modifier = Modifier
                                .clipMediaItem().combinedClickable(
                                    onClick = { onPlaylistClick(playlist.key) },
                                    onLongClick = { menuState.display { OnlinePlaylistItemMenu(navController = navController, playlist = playlist).MenuComponent() } }
                                ),
                            disableScrollingText = disableScrollingText
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
private fun ChartSongs(
    chartsPageInit: Innertube.ChartsPage?,
    navController: NavController,
    endPaddingValues: PaddingValues,
    parentalControlEnabled: Boolean,
    itemInHorizontalGridWidth: Dp,
    forcePlaceholder: Boolean,
    rankWidth: Dp,
    binder: PlayerServiceModern.Binder?,
) {
    chartsPageInit?.songs.orEmpty().let { songs ->
        if (forcePlaceholder || songs.isNotEmpty()) {
            val chartSongIds = remember(songs) { songs.mapNotNull { it.key } }
            val storedRows by rememberSongRowMetadata(chartSongIds)
            val linkedCredits by rememberSongRowArtistCredits(chartSongIds)
            val chartLikeStatesMap by remember(chartSongIds) {
                LikeStateManager.getLikeStates(chartSongIds)
            }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
            val chartPlaylistStatesMap by remember(chartSongIds) {
                PlaylistStateManager.getPlaylistStates(chartSongIds)
            }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

            BasicText(
                text = stringResource(R.string.home_chart_top_songs_title),
                style = typography().l.semiBold,
                modifier = Modifier
                    .padding(endPaddingValues)
                    .padding(horizontal = 12.dp)
                    .padding(top = 16.dp, bottom = 8.dp)
            )

            LazyHorizontalGrid(
                rows = GridCells.Fixed(3),
                contentPadding = endPaddingValues,
                modifier = Modifier
                    .height(Dimensions.itemsVerticalPadding * 3 * 9)
                    .fillMaxWidth(),
                flingBehavior = ScrollableDefaults.flingBehavior(),
            ) {
                val rankedSongs = songs.filter { !parentalControlEnabled || !it.asSong.title.startsWith(EXPLICIT_PREFIX, ignoreCase = true) }
                    .distinctBy { it.key }
                items(
                    count = if (forcePlaceholder && rankedSongs.isEmpty()) 9 else rankedSongs.size,
                    key = { index -> rankedSongs.getOrNull(index)?.key ?: "chart-song-$index" },
                    contentType = { "song" },
                ) { index ->
                    val song = rankedSongs.getOrNull(index)
                    RankedChartRow(index, rankWidth, itemInHorizontalGridWidth) {
                        val placeholder: @Composable () -> Unit = {
                            val metadata = song?.asSong
                            SongItemPlaceholder(title = metadata?.title, artist = metadata?.artistsText)
                        }
                        if (forcePlaceholder || song == null) {
                            ShelfPlaceholder(placeholder)
                        } else ProgressiveShelfItem(song.key, placeholder = placeholder) {
                            SongItem(
                                song = resolveSongDisplayMetadata(song.asSong, storedRows[song.key]),
                                observeStoredMetadata = false,
                                artistCredits = linkedCredits[song.key].orEmpty(),
                                sourceMediaItem = { song.asMediaItem.fromSurface(PlaybackSurface.Charts) },
                                isLiked = chartLikeStatesMap[song.key],
                                inPlaylist = chartPlaylistStatesMap[song.key],
                                navController = navController,
                                onClick = {
                                    val mediaItem = song.asMediaItem
                                    binder?.stopRadio()
                                    binder?.player?.forcePlay(mediaItem.fromSurface(PlaybackSurface.Charts))
                                    binder?.player?.addMediaItems(
                                        rankedSongs.remainingShelfItems(song, homeQueueLimit()).map {
                                            it.asMediaItem.fromSurface(PlaybackSurface.Charts)
                                        },
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
private fun ChartArtists(
    chartsPageInit: Innertube.ChartsPage?,
    navController: NavController,
    onArtistClick: (String) -> Unit,
    endPaddingValues: PaddingValues,
    songThumbnailSizeDp: Dp,
    disableScrollingText: Boolean,
    forcePlaceholder: Boolean,
    rankWidth: Dp,
    menuState: MenuState,
) {
    chartsPageInit?.artists.orEmpty().let { artists ->
        if (forcePlaceholder || artists.isNotEmpty()) {
            val chartArtistKeys = remember(artists) { artists.map { it.key } }
            val chartArtistBookmarkStatesMap by remember(chartArtistKeys) {
                BookmarkStateManager.getArtistBookmarkStates(chartArtistKeys)
            }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

            BasicText(
                text = stringResource(R.string.home_chart_top_artists_title),
                style = typography().l.semiBold,
                modifier = Modifier
                    .padding(endPaddingValues)
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp)
            )

            LazyHorizontalGrid(
                rows = GridCells.Fixed(3),
                contentPadding = endPaddingValues,
                modifier = Modifier
                    .height(Dimensions.itemsVerticalPadding * 3 * 9)
                    .fillMaxWidth(),
                flingBehavior = ScrollableDefaults.flingBehavior(),
            ) {
                val rankedArtists = artists.distinctBy { it.key }
                items(
                    count = if (forcePlaceholder && rankedArtists.isEmpty()) 9 else rankedArtists.size,
                    key = { index -> rankedArtists.getOrNull(index)?.key ?: "chart-artist-$index" },
                    contentType = { "artist" },
                ) { index ->
                    val artist = rankedArtists.getOrNull(index)
                    RankedChartRow(index, rankWidth, 200.dp, Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                        val placeholder: @Composable () -> Unit = {
                            ArtistItemPlaceholder(
                                songThumbnailSizeDp,
                                title = artist?.title,
                                subscribers = artist?.subscribersCountText,
                                showSubscribers = artist == null || artist.subscribersCountText != null,
                            )
                        }
                        if (forcePlaceholder || artist == null) {
                            ShelfPlaceholder(placeholder)
                        } else ProgressiveShelfItem(artist.key, placeholder = placeholder) {
                            ArtistItem(
                                artist = artist,
                                thumbnailSizeDp = songThumbnailSizeDp,
                                alternative = false,
                                bookmarkState = chartArtistBookmarkStatesMap[artist.key],
                                observeBookmarkState = false,
                                modifier = Modifier
                                    .clip(uiRoundnessShape()).combinedClickable(
                                        onClick = { onArtistClick(artist.key) },
                                        onLongClick = {
                                            menuState.display { OnlineArtistItemMenu(navController = navController, artist = artist).MenuComponent() }
                                        }
                                    ),
                                disableScrollingText = disableScrollingText
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Countries.displayLabel(): String {
    if (this == Countries.ZZ) return stringResource(R.string.recommendations_charts_global)
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
    return Locale.Builder().setRegion(name).build().getDisplayCountry(locale).ifBlank { countryName }
}
