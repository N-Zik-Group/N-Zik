package app.n_zik.android.feature.home.screen.ondevice

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.playback.SongShuffler
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.core.formatting.formatAsTime
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.ondevice.DeviceLibraryResults
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.observeDeviceLibrary
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.playerPositionKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.collection.CollectionArtworkHeader
import app.n_zik.android.design.collection.CollectionButtonToolbar
import app.n_zik.android.design.collection.DynamicOrientationLayout
import app.n_zik.android.design.glass.actions.GlassActionCellHeight
import app.n_zik.android.design.glass.actions.GlassStandaloneActionSize
import app.n_zik.android.design.glass.controls.PageButton
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.menu.actions.Enqueue
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.medium
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.albums.screen.details.AlbumBookmark
import app.n_zik.android.feature.library.artists.components.FollowButton
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.metadata.components.community.InfoAndCommunity
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.feature.search.components.bar.matchesCollectionSearch
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchNoResults
import app.n_zik.android.feature.settings.components.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.components.ui.visibleActions
import app.n_zik.android.integration.musicbrainz.MBMetadataHelper
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.addNextOffMain
import app.n_zik.android.playback.controls.enqueueOffMain
import app.n_zik.android.playback.controls.excludeMediaItems
import app.n_zik.android.playback.controls.forcePlayAtIndex
import app.n_zik.android.playback.services.PlayerServiceModern

@UnstableApi
@Composable
internal fun OnDeviceAlbumScreen(navController: NavController, id: String, miniPlayer: @Composable () -> Unit) {
    val detail by remember(id) {
        combine(Database.albumTable.findById(id), Database.songAlbumMapTable.allSongsOf(id)) { entity, tracks ->
            entity to tracks
        }
    }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    val album = detail?.first
    OnDeviceGroupScreen(
        navController,
        "album", id,
        album?.cleanTitle()?.takeIf { it.isNotBlank() } ?: stringResource(R.string.library_sort_album),
        R.drawable.album,
        album?.thumbnailUrl,
        detail?.second,
        { it.albumSongIds[id].orEmpty() },
        AlbumBookmark(id, localOnly = true),
        miniPlayer,
        info = {
            DeviceInfoAndCommunity(
                id = id,
                lastSyncAt = album?.mbLastFetch,
                lastSyncFailed = album?.let { it.mbLastFetch != null && it.genres == null } == true,
                sync = { MBMetadataHelper.Default.onAlbumViewed(id, force = true) },
                onInsightsClick = { navController.navigate("albumInsights/$id") },
                rating = album?.rating,
                ratingVotes = album?.ratingVotes,
                year = album?.year,
                countryCode = null,
                keywords = album?.keywords,
                bio = album?.wikipediaInfo,
            )
        },
    )
}

@UnstableApi
@Composable
internal fun OnDeviceArtistScreen(navController: NavController, id: String, miniPlayer: @Composable () -> Unit) {
    val detail by remember(id) {
        combine(Database.artistTable.findById(id), Database.songArtistMapTable.allSongsBy(id)) { entity, tracks ->
            entity to tracks
        }
    }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    val artist = detail?.first
    OnDeviceGroupScreen(
        navController,
        "artist", id,
        artist?.cleanName()?.takeIf { it.isNotBlank() } ?: stringResource(R.string.artist_title),
        R.drawable.artist,
        artist?.thumbnailUrl,
        detail?.second,
        { it.artistSongIds[id].orEmpty() },
        artist?.let { row -> FollowButton(localOnly = true) { row } },
        miniPlayer,
        info = {
            DeviceInfoAndCommunity(
                id = id,
                lastSyncAt = artist?.mbLastFetch,
                lastSyncFailed = artist?.let { it.mbLastFetch != null && it.genres == null } == true,
                sync = { MBMetadataHelper.Default.onArtistViewed(id, force = true) },
                onInsightsClick = { navController.navigate("artistInsights/$id") },
                rating = artist?.rating,
                ratingVotes = artist?.ratingVotes,
                year = artist?.beginYear?.toString(),
                countryCode = artist?.countryCode,
                keywords = artist?.keywords,
                bio = artist?.wikipediaBio,
            )
        },
    )
}

@Composable
private fun DeviceInfoAndCommunity(
    id: String,
    lastSyncAt: Long?,
    lastSyncFailed: Boolean,
    sync: suspend () -> Boolean,
    onInsightsClick: () -> Unit,
    rating: Float?,
    ratingVotes: Int?,
    year: String?,
    countryCode: String?,
    keywords: List<String>?,
    bio: String?,
) {
    val scope = rememberCoroutineScope()
    var isSyncing by remember(id) { mutableStateOf(false) }
    var pausedSeconds by remember(id) { mutableStateOf(0L) }

    InfoAndCommunity(
        rating = rating,
        ratingVotes = ratingVotes,
        year = year,
        countryCode = countryCode,
        keywords = keywords,
        links = null,
        bio = bio,
        lastSyncAt = lastSyncAt,
        lastSyncFailed = lastSyncFailed,
        pausedForSeconds = pausedSeconds,
        isSyncing = isSyncing,
        onResyncClick = {
            if (!isSyncing) {
                isSyncing = true
                scope.launch {
                    try {
                        val success = withContext(NzikDispatchers.DATA) { sync() }
                        pausedSeconds = MBMetadataHelper.Default.circuitOpenRemainingSeconds()
                        when {
                            success -> Toaster.s(R.string.metadata_musicbrainz_resync_success)
                            pausedSeconds > 0 -> Toaster.e(
                                appTextResources().getString(
                                    R.string.metadata_musicbrainz_resync_paused,
                                    (pausedSeconds / 60).coerceAtLeast(1),
                                )
                            )
                            else -> Toaster.e(R.string.metadata_musicbrainz_resync_error)
                        }
                    } finally {
                        isSyncing = false
                    }
                }
            }
        },
        onInsightsClick = onInsightsClick,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
private fun OnDeviceGroupScreen(
    navController: NavController,
    sourceType: String,
    sourceId: String,
    title: String,
    @DrawableRes placeholder: Int,
    thumbnailUrl: String?,
    tracks: List<Song>?,
    groupSongIds: (DeviceLibrarySnapshot) -> Set<String>,
    bookmark: Button?,
    miniPlayer: @Composable () -> Unit,
    info: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val palette = colorPalette()
    val type = typography()
    val binder = LocalPlayerServiceBinder.current
    val scope = rememberCoroutineScope()
    val playerPosition by rememberPreference(playerPositionKey, PlayerPosition.Bottom)
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    val parentalControl by rememberPreference(parentalControlEnabledKey, false)
    val profile = getActiveProfile(context)
    val deviceLibrary by remember(context, profile) { context.observeDeviceLibrary() }
        .collectAsStateWithLifecycle(DeviceLibraryResults.current(profile))
    val eligibleIds = deviceLibrary?.let(groupSongIds).orEmpty()
    val visibleTracks = remember(tracks, eligibleIds, parentalControl) {
        visibleDeviceGroupTracks(tracks, eligibleIds, parentalControl)
    }
    val lazyListState = rememberLazyListState()
    val search = Search.detail()
    val query = search.filterQuery
    val matchingTracks = remember(visibleTracks, query) {
        if (query.isBlank()) visibleTracks else visibleTracks.filter { it.matchesCollectionSearch(query) }
    }
    val duration = remember(visibleTracks) { visibleTracks.sumOf { durationTextToMillis(it.durationText.orEmpty()) } }
    val artwork = (sequenceOf(thumbnailUrl) + visibleTracks.asSequence().map(Song::thumbnailUrl))
        .filterNotNull()
        .map(::cleanPrefix)
        .firstOrNull { it.startsWith("content:") || it.startsWith("file:") }

    fun deviceTrack(song: Song) = song.asMediaItem
        .withHistorySource(sourceType, sourceId, title, thumbnailUrl)
        .fromSurface(PlaybackSurface.Device)

    fun play(tracksToPlay: List<Song>, selectedId: String? = null) {
        playDeviceSongs(scope, binder, context, tracksToPlay, selectedId, ::deviceTrack)
    }

    val itemSelector = ItemSelector<Song>()
    val menuState = LocalMenuState.current
    fun actionTracks() = itemSelector.actionTargets(matchingTracks, Song::id, Song::id)
    fun hasSelection() = actionTracks().isNotEmpty()
    val shuffle = SongShuffler(::actionTracks)
    fun queueSelection(playNext: Boolean) {
        queueDeviceSongs(scope, binder, context, playNext, ::actionTracks, itemSelector, menuState, ::deviceTrack)
    }
    val playNext = PlayNext(dismissOnClick = false) { queueSelection(playNext = true) }
    val enqueue = Enqueue(dismissOnClick = false) { queueSelection(playNext = false) }

    val artworkPainter = ImageCacheFactory.Painter(artwork)
    val isArtist = placeholder == R.drawable.artist
    val addToPlaylist = PlaylistsMenu.deferred(
        navController = navController,
        captureMediaItems = {
            val snapshot = actionTracks().toList()
            if (snapshot.isEmpty()) null else suspend { snapshot.map(::deviceTrack) }
        },
        onFailure = { error, _ ->
            Timber.tag("OnDeviceGroupScreen").e(error, "Failed to add songs to playlist")
        },
        itemSelector = itemSelector,
        localDestinationsOnly = true,
    )
    val forceShimmer = forceLoadingShimmerPreview()
    val isLoading = tracks == null || deviceLibrary == null
    val showShimmer = isLoading || forceShimmer
    val rowFade = rememberShimmerRows(showShimmer, count = 0)
    SearchEmptyFeedback(query, matchingTracks.isEmpty(), loading = showShimmer)
    Box(Modifier.fillMaxSize().background(palette.background0)) {
        DynamicOrientationLayout(
            artworkPainter,
            shape = if (isArtist) artistThumbnailShape() else null,
            thumbnailContentPadding = rememberPageChromeContentPadding(),
            isLoading = showShimmer,
        ) {
            LazyColumn(
                state = lazyListState,
                contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "header") {
                    CollectionArtworkHeader(
                        title, artworkPainter, disableScrollingText,
                        frameAction = false,
                        isLoading = showShimmer,
                        fullWidthTitleShimmer = !isArtist,
                    ) {
                        OnDeviceFolderBadge()
                    }
                }
                if (!isArtist) item(key = "album_details") {
                    DeviceAlbumStats(visibleTracks.size, duration, isLoading, forceShimmer, type, palette)
                }
                item(key = "action_buttons") {
                    val actions = mapOf(
                        ToolbarControl.SEARCH to search,
                        ToolbarControl.SHUFFLE to itemSelector.guard(shuffle, ::hasSelection),
                        ToolbarControl.PLAY_NEXT to itemSelector.guard(playNext, ::hasSelection),
                        ToolbarControl.ENQUEUE to itemSelector.guard(enqueue, ::hasSelection),
                        ToolbarControl.SELECT to itemSelector,
                        ToolbarControl.ADD_TO_PLAYLIST to itemSelector.guard(addToPlaylist, ::hasSelection),
                    )
                    DeviceGroupToolbar(
                        actions, isArtist, hasSelection(), itemSelector, matchingTracks, binder != null, bookmark,
                        showShimmer, isLoading, type, palette,
                    )
                }
                item(key = "detail-search") {
                    Column { search.SearchBar(this) }
                }
                if (!isLoading) item(key = "info_and_community") { info() }
                deviceGroupRows(
                    isLoading, query, visibleTracks, matchingTracks, rowFade, type, showShimmer,
                    navController, itemSelector, ::deviceTrack,
                ) { play(matchingTracks, it.id) }
            }
        }
        Box(Modifier.align(if (playerPosition == PlayerPosition.Top) Alignment.TopCenter else Alignment.BottomCenter).padding(vertical = 5.dp)) {
            miniPlayer()
        }
    }
}

internal fun visibleDeviceGroupTracks(
    tracks: List<Song>?,
    eligibleIds: Set<String>,
    parentalControl: Boolean,
): List<Song> = tracks.orEmpty().filter { it.id in eligibleIds && (!parentalControl || !it.title.hasExplicitPrefix()) }

@Composable
private fun DeviceAlbumStats(
    songCount: Int,
    duration: Long,
    isLoading: Boolean,
    forceShimmer: Boolean,
    type: Typography,
    palette: ColorPalette,
) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (isLoading) {
            BasicText(
                stringResource(R.string.common_loading_message),
                style = type.xs.medium.copy(color = palette.textSecondary),
                maxLines = 1,
            )
        } else {
            val stats = pluralStringResource(
                R.plurals.library_song_count_with_duration,
                songCount,
                songCount,
                formatAsTime(duration),
            )
            if (forceShimmer) ItemTextPlaceholder(stats, type.xs.medium)
            else BasicText(stats, style = type.xs.medium, maxLines = 1)
        }
    }
}

@UnstableApi
private fun playDeviceSongs(
    scope: CoroutineScope,
    binder: PlayerServiceModern.Binder?,
    context: Context,
    tracksToPlay: List<Song>,
    selectedId: String?,
    deviceTrack: (Song) -> MediaItem,
) {
    scope.launch {
        val service = binder ?: return@launch
        val mediaItems = withContext(NzikDispatchers.DATA) {
            service.player.excludeMediaItems(tracksToPlay.map(deviceTrack), context)
        }
        val index = if (selectedId == null) 0 else mediaItems.indexOfFirst { it.mediaId == selectedId }
        if (index in mediaItems.indices) {
            service.stopRadio()
            service.player.forcePlayAtIndex(mediaItems, index)
        }
    }
}

@UnstableApi
private fun queueDeviceSongs(
    scope: CoroutineScope,
    binder: PlayerServiceModern.Binder?,
    context: Context,
    playNext: Boolean,
    actionTracks: () -> List<Song>,
    itemSelector: ItemSelector<Song>,
    menuState: MenuState,
    deviceTrack: (Song) -> MediaItem,
) {
    val player = binder?.player ?: return
    val songs = actionTracks().ifEmpty { return }
    val endSelection = itemSelector.captureSelectionCompletion()
    val menuKey = menuState.transitionKey
    scope.launch {
        val items = withContext(NzikDispatchers.DATA) { songs.map(deviceTrack) }
        val queued = if (playNext) player.addNextOffMain(items, context)
            else player.enqueueOffMain(items, context)
        if (queued) {
            endSelection()
            if (menuState.isCurrentMenu(menuKey)) menuState.hide()
        }
    }
}

@Composable
private fun DeviceGroupToolbar(
    actions: Map<ToolbarControl, MenuIcon>,
    isArtist: Boolean,
    hasTargets: Boolean,
    itemSelector: ItemSelector<Song>,
    matchingTracks: List<Song>,
    hasPlayer: Boolean,
    bookmark: Button?,
    showShimmer: Boolean,
    isLoading: Boolean,
    type: Typography,
    palette: ColorPalette,
) {
    val surface = if (isArtist) ToolbarSurface.ARTIST_DEVICE else ToolbarSurface.ALBUM_DEVICE
    val buttons = surface.visibleActions().mapNotNull { control ->
        val action = actions[control] ?: return@mapNotNull null
        val available = control.availableInDeviceGroup(
            hasTargets = hasTargets,
            canSelect = itemSelector.isActive || matchingTracks.isNotEmpty(),
            hasPlayer = hasPlayer,
        )
        if (available) action else action.disabledWhileLoading()
    }
    CollectionButtonToolbar(
        bookmark = {
            DeviceGroupBookmark(showShimmer, isArtist, bookmark, type, palette)
        },
        buttons = buttons,
        enabled = !showShimmer,
        showBookmark = bookmark != null || (isLoading && isArtist),
        bookmarkWidth = if (isArtist) 100.dp else GlassStandaloneActionSize,
        modifier = if (isArtist) Modifier.padding(top = 12.dp, bottom = 8.dp)
            else Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun DeviceGroupBookmark(
    showShimmer: Boolean,
    isArtist: Boolean,
    bookmark: Button?,
    type: Typography,
    palette: ColorPalette,
) {
    when {
        showShimmer && !isArtist -> (bookmark as? MenuIcon)?.disabledWhileLoading()?.ToolBarButton()
        showShimmer && isArtist -> PageButton(
            onClick = {},
            modifier = Modifier.size(100.dp, GlassActionCellHeight),
            enabled = false,
            contentPadding = PaddingValues(0.dp),
        ) {
            BasicText(stringResource(R.string.artist_action_follow),
                style = type.s.copy(color = palette.textDisabled))
        }
        else -> bookmark?.ToolBarButton()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
private fun LazyListScope.deviceGroupRows(
    isLoading: Boolean,
    query: String,
    visibleTracks: List<Song>,
    matchingTracks: List<Song>,
    rowFade: ShimmerRows,
    type: Typography,
    showShimmer: Boolean,
    navController: NavController,
    itemSelector: ItemSelector<Song>,
    deviceTrack: (Song) -> MediaItem,
    play: (Song) -> Unit,
) {
    if (!isLoading && query.isBlank() && visibleTracks.isEmpty()) {
        item(key = "empty") {
            Box(rowFade.modifier(0)) {
                SearchNoResults(text = stringResource(R.string.common_empty_items))
            }
        }
    }
    if (isLoading || visibleTracks.isNotEmpty()) item(key = "songsTitle") {
        BasicText(
            text = stringResource(R.string.library_songs_title),
            style = type.m.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    if (showShimmer) {
        items(
            count = if (isLoading) 4 else matchingTracks.size,
            key = { index -> matchingTracks.getOrNull(index)?.id ?: "device-song-loading-$index" },
        ) { index ->
            val song = matchingTracks.getOrNull(index)
            LazyShimmer(rowFade) {
                SongItemPlaceholder(title = song?.cleanTitle(), artist = song?.cleanArtistsText(), onDevice = true)
            }
        }
    } else {
        items(matchingTracks, key = { it.id }) { song ->
            SongItem(song, navController = navController, itemSelector = itemSelector,
                sourceMediaItem = { deviceTrack(song) },
                modifier = rowFade.modifier(0).animateItem(fadeInSpec = null),
                onClick = { if (!itemSelector.isActive) play(song) })
        }
    }
}

internal fun ToolbarControl.availableInDeviceGroup(hasTargets: Boolean, canSelect: Boolean, hasPlayer: Boolean): Boolean =
    when (this) {
        ToolbarControl.SEARCH -> true
        ToolbarControl.SELECT -> canSelect
        ToolbarControl.SHUFFLE, ToolbarControl.PLAY_NEXT, ToolbarControl.ENQUEUE -> hasTargets && hasPlayer
        else -> hasTargets
    }

private fun MenuIcon.disabledWhileLoading(): MenuIcon {
    val action = this
    return object : MenuIcon {
        override val iconId get() = action.iconId
        override val menuIconTitle: String
            @Composable get() = action.menuIconTitle
        override val color
            @Composable get() = colorPalette().textDisabled
        override val isEnabled = false
        override fun onShortClick() = Unit
    }
}
