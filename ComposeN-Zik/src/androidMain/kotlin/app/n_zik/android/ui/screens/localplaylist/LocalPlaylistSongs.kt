package app.n_zik.android.ui.screens.localplaylist

import app.n_zik.android.components.playlist.launchLocalPlaylistDeletion
import app.n_zik.android.components.playlist.importPlaylistLink
import app.n_zik.android.components.playlist.playlistDeletionConfirmationText
import app.n_zik.android.utils.enqueue

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import com.github.doyaaaaaken.kotlincsv.client.KotlinCsvExperimental
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import timber.log.Timber

import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.MONTHLY_PREFIX
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.utils.player.addNextOffMain
import app.n_zik.android.utils.player.enqueueOffMain
import app.n_zik.android.components.menu.withMenuClick
import app.n_zik.android.components.menu.isCurrentMenu
import app.n_zik.android.components.menu.openExternalMenuLink
import app.n_zik.android.R
import app.n_zik.android.components.tab.showSmartShuffleResult
import app.n_zik.android.components.menu.playlist.rememberCollectionAddAction
import app.n_zik.android.components.menu.playlist.playlistActionsAnchor
import app.n_zik.android.appContext
import app.n_zik.android.cleanPrefix
import app.n_zik.android.colorPalette
import app.n_zik.android.components.SongItem
import app.n_zik.android.components.dialog.common.AboveMenuDialogPresence
import app.n_zik.android.components.dialog.common.ConfirmationDialog
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.RenderAboveMenu
import app.n_zik.android.components.dialog.media.YouTubeLinkImportDialog
import app.n_zik.android.components.dialog.export.ExportSongsToCSVDialog
import app.n_zik.android.components.dialog.playlist.ChangePlaylistCoverDialog
import app.n_zik.android.components.dialog.playlist.PlaylistInsertionDialog
import app.n_zik.android.components.dialog.playlist.ChangePlaylistBrowseIdDialog
import app.n_zik.android.components.dialog.playlist.canChangePlaylistBrowseId
import app.n_zik.android.components.dialog.playlist.RenamePlaylistAuthorDialog
import app.n_zik.android.components.dialog.playlist.RenamePlaylistDialog
import app.n_zik.android.components.dialog.settings.LocalPlaylistToolbarSettingsDialog
import app.n_zik.android.components.dialog.song.UpdateSongDialog
import app.n_zik.android.components.dialog.tab.DeleteAllDownloadedSongsDialog
import app.n_zik.android.components.dialog.tab.DownloadAllSongsDialog
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassControlOverflowColumn
import app.n_zik.android.components.glass.GlassToolbarButtons
import app.n_zik.android.components.glass.GlassToolbarColumn
import app.n_zik.android.components.glass.GlassToolbarRow
import app.n_zik.android.components.glass.glassGlobalIndication
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.glass.usesGlassMaterial
import app.n_zik.android.components.navigation.rememberPageChromeContentPadding
import app.n_zik.android.components.playlist.LocalPlaylistHeaderSurfaceScope
import app.n_zik.android.components.playlist.PinPlaylist
import app.n_zik.android.components.playlist.PlaylistSongsSort
import app.n_zik.android.components.playlist.RefreshPlaylistOnOpening
import app.n_zik.android.components.playlist.Reposition
import app.n_zik.android.components.playlist.canEditPlaylistMembershipInView
import app.n_zik.android.components.playlist.canOfferPlaylistDeleteAction
import app.n_zik.android.components.playlist.launchPlaylistSourceRefresh
import app.n_zik.android.components.playlist.launchSavedPlaylistBookmarkToggle
import app.n_zik.android.components.playlist.localPlaylistHeaderSurface
import app.n_zik.android.components.playlist.playlistMembershipSwipeAction
import app.n_zik.android.hasExplicitPrefix
import app.n_zik.android.components.playlist.playlistRefreshOnOpenAction
import app.n_zik.android.components.podcast.launchSavedPodcastBookmarkToggle
import app.n_zik.android.components.rememberSongRowMetadata

import app.n_zik.android.components.search.SearchEmptyFeedback
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import app.n_zik.android.components.search.SearchNoResults
import app.n_zik.android.components.search.SearchEmptySpace
import app.n_zik.android.components.settings.appearance.preview.ThemePreviewAssets
import app.n_zik.android.components.shuffleButtonIcon
import app.n_zik.android.components.dialog.playlist.ImportPlaylistFormatDialog
import app.n_zik.android.components.tab.ImportSongsFromCSV
import app.n_zik.android.components.tab.ImportSongsFromServices
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.components.tab.selectionActionTargets
import app.n_zik.android.components.tab.Locator
import app.n_zik.android.components.tab.Search
import app.n_zik.android.components.tab.SongShuffler
import app.n_zik.android.components.ui.CollectionFavoritesKind
import app.n_zik.android.components.ui.InlineCircularLoader
import app.n_zik.android.components.ui.rememberCollectionFavoritesButton
import app.n_zik.android.components.ui.screens.home.GlassHomeChips
import app.n_zik.android.components.ui.screens.home.onDevice.OnDeviceCoverBadge
import app.n_zik.android.compose.persist.persistList
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.podcastSourceBrowseId
import app.n_zik.android.core.database.podcastEpisodeFallback
import app.n_zik.android.core.database.isYouTubePlaylistSource
import app.n_zik.android.core.database.LikeStateManager
import app.n_zik.android.core.database.PlaylistLinkKind
import app.n_zik.android.core.database.PlaylistStateManager
import app.n_zik.android.core.database.canBookmarkPlaylist
import app.n_zik.android.core.database.canRefreshPlaylist
import app.n_zik.android.components.playlist.removeStoredPlaylistSongs
import app.n_zik.android.core.database.isPlaylistBookmarked
import app.n_zik.android.core.database.playlistLinkKind
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.utils.excludeMediaItems
import app.n_zik.android.listentogether.listenTogetherGuestLock
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.ondevice.DeviceLibraryResults
import app.n_zik.android.core.ondevice.observeDeviceLibrary
import app.n_zik.android.core.ondevice.deviceLibraryEnabled
import app.n_zik.android.core.ondevice.groupByDeviceAvailability
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.boundProcessStorageIdentity
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.core.rewind.RewindPlaylists.portablePlaylistName
import app.n_zik.android.core.rewind.RewindPlaylists.rewindDisplayName
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.utils.completedDownloadRequestIds
import app.n_zik.android.components.playlist.rememberPlaylistDownloadStates
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.enums.PlaylistSongSortBy
import app.n_zik.android.enums.QueueSwipeAction
import app.n_zik.android.enums.RecommendationsNumber
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.playback.utils.asSmartShuffleRecommendation
import app.n_zik.android.playback.utils.smartShuffleRecommendationIds
import app.n_zik.android.themed.n_zik.component.playlist.PositionLock
import app.n_zik.android.thumbnailShape
import app.n_zik.android.typography
import app.n_zik.android.ui.components.SwipeableQueueItem
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.ui.components.tab.toolbar.Descriptive
import app.n_zik.android.ui.components.tab.toolbar.Dialog
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.ui.components.themed.Bookmark
import app.n_zik.android.ui.components.themed.Enqueue
import app.n_zik.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.ui.components.themed.HeaderWithIcon
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.ui.components.themed.IconInfo
import app.n_zik.android.ui.components.themed.ListenOnYouTube
import app.n_zik.android.ui.components.themed.PlayNext
import app.n_zik.android.ui.components.themed.Playlist
import app.n_zik.android.ui.components.themed.PlaylistsMenu
import app.n_zik.android.ui.components.themed.ResetThumbnail
import app.n_zik.android.ui.components.themed.Synchronize
import app.n_zik.android.ui.components.themed.ThumbnailPicker
import app.n_zik.android.ui.items.FullSongListPlaceholderCount
import app.n_zik.android.ui.items.ItemArtworkPlaceholder
import app.n_zik.android.ui.items.ItemContainer
import app.n_zik.android.ui.items.SongItemPlaceholder
import app.n_zik.android.ui.items.SongItemPlaceholders
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.onOverlay
import app.n_zik.android.ui.styling.overlay
import app.n_zik.android.ui.styling.px
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.ExternalUris
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.withPodcastSourceFallback
import app.n_zik.android.utils.center
import app.n_zik.android.core.profiles.findPlaylistThumbnail
import app.n_zik.android.core.profiles.playlistThumbnailProfile
import app.n_zik.android.utils.color
import app.n_zik.android.utils.compactPlayTimeLabel
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.playlist.resetPlaylistThumbnail
import app.n_zik.android.utils.disableScrollingTextKey
import app.n_zik.android.utils.forcePlayAtIndex
import app.n_zik.android.utils.formatAsTime
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.localPlaylistToolbarOrderKey
import app.n_zik.android.utils.startPlaylistRowDownload
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.playlist.supportsInsertionPosition
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.queueSwipeLeftActionKey
import app.n_zik.android.utils.queueSwipeRightActionKey
import app.n_zik.android.utils.recommendationsNumberKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.semiBold
import app.n_zik.android.utils.showFloatingIconKey
import app.n_zik.innertube.requests.relatedSongs

@KotlinCsvExperimental
@ExperimentalTextApi
@SuppressLint("SuspiciousIndentation", "UnrememberedMutableState")
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@ExperimentalComposeUiApi
@UnstableApi
@Composable
fun LocalPlaylistSongs(
    navController: NavController,
    playlistId: Long,
    onDelete: () -> Unit,
    forceOnDevice: Boolean = false,
) {
    // Essentials
    val context = LocalContext.current
    val forceShimmer = forceLoadingShimmerPreview()
    val glassSettings = rememberGlassSettings()
    val glassActions = glassSettings.usesGlassMaterial(GlassArea.ActionButtons)
    val binder = LocalPlayerServiceBinder.current
    val coroutineScope = rememberCoroutineScope()
    val lazyListState = rememberLazyListState()
    val uriHandler = LocalUriHandler.current

    // Settings
    val parentalControlEnabled by rememberPreference( parentalControlEnabledKey, false )

    val disableScrollingText by rememberPreference( disableScrollingTextKey, false )
    // Full offline mode (spec-full-offline-mode): network toolbar actions removed,
    // the import dialog prunes its network choices; listen_on_yt is EXTERNAL and stays.
    val offlineModeState = OfflineMode.rememberEnabled()
    val offlineMode by offlineModeState
    val deviceLibraryAvailable = deviceLibraryEnabled()
    var onDeviceSelected by rememberSaveable(playlistId) { mutableStateOf(false) }
    val onDeviceOnly = forceOnDevice || (deviceLibraryAvailable && onDeviceSelected)
    var isRecommendationEnabled by remember { mutableStateOf(false) }

    // Non-vital

    val preview = app.n_zik.android.components.settings.appearance.preview.LocalThemePreview.current
    val thumbnailUrl = remember(playlistId, preview) {
        mutableStateOf(if (preview == null) "" else android.net.Uri.fromFile(ThemePreviewAssets.file(appContext(), "tide.jpg")).toString())
    }
    val playlistResult by remember(playlistId, preview) {
        val source = if (preview != null) {
            kotlinx.coroutines.flow.flowOf(Playlist(id = playlistId, name = "Sunday Headphones"))
        } else {
            Database.playlistTable.findById(playlistId)
        }
        source.map { Result.success(it) }
    }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    val playlist = playlistResult?.getOrNull()
    val podcastBrowseId = podcastSourceBrowseId(playlist?.browseId)
    val podcastEpisodeFallback = playlist.podcastEpisodeFallback()
    // Spec 2: generated `rewind-*` playlists are protected (Spotify principle) and get
    // the "Rewind Top" sort option; declared before the sort wiring that consumes it
    val membershipEditableState = rememberUpdatedState(canEditPlaylistMembershipInView(playlist, forceOnDevice))
    val membershipEditable by membershipEditableState
    if (preview == null && !onDeviceOnly) RefreshPlaylistOnOpening(playlistId, playlist, offlineMode)
    val refreshOnOpen = playlistRefreshOnOpenAction(playlist)

    val isRewindPlaylist = playlist?.name?.let(RewindPlaylists::isReservedName) == true

    val sort = PlaylistSongsSort(playlistId, isRewind = isRewindPlaylist)
    sort.onDeviceCriterionAvailable = deviceLibraryAvailable && !onDeviceOnly && playlist != null &&
        !isYouTubePlaylistSource(playlist.browseId, playlist.isYoutubePlaylist)
    val deviceSortOrder = sort.sortOrder.takeIf { sort.sortBy == PlaylistSongSortBy.OnDevice }

    val loadedItems by remember( sort.sortBy, sort.sortOrder, preview ) {
        if (preview != null) kotlinx.coroutines.flow.flowOf(app.n_zik.android.components.settings.appearance.preview.ThemePreviewDemo.queue)
        else if (sort.sortBy == PlaylistSongSortBy.Downloaded) {
            val sortOrder = sort.sortOrder
            val completedIds = MyDownloadHelper.downloads
                .map { it.completedDownloadRequestIds() }
                .distinctUntilChanged()
            Database.songPlaylistMapTable
                    .sortSongs( playlistId, PlaylistSongSortBy.Title, SortOrder.Ascending )
                    .combine(completedIds) { list, downloaded ->
                        if (sortOrder == SortOrder.Ascending) {
                            list.sortedByDescending { it.id in downloaded }
                        } else {
                            list.sortedBy { it.id in downloaded }
                        }
                    }
                    .flowOn( NzikDispatchers.DATA )
                    .distinctUntilChanged()
        } else {
            Database.songPlaylistMapTable
                    .sortSongs( playlistId, sort.sortBy, if (deviceSortOrder != null) SortOrder.Ascending else sort.sortOrder )
                    .flowOn( NzikDispatchers.DATA )
                    .distinctUntilChanged()
        }
    }.collectAsStateWithLifecycle( null, context = NzikDispatchers.DATA )
    val playlistTracks = loadedItems.orEmpty()
    val hasDeviceTracks = playlistTracks.any { it.isLocal }
    val deviceOnlyPlaylist = playlistTracks.isNotEmpty() && playlistTracks.all { it.isLocal }
    LaunchedEffect(loadedItems, hasDeviceTracks, deviceLibraryAvailable) {
        if (!deviceLibraryAvailable || (loadedItems != null && !hasDeviceTracks)) onDeviceSelected = false
    }
    val profile = getActiveProfile(context)
    val profileOwner = boundProcessStorageIdentity()
    val needsDeviceScan = onDeviceOnly || deviceSortOrder != null
    val scan by remember(context, profile, needsDeviceScan) {
        if (needsDeviceScan) context.observeDeviceLibrary() else kotlinx.coroutines.flow.flowOf(null)
    }.collectAsStateWithLifecycle(DeviceLibraryResults.current(profile))
    val sourceTracks = loadedItems
    val sourceScan = scan
    val items = remember(sourceTracks, sourceScan, onDeviceOnly, deviceSortOrder) {
        val songs = sourceTracks.orEmpty()
        val availableIds = sourceScan?.songIds.orEmpty()
        if (onDeviceOnly) songs.filter { it.isLocal && it.id in availableIds } else songs
    }
    val sortPreferenceKey = "PlaylistSongsSortBy_$playlistId"
    LaunchedEffect(playlist, playlistTracks, preview) {
        if (preview != null || playlist == null || playlistTracks.isEmpty()) return@LaunchedEffect
        if (context.preferences.contains(sortPreferenceKey)) return@LaunchedEffect
        val initialSort = defaultPlaylistSongSort(playlist.browseId, isRewindPlaylist, playlistTracks)
        if (initialSort != PlaylistSongSortBy.Title) sort.sortBy = initialSort
    }

    val itemSelector = ItemSelector<Song>()
    val search = Search.detail()
    val query = search.filterQuery
    var relatedSongs by rememberSaveable { mutableStateOf(emptyMap<Song, Int>()) }
    val recommendationIds = remember(relatedSongs) { relatedSongs.keys.map(Song::id) }
    val storedRecommendations by rememberSongRowMetadata(recommendationIds)
    val displayRecommendations = remember(relatedSongs, storedRecommendations) {
        relatedSongs.entries.sortedByDescending { it.value }.associate { (song, position) ->
            resolveSongDisplayMetadata(song, storedRecommendations[song.id]) to position
        }
    }
    val tracksLoaded = sourceTracks != null
    val songProjectionReady = tracksLoaded && (!needsDeviceScan || sourceScan != null)
    val projectedSongs = remember(tracksLoaded, items, displayRecommendations, query, parentalControlEnabled,
        onDeviceOnly, isRecommendationEnabled, deviceSortOrder, sourceScan) {
        if (!tracksLoaded) return@remember null
        val visible = projectLocalPlaylistSongs(
            songs = items,
            recommendations = if (isRecommendationEnabled) displayRecommendations else emptyMap(),
            query = query,
            onDeviceOnly = onDeviceOnly,
            parentalControlEnabled = parentalControlEnabled,
        )
        val availableIds = sourceScan?.songIds.orEmpty()
        if (deviceSortOrder != null) visible.groupByDeviceAvailability(deviceSortOrder) { it.id in availableIds }
        else visible
    }
    val retainedSongs = key(playlistId, forceOnDevice) {
        persistList<Song>("localPlaylist/$playlistId/${if (forceOnDevice) "on_device/" else ""}songs/on_display")
    }
    var itemsOnDisplay by rememberLocalPlaylistRows(projectedSongs, retainedSongs)
    val recommendationsOnDisplay = remember(items, displayRecommendations, isRecommendationEnabled, onDeviceOnly) {
        if (isRecommendationEnabled && !onDeviceOnly) smartShuffleRecommendationIds(items, displayRecommendations)
        else emptySet()
    }
    fun playbackItem(song: Song) = song.asMediaItem
        .withPodcastSourceFallback(podcastEpisodeFallback)
        .asSmartShuffleRecommendation(song.id in recommendationsOnDisplay)

    val capturePlaylistActionSongs by rememberUpdatedState {
        // A click can arrive after its source changed but before the next composition.
        val ready = playlist != null && !forceShimmer && songProjectionReady &&
            sourceTracks != null && loadedItems === sourceTracks &&
            search.filterQuery == query && onDeviceOnly == (forceOnDevice || onDeviceSelected) &&
            (!needsDeviceScan || (sourceScan != null && scan === sourceScan))
        if (ready) localPlaylistActionSongs(itemsOnDisplay, itemSelector, onDeviceOnly, itemSelector.isActive)
        else emptyList()
    }
    fun getSongs() = capturePlaylistActionSongs()
    val hasEligibleSelection = { getSongs().isNotEmpty() }

    var bookmarkPending by remember(playlistId) { mutableStateOf(false) }
    val bookmark = Bookmark(isBookmarked = isPlaylistBookmarked(playlist), enabled = !forceShimmer && !bookmarkPending) {
        val target = playlist ?: return@Bookmark
        val browseId = target.browseId ?: return@Bookmark
        if (bookmarkPending || !canBookmarkPlaylist(target)) return@Bookmark
        bookmarkPending = true
        if (launchSavedPodcastBookmarkToggle(
                target, coroutineScope,
                onRemoved = { navController.popBackStack() },
                onExistingImport = { NavRoutes.podcast.navigateHere(navController, browseId) },
                onFinished = { bookmarkPending = false },
            )) return@Bookmark
        launchSavedPlaylistBookmarkToggle(context, target, browseId) {
            bookmarkPending = false
        }
    }

    val matchAction = localPlaylistSongMatching(
        playlistId = playlistId,
        inPreview = preview != null,
        onDeviceOnly = onDeviceOnly,
        offlineModeState = offlineModeState,
        membershipEditableState = membershipEditableState,
        items = items,
        getSongs = ::getSongs,
    )

    val shuffle = itemSelector.guard(
        SongShuffler.fromMediaItems { getSongs().filterNot(Song::isUnmatched).map(::playbackItem) },
    ) { localPlaylistHasShuffleTargets(getSongs()) }
    val queueMenuState = LocalMenuState.current
    val insertionDialog = PlaylistInsertionDialog { playlist }
    insertionDialog.RenderAboveMenu(queueMenuState)
    val canEditPlaylistMetadata = playlist != null && !forceOnDevice && !isRewindPlaylist
    val sourceKind = playlistLinkKind(playlist?.browseId)
    val renameDialog = RenamePlaylistDialog { playlist }
    val renameAuthorDialog = RenamePlaylistAuthorDialog { playlist }
    val changeBrowseIdDialog = ChangePlaylistBrowseIdDialog { playlist }
    fun useImportSortIfUnset() {
        coroutineScope.launch(NzikDispatchers.UI) {
            if (profileOwner != null && ProfileWorkOwner.isBound(context, profileOwner) &&
                !context.preferences.contains(sortPreferenceKey)
            ) sort.sortBy = PlaylistSongSortBy.Custom
        }
    }
    val importNzikDialog = ImportSongsFromCSV(targetPlaylistId = playlistId, onImportComplete = ::useImportSortIfUnset)
    val importSpotifyDialog = ImportSongsFromServices.init(
        afterTransaction = { finalPosition, song, _, _ ->
            // Already handled by ImportSongsFromServices internally
        },
        playlistIdForMatch = playlistId,
        playlistName = playlist?.name ?: "",
        source = "SPOTIFY_IMPORT",
        onImportComplete = { useImportSortIfUnset() },
    )
    val importRiplayDialog = ImportSongsFromServices.init(
        afterTransaction = { finalPosition, song, _, _ ->
        },
        playlistIdForMatch = playlistId,
        playlistName = playlist?.name ?: "",
        source = "RIPLAY_IMPORT",
        onImportComplete = { useImportSortIfUnset() },
    )

    var showYouTubeLinkDialog by remember { mutableStateOf(false) }
    DialogPresence(visible = showYouTubeLinkDialog) {
        YouTubeLinkImportDialog(
            onDismiss = { showYouTubeLinkDialog = false },
            onImport = { sourceId -> importPlaylistLink(context, sourceId, playlistId) },
            onImported = ::useImportSortIfUnset,
        )
    }

    val importMenu = remember { ImportPlaylistFormatDialog(
        onImportNzik = { importNzikDialog.onShortClick() },
        onImportSpotify = { importSpotifyDialog.onShortClick() },
        onImportRiplay = { importRiplayDialog.onShortClick() },
        onImportYoutubeLink = { showYouTubeLinkDialog = true },
        networkOptionsEnabled = { !offlineMode }
    ) }
    data class PlaylistDeletion(
        val playlist: Playlist,
        val songIds: List<String>?,
        val owner: ProfileStorageIdentity,
        val completeSelection: () -> Unit,
    )
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember(playlistId) { mutableStateOf<PlaylistDeletion?>(null) }
    val mappedSongIds = remember(items) { items.mapTo(HashSet(), Song::id) }
    fun selectedStoredSongs() = getSongs().filter { it.id in mappedSongIds }
    val deleteDialog =
        object : MenuIcon, Descriptive, Dialog {
            override val iconId: Int = R.drawable.trash
            override val messageId: Int
                get() = if (itemSelector.isActive) R.string.playlist_action_remove_songs else R.string.common_action_delete
            @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
            @get:Composable override val dialogTitle: String get() = stringResource(messageId)
            override fun onShortClick() {
                val target = playlist ?: return
                val owner = ProfileWorkOwner.capture(context) ?: return
                val selectionActive = itemSelector.isActive
                val ids = if (selectionActive) selectedStoredSongs().map(Song::id) else null
                if (!canOfferPlaylistDeleteAction(target, selectionActive, !ids.isNullOrEmpty())) return
                deleteTarget = PlaylistDeletion(target, ids, owner, itemSelector.captureSelectionCompletion())
                showDeleteConfirmDialog = true
            }
            override var isActive: Boolean
                get() = showDeleteConfirmDialog
                set(value) { showDeleteConfirmDialog = value }

            @Composable
            override fun Render() {
                AboveMenuDialogPresence(queueMenuState, visible = showDeleteConfirmDialog) {
                    val target = deleteTarget ?: return@AboveMenuDialogPresence
                    val songIds = target.songIds
                    val hasSelection = songIds != null
                    val text = if (songIds != null) {
                        stringResource(R.string.playlist_remove_songs_confirmation, songIds.size)
                    } else {
                        playlistDeletionConfirmationText(
                            stringResource(R.string.playlist_delete_confirmation), listOf(target.playlist),
                        )
                    }
                    ConfirmationDialog(
                        title = stringResource(if (hasSelection) R.string.playlist_action_remove_songs else R.string.playlist_delete_dialog_title),
                        confirmText = stringResource(if (hasSelection) R.string.common_action_remove else R.string.common_action_delete),
                        text = text,
                        onDismiss = { showDeleteConfirmDialog = false },
                        onConfirm = {
                            showDeleteConfirmDialog = false
                            val owner = target.owner
                            if (!ProfileWorkOwner.isBound(context, owner)) return@ConfirmationDialog
                            if (songIds != null) {
                                if (!membershipEditable) return@ConfirmationDialog
                                coroutineScope.launch(NzikDispatchers.DATA) {
                                    val result = removeStoredPlaylistSongs(target.playlist, songIds, owner)
                                    withContext(NzikDispatchers.UI) {
                                        if (!ProfileWorkOwner.isBound(context, owner)) return@withContext
                                        if (result.removed > 0) {
                                            Toaster.s(context.getString(
                                                R.string.playlist_remove_songs_success_format,
                                                context.getString(R.string.common_delete_success),
                                                result.removed,
                                            ))
                                        }
                                        if (result.failed > 0) Toaster.e(R.string.playlist_remove_songs_failed)
                                        else if (result.removed > 0) target.completeSelection()
                                    }
                                }
                            } else {
                                val origin = navController.currentBackStackEntry
                                launchLocalPlaylistDeletion(context, listOf(target.playlist)) {
                                    if (navController.currentBackStackEntry === origin &&
                                        origin?.lifecycle?.currentState == Lifecycle.State.RESUMED
                                    ) navController.popBackStack()
                                }
                            }
                        }
                    )
                }
            }
        }
    val renumberDialog = Reposition(
        playlistId = playlistId,
        owner = profileOwner,
        available = preview == null && playlist?.id == playlistId && playlistTracks.size >= 2,
    )
    val downloadAllDialog = DownloadAllSongsDialog ( ::getSongs )
    val deleteDownloadsDialog = DeleteAllDownloadedSongsDialog ( ::getSongs )
    val pinPlaylist = rememberUpdatedState(playlist)
    val pin = PinPlaylist { pinPlaylist.value }
    val positionLock = remember( sort.sortOrder ) { PositionLock(sort.sortOrder) }
    LaunchedEffect( itemSelector.isActive ) {
        // Setting this field to true means disable it
        if( itemSelector.isActive )
            positionLock.isFirstIcon = true
    }
    // Either position lock or item selector can be turned on at a time
    LaunchedEffect( positionLock.isFirstIcon ) {
        if( !positionLock.isFirstIcon ) {
            // Open to move position
            itemSelector.isActive = false
            // Disable smart recommendation, it breaks the index
            isRecommendationEnabled = false
        }
    }

    fun queueSelection(playNext: Boolean) {
        val player = binder?.player ?: return
        val selected = getSongs()
        val songs = selected.filterNot(Song::isUnmatched)
        if (songs.isEmpty()) {
            if (selected.isNotEmpty()) Toaster.w(R.string.player_matching_required_message)
            return
        }
        val endSelection = itemSelector.captureSelectionCompletion()
        val menuKey = queueMenuState.transitionKey
        val recommendationIds = recommendationsOnDisplay
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            val items = withContext(NzikDispatchers.DATA) {
                songs.map { song ->
                    song.asMediaItem.withPodcastSourceFallback(podcastEpisodeFallback)
                        .asSmartShuffleRecommendation(song.id in recommendationIds)
                }
            }
            val queued = if (playNext) player.addNextOffMain(items, context)
                else player.enqueueOffMain(items, context)
            if (queued) {
                endSelection()
                if (queueMenuState.isCurrentMenu(menuKey)) queueMenuState.hide()
            }
        }
    }

    val playNext = PlayNext(dismissOnClick = false) { queueSelection(playNext = true) }
    val enqueue = Enqueue(dismissOnClick = false) { queueSelection(playNext = false) }
    fun sync() {
        launchPlaylistSourceRefresh(playlist, coroutineScope)
    }
    val syncComponent = Synchronize { sync() }
    val listenOnYT = localPlaylistListenUrl(playlist?.browseId)?.let { url ->
        ListenOnYouTube {
            if (openExternalMenuLink { uriHandler.openUri(url) }) binder?.player?.pause()
        }
    }
    val updateSongsDialog = UpdateSongDialog( batchTargets = ::getSongs )

    val changePlaylistCover = ChangePlaylistCoverDialog(
        getPlaylistId = { playlistId.takeIf { playlist?.id == it } },
        getThumbnail = { thumbnailUrl.value.takeIf(String::isNotBlank) },
        setThumbnail = { thumbnailUrl.value = it },
    )
    val thumbnailPicker = ThumbnailPicker { changePlaylistCover.showDialog() }

    val resetThumbnail = ResetThumbnail {
        if (thumbnailUrl.value.isEmpty()) {
            Toaster.w( R.string.thumbnail_empty )
        } else if (profileOwner != null && playlist?.id == playlistId && preview == null) {
            coroutineScope.launch {
                if (resetPlaylistThumbnail(context, profileOwner, playlistId)) {
                    Toaster.s(R.string.thumbnail_remove_success)
                    thumbnailUrl.value = ""
                } else {
                    Toaster.e(R.string.thumbnail_remove_failed)
                }
            }
        }
    }

    val locator = Locator(lazyListState, listItemOffset = 1) {
        if (onDeviceOnly) itemsOnDisplay.filter(Song::isLocal) else itemsOnDisplay
    }

    //<editor-fold defaultstate="collapsed" desc="Smart recommendation">
    val recommendationsNumber by rememberPreference( recommendationsNumberKey, RecommendationsNumber.Adaptive )
    var isRecommendationsLoading by rememberSaveable { mutableStateOf(false) }
    var reportRecommendationResult by remember { mutableStateOf(false) }

    val networkAvailable by NetworkQualityHelper.isNetworkAvailableComposable(context)
    val recommendationSeedIds = remember(items) {
        items.asSequence().filter(Song::isSmartShuffleSeed).map(Song::id).toSet()
    }
    val canStartRecommendations = podcastBrowseId == null && !onDeviceOnly && !offlineMode && networkAvailable &&
        recommendationSeedIds.isNotEmpty()
    val showRecommendationButton = podcastBrowseId == null && !onDeviceOnly
    val recommendationButton = object : MenuIcon {
        override val iconId = R.drawable.smart_shuffle
        override val isEnabled get() = isRecommendationEnabled || canStartRecommendations
        override val menuToggleState: Boolean get() = isRecommendationEnabled
        override val menuIconTitle: String
            @Composable get() = stringResource(R.string.recommendations_action_smart_shuffle)
        override val color
            @Composable get() = if (isRecommendationEnabled) colorPalette().accent else colorPalette().text
        override fun onShortClick() {
            if (isRecommendationEnabled || canStartRecommendations) {
                isRecommendationEnabled = !isRecommendationEnabled
                reportRecommendationResult = isRecommendationEnabled
            }
        }
    }

    LaunchedEffect(isRecommendationEnabled, canStartRecommendations, recommendationSeedIds, items.size, recommendationsNumber, parentalControlEnabled) {
        relatedSongs = emptyMap()
        if (!isRecommendationEnabled || !canStartRecommendations) {
            isRecommendationsLoading = false
            if (!canStartRecommendations) {
                if (reportRecommendationResult) showSmartShuffleResult(0)
                reportRecommendationResult = false
                isRecommendationEnabled = false
            }
            return@LaunchedEffect
        }

        isRecommendationsLoading = true
        try {
            relatedSongs = loadLocalPlaylistRecommendations(items, recommendationsNumber) {
                !parentalControlEnabled || !it.title.hasExplicitPrefix()
            }
            positionLock.isFirstIcon = true
            if (reportRecommendationResult) {
                reportRecommendationResult = false
                showSmartShuffleResult(smartShuffleRecommendationIds(items, relatedSongs).size)
            }
        } finally {
            isRecommendationsLoading = false
        }
    }
    //</editor-fold>
    val playlistActionSongs = getSongs()
    val addToPlaylist = PlaylistsMenu.deferred(
        navController = navController,
        captureMediaItems = {
            val songs = capturePlaylistActionSongs().toList()
            if (songs.isEmpty()) null else ({ songs.map(::playbackItem) })
        },
        onFailure = { throwable, preview ->
            Timber.tag("LocalPlaylistSongs").e(throwable, "Failed to add songs to playlist ${preview.playlist.name}")
        },
        itemSelector = itemSelector,
        localDestinationsOnly = onDeviceOnly || playlistActionSongs.any(Song::isLocal),
        allowImportChoice = false,
    )
    val currentAddToPlaylist by rememberUpdatedState(addToPlaylist)
    val exportDialog = ExportSongsToCSVDialog.deferred(
        playlistBrowseId = playlist?.browseId?.takeUnless(RewindPlaylists::isGeneratedSourceId).orEmpty(),
        playlistName = playlist?.name?.let { context.portablePlaylistName(it) }.orEmpty(),
        capture = {
            val displayedSongs = if (preview == null) capturePlaylistActionSongs().toList() else emptyList()
            if (displayedSongs.isEmpty()) null else suspend { displayedSongs }
        },
        selectionActive = { itemSelector.isActive },
        browsingRestoreScope = {
            if (profileOwner == null || playlist == null || preview != null || itemSelector.isActive ||
                isRecommendationEnabled || !ProfileWorkOwner.isBound(context, profileOwner)
            ) null else listOf(
                profileOwner.id, profileOwner.generation, playlist.id.toString(), playlist.browseId.orEmpty(),
                forceOnDevice.toString(), onDeviceOnly.toString(), parentalControlEnabled.toString(),
                sort.sortBy.name, sort.sortOrder.name, search.filterQuery,
            ).joinToString("") { "${it.length}:$it" }
        },
    )
    SearchEmptyFeedback(
        query = query,
        empty = itemsOnDisplay.isEmpty(),
        loading = forceShimmer || !songProjectionReady
    )
    val thumbnailProfile = playlistThumbnailProfile(context)
    LaunchedEffect(playlistId, thumbnailProfile, preview) {
        if (preview != null) return@LaunchedEffect
        thumbnailUrl.value = withContext(NzikDispatchers.DATA) {
            findPlaylistThumbnail(context, playlistId, thumbnailProfile)?.toURI()?.toString().orEmpty()
        }
    }


    

    val hapticFeedback = LocalHapticFeedback.current
    fun canReorderTracks() = playlist.allowsTrackReorder() && !onDeviceOnly && !positionLock.isLocked() &&
        sort.sortBy == PlaylistSongSortBy.Custom && sort.sortOrder == SortOrder.Ascending
    val reorderingState = rememberReorderableLazyListState(
        lazyListState = lazyListState
    ) { from, to ->
        if (!canReorderTracks() || search.filterQuery.isNotBlank() || !songProjectionReady) {
            return@rememberReorderableLazyListState
        }
        val mutableItems = itemsOnDisplay.toMutableList()
        val fromIndex = mutableItems.indexOfFirst { it.id == from.key }
        val toIndex = mutableItems.indexOfFirst { it.id == to.key }
        
        if (fromIndex != -1 && toIndex != -1) {
            val movedSong = mutableItems.removeAt( fromIndex )
            mutableItems.add( toIndex, movedSong )
            itemsOnDisplay = mutableItems

            val visibleSongIds = mutableItems.map(Song::id)
            Database.asyncTransaction {
                transaction {
                    if (!playlistTable.findById(playlistId).first().allowsTrackReorder()) return@transaction
                    val mappings = songPlaylistMapTable.mappingsByPosition(playlistId)
                    val changes = reorderVisiblePlaylistMappings(mappings, visibleSongIds)
                    if (changes.isNotEmpty()) {
                        songPlaylistMapTable.updateReplace(changes)
                    }
                }
            }
        }
    }

    changePlaylistCover.Render()
    renameDialog.RenderAboveMenu(queueMenuState)
    renameAuthorDialog.RenderAboveMenu(queueMenuState)
    changeBrowseIdDialog.RenderAboveMenu(queueMenuState)
    exportDialog.Render()
    deleteDialog.Render()
    renumberDialog.RenderAboveMenu(queueMenuState)
    downloadAllDialog.RenderAboveMenu(queueMenuState)
    deleteDownloadsDialog.RenderAboveMenu(queueMenuState)
    importMenu.Render()
    updateSongsDialog.RenderAboveMenu(queueMenuState)

    val playlistThumbnailSizeDp = Dimensions.thumbnails.playlist
    val playlistThumbnailSizePx = playlistThumbnailSizeDp.px

    val rippleIndication = glassGlobalIndication(ripple(bounded = false))

    val playlistNotMonthlyType =
        playlist?.name?.startsWith(MONTHLY_PREFIX, 0, true) == false &&
        // Spec 2: pinning prefixes the name, breaking the rewind-* naming contract
        !isRewindPlaylist

    val songIds = remember(itemsOnDisplay) { itemsOnDisplay.map { it.id } }
    val favoriteItems = remember(items, onDeviceOnly, parentalControlEnabled) {
        projectLocalPlaylistSongs(
            songs = items,
            recommendations = emptyMap(),
            query = "",
            onDeviceOnly = onDeviceOnly,
            parentalControlEnabled = parentalControlEnabled,
        ).map(Song::asMediaItem)
    }
    val likeSongIds = remember(favoriteItems, songIds) {
        (favoriteItems.map { it.mediaId } + songIds).distinct()
    }
    val likeStatesMap by remember(likeSongIds) {
        LikeStateManager.getLikeStates(likeSongIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val favoriteMediaItems = if (itemSelector.isActive) {
        val favoriteTargets = getSongs().mapTo(HashSet(), Song::id)
        favoriteItems.filter { it.mediaId in favoriteTargets }
    } else favoriteItems
    val collectionFavorites = rememberCollectionFavoritesButton(
        mediaItems = favoriteMediaItems,
        kind = if (playlistLinkKind(playlist?.browseId) == PlaylistLinkKind.YouTubePodcast) {
            CollectionFavoritesKind.Podcast
        } else {
            CollectionFavoritesKind.Playlist
        },
        enabled = preview == null && loadedItems != null && playlist?.id == playlistId,
        collectionKey = playlistId,
        likeStates = likeStatesMap,
    )
    val playlistStatesMap by remember(songIds) {
        PlaylistStateManager.getPlaylistStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    // Download state cache
    val (downloadsMapState, downloadStatesMap) = rememberPlaylistDownloadStates(songIds)

    // Hoisted swipe action preferences
    val queueSwipeLeftAction by rememberPreference(queueSwipeLeftActionKey, QueueSwipeAction.RemoveFromQueue)
    val queueSwipeRightAction by rememberPreference(queueSwipeRightActionKey, QueueSwipeAction.PlayNext)

    Box(
        modifier = Modifier
            .background(colorPalette().background0)
            //.fillMaxSize()
            .fillMaxHeight()
                .fillMaxWidth()
    ) {
        CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
        LazyColumn(
                contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
            state = lazyListState,
            modifier = Modifier
                .background(colorPalette().background0)
                .fillMaxSize()
        ) {
            item(
                key = "header",
                contentType = 0
            ) {
                GlassControlOverflowColumn {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                ) {

                    HeaderWithIcon(
                        title = context.rewindDisplayName(cleanPrefix(playlist?.name ?: "")),
                        iconId = R.drawable.playlist,
                        enabled = true,
                        showIcon = false,
                        modifier = Modifier.padding(bottom = 8.dp),
                        onClick = {}
                    )

                }

                LocalPlaylistHeaderSurfaceScope(glassSettings) { exported ->
                Row(
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        //.background(colorPalette().background4)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .localPlaylistHeaderSurface(glassSettings, exported)
                ) {

                    if (forceShimmer || playlistResult == null) {
                        ItemContainer(
                            alternative = true,
                            thumbnailSizeDp = playlistThumbnailSizeDp,
                        ) {
                            ItemArtworkPlaceholder(playlistThumbnailSizeDp, card = true, shape = thumbnailShape())
                        }
                    } else playlist?.let {
                        Playlist(
                            playlist = it,
                            songCount = items.size,
                            thumbnailSizeDp = playlistThumbnailSizeDp,
                            thumbnailSizePx = playlistThumbnailSizePx,
                            alternative = true,
                            showName = false,
                            disableScrollingText = disableScrollingText,
                            thumbnailUrl = thumbnailUrl.value.takeIf(String::isNotEmpty),
                            coverOverlay = {
                                if (preview == null && (forceOnDevice || deviceOnlyPlaylist)) {
                                    OnDeviceCoverBadge(Modifier.align(Alignment.TopEnd))
                                }
                            },
                        )
                    }


                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.Start,
                        modifier = Modifier
                            //.fillMaxHeight()
                            .padding(end = 10.dp)
                            .weight(1f)
                    ) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val summary = remember(itemsOnDisplay, recommendationsOnDisplay) {
                            itemsOnDisplay.visiblePlaylistSummary(recommendationsOnDisplay)
                        }
                        IconInfo(
                            title = if (!songProjectionReady) null
                                else if (preview == null) summary.songCount.toString()
                                else pluralStringResource(R.plurals.library_song_count, summary.songCount, summary.songCount),
                            icon = painterResource(R.drawable.musical_notes)
                        )
                        Spacer(modifier = Modifier.height(5.dp))

                        IconInfo(
                            title = if (songProjectionReady) formatAsTime(summary.durationMs) else null,
                            icon = painterResource(R.drawable.time)
                        )
                        if (isRecommendationEnabled) {
                            Spacer(modifier = Modifier.height(5.dp))
                            if (isRecommendationsLoading) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // Keyed on the effective tone, not a hardcoded white (spec-achromatic-ramp-luminance-cap)
                                    Icon(
                                        painter = painterResource(R.drawable.smart_shuffle),
                                        contentDescription = null,
                                        tint = colorPalette().text,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    InlineCircularLoader(
                                        modifier = Modifier.size(16.dp),
                                        color = colorPalette().text
                                    )
                                }
                            } else {
                                IconInfo(
                                    title = if (songProjectionReady) summary.recommendationCount.toString() else null,
                                    icon = painterResource(R.drawable.smart_shuffle)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(30.dp))
                    }

                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        if (canBookmarkPlaylist(playlist)) {
                            if (glassActions) {
                                GlassToolbarRow(actionCount = 1, settings = glassSettings) {
                                    bookmark.ToolBarButton()
                                }
                            } else {
                                bookmark.ToolBarButton()
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        if (glassActions) {
                            GlassToolbarColumn(actionCount = if (showRecommendationButton) 2 else 1, settings = glassSettings) {
                                shuffle.ToolBarButton()
                                if (showRecommendationButton) recommendationButton.ToolBarButton()
                            }
                        } else {
                            shuffle.ToolBarButton()
                            if (showRecommendationButton) {
                                Spacer(modifier = Modifier.height(10.dp))
                                recommendationButton.ToolBarButton()
                            }
                        }
                    }
                }
                }

                Spacer(modifier = Modifier.height(10.dp))

                val toolbarOrderPref by rememberPreference(localPlaylistToolbarOrderKey, "")

                val hasUnmatchedSongs = remember(items, preview) { preview == null && items.any { it.isUnmatched } }

                val order = LocalPlaylistToolbarSettingsDialog.parseOrder(toolbarOrderPref)

                val visibleToolbarOrder = order.mapNotNull { id ->
                    key(id) {
                        val enabled by rememberPreference("pl_ts_$id", true)
                        id.takeIf { enabled || it in LocalPlaylistToolbarSettingsDialog.lockedActionIds }
                    }
                }
                val playlistAnchor = playlistActionsAnchor(visibleToolbarOrder, exportId = "export")
                val playlistActions = rememberCollectionAddAction(
                    sourceId = playlistId.toString(),
                    menuState = queueMenuState,
                    canImportCollection = "import_menu" in visibleToolbarOrder && !onDeviceOnly && membershipEditable,
                    hasTracks = "add_to_playlist" in visibleToolbarOrder && playlistActionSongs.isNotEmpty(),
                    supportsAdd = "add_to_playlist" in visibleToolbarOrder,
                    supportsExport = "export" in visibleToolbarOrder && preview == null,
                    importFromCurrentCollection = false,
                    canExport = "export" in visibleToolbarOrder && preview == null && playlistActionSongs.isNotEmpty(),
                    importDialogOpen = importMenu.isOpen,
                    openImport = importMenu::open,
                    openPicker = { onReturn -> currentAddToPlaylist.openPicker(onReturn) },
                    openExport = exportDialog::onShortClick,
                )
                val canManageDownloads = !onDeviceOnly && !deviceOnlyPlaylist && items.any { !it.isLocal }
                val canDownloadAction = { getSongs().any { !it.isLocal } }
                val toolbarButtons = buildList {
                    visibleToolbarOrder.forEach { id ->

                        when (id) {
                            "insertion_position" -> if (!forceOnDevice && playlist?.supportsInsertionPosition() == true) add(insertionDialog)
                            "pin" -> if (!forceOnDevice && playlist != null && playlistNotMonthlyType) add(pin)
                            "search" -> add( search )
                            // Spec 2: renumbering/position-lock rewrites position, destroying the top order
                            "position_lock" -> if ( !onDeviceOnly && sort.sortBy == PlaylistSongSortBy.Custom && !isRewindPlaylist ) add( positionLock )
                            "match" -> if (!onDeviceOnly &&
                                (matchAction.isRunning || (membershipEditable && !offlineMode && hasUnmatchedSongs))
                            ) add(itemSelector.guard(matchAction.button) { matchAction.isRunning || getSongs().any(Song::isUnmatched) })
                            "renumber" -> if ( !onDeviceOnly && sort.sortBy == PlaylistSongSortBy.Custom && !isRewindPlaylist ) add( renumberDialog )
                            "download_all" -> if (canManageDownloads && !offlineMode) add(
                                downloadAllDialog.withMenuClick(canDownloadAction, downloadAllDialog::onShortClick),
                            )
                            "delete_downloads" -> if (canManageDownloads) add(
                                deleteDownloadsDialog.withMenuClick(canDownloadAction, deleteDownloadsDialog::onShortClick),
                            )
                            "item_selector" -> add(itemSelector.guard(itemSelector) { itemSelector.isActive || hasEligibleSelection() })
                            "play_next" -> add(itemSelector.guard(playNext, hasEligibleSelection))
                            "enqueue" -> add(itemSelector.guard(enqueue, hasEligibleSelection))
                            "add_to_favorite" -> add(collectionFavorites)
                            playlistAnchor -> add(playlistActions)
                            "sync" -> if (!onDeviceOnly && !offlineMode && canRefreshPlaylist(playlist)) add( syncComponent )
                            "refresh_on_open" -> if (!onDeviceOnly && canRefreshPlaylist(playlist)) add(refreshOnOpen)
                            "listen_on_yt" -> if (!onDeviceOnly && !offlineMode && listenOnYT != null) add(listenOnYT)
                            // Spec 2: rewind-* keep their language-neutral name â€” no rename
                            "rename" -> if (canEditPlaylistMetadata) add(renameDialog)
                            "rename_author" -> if (canEditPlaylistMetadata && sourceKind != PlaylistLinkKind.Local) add(renameAuthorDialog)
                            "change_browse_id" -> if (canEditPlaylistMetadata && canChangePlaylistBrowseId(playlist)) add(changeBrowseIdDialog)
                            "delete" -> if (!forceOnDevice) add(itemSelector.guard(deleteDialog) {
                                canOfferPlaylistDeleteAction(playlist, itemSelector.isActive,
                                    itemSelector.isActive && selectedStoredSongs().isNotEmpty())
                            })
                            "thumbnail_picker" -> if (!forceOnDevice) add(thumbnailPicker)
                            "reset_thumbnail" -> if (!forceOnDevice) add(resetThumbnail)
                            "update" -> if (!onDeviceOnly && !offlineMode) add(itemSelector.guard(updateSongsDialog) { getSongs().any { !it.isLocal } })
                        }
                    }
                }

                GlassToolbarButtons( toolbarButtons )


                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 10.dp)
                        .fillMaxWidth()
                ) {

                    if (glassActions) {
                        GlassToolbarRow(actionCount = 1, settings = glassSettings) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                sort.ToolBarButton()
                            }
                        }
                    } else {
                        sort.ToolBarButton()
                    }

                    Row(
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (glassActions) {
                            GlassToolbarRow(actionCount = 1, settings = glassSettings) {
                                locator.ToolBarButton()
                            }
                        } else {
                            locator.ToolBarButton()
                        }
                    }

                }

                if (preview == null && !forceOnDevice && deviceLibraryAvailable && hasDeviceTracks) GlassHomeChips(
                    chips = listOf(
                        false to stringResource(R.string.common_option_all),
                        true to stringResource(R.string.library_on_device_title),
                    ),
                    currentValue = onDeviceOnly,
                    onValueUpdate = { selected ->
                        if (onDeviceOnly != selected) {
                            itemSelector.clear()
                            onDeviceSelected = selected
                            if (selected) isRecommendationEnabled = false
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp),
                )
                Column { search.SearchBar( this ) }
                }
            }
                if (query.isNotBlank() && songProjectionReady && itemsOnDisplay.isEmpty()) {
                    item(key = "search_no_results") {
                        SearchEmptySpace(fillRemainingViewport = true)
                    }
                }
            val displayedSongs = if (onDeviceOnly) itemsOnDisplay.filter { it.isLocal } else itemsOnDisplay
            if (!forceShimmer && songProjectionReady && query.isBlank() && displayedSongs.isEmpty()) {
                item(key = "empty_playlist") {
                    SearchNoResults(fillRemainingViewport = true, text = stringResource(R.string.playlist_empty_no_songs))
                }
            }
            if (displayedSongs.needsLoadingPlaceholders(songProjectionReady)) {
                item(key = "loading_songs") { SongItemPlaceholders(count = FullSongListPlaceholderCount) }
            }
            itemsIndexed(
                items = displayedSongs,
                key = { _, song -> song.id },
                contentType = { _, song -> song },
            ) { index, song ->
                if (forceShimmer) {
                    SongItemPlaceholder(title = song.title, artist = song.artistsText, onDevice = song.isLocal)
                    return@itemsIndexed
                }

                    ReorderableItem(
                        reorderingState,
                        key = song.id
                    ) { isDraggingItem ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .zIndex(2f)
                                .then(if (preview != null && index == 0) {
                                    Modifier.onGloballyPositioned { preview.previewRowsPlaced.value = it.size.height > 0 }
                                } else Modifier)
                        ) {

                            // Drag anchor
                            if (canReorderTracks() && query.isBlank()) {
                                Box(
                                    modifier = Modifier.padding( end = 16.dp ) // Accommodate horizontal padding of SongItem
                                                       .size( 24.dp )
                                                       .zIndex( 2f )
                                                       .align( Alignment.CenterEnd ),
                                    contentAlignment = Alignment.Center
                                ) {

                                    IconButton(
                                        icon = R.drawable.reorder,
                                        color = colorPalette().textDisabled,
                                        indication = rippleIndication,
                                        onClick = {},
                                        modifier = Modifier
                                            .draggableHandle(
                                                onDragStarted = {
                                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                }
                                            )
                                    )
                                }
                            }

                            val isRecommended = song.id in recommendationsOnDisplay
                            val sourceMediaItem = remember(song, podcastEpisodeFallback, isRecommended) {
                                song.asMediaItem.withPodcastSourceFallback(podcastEpisodeFallback).asSmartShuffleRecommendation(isRecommended)
                            }
                            SwipeableQueueItem(
                        mediaItem = sourceMediaItem,
                        onPlayNext = {
                            if (song.isUnmatched) Toaster.w(R.string.player_matching_required_message)
                            else binder?.captureMenuQueueEdit()?.let { request ->
                                coroutineScope.launch(NzikDispatchers.UI) {
                                    request.playNext(sourceMediaItem, context)
                                }
                            }
                        },
                        onRemoveFromQueue = {
                            if (membershipEditable && !isRecommended) {
                                val target = playlist
                                val owner = ProfileWorkOwner.capture(context)
                                if (target != null && owner != null) coroutineScope.launch(NzikDispatchers.DATA) {
                                    val result = removeStoredPlaylistSongs(target, listOf(song.id), owner)
                                    if (!ProfileWorkOwner.isBound(context, owner)) return@launch
                                    if (result.failed > 0) Toaster.e(R.string.playlist_remove_songs_failed)
                                    else if (result.removed > 0) Toaster.s(
                                        "${context.resources.getString(R.string.common_delete_success)} \"${cleanPrefix(song.title)}\""
                                    )
                                }
                            }
                        },
                        onDownload = {
                            startPlaylistRowDownload(context, song.asMediaItem, binder?.cache)
                        },
                        onEnqueue = {
                            if (song.isUnmatched) Toaster.w(R.string.player_matching_required_message)
                            else binder?.player?.enqueue(sourceMediaItem, context)
                        },
                        downloadStateParam = downloadsMapState[song.id]?.state ?: Download.STATE_STOPPED,
                        downloadedStateMediaParam = downloadStatesMap[song.id] ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED,
                        swipeLeftActionParam = playlistMembershipSwipeAction(membershipEditable && !isRecommended, queueSwipeLeftAction),
                        swipeRightActionParam = playlistMembershipSwipeAction(membershipEditable && !isRecommended, queueSwipeRightAction),
                    ) {
                        SongItem(
                            song = song,
                            observeStoredMetadata = false,
                            isLiked = likeStatesMap[song.id],
                            inPlaylist = playlistStatesMap[song.id],
                            itemSelector = itemSelector,
                            navController = navController,
                            podcastBrowseId = song.podcastBrowseId ?: podcastEpisodeFallback,
                            isRecommended = isRecommended,
                            sourceMediaItem = if (isRecommended) ({ sourceMediaItem }) else null,
                            modifier = Modifier,

                            trailingContent = {
                                if (preview == null && song.isUnmatched) {
                                    Icon(
                                        painter = painterResource(R.drawable.alert),
                                        contentDescription = stringResource(R.string.song_matching_unmatched_label),
                                        tint = Color(0xFFFF9800),
                                        modifier = Modifier.padding(start = 8.dp).size(18.dp)
                                    )
                                }
                                if( !onDeviceOnly && query.isBlank() && !positionLock.isLocked() && sort.sortBy == PlaylistSongSortBy.Custom && sort.sortOrder == SortOrder.Ascending )
                                    // Create a fake box to store drag anchor and checkbox
                                    Box( Modifier.width( 24.dp ) )
                            },
                            thumbnailOverlay = {
                                if (sort.sortBy == PlaylistSongSortBy.PlayTime || sort.sortBy == PlaylistSongSortBy.RelativePlayTime || sort.sortBy == PlaylistSongSortBy.PlayCount) {
                                    val text = if (sort.sortBy == PlaylistSongSortBy.PlayCount) {
                                        song.playCount.toString()
                                    } else {
                                        compactPlayTimeLabel(song.totalPlayTimeMs)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(thumbnailShape())
                                            .background(colorPalette().overlay)
                                    ) {
                                        BasicText(
                                            text = text,
                                            style = typography().xxs.semiBold.center.color(
                                                colorPalette().onOverlay
                                            ),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .align(Alignment.BottomCenter)
                                        )
                                    }
                                }
                            },
                            onClick = {
                                if (itemSelector.isActive) {
                                    search.hideIfEmpty()
                                    return@SongItem
                                }
                                if (song.isUnmatched) {
                                    Toaster.w(R.string.player_matching_required_message)
                                } else {
                                    val activeBinder = binder ?: return@SongItem
                                    val candidates = displayedSongs.filterNot(Song::isUnmatched).map(::playbackItem)
                                    val selectedId = playbackItem(song).mediaId
                                    val player = activeBinder.player
                                    coroutineScope.launch(NzikDispatchers.UI) {
                                        val playable = withContext(NzikDispatchers.DATA) {
                                            player.excludeMediaItems(candidates, context, reportAllExcluded = true)
                                        }
                                        val startIndex = playable.indexOfFirst { it.mediaId == selectedId }
                                        if (startIndex < 0 || activeBinder.player !== player || listenTogetherGuestLock.value ||
                                            profileOwner == null || !ProfileWorkOwner.isBound(context, profileOwner)
                                        ) return@launch
                                        activeBinder.stopRadio()
                                        player.forcePlayAtIndex(playable, startIndex)
                                    }

                                    search.hideIfEmpty()
                                }
                            }
                        )
                    }
                }
            }
        }
        }
        } // CompositionLocalProvider

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)

        val showFloatingIcon by rememberPreference(showFloatingIconKey, false)
        if ( showFloatingIcon )
            FloatingActionsContainerWithScrollToTop(
                lazyListState = lazyListState,
                // Issue #866 (gh-866): app-wide shuffle confirmation flash.
                iconId = shuffleButtonIcon(),
                visible = !reorderingState.isAnyItemDragging,
                actionEnabled = binder != null && getSongs().any { !it.isUnmatched },
                onClick = {
                    getSongs().let { songs ->
                        if (itemSelector.isActive && songs.isEmpty()) return@FloatingActionsContainerWithScrollToTop
                        val playableSongs = songs.filter { !it.isUnmatched }
                        if (playableSongs.isNotEmpty()) {
                            binder?.let {
                                Shuffler.play(it, playableSongs.map(::playbackItem), onQueueApplied = it::triggerShuffleOkFlash)
                            }
                        } else {
                            Toaster.w(R.string.player_matching_required_message)
                        }
                    }
                }
            )
    }
}











internal fun localPlaylistListenUrl(browseId: String?): String? {
    val source = browseId?.removePrefix(MODIFIED_PREFIX) ?: return null
    return when (playlistLinkKind(source)) {
        PlaylistLinkKind.YouTubePodcast -> ExternalUris.youtubeMusicPodcast(source)
        PlaylistLinkKind.YouTubePlaylist -> ExternalUris.youtubePlaylist(source.removePrefix("VL"))
        PlaylistLinkKind.Local -> null
    }
}

internal fun defaultPlaylistSongSort(
    browseId: String?,
    isRewind: Boolean,
    songs: List<Song> = emptyList(),
): PlaylistSongSortBy = when {
    isRewind -> PlaylistSongSortBy.RewindTop
    browseId == "SPOTIFY_IMPORT" || browseId?.startsWith("SPOTIFY_IMPORT_") == true ||
        browseId == "RIPLAY_IMPORT" || browseId?.startsWith("RIPLAY_IMPORT_") == true ||
        songs.any { it.totalPlayTimeMs == 1L } -> PlaylistSongSortBy.Custom
    else -> PlaylistSongSortBy.Title
}

internal fun localPlaylistHasShuffleTargets(songs: List<Song>): Boolean = songs.any { !it.isUnmatched }

internal fun localPlaylistActionSongs(
    visibleSongs: List<Song>,
    selectedSongs: List<Song>,
    onDeviceOnly: Boolean,
    selectionActive: Boolean,
): List<Song> {
    val eligibleSongs = if (onDeviceOnly) visibleSongs.filter(Song::isLocal) else visibleSongs
    return selectionActionTargets(selectionActive, selectedSongs, eligibleSongs, Song::id, Song::id, selectionOrder = !onDeviceOnly)
}
