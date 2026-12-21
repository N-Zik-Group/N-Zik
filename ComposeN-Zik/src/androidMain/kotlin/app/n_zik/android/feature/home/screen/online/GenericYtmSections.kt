package app.n_zik.android.feature.home.screen.online

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.feature.library.artists.menu.OnlineArtistItemMenu
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistItemMenu
import app.n_zik.android.feature.library.songs.menu.SongItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.player.video.menu.VideoItemMenu
import app.n_zik.android.app.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.feature.library.songs.components.songArtistDisplayLabel
import app.n_zik.android.design.loading.ShimmerHost
import app.n_zik.android.feature.home.screen.feed.sections.HomeSectionTitle
import app.n_zik.android.feature.home.screen.feed.sections.homeQueueLimit
import app.n_zik.android.feature.home.screen.feed.sections.homeSectionSpacing
import app.n_zik.android.feature.home.screen.loading.ProgressiveShelfItem
import app.n_zik.android.feature.home.screen.loading.ShelfPlaceholder
import app.n_zik.android.feature.home.screen.loading.pendingShelfSlots
import app.n_zik.android.feature.home.screen.playback.remainingShelfItems
import app.n_zik.android.feature.home.screen.playback.shelfTracks
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.models.Song
import app.n_zik.android.design.loading.TextPlaceholder
import app.n_zik.android.design.header.TitleMiniSection
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.items.PlaylistItem
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.VideoItem
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.remoteHomeSection
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.HomePage

/** Renders the carousels left after [genericShelves] excludes dedicated sections. */
@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun GenericYtmSections(
    homePageInit: HomePage?,
    displayedSectionTitles: MutableSet<String>,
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
    showTitle: Boolean = true,
    pendingItems: Boolean = false,
    forcePlaceholder: Boolean = false,
) {
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    homePageInit?.sections?.forEach { section ->
        if (section.items.isEmpty() || section.items.firstOrNull()?.key == null) return@forEach

        val title = section.title
        val historySection = remoteHomeSection(title)
        val videosAsAlbums = title.contains("retrospective", ignoreCase = true) ||
            title.contains("rétrospective", ignoreCase = true)
        if (title in displayedSectionTitles) return@forEach

        val isSongOnly = section.items.all { item -> item is Innertube.SongItem }
        val sectionSongIds = remember(section.items) {
            section.items.filterIsInstance<Innertube.SongItem>().mapNotNull { it.key }
        }
        val storedRows by rememberSongRowMetadata(sectionSongIds)
        val linkedCredits by rememberSongRowArtistCredits(sectionSongIds)

        Column {
            if (showTitle) {
                val label = section.label?.takeIf { it.isNotBlank() }
                if (label != null) TitleMiniSection(label, modifier = Modifier.padding(endPaddingValues).padding(horizontal = 12.dp)
                    .padding(top = homeSectionSpacing + 12.dp, bottom = 4.dp))

                HomeSectionTitle(
                    title = section.title,
                    historySection = historySection,
                    tracks = if (forcePlaceholder) null else { -> shelfTracks(section.items) },
                    verticalPadding = if (label == null) 12.dp else 4.dp,
                    sectionSpacing = if (label == null) homeSectionSpacing else 0.dp,
                )
            }

            if (isSongOnly) {
                val songItems = section.items.filterIsInstance<Innertube.SongItem>()
                val sectionLikeStatesMap by remember(sectionSongIds) {
                    LikeStateManager.getLikeStates(sectionSongIds)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
                val sectionPlaylistStatesMap by remember(sectionSongIds) {
                    PlaylistStateManager.getPlaylistStates(sectionSongIds)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

                LazyHorizontalGrid(
                    rows = GridCells.Fixed(3),
                    flingBehavior = ScrollableDefaults.flingBehavior(),
                    contentPadding = endPaddingValues,
                    modifier = Modifier.fillMaxWidth().height(Dimensions.itemsVerticalPadding * 3 * 9)
                ) {
                    items(songItems, key = { it.key }, contentType = { "song" }) { item ->
                        val song = item.asSong
                        val placeholder: @Composable () -> Unit = {
                            SongItemPlaceholder(
                                modifier = Modifier.width(itemInHorizontalGridWidth),
                                title = song?.cleanTitle(),
                                artist = song?.cleanArtistsText(),
                            )
                        }
                        if (forcePlaceholder) ShelfPlaceholder(placeholder) else ProgressiveShelfItem(
                            item.key, modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null), placeholder = placeholder,
                        ) {
                            SongItem(
                                song = resolveSongDisplayMetadata(song ?: Song.makePlaceholder(""), storedRows[item.key]),
                                observeStoredMetadata = false,
                                artistCredits = linkedCredits[item.key].orEmpty(),
                                sourceMediaItem = { item.asMediaItem.fromSurface(PlaybackSurface.Home, historySection) },
                                isLiked = sectionLikeStatesMap[item.key],
                                inPlaylist = sectionPlaylistStatesMap[item.key],
                                navController = navController,
                                onClick = {
                                    val mediaItem = item.asMediaItem
                                    binder?.stopRadio()
                                    binder?.player?.forcePlay(mediaItem.fromSurface(PlaybackSurface.Home, historySection))
                                    binder?.player?.addMediaItems(
                                        songItems.remainingShelfItems(item, homeQueueLimit()).map {
                                            it.asMediaItem.fromSurface(PlaybackSurface.Home, historySection)
                                        },
                                    )
                                },
                                modifier = Modifier.width(itemInHorizontalGridWidth)
                            )
                        }
                    }
                    items(pendingShelfSlots(songItems.size, 9, pendingItems), contentType = { "placeholder" }) {
                        ShelfPlaceholder {
                            SongItemPlaceholder(modifier = Modifier.width(itemInHorizontalGridWidth))
                        }
                    }
                }
            } else {
                val sectionAlbumKeys = remember(section.items) { section.items.filterIsInstance<Innertube.AlbumItem>().map { it.key } }
                val sectionAlbumBookmarkStatesMap by remember(sectionAlbumKeys) {
                    BookmarkStateManager.getAlbumBookmarkStates(sectionAlbumKeys)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
                val sectionArtistKeys = remember(section.items) { section.items.filterIsInstance<Innertube.ArtistItem>().map { it.key } }
                val sectionArtistBookmarkStatesMap by remember(sectionArtistKeys) {
                    BookmarkStateManager.getArtistBookmarkStates(sectionArtistKeys)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
                val sectionPlaylistKeys = remember(section.items) { section.items.filterIsInstance<Innertube.PlaylistItem>().map { it.key } }
                val sectionPlaylistBookmarkStatesMap by remember(sectionPlaylistKeys) {
                    BookmarkStateManager.getPlaylistBookmarkStates(sectionPlaylistKeys)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
                val sectionVideoKeys = remember(section.items) { section.items.filterIsInstance<Innertube.VideoItem>().map { it.key } }
                val sectionVideoLikeStatesMap by remember(sectionVideoKeys) {
                    LikeStateManager.getLikeStates(sectionVideoKeys)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

                val entries = section.items.filterNotNull()
                LazyRow(contentPadding = endPaddingValues) {
                    items(entries, key = { it.key }, contentType = { "item" }) { item ->
                        val placeholder: @Composable () -> Unit = {
                            YtmShelfCardPlaceholder(
                                ytmShelfCards(listOf(item), videosAsAlbums).single(), albumThumbnailSizeDp, playlistThumbnailSizeDp,
                                item = item,
                            )
                        }
                        if (forcePlaceholder) ShelfPlaceholder(placeholder) else ProgressiveShelfItem(
                            item.key, modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null), placeholder = placeholder,
                        ) {
                            when (item) {
                                is Innertube.SongItem -> {
                                    val mediaItem = remember(item) { item.asMediaItem }
                                    val song = resolveSongDisplayMetadata(item.asSong ?: Song.makePlaceholder(""), storedRows[item.key])
                                    AlbumItem(
                                        thumbnailUrl = item.thumbnail?.url,
                                        title = song.cleanTitle(),
                                        authors = songArtistDisplayLabel(song, linkedCredits[item.key].orEmpty(), mediaItem),
                                        year = null,
                                        thumbnailSizePx = albumThumbnailSizePx,
                                        thumbnailSizeDp = albumThumbnailSizeDp,
                                        alternative = true,
                                        showAuthors = true,
                                        modifier = Modifier
                                            .clip(uiRoundnessShape())
                                            .combinedClickable(
                                                onClick = {
                                                    binder?.stopRadio()
                                                    binder?.player?.forcePlay(mediaItem.fromSurface(PlaybackSurface.Home, historySection))
                                                },
                                                onLongClick = {
                                                    menuState.display { SongItemMenu(navController = navController, song = song, sourceMediaItem = { mediaItem.fromSurface(PlaybackSurface.Home, historySection) }).MenuComponent() }
                                                }
                                            ),
                                        disableScrollingText = disableScrollingText
                                    )
                                }
                                is Innertube.AlbumItem -> {
                                    AlbumItem(
                                        album = item,
                                        alternative = true,
                                        thumbnailSizePx = albumThumbnailSizePx,
                                        thumbnailSizeDp = albumThumbnailSizeDp,
                                        bookmarkState = sectionAlbumBookmarkStatesMap[item.key],
                                        observeBookmarkState = false,
                                        disableScrollingText = disableScrollingText,
                                        modifier = Modifier.clip(uiRoundnessShape()).combinedClickable(
                                            onClick = { navController.navigate("${NavRoutes.album.name}/${item.key}") },
                                            onLongClick = { menuState.display { OnlineAlbumItemMenu(navController = navController, album = item).MenuComponent() } }
                                        )
                                    )
                                }
                                is Innertube.ArtistItem -> {
                                    ArtistItem(
                                        artist = item,
                                        thumbnailSizePx = albumThumbnailSizePx,
                                        thumbnailSizeDp = albumThumbnailSizeDp,
                                        alternative = true,
                                        bookmarkState = sectionArtistBookmarkStatesMap[item.key],
                                        observeBookmarkState = false,
                                        disableScrollingText = disableScrollingText,
                                        modifier = Modifier.clip(uiRoundnessShape()).combinedClickable(
                                            onClick = { navController.navigate("${NavRoutes.artist.name}/${item.key}") },
                                            onLongClick = { menuState.display { OnlineArtistItemMenu(navController = navController, artist = item).MenuComponent() } }
                                        )
                                    )
                                }
                                is Innertube.PlaylistItem -> {
                                    PlaylistItem(
                                        playlist = item,
                                        alternative = true,
                                        thumbnailSizePx = playlistThumbnailSizePx,
                                        thumbnailSizeDp = playlistThumbnailSizeDp,
                                        isBookmarked = sectionPlaylistBookmarkStatesMap[item.key],
                                        disableScrollingText = disableScrollingText,
                                        modifier = Modifier.clip(uiRoundnessShape()).combinedClickable(
                                            onClick = { navController.navigate(onlinePlaylistRoute(item.key)) },
                                            onLongClick = { menuState.display { OnlinePlaylistItemMenu(navController = navController, playlist = item).MenuComponent() } }
                                        )
                                    )
                                }
                                is Innertube.VideoItem -> {
                                    // Retrospectives use square album artwork and retain video actions.
                                    if (videosAsAlbums) {
                                        AlbumItem(
                                            thumbnailUrl = item.thumbnail?.url,
                                            title = item.info?.name,
                                            authors = item.authors.artistEntryNames().joinToString(", "),
                                            year = null,
                                            thumbnailSizePx = albumThumbnailSizePx,
                                            thumbnailSizeDp = albumThumbnailSizeDp,
                                            alternative = true,
                                            showAuthors = true,
                                            modifier = Modifier
                                                .clip(uiRoundnessShape())
                                                .combinedClickable(
                                                    onClick = {
                                                        binder?.stopRadio()
                                                        binder?.player?.forcePlay(item.asMediaItem.fromSurface(PlaybackSurface.Home, historySection))
                                                    },
                                                    onLongClick = { menuState.display { VideoItemMenu(navController = navController, mediaItem = item.asMediaItem.fromSurface(PlaybackSurface.Home, historySection)).MenuComponent() } }
                                                ),
                                            disableScrollingText = disableScrollingText
                                        )
                                    } else {
                                        VideoItem(
                                            video = item,
                                            thumbnailHeightDp = albumThumbnailSizeDp,
                                            thumbnailWidthDp = (albumThumbnailSizeDp * 16 / 9),
                                            likeState = sectionVideoLikeStatesMap[item.key],
                                            disableScrollingText = disableScrollingText,
                                            alternative = true,
                                            modifier = Modifier.clip(uiRoundnessShape()).combinedClickable(
                                                onClick = {
                                                    binder?.stopRadio()
                                                    binder?.player?.forcePlay(item.asMediaItem.fromSurface(PlaybackSurface.Home, historySection))
                                                },
                                                onLongClick = { menuState.display { VideoItemMenu(navController = navController, mediaItem = item.asMediaItem.fromSurface(PlaybackSurface.Home, historySection)).MenuComponent() } }
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    items(pendingShelfSlots(entries.size, 4, pendingItems), contentType = { "placeholder" }) {
                        ShelfPlaceholder {
                            YtmShelfCardPlaceholder(ytmShelfCards(entries.take(1), videosAsAlbums).first(), albumThumbnailSizeDp, playlistThumbnailSizeDp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GenericYtmShelfPlaceholder(
    endPaddingValues: PaddingValues,
    albumThumbnailSizeDp: Dp,
    playlistThumbnailSizeDp: Dp,
) {
    Column {
        TextPlaceholder(
            modifier = Modifier.padding(endPaddingValues).padding(horizontal = 12.dp).padding(top = homeSectionSpacing + 12.dp, bottom = 12.dp)
        )
        LazyRow(contentPadding = endPaddingValues) {
            items(4, key = { it }, contentType = { "placeholder" }) {
                ShimmerHost {
                    YtmShelfCardPlaceholder(
                        YtmShelfCard(YtmShelfPlaceholderKind.Album),
                        albumThumbnailSizeDp, playlistThumbnailSizeDp,
                    )
                }
            }
        }
    }
}
