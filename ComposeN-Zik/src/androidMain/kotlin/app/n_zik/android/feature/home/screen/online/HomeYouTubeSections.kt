package app.n_zik.android.feature.home.screen.online

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.feature.library.artists.menu.OnlineArtistItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.home.screen.feed.content.YtmSectionItems
import app.n_zik.android.feature.home.screen.feed.sections.HomeSectionTitle
import app.n_zik.android.feature.home.screen.feed.sections.ShelfCardPlaceholders
import app.n_zik.android.feature.home.screen.loading.ProgressiveShelfItem
import app.n_zik.android.feature.home.screen.loading.ShelfPlaceholder
import app.n_zik.android.feature.home.screen.playback.shelfTracks
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.models.Artist
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.items.SongItemPlaceholders
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.localHomeSection
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.HomePage

/** Renders the matching items as soon as the first page containing them arrives. */
@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun YtmSectionByTitle(
    ytmSections: List<HomePage.Section>,
    titlePredicate: (String) -> Boolean,
    titleOverride: String,
    sectionId: String? = null,
    itemInHorizontalGridWidth: Dp,
    albumThumbnailSizePx: Int,
    albumThumbnailSizeDp: Dp,
    songThumbnailSizePx: Int,
    songThumbnailSizeDp: Dp,
    playlistThumbnailSizePx: Int,
    playlistThumbnailSizeDp: Dp,
    disableScrollingText: Boolean,
    endPaddingValues: PaddingValues,
    navController: NavController,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    displayedSectionTitles: MutableSet<String>,
    isLoading: Boolean = false,
    showTitle: Boolean = true,
    emptyPlaceholderKind: YtmShelfPlaceholderKind = YtmShelfPlaceholderKind.Album,
    emptyMetadataLines: Int = if (emptyPlaceholderKind == YtmShelfPlaceholderKind.Video) 1 else 0,
    forcePlaceholder: Boolean = false,
) {
    val matching = ytmSections.filter { titlePredicate(it.title) }
    val items = matching.flatMap { it.items }.filterNotNull().distinctBy { it.key }

    if (items.isEmpty()) {
        if (!isLoading && !forcePlaceholder) return
        Column {
            if (showTitle) {
                HomeSectionTitle(title = titleOverride)
            }
            if (emptyPlaceholderKind == YtmShelfPlaceholderKind.Song) {
                LazyHorizontalGrid(
                    rows = GridCells.Fixed(3),
                    contentPadding = endPaddingValues,
                    modifier = Modifier.fillMaxWidth().height(Dimensions.itemsVerticalPadding * 3 * 9),
                ) {
                    items(9, key = { it }, contentType = { "placeholder" }) {
                        ShelfPlaceholder { SongItemPlaceholders(count = 1, modifier = Modifier.width(itemInHorizontalGridWidth)) }
                    }
                }
            } else LazyRow(contentPadding = endPaddingValues) {
                items(5, key = { it }, contentType = { "placeholder" }) {
                    ShelfPlaceholder {
                        YtmShelfCardPlaceholder(
                            YtmShelfCard(emptyPlaceholderKind, emptyMetadataLines),
                            albumThumbnailSizeDp, playlistThumbnailSizeDp,
                        )
                    }
                }
            }
        }
        return
    }

    matching.forEach { displayedSectionTitles.add(it.title) }
    YtmSectionItems(
        section = matching.first().copy(items = items),
        titleOverride = titleOverride,
        sectionId = sectionId,
        itemInHorizontalGridWidth = itemInHorizontalGridWidth,
        albumThumbnailSizePx = albumThumbnailSizePx,
        albumThumbnailSizeDp = albumThumbnailSizeDp,
        songThumbnailSizePx = songThumbnailSizePx,
        songThumbnailSizeDp = songThumbnailSizeDp,
        playlistThumbnailSizePx = playlistThumbnailSizePx,
        playlistThumbnailSizeDp = playlistThumbnailSizeDp,
        disableScrollingText = disableScrollingText,
        endPaddingValues = endPaddingValues,
        navController = navController,
        onAlbumClick = onAlbumClick,
        onArtistClick = onArtistClick,
        onPlaylistClick = onPlaylistClick,
        showTitle = showTitle,
        pendingItems = isLoading,
        forcePlaceholder = forcePlaceholder,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun NewAlbumsOfYourArtistsSection(
    discoverPageInit: Innertube.DiscoverPage?,
    artists: List<Artist>,
    newReleaseAlbumsFiltered: List<Innertube.AlbumItem>,
    showNewAlbumsArtists: Boolean,
    onAlbumClick: (String) -> Unit,
    navController: NavController,
    albumThumbnailSizePx: Int,
    albumThumbnailSizeDp: Dp,
    disableScrollingText: Boolean,
    endPaddingValues: PaddingValues,
    sectionTextModifier: Modifier,
    showTitle: Boolean = true,
    forcePlaceholder: Boolean = false,
) {
    val menuState = LocalMenuState.current
    if (showNewAlbumsArtists && (forcePlaceholder || discoverPageInit != null)) {
        if (forcePlaceholder || (newReleaseAlbumsFiltered.isNotEmpty() && artists.isNotEmpty())) {
            Timber.tag("HomeFeedSections").d("Local New Albums of your Artists found (${newReleaseAlbumsFiltered.size} items)")
            Column {
                if (showTitle) {
                    HomeSectionTitle(
                        title = stringResource(R.string.recommendations_followed_artists_new_albums_title),
                        historySection = localHomeSection("new_albums_artists"),
                        tracks = if (forcePlaceholder) null else { -> shelfTracks(newReleaseAlbumsFiltered) },
                    )
                }

                val filteredAlbumKeys = remember(newReleaseAlbumsFiltered) { newReleaseAlbumsFiltered.map { it.key } }
                val filteredBookmarkStatesMap by remember(filteredAlbumKeys) {
                    BookmarkStateManager.getAlbumBookmarkStates(filteredAlbumKeys)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

                if (forcePlaceholder) {
                    ShelfCardPlaceholders(newReleaseAlbumsFiltered, YtmShelfPlaceholderKind.Album, albumThumbnailSizeDp, endPaddingValues)
                } else LazyRow(contentPadding = endPaddingValues) {
                    items(
                        items = newReleaseAlbumsFiltered.distinctBy { it.key },
                        key = { it.key },
                        contentType = { "album" }) {
                        ProgressiveShelfItem(
                            it.key, modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                            placeholder = {
                                YtmShelfCardPlaceholder(
                                    ytmShelfCards(listOf(it)).single(), albumThumbnailSizeDp, albumThumbnailSizeDp, item = it,
                                )
                            },
                        ) {
                            AlbumItem(
                                album = it,
                                thumbnailSizePx = albumThumbnailSizePx,
                                thumbnailSizeDp = albumThumbnailSizeDp,
                                alternative = true,
                                bookmarkState = filteredBookmarkStatesMap[it.key],
                                observeBookmarkState = false,
                                modifier = Modifier.clip(uiRoundnessShape()).combinedClickable(
                                    onClick = { onAlbumClick(it.key) },
                                    onLongClick = { menuState.display { OnlineAlbumItemMenu(navController = navController, album = it).MenuComponent() } }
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

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun NewAlbumsSection(
    discoverPageInit: Innertube.DiscoverPage?,
    showNewAlbums: Boolean,
    onAlbumClick: (String) -> Unit,
    navController: NavController,
    albumThumbnailSizePx: Int,
    albumThumbnailSizeDp: Dp,
    disableScrollingText: Boolean,
    endPaddingValues: PaddingValues,
    displayedSectionTitles: MutableSet<String>,
    showTitle: Boolean = true,
    forcePlaceholder: Boolean = false,
) {
    val menuState = LocalMenuState.current
    if (showNewAlbums) {
        if (forcePlaceholder || discoverPageInit != null) {
            val albums = discoverPageInit?.newReleaseAlbums.orEmpty()
            if (forcePlaceholder || albums.isNotEmpty()) {
                displayedSectionTitles.add("New albums")
                Column {
                    if (showTitle) {
                        HomeSectionTitle(
                            title = stringResource(R.string.recommendations_new_albums_title),
                            historySection = localHomeSection("new_albums"),
                            tracks = if (forcePlaceholder) null else { -> shelfTracks(albums) },
                            onClick = { navController.navigate(NavRoutes.newAlbums.name) },
                            verticalPadding = 12.dp,
                        )
                    }

                    val newAlbumsKeys = remember(albums) { albums.map { it.key } }
                    val newAlbumsBookmarkStatesMap by remember(newAlbumsKeys) {
                        BookmarkStateManager.getAlbumBookmarkStates(newAlbumsKeys)
                    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

                    if (forcePlaceholder) {
                        ShelfCardPlaceholders(albums, YtmShelfPlaceholderKind.Album, albumThumbnailSizeDp, endPaddingValues)
                    } else LazyRow(contentPadding = endPaddingValues) {
                        items(
                            items = albums.distinctBy { it.key },
                            key = { it.key },
                            contentType = { "album" }) {
                            ProgressiveShelfItem(
                                it.key, modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                                placeholder = {
                                    YtmShelfCardPlaceholder(
                                        ytmShelfCards(listOf(it)).single(), albumThumbnailSizeDp, albumThumbnailSizeDp, item = it,
                                    )
                                },
                            ) {
                                AlbumItem(
                                    album = it,
                                    thumbnailSizePx = albumThumbnailSizePx,
                                    thumbnailSizeDp = albumThumbnailSizeDp,
                                    alternative = true,
                                    bookmarkState = newAlbumsBookmarkStatesMap[it.key],
                                    observeBookmarkState = false,
                                    modifier = Modifier.clip(uiRoundnessShape()).combinedClickable(
                                        onClick = { onAlbumClick(it.key) },
                                        onLongClick = { menuState.display { OnlineAlbumItemMenu(navController = navController, album = it).MenuComponent() } }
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
}

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun RelatedAlbumsSection(
    relatedInit: Innertube.RelatedPage?,
    showRelatedAlbums: Boolean,
    onAlbumClick: (String) -> Unit,
    navController: NavController,
    albumThumbnailSizePx: Int,
    albumThumbnailSizeDp: Dp,
    disableScrollingText: Boolean,
    endPaddingValues: PaddingValues,
    sectionTextModifier: Modifier,
    displayedSectionTitles: MutableSet<String>,
    forcePlaceholder: Boolean = false,
) {
    val menuState = LocalMenuState.current
    if (showRelatedAlbums) {
        val albums = relatedInit?.albums.orEmpty()
        if (forcePlaceholder || relatedInit?.albums != null) {
            Column {
                Timber.tag("HomeFeedSections").d("Related Section found: Albums (${albums.size} items)")
                displayedSectionTitles.add("Related albums")
                HomeSectionTitle(
                    title = stringResource(R.string.album_related_title),
                    historySection = localHomeSection("related_albums"),
                    tracks = if (forcePlaceholder) null else { -> shelfTracks(albums) },
                )

                val relatedAlbumKeys = remember(albums) { albums.map { it.key } }
                val relatedAlbumBookmarkStatesMap by remember(relatedAlbumKeys) {
                    BookmarkStateManager.getAlbumBookmarkStates(relatedAlbumKeys)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

                if (forcePlaceholder) {
                    ShelfCardPlaceholders(albums, YtmShelfPlaceholderKind.Album, albumThumbnailSizeDp, endPaddingValues)
                } else LazyRow(contentPadding = endPaddingValues) {
                    items(
                        items = albums.distinctBy { it.key },
                        key = Innertube.AlbumItem::key,
                        contentType = { "album" }
                    ) { album ->
                        ProgressiveShelfItem(
                            album.key, modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                            placeholder = {
                                YtmShelfCardPlaceholder(
                                    ytmShelfCards(listOf(album)).single(), albumThumbnailSizeDp, albumThumbnailSizeDp, item = album,
                                )
                            },
                        ) {
                            AlbumItem(
                                album = album,
                                thumbnailSizePx = albumThumbnailSizePx,
                                thumbnailSizeDp = albumThumbnailSizeDp,
                                alternative = true,
                                bookmarkState = relatedAlbumBookmarkStatesMap[album.key],
                                observeBookmarkState = false,
                                modifier = Modifier
                                    .clip(uiRoundnessShape()).combinedClickable(
                                        onClick = { onAlbumClick(album.key) },
                                        onLongClick = { menuState.display { OnlineAlbumItemMenu(navController = navController, album = album).MenuComponent() } }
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

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun SimilarArtistsSection(
    relatedInit: Innertube.RelatedPage?,
    showSimilarArtists: Boolean,
    onArtistClick: (String) -> Unit,
    navController: NavController,
    artistThumbnailSizePx: Int,
    artistThumbnailSizeDp: Dp,
    disableScrollingText: Boolean,
    endPaddingValues: PaddingValues,
    sectionTextModifier: Modifier,
    displayedSectionTitles: MutableSet<String>,
    forcePlaceholder: Boolean = false,
) {
    val menuState = LocalMenuState.current
    if (showSimilarArtists) {
        val artists = relatedInit?.artists.orEmpty()
        if (forcePlaceholder || relatedInit?.artists != null) {
            Column {
                Timber.tag("HomeFeedSections").d("Related Section found: Similar Artists (${artists.size} items)")
                displayedSectionTitles.add("Similar artists")
                HomeSectionTitle(
                    title = stringResource(R.string.artist_similar_title),
                    historySection = localHomeSection("similar_artists"),
                    tracks = if (forcePlaceholder) null else { -> shelfTracks(artists) },
                )

                val similarArtistKeys = remember(artists) { artists.map { it.key } }
                val similarArtistBookmarkStatesMap by remember(similarArtistKeys) {
                    BookmarkStateManager.getArtistBookmarkStates(similarArtistKeys)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

                if (forcePlaceholder) {
                    ShelfCardPlaceholders(artists, YtmShelfPlaceholderKind.Artist, artistThumbnailSizeDp, endPaddingValues)
                } else LazyRow(contentPadding = endPaddingValues) {
                    items(
                        items = artists.distinctBy { it.key },
                        key = Innertube.ArtistItem::key,
                        contentType = { "artist" }
                    ) { artist ->
                        ProgressiveShelfItem(
                            artist.key, modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                            placeholder = {
                                YtmShelfCardPlaceholder(
                                    ytmShelfCards(listOf(artist)).single(), artistThumbnailSizeDp, artistThumbnailSizeDp, item = artist,
                                )
                            },
                        ) {
                            ArtistItem(
                                artist = artist,
                                thumbnailSizePx = artistThumbnailSizePx,
                                thumbnailSizeDp = artistThumbnailSizeDp,
                                alternative = true,
                                bookmarkState = similarArtistBookmarkStatesMap[artist.key],
                                observeBookmarkState = false,
                                modifier = Modifier
                                    .clip(uiRoundnessShape()).combinedClickable(
                                        onClick = { onArtistClick(artist.key) },
                                        onLongClick = { menuState.display { OnlineArtistItemMenu(navController = navController, artist = artist).MenuComponent() } }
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
