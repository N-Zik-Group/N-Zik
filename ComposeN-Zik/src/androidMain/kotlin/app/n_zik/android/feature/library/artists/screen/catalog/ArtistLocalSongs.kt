package app.n_zik.android.feature.library.artists.screen.catalog

import android.content.Context
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Locator
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.playback.shuffleMenuQueueApplied
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.core.formatting.formatAsDuration
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.collection.CollectionButtonToolbar
import app.n_zik.android.design.collection.CollectionFavoritesKind
import app.n_zik.android.design.collection.CollectionRecommendationSong
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.CollectionSmartShuffleCount
import app.n_zik.android.design.collection.rememberCollectionFavoritesButton
import app.n_zik.android.design.collection.rememberCollectionSmartShuffle
import app.n_zik.android.design.collection.trackRows
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.design.items.FullSongListPlaceholderCount
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.SongItemPlaceholders
import app.n_zik.android.design.items.rememberVisibleDownloadStates
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.design.swipe.playlistSwipeDownload
import app.n_zik.android.feature.library.artists.components.FollowButton
import app.n_zik.android.feature.library.artists.screen.overview.ArtistHeader
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.feature.search.components.bar.matchesCollectionSearch
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.components.ui.ordered
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.launchMobileCollectionPlayback
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.playback.controls.queueMediaItemsOffMain
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.innertube.requests.artist.ArtistPage

@OptIn(ExperimentalMaterial3Api::class)
@ExperimentalTextApi
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@UnstableApi
@Composable
fun ArtistLocalSongs(
    navController: NavController,
    localArtist: Artist?,
    artistPage: ArtistPage?,
    thumbnailPainter: Painter,
    songsState: MutableState<List<Song>?>,
    contentPadding: PaddingValues = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
    lazyListState: LazyListState = rememberLazyListState(),
) {
    localArtist ?: return
    val browseId = localArtist.id
    fun artistTrack(song: Song) = song.asMediaItem.withHistorySource(
        "artist", browseId, localArtist.name, localArtist.thumbnailUrl,
    )
    val context = LocalContext.current
    val forceShimmer = forceLoadingShimmerPreview()
    val guestLocked = rememberListenTogetherGuestLock()
    val binder = LocalPlayerServiceBinder.current
    val currentBinder by rememberUpdatedState(binder)
    val playbackScope = rememberCoroutineScope()
    var songs by songsState
    val search = key(browseId) { Search.detail() }
    val query = search.filterQuery
    val visibleSongs = rememberArtistSearch(songsState, query, forceShimmer)
    val itemSelector = key(browseId) { ItemSelector<Song>() }
    val smartShuffle = rememberCollectionSmartShuffle(
        browseId,
        songs.orEmpty(),
        enabled = LocalThemePreview.current == null && !forceShimmer,
        actionEnabled = !itemSelector.isActive,
    )
    fun actionSongs() = itemSelector.actionTargets(visibleSongs, Song::id, Song::id)
    fun queueSelection(playNext: Boolean) {
        queueLibrarySongs(playNext, context, { currentBinder }, ::actionSongs, itemSelector, ::artistTrack)
    }
    val offlineMode by OfflineMode.rememberEnabled()
    val addToPlaylist = PlaylistsMenu.forSongs(
        navController = navController,
        songs = ::actionSongs,
        onFailure = { error, preview ->
            Timber.tag("ArtistLibrary").e(error, "Failed to add songs to playlist ${preview.playlist.name}")
        },
        itemSelector = itemSelector,
    )

    LaunchedEffect(browseId) {
        Database.artistSongs(browseId).collect { songs = it }
    }

    val songCount = (songs?.size ?: 0) + smartShuffle.extraCount

    val songIds = remember(songs) { songs?.map { it.id }.orEmpty() }
    val likeStatesMap by remember(songIds) {
        LikeStateManager.getLikeStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val favoriteTargets = actionSongs()
    val favorites = rememberCollectionFavoritesButton(
        mediaItems = remember(favoriteTargets) { favoriteTargets.map(::artistTrack) },
        kind = CollectionFavoritesKind.Artist,
        enabled = songs != null && !forceShimmer,
        collectionKey = browseId,
        likeStates = likeStatesMap,
    )
    // Header, actions, search and summary precede the song rows.
    val trackRows = remember(visibleSongs, smartShuffle.recommendations, query) { smartShuffle.trackRows(visibleSongs, query) }
    val locator = Locator(lazyListState, listItemOffset = 4) {
        trackRows.mapNotNull { it.recommendation ?: it.original?.value }
    }
    val playlistStatesMap by remember(songIds) {
        PlaylistStateManager.getPlaylistStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    val visibleDownloadStates = rememberVisibleDownloadStates()
    val downloadsMapState by visibleDownloadStates.downloads
    val downloadStatesMap by rememberArtistDownloads(songsState, visibleDownloadStates.completedIds)
    val totalDurationMs = libraryDuration(songs, smartShuffle)

    val playlistSwipeLeftAction by rememberPreference(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite)
    val playlistSwipeRightAction by rememberPreference(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext)

    val menuState = LocalMenuState.current
    val pending = remember(browseId) { mutableStateOf(false) }
    val shufflePending by pending
    val download = key(browseId) { DownloadAllSongsDialog(requirePlayer = false, getSongs = ::actionSongs) }
    val removeDownload = key(browseId) { DeleteAllDownloadedSongsDialog { actionSongs().filterNot { it.isLocal } } }
    download.RenderAboveMenu(menuState)
    removeDownload.RenderAboveMenu(menuState)

    CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
        val rowFade = rememberShimmerRows(songs == null, count = 0)
        LazyColumn(
            state = lazyListState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize()
        ) {
            item("header") {
                ArtistHeader(
                    localArtist = localArtist,
                    artistPage = artistPage,
                    thumbnailPainter = thumbnailPainter
                )
            }
            item("action_buttons") {
                val targets = actionSongs()
                val hasTargets = targets.isNotEmpty()
                val hasPlaybackTargets = hasTargets && binder != null && !guestLocked
                val actions = mapOf(
                    ToolbarControl.SEARCH to search,
                    ToolbarControl.LOCATE to locator,
                    ToolbarControl.DOWNLOAD to download,
                    ToolbarControl.DELETE_DOWNLOADS to artistLibraryToolbarAction(
                        ToolbarControl.DELETE_DOWNLOADS, enabled = removeDownload.isEnabled, dismissOnClick = false,
                    ) {
                        removeDownload.onShortClick()
                    },
                    ToolbarControl.PLAY_NEXT to artistLibraryToolbarAction(
                        ToolbarControl.PLAY_NEXT, enabled = hasPlaybackTargets, dismissOnClick = false,
                    ) { queueSelection(playNext = true) },
                    ToolbarControl.ENQUEUE to artistLibraryToolbarAction(
                        ToolbarControl.ENQUEUE, label = R.string.player_action_enqueue_songs,
                        enabled = hasPlaybackTargets, dismissOnClick = false,
                    ) { queueSelection(playNext = false) },
                    ToolbarControl.SHUFFLE to artistLibraryToolbarAction(
                        ToolbarControl.SHUFFLE,
                        icon = shuffleButtonIcon(),
                        enabled = hasPlaybackTargets && !shufflePending,
                        dismissOnClick = false,
                    ) {
                        shuffleLibrarySongs(
                            currentBinder, pending, ::actionSongs, ::artistTrack, itemSelector, smartShuffle, menuState,
                        )
                    },
                    ToolbarControl.SELECT to itemSelector.selectionButton { visibleSongs.isNotEmpty() },
                    ToolbarControl.FAVORITES to favorites,
                    ToolbarControl.ADD_TO_PLAYLIST to artistLibraryToolbarAction(
                        ToolbarControl.ADD_TO_PLAYLIST,
                        enabled = hasTargets,
                        onClick = addToPlaylist::onShortClick,
                    ),
                )
                val availableActions = actions + (ToolbarControl.SMART_SHUFFLE to smartShuffle.action)
                ArtistLibraryToolbar(localArtist, availableActions, songs, forceShimmer) { offlineMode }
            }
            item("detail-search") {
                Column { search.SearchBar(this) }
            }
            item {
                ArtistLibrarySummary(songCount, totalDurationMs, forceShimmer, smartShuffle)
            }
            if (!artistLibraryStatus(songs == null, query, visibleSongs, rowFade)) {
                itemsIndexed(
                    items = trackRows,
                    key = { _, track -> track.key(Song::id) }
                ) { rowIndex, row ->
                    row.recommendation?.let { recommendation ->
                        CollectionRecommendationSong(
                            recommendation, smartShuffle, navController, itemSelector.isActive, rowFade.modifier(rowIndex).animateItem(fadeInSpec = null),
                        ) { visibleSongs.map(::artistTrack) }
                        return@itemsIndexed
                    }
                    val (index, song) = requireNotNull(row.original)
                    if (forceShimmer) {
                        SongItemPlaceholder(title = song.cleanTitle(), artist = song.cleanArtistsText())
                        return@itemsIndexed
                    }
                    Box(
                        rowFade.modifier(rowIndex).animateItem(fadeInSpec = null).fillMaxWidth()
                    ) {
                        val mediaItem = artistTrack(song)
                        SwipeablePlaylistItem(
                            mediaItem = mediaItem,
                            onDownload = playlistSwipeDownload(mediaItem),
                            onPlayNext = {
                                binder?.player.playNextFromSwipe(mediaItem)
                            },
                            onEnqueue = {
                                binder?.player?.enqueueFromSwipe(mediaItem)
                            },
                            downloadStateParam = downloadsMapState[song.id]?.state ?: Download.STATE_STOPPED,
                            downloadedStateMediaParam = downloadStatesMap[song.id] ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED,
                            swipeLeftActionParam = playlistSwipeLeftAction,
                            swipeRightActionParam = playlistSwipeRightAction
                        ) {
                            SongItem(
                                song = song,
                                sourceMediaItem = { mediaItem },
                                isLiked = likeStatesMap[song.id],
                                inPlaylist = playlistStatesMap[song.id],
                                navController = navController,
                                itemSelector = itemSelector,

                                onClick = {
                                    if (!itemSelector.isActive) {
                                        playbackScope.launchMobileCollectionPlayback(
                                            context, { currentBinder }, visibleSongs, index, ::artistTrack,
                                        ) { items, selected -> smartShuffle.mixPlayback(items, selected).first }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberArtistSearch(
    songsState: State<List<Song>?>,
    query: String,
    forceShimmer: Boolean,
): List<Song> {
    val songs by songsState
    val visibleSongs = remember(songs, query) {
        if (query.isBlank()) songs.orEmpty() else songs.orEmpty().filter { it.matchesCollectionSearch(query) }
    }
    SearchEmptyFeedback(query, visibleSongs.isEmpty(), loading = songs == null || forceShimmer)
    return visibleSongs
}

@Composable
private fun ArtistLibraryToolbar(
    localArtist: Artist,
    availableActions: Map<ToolbarControl, Button>,
    songs: List<Song>?,
    forceShimmer: Boolean,
    offlineMode: () -> Boolean,
) {
    val toolbarEnabled = songs != null && !forceShimmer
    CollectionButtonToolbar(
        bookmark = { FollowButton(enabled = toolbarEnabled) { localArtist }.ToolBarButton() },
        enabled = toolbarEnabled,
        bookmarkWidth = 100.dp,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
        buttons = ToolbarSurface.ARTIST_LIBRARY.ordered(
            if (offlineMode()) availableActions - ToolbarControl.DOWNLOAD else availableActions,
        ),
    )
}

@UnstableApi
private fun queueLibrarySongs(
    playNext: Boolean,
    context: Context,
    currentBinder: () -> PlayerServiceModern.Binder?,
    actionSongs: () -> List<Song>,
    itemSelector: ItemSelector<Song>,
    artistTrack: (Song) -> MediaItem,
) {
    if (currentBinder() == null) return
    val songsToAdd = actionSongs().toList().ifEmpty { return }
    val finishQueueEdit = itemSelector.captureQueueEditCompletion()
    NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
        val items = withContext(NzikDispatchers.DATA) { songsToAdd.map(artistTrack) }
        if (queueMediaItemsOffMain(items, context, playNext) { currentBinder()?.player }) finishQueueEdit()
    }
}

@Composable
private fun rememberArtistDownloads(songs: State<List<Song>?>, completed: State<Set<String>>) = remember {
    derivedStateOf {
        songs.value.orEmpty().associate { song ->
            song.id to if (song.id in completed.value) DownloadedStateMedia.DOWNLOADED
                else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
        }
    }
}

private fun libraryDuration(songs: List<Song>?, smartShuffle: CollectionSmartShuffle): Long =
    (songs?.sumOf { it.durationText?.let(::durationTextToMillis) ?: 0L } ?: 0L) + smartShuffle.extraDuration

@UnstableApi
private fun shuffleLibrarySongs(
    activeBinder: PlayerServiceModern.Binder?,
    shufflePending: MutableState<Boolean>,
    actionSongs: () -> List<Song>,
    artistTrack: (Song) -> MediaItem,
    itemSelector: ItemSelector<Song>,
    smartShuffle: CollectionSmartShuffle,
    menuState: MenuState,
) {
    if (!shufflePending.value && activeBinder != null && Shuffler.canStart()) {
        val tracks = actionSongs().map(artistTrack)
        if (tracks.isNotEmpty()) {
            val mediaItems = if (itemSelector.isActive) tracks else smartShuffle.mix(tracks)
            shufflePending.value = true
            Shuffler.play(
                activeBinder,
                mediaItems,
                onQueueApplied = menuState.shuffleMenuQueueApplied(activeBinder::triggerShuffleOkFlash),
                onComplete = { shufflePending.value = false },
            )
        }
    }
}

@Composable
private fun ArtistLibrarySummary(
    songCount: Int,
    totalDurationMs: Long,
    forceShimmer: Boolean,
    smartShuffle: CollectionSmartShuffle,
) {
    if (songCount > 0) {
        val text = if (totalDurationMs > 0) {
            pluralStringResource(R.plurals.library_song_count_with_duration, songCount, songCount, formatAsDuration(totalDurationMs))
        } else {
            pluralStringResource(R.plurals.library_song_count, songCount, songCount)
        }
        val style = MaterialTheme.typography.bodyLarge
        val modifier = Modifier.padding(top = 12.dp, bottom = 5.dp)
            .fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally)
        if (forceShimmer) MeasuredMetadataPlaceholder(text, style, modifier, maxLines = 1)
        else Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, style = style, color = colorPalette().text)
            CollectionSmartShuffleCount(smartShuffle.active, smartShuffle.loading, smartShuffle.extraCount, startPadding = 10.dp)
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
private fun LazyListScope.artistLibraryStatus(
    loading: Boolean,
    query: String,
    visibleSongs: List<Song>,
    rowFade: ShimmerRows,
): Boolean {
    if (loading) {
        item(key = "loading") { LazyShimmer(rowFade) { SongItemPlaceholders(count = FullSongListPlaceholderCount) } }
    } else if (query.isBlank() && visibleSongs.isEmpty()) {
        item(key = "empty") {
            Box(rowFade.modifier(0).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.artist_songs_unavailable_message),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colorPalette().textSecondary,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    } else return false
    return true
}
