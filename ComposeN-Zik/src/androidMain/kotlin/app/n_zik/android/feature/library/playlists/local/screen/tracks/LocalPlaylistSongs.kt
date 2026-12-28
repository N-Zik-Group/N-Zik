package app.n_zik.android.feature.library.playlists.local.screen.tracks

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import com.github.doyaaaaaken.kotlincsv.client.KotlinCsvExperimental
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.design.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.feature.backup.exporting.dialog.ExportSongsToCSVDialog
import app.n_zik.android.feature.library.playlists.dialog.PlaylistInsertionDialog
import app.n_zik.android.feature.library.playlists.dialog.canChangePlaylistBrowseId
import app.n_zik.android.feature.library.songs.dialog.update.UpdateSongDialog
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.menu.actions.openExternalMenuLink
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.withMenuClick
import app.n_zik.android.feature.library.playlists.components.RefreshPlaylistOnOpening
import app.n_zik.android.feature.library.playlists.components.canEditPlaylistMembershipInView
import app.n_zik.android.feature.library.playlists.components.playlistRefreshOnOpenAction
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.components.settings.appearance.preview.rendering.ThemePreviewAssets
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Locator
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.controls.selectionActionTargets
import app.n_zik.android.app.navigation.tabs.playback.SongShuffler
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.canRefreshPlaylist
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.database.mappings.podcastEpisodeFallback
import app.n_zik.android.data.database.mappings.podcastSourceBrowseId
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.MONTHLY_PREFIX
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.ondevice.deviceLibraryEnabled
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.rewind.data.RewindPlaylists.portablePlaylistName
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.youtube.actions.rememberYouTubeAction
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.data.settings.options.RecommendationsNumber
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.playback.utils.asSmartShuffleRecommendation
import app.n_zik.android.feature.library.playlists.components.PositionLock
import app.n_zik.android.design.menu.actions.Enqueue
import app.n_zik.android.design.menu.actions.ListenOnYouTube
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.design.menu.actions.Synchronize
import app.n_zik.android.feature.library.playlists.local.screen.actions.LoadLocalPlaylistCover
import app.n_zik.android.feature.library.playlists.local.screen.actions.LocalPlaylistDeletionAction
import app.n_zik.android.feature.library.playlists.local.screen.actions.LocalPlaylistToolbar
import app.n_zik.android.feature.library.playlists.local.screen.actions.PinPlaylist
import app.n_zik.android.feature.library.playlists.local.screen.actions.PlaylistSongsSort
import app.n_zik.android.feature.library.playlists.local.screen.actions.ShufflePlaylistPositions
import app.n_zik.android.feature.library.playlists.local.screen.actions.localPlaylistSongMatching
import app.n_zik.android.feature.library.playlists.local.screen.actions.localPlaylistSourceLink
import app.n_zik.android.feature.library.playlists.local.screen.actions.queueLocalPlaylistSelection
import app.n_zik.android.feature.library.playlists.local.screen.actions.rememberLocalPlaylistBookmark
import app.n_zik.android.feature.library.playlists.local.screen.actions.rememberLocalPlaylistCoverActions
import app.n_zik.android.feature.library.playlists.local.screen.actions.rememberLocalPlaylistImport
import app.n_zik.android.feature.library.playlists.local.screen.actions.rememberLocalPlaylistMetadataActions
import app.n_zik.android.feature.library.playlists.local.screen.header.LocalPlaylistHeaderContent
import app.n_zik.android.feature.library.playlists.local.screen.shuffle.localPlaylistSmartShuffleAction
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.playback.controls.enqueue
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.feature.library.playlists.actions.launchPlaylistSourceRefresh
import app.n_zik.android.feature.library.playlists.actions.supportsInsertionPosition
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.recommendationsNumberKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.core.media.withPodcastSourceFallback
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.suggestions.YouTubePlaylistSuggestions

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
    forceOnDevice: Boolean = false,
) {
    val context = LocalContext.current
    val forceShimmer = forceLoadingShimmerPreview()
    val glassSettings = rememberGlassSettings()
    val glassActions = glassSettings.usesGlassMaterial(GlassArea.ActionButtons)
    val binder = LocalPlayerServiceBinder.current
    val coroutineScope = rememberCoroutineScope()
    val lazyListState = rememberLazyListState()
    val uriHandler = LocalUriHandler.current
    val parentalControlEnabled by rememberPreference( parentalControlEnabledKey, false )
    val disableScrollingText by rememberPreference( disableScrollingTextKey, false )
    // Full offline mode (spec-full-offline-mode): network toolbar actions removed,
    // the import dialog prunes its network choices; listen_on_yt is EXTERNAL and stays.
    val offlineModeState = OfflineMode.rememberEnabled()
    val offlineMode by offlineModeState
    val deviceLibraryAvailable = deviceLibraryEnabled()
    var onDeviceSelected by rememberSaveable(playlistId) { mutableStateOf(false) }
    val onDeviceOnly = forceOnDevice || (deviceLibraryAvailable && onDeviceSelected)
    val recommendationEnabledState = remember { mutableStateOf(false) }
    var isRecommendationEnabled by recommendationEnabledState


    val preview = LocalThemePreview.current
    val thumbnailUrl = remember(playlistId, preview) {
        mutableStateOf(if (preview == null) "" else android.net.Uri.fromFile(ThemePreviewAssets.file(appContext(), "tide.jpg")).toString())
    }
    val playlistResult by observeLocalPlaylist(playlistId, preview)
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
    val canPinPlaylist = !forceOnDevice && !isRewindPlaylist &&
        playlist?.name?.startsWith(MONTHLY_PREFIX, ignoreCase = true) == false

    val sort = PlaylistSongsSort(playlistId, isRewind = isRewindPlaylist)
    val observation = observeLocalPlaylistTracks(
        context, playlistId, playlist, preview, sort, isRewindPlaylist, deviceLibraryAvailable, onDeviceOnly,
    ) { onDeviceSelected = false }
    val loadedItems by observation.loadedItemsState
    val scan by observation.scanState
    val (_, _, items, playlistTracks, deviceOnlyPlaylist, hasDeviceTracks,
        profileOwner, deviceSortOrder, needsDeviceScan, sortPreferenceKey) = observation
    val sourceTracks = loadedItems
    val sourceScan = scan

    val itemSelector = ItemSelector<Song>()
    val search = Search.detail()
    val query = search.filterQuery
    val generation by Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val linkedId = playlist?.browseId?.removePrefix(MODIFIED_PREFIX)?.takeIf {
        preview == null && playlistLinkKind(it) == PlaylistLinkKind.YouTubePlaylist && Innertube.useLoginForBrowse
    }
    val channel = if (linkedId != null) rememberYouTubeAction() else null
    val suggestions = remember(linkedId, channel, generation, context) {
        if (linkedId == null || channel == null) null else YouTubePlaylistSuggestions(channel, linkedId) {
            context.preferences.getBoolean(useLoginForBrowseKey, true)
        }
    }
    val relatedSongsState = remember(generation, suggestions) { mutableStateOf(emptyMap<Song, Int>()) }
    val relatedSongs by relatedSongsState
    val rows = rememberLocalPlaylistSongProjection(
        playlistId = playlistId,
        forceOnDevice = forceOnDevice,
        onDeviceOnly = onDeviceOnly,
        sourceTracks = sourceTracks,
        sourceScan = sourceScan,
        needsDeviceScan = needsDeviceScan,
        deviceSortOrder = deviceSortOrder,
        items = items,
        relatedSongs = relatedSongs,
        isRecommendationEnabled = isRecommendationEnabled,
        query = query,
        parentalControlEnabled = parentalControlEnabled,
    )
    val songProjectionReady = rows.ready
    var itemsOnDisplay by rows.items
    val recommendationsOnDisplay = rows.recommendationIds
    val sourceThumbnail = thumbnailUrl.value
    fun playbackItem(song: Song) = song.asMediaItem
        .withHistorySource("playlist", playlistId.toString(), playlist?.cleanName(), sourceThumbnail)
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

    val bookmark = rememberLocalPlaylistBookmark(context, playlistId, playlist, forceShimmer, coroutineScope, navController)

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
    val metadataActions = rememberLocalPlaylistMetadataActions { playlist }
    fun useImportSortIfUnset() {
        coroutineScope.launch(NzikDispatchers.UI) {
            if (profileOwner != null && ProfileWorkOwner.isBound(context, profileOwner) &&
                !context.preferences.contains(sortPreferenceKey)
            ) sort.sortBy = PlaylistSongSortBy.Custom
        }
    }
    val importMenu = rememberLocalPlaylistImport(
        context = context,
        playlistId = playlistId,
        offlineModeState = offlineModeState,
        onImportComplete = ::useImportSortIfUnset,
    )
    val deleteDialog = LocalPlaylistDeletionAction(
        playlistId = playlistId,
        playlist = playlist,
        storedSongs = items,
        actionSongs = ::getSongs,
        itemSelector = itemSelector,
        membershipEditable = membershipEditableState,
        menuState = queueMenuState,
        coroutineScope = coroutineScope,
        navController = navController,
    )
    val renumberDialog = ShufflePlaylistPositions(
        playlistId = playlistId,
        owner = profileOwner,
        available = preview == null && playlist?.id == playlistId && playlistTracks.size >= 2,
    )
    val downloadAllDialog = DownloadAllSongsDialog.forCollection(::getSongs)
    val deleteDownloadsDialog = DeleteAllDownloadedSongsDialog ( ::getSongs )
    val pinPlaylist = rememberUpdatedState(playlist)
    val pin = PinPlaylist { pinPlaylist.value }
    val positionLock = remember( sort.sortOrder ) { PositionLock(sort.sortOrder) }
    LaunchedEffect( itemSelector.isActive ) {
        if( itemSelector.isActive )
            positionLock.isFirstIcon = true
    }
    // Either position lock or item selector can be turned on at a time
    LaunchedEffect( positionLock.isFirstIcon ) {
        if( !positionLock.isFirstIcon ) {
            itemSelector.isActive = false
            // Disable smart recommendation, it breaks the index
            isRecommendationEnabled = false
        }
    }

    fun queueSelection(playNext: Boolean) = queueLocalPlaylistSelection(
        playNext = playNext,
        player = binder?.player,
        actionSongs = ::getSongs,
        itemSelector = itemSelector,
        queueMenuState = queueMenuState,
        context = context,
        playbackItem = ::playbackItem,
    )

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

    val coverActions = rememberLocalPlaylistCoverActions(
        context, playlistId, playlist, preview, profileOwner, thumbnailUrl, coroutineScope,
    )

    val locator = Locator(lazyListState, listItemOffset = 1) {
        if (onDeviceOnly) itemsOnDisplay.filter(Song::isLocal) else itemsOnDisplay
    }

    val recommendationsNumber by rememberPreference(recommendationsNumberKey, RecommendationsNumber.Adaptive)
    val recommendationsLoading = rememberSaveable { mutableStateOf(false) }
    val recommendationButton = localPlaylistSmartShuffleAction(
        context = context,
        items = items,
        podcastBrowseId = podcastBrowseId,
        onDeviceOnly = onDeviceOnly,
        offlineMode = offlineMode,
        parentalControlEnabled = parentalControlEnabled,
        recommendationsNumber = recommendationsNumber,
        enabledState = recommendationEnabledState,
        suggestions = suggestions,
        generation = generation,
        relatedSongsState = relatedSongsState,
        loadingState = recommendationsLoading,
        positionLock = positionLock,
    )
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
    LoadLocalPlaylistCover(context, playlistId, preview, thumbnailUrl)

    LocalPlaylistTrackList(
        lazyListState, playlistId, playlist, preview, profileOwner, loadedItems != null, items,
        itemsOnDisplay = { itemsOnDisplay },
        onItemsOnDisplayChanged = { itemsOnDisplay = it },
        query, search, forceShimmer, onDeviceOnly, parentalControlEnabled, membershipEditable,
        songProjectionReady, recommendationsOnDisplay, sort, positionLock, itemSelector,
        ::getSongs, ::playbackItem, podcastEpisodeFallback, binder, coroutineScope,
        navController = navController,
        dialogs = {
            coverActions.Render()
            metadataActions.Render(queueMenuState)
            exportDialog.Render()
            deleteDialog.Render()
            renumberDialog.RenderAboveMenu(queueMenuState)
            downloadAllDialog.RenderAboveMenu(queueMenuState)
            deleteDownloadsDialog.RenderAboveMenu(queueMenuState)
            importMenu.Render()
            updateSongsDialog.RenderAboveMenu(queueMenuState)
        },
    ) { collectionFavorites ->
        LocalPlaylistHeaderContent(
            playlist, glassSettings, glassActions, bookmark, shuffle, recommendationButton,
            artworkLoading = forceShimmer || playlistResult == null,
            songCount = items.size,
            disableScrollingText = { disableScrollingText },
            thumbnailUrl = thumbnailUrl,
            showDeviceBadge = { preview == null && (forceOnDevice || deviceOnlyPlaylist) },
            itemsOnDisplay, recommendationsOnDisplay, songProjectionReady, preview != null,
            isRecommendationEnabled, recommendationsLoading,
            showDeviceChips = preview == null && !forceOnDevice && deviceLibraryAvailable && hasDeviceTracks,
            onDeviceOnly = onDeviceOnly,
            onDeviceSelectedChange = { selected ->
                if (onDeviceOnly != selected) {
                    itemSelector.clear()
                    onDeviceSelected = selected
                    if (selected) isRecommendationEnabled = false
                }
            },
            search = search,
        ) {
            val canManageDownloads = !onDeviceOnly && !deviceOnlyPlaylist && items.any { !it.isLocal }
            val canDownloadAction = { getSongs().any { !it.isLocal } }
            fun canEditPositions() = canEditPlaylistPositions(onDeviceOnly, sort.sortBy, isRewindPlaylist)
            fun canUseNetwork() = !onDeviceOnly && !offlineMode
            LocalPlaylistToolbar(
                playlistId = playlistId,
                items = items,
                preview = preview,
                onDeviceOnly = onDeviceOnly,
                membershipEditable = membershipEditable,
                hasPlaylistActionSongs = playlistActionSongs.isNotEmpty(),
                menuState = queueMenuState,
                isImportOpen = { importMenu.isOpen },
                openImport = importMenu::open,
                openPicker = { onReturn -> currentAddToPlaylist.openPicker(onReturn) },
                openExport = exportDialog::onShortClick,
                sort = sort,
                locator = locator,
                glassActions = glassActions,
                glassSettings = glassSettings,
                toolbarAction = { id, hasUnmatchedSongs ->
                    when (id) {
                        "insertion_position" -> if (!forceOnDevice && playlist?.supportsInsertionPosition() == true) insertionDialog else null
                        "pin" -> if (canPinPlaylist) pin else null
                        "search" -> search
                        "position_lock" -> if (canEditPositions()) positionLock else null
                        "match" -> if (matchingAvailable(
                                onDeviceOnly, matchAction.isRunning, membershipEditable, offlineMode, hasUnmatchedSongs,
                            )
                        ) {
                            itemSelector.guard(matchAction.button) { matchAction.isRunning || getSongs().any(Song::isUnmatched) }
                        } else null
                        "renumber" -> if (canEditPositions()) renumberDialog else null
                        "download_all" -> if (canManageDownloads) {
                            downloadAllDialog.withMenuClick(canDownloadAction, downloadAllDialog::onShortClick)
                        } else null
                        "delete_downloads" -> if (canManageDownloads) {
                            deleteDownloadsDialog.withMenuClick(canDownloadAction, deleteDownloadsDialog::onShortClick)
                        } else null
                        "item_selector" -> itemSelector.guard(itemSelector) { itemSelector.isActive || hasEligibleSelection() }
                        "play_next" -> itemSelector.guard(playNext, hasEligibleSelection)
                        "enqueue" -> itemSelector.guard(enqueue, hasEligibleSelection)
                        "add_to_favorite" -> collectionFavorites
                        "sync" -> if (canUseNetwork() && canRefreshPlaylist(playlist)) syncComponent else null
                        "refresh_on_open" -> if (!onDeviceOnly && canRefreshPlaylist(playlist)) refreshOnOpen else null
                        "listen_on_yt" -> if (canUseNetwork()) listenOnYT else null
                        // Rewind playlists preserve their language-neutral names.
                        "rename" -> if (canEditPlaylistMetadata) metadataActions.renameDialog else null
                        "rename_author" -> if (canEditPlaylistMetadata && sourceKind != PlaylistLinkKind.Local) metadataActions.renameAuthorDialog else null
                        "change_browse_id" -> if (canEditPlaylistMetadata && canChangePlaylistBrowseId(playlist)) metadataActions.changeBrowseIdDialog else null
                        "delete" -> if (!forceOnDevice) deleteDialog.toolbarAction() else null
                        "thumbnail_picker" -> if (!forceOnDevice) coverActions.thumbnailPicker else null
                        "reset_thumbnail" -> if (!forceOnDevice) coverActions.resetThumbnail else null
                        "update" -> if (canUseNetwork()) itemSelector.guard(updateSongsDialog, canDownloadAction) else null
                        else -> null
                    }
                },
            )
        }
    }
}

internal fun localPlaylistListenUrl(browseId: String?): String? {
    return localPlaylistSourceLink(browseId)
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

/** Both position controls write a custom order, which would overwrite Rewind rankings. */
internal fun canEditPlaylistPositions(onDeviceOnly: Boolean, sort: PlaylistSongSortBy, rewind: Boolean): Boolean =
    !onDeviceOnly && sort == PlaylistSongSortBy.Custom && !rewind

/** An existing match must remain reachable even after the device goes offline. */
internal fun matchingAvailable(
    onDeviceOnly: Boolean,
    running: Boolean,
    editable: Boolean,
    offline: Boolean,
    hasUnmatchedSongs: Boolean,
): Boolean = !onDeviceOnly && (running || (editable && !offline && hasUnmatchedSongs))
