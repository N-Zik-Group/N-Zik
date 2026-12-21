package app.n_zik.android.feature.home.screen.feed.content

import kotlin.random.Random
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.design.glass.material.backgrounds.glassMoodCardBackground
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.feature.library.artists.menu.OnlineArtistItemMenu
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistItemMenu
import app.n_zik.android.feature.library.songs.menu.SongItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.player.video.menu.VideoItemMenu
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.feature.library.songs.components.songArtistDisplayLabel
import app.n_zik.android.feature.home.screen.feed.sections.HomeSectionTitle
import app.n_zik.android.feature.home.screen.feed.sections.homeQueueLimit
import app.n_zik.android.feature.home.screen.feed.sections.moodCardInset
import app.n_zik.android.feature.home.screen.loading.ProgressiveShelfItem
import app.n_zik.android.feature.home.screen.loading.ShelfPlaceholder
import app.n_zik.android.feature.home.screen.loading.pendingShelfSlots
import app.n_zik.android.feature.home.screen.online.YtmShelfCardPlaceholder
import app.n_zik.android.feature.home.screen.online.ytmShelfCards
import app.n_zik.android.feature.home.screen.playback.remainingShelfItems
import app.n_zik.android.feature.home.screen.playback.shelfTracks
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.models.Song
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.items.PlaylistItem
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.VideoItem
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.localHomeSection
import app.n_zik.android.core.media.remoteHomeSection
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.design.helpers.ui.shimmerEffect
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.HomePage

/** Displays a populated shelf without coupling its cards to subsequent page loads. */
@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun YtmSectionItems(
    section: HomePage.Section,
    titleOverride: String? = null,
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
    showTitle: Boolean = true,
    pendingItems: Boolean = false,
    forcePlaceholder: Boolean = false,
) {
    if (section.items.isNotEmpty() && section.items.firstOrNull()?.key != null) {
        val historySection = sectionId?.let(::localHomeSection) ?: remoteHomeSection(section.title)
        val isSongOnly = section.items.all { item -> item is Innertube.SongItem }
        val sectionSongIds = remember(section.items) {
            section.items.filterIsInstance<Innertube.SongItem>().mapNotNull { it.key }
        }
        val storedRows by rememberSongRowMetadata(sectionSongIds)
        val linkedCredits by rememberSongRowArtistCredits(sectionSongIds)

        Column {
            if (showTitle) {
                HomeSectionTitle(
                    title = titleOverride ?: section.title,
                    historySection = historySection,
                    tracks = if (forcePlaceholder) null else { -> shelfTracks(section.items) },
                    verticalPadding = 12.dp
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

                val downloadsMapState by MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(initialValue = MyDownloadHelper.visibleDownloads.value, context = NzikDispatchers.DATA)
                val downloadedIds by remember {
                    derivedStateOf {
                        downloadsMapState.values
                            .filter { it.state == Download.STATE_COMPLETED }
                            .mapTo(HashSet()) { it.request.id }
                    }
                }
                val downloadStatesMap by remember(songItems) {
                    derivedStateOf {
                        songItems.associate { item ->
                            val songId = item.key
                            songId to when {
                                songId in downloadedIds -> DownloadedStateMedia.DOWNLOADED
                                else -> DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
                            }
                        }
                    }
                }

                CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
                    LazyHorizontalGrid(
                        rows = GridCells.Fixed(3),
                        flingBehavior = ScrollableDefaults.flingBehavior(),
                        contentPadding = endPaddingValues,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Dimensions.itemsVerticalPadding * 3 * 9)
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
                                val binder = LocalPlayerServiceBinder.current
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
                                ytmShelfCards(listOf(item)).single(), albumThumbnailSizeDp, playlistThumbnailSizeDp,
                                item = item,
                            )
                        }
                        if (forcePlaceholder) ShelfPlaceholder(placeholder) else ProgressiveShelfItem(
                            item.key, modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null), placeholder = placeholder,
                        ) {
                            when (item) {
                                is Innertube.SongItem -> {
                                    val binder = LocalPlayerServiceBinder.current
                                    val menuState = LocalMenuState.current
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
                                    val menuState = LocalMenuState.current
                                    AlbumItem(
                                        album = item,
                                        thumbnailSizePx = albumThumbnailSizePx,
                                        thumbnailSizeDp = albumThumbnailSizeDp,
                                        alternative = true,
                                        bookmarkState = sectionAlbumBookmarkStatesMap[item.key],
                                        observeBookmarkState = false,
                                        modifier = Modifier
                                            .clip(uiRoundnessShape())
                                            .combinedClickable(
                                                onClick = { onAlbumClick(item.key) },
                                                onLongClick = {
                                                    menuState.display { OnlineAlbumItemMenu(navController = navController, album = item).MenuComponent() }
                                                }
                                            ),
                                        disableScrollingText = disableScrollingText
                                    )
                                }
                                is Innertube.ArtistItem -> {
                                    val menuState = LocalMenuState.current
                                    ArtistItem(
                                        artist = item,
                                        thumbnailSizePx = albumThumbnailSizePx,
                                        thumbnailSizeDp = albumThumbnailSizeDp,
                                        alternative = true,
                                        bookmarkState = sectionArtistBookmarkStatesMap[item.key],
                                        observeBookmarkState = false,
                                        modifier = Modifier
                                            .clip(uiRoundnessShape())
                                            .combinedClickable(
                                                onClick = { onArtistClick(item.key) },
                                                onLongClick = {
                                                    menuState.display { OnlineArtistItemMenu(navController = navController, artist = item).MenuComponent() }
                                                }
                                            ),
                                        disableScrollingText = disableScrollingText
                                    )
                                }
                                is Innertube.PlaylistItem -> {
                                    val menuState = LocalMenuState.current
                                    PlaylistItem(
                                        playlist = item,
                                        thumbnailSizePx = playlistThumbnailSizePx,
                                        thumbnailSizeDp = playlistThumbnailSizeDp,
                                        alternative = true,
                                        showSongsCount = false,
                                        isYoutubePlaylist = true,
                                        isBookmarked = sectionPlaylistBookmarkStatesMap[item.key],
                                        modifier = Modifier
                                            .clip(uiRoundnessShape())
                                            .combinedClickable(
                                                onClick = { onPlaylistClick(item.key) },
                                                onLongClick = {
                                                    menuState.display { OnlinePlaylistItemMenu(navController = navController, playlist = item).MenuComponent() }
                                                }
                                            ),
                                        disableScrollingText = disableScrollingText
                                    )
                                }
                                is Innertube.VideoItem -> {
                                    val binder = LocalPlayerServiceBinder.current
                                    val menuState = LocalMenuState.current
                                    VideoItem(
                                        video = item,
                                        thumbnailHeightDp = albumThumbnailSizeDp,
                                        thumbnailWidthDp = (albumThumbnailSizeDp * 16 / 9),
                                        likeState = sectionVideoLikeStatesMap[item.key],
                                        disableScrollingText = disableScrollingText,
                                        alternative = true,
                                        modifier = Modifier
                                            .clip(uiRoundnessShape())
                                            .combinedClickable(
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
                    items(pendingShelfSlots(entries.size, 5, pendingItems), contentType = { "placeholder" }) {
                        ShelfPlaceholder {
                            YtmShelfCardPlaceholder(ytmShelfCards(entries.take(1)).first(), albumThumbnailSizeDp, playlistThumbnailSizeDp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MoodItemColored(
    mood: Innertube.Mood.Item,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val moodColor by remember { derivedStateOf { Color(mood.stripeColor) } }
    BaseChipItemColored(
        title = mood.title,
        stripeColor = moodColor,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
fun ChipItemColored(
    chip: Innertube.Chip,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chipColor = remember { Color(255, Random.nextInt(256), Random.nextInt(256), Random.nextInt(256)) }
    BaseChipItemColored(
        title = chip.title,
        stripeColor = chipColor,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun BaseChipItemColored(
    title: String?,
    stripeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shimmer: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .moodCardBounds()
            .glassMoodCardBackground(
                backgroundColor = colorPalette().background0,
                cardColor = colorPalette().background4,
                shape = thumbnailShape(),
            )
            .clickable(enabled = !shimmer, onClick = onClick)
    ) {
        val stripe = Modifier.width(5.dp).fillMaxHeight()
        Box(if (shimmer) stripe.shimmerEffect() else stripe.background(stripeColor))
        val style = typography().xs.semiBold.copy(color = colorPalette().text)
        val textModifier = Modifier.padding(horizontal = 10.dp)
        if (shimmer) ItemTextPlaceholder(title, style, textModifier, maxLines = 2)
        else BasicText(title.orEmpty(), style = style, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = textModifier)
    }
}

@Composable
internal fun MoodCardPlaceholder(modifier: Modifier = Modifier, title: String? = null) {
    BaseChipItemColored(title, Color.Transparent, onClick = {}, modifier = modifier, shimmer = true)
}

@Composable
private fun Modifier.moodCardBounds(): Modifier = padding(moodCardInset).width(160.dp).height(56.dp).clip(thumbnailShape())
