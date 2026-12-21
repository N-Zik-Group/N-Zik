@file:JvmName("PlaylistSongListKt")
@file:JvmMultifileClass

package app.n_zik.android.ui.screens.playlist

import java.util.Locale
import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFilter
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.components.dialog.playlist.ChangePlaylistBrowseIdDialog
import app.n_zik.android.components.dialog.playlist.RenamePlaylistAuthorDialog
import app.n_zik.android.components.dialog.playlist.RenamePlaylistDialog
import app.n_zik.android.components.menu.actions.isCurrentMenu
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.menu.state.menuAllowsTrack
import app.n_zik.android.components.playlist.launchOnlinePlaylistBookmark
import app.n_zik.android.components.playlist.rememberOnlinePlaylistBookmark
import app.n_zik.android.components.playlist.rememberPlaylistDownloadStates
import app.n_zik.android.components.search.SearchEmptyFeedback
import app.n_zik.android.components.settings.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.components.settings.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.components.settings.ui.ToolbarSurface
import app.n_zik.android.components.settings.ui.visibleActions
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import app.n_zik.android.components.tab.controls.ItemSelector
import app.n_zik.android.components.tab.controls.Search
import app.n_zik.android.components.tab.playback.shuffleMenuQueueApplied
import app.n_zik.android.components.tab.playback.toggleCollectionRadio
import app.n_zik.android.components.ui.collection.CollectionFavoritesKind
import app.n_zik.android.components.ui.collection.collectionToolbarAction
import app.n_zik.android.components.ui.collection.rememberCollectionFavoritesButton
import app.n_zik.android.components.ui.collection.rememberCollectionSmartShuffle
import app.n_zik.android.components.ui.icons.radioButtonIcon
import app.n_zik.android.components.ui.icons.shuffleButtonIcon
import app.n_zik.android.components.ui.loading.forceLoadingShimmerPreview
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.LikeStateManager
import app.n_zik.android.core.database.PlaylistStateManager
import app.n_zik.android.core.database.collectionFavoriteSongId
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.preferences.DislikeMode
import app.n_zik.android.enums.preferences.Languages
import app.n_zik.android.enums.library.MaxSongs
import app.n_zik.android.listentogether.rememberListenTogetherGuestLock
import app.n_zik.android.models.Song
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.components.menu.actions.PlayNext
import app.n_zik.android.components.ui.layout.adaptiveThumbnailContent
import app.n_zik.android.ui.items.rememberSongRowMetadata
import app.n_zik.android.ui.screens.playlist.actions.OnlinePlaylistActions
import app.n_zik.android.ui.screens.playlist.actions.rememberOnlinePlaylistAddAction
import app.n_zik.android.ui.screens.playlist.actions.rememberPlaylistBatchDownloads
import app.n_zik.android.ui.screens.playlist.header.OnlinePlaylistHeader
import app.n_zik.android.ui.screens.playlist.loading.PlaylistBrowseScope
import app.n_zik.android.ui.screens.playlist.loading.completeImportTracks
import app.n_zik.android.ui.screens.playlist.loading.hasCompleteTracks
import app.n_zik.android.ui.screens.playlist.loading.isYouTubeMix
import app.n_zik.android.ui.screens.playlist.loading.rememberPlaylistTrackLoad
import app.n_zik.android.ui.screens.playlist.tracks.OnlinePlaylistTrackList
import app.n_zik.android.ui.screens.playlist.tracks.applyFilter
import app.n_zik.android.ui.screens.playlist.tracks.forPlaylistPlayback
import app.n_zik.android.ui.screens.playlist.tracks.parentallyAllowedPlaylistTracks
import app.n_zik.android.ui.screens.playlist.tracks.playPlaylistRow
import app.n_zik.android.ui.screens.playlist.tracks.playlistDisplayRows
import app.n_zik.android.ui.screens.playlist.tracks.playlistQueueRows
import app.n_zik.android.ui.screens.playlist.tracks.shouldShowEmptyTracks
import app.n_zik.android.ui.screens.playlist.tracks.visiblePlaylistDuration
import app.n_zik.android.ui.screens.playlist.tracks.visibleRecommendationCount
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.media.asSong
import app.n_zik.android.utils.configuration.contentTranslationLanguage
import app.n_zik.android.utils.configuration.contentTranslationTarget
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.settings.excludeDislikedSongsKey
import app.n_zik.android.core.settings.maxSongsInQueueKey
import app.n_zik.android.core.settings.otherLanguageAppPlaylistKey
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.utils.player.addNextOffMain
import app.n_zik.android.utils.player.queueMediaItemsOffMain
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.download.utils.startPlaylistRowDownload
import app.n_zik.android.utils.media.withHistorySource
import app.n_zik.innertube.Innertube

@ExperimentalTextApi
@SuppressLint("SuspiciousIndentation")
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalComposeUiApi
@UnstableApi
@Composable
internal fun PlaylistSongList(
    navController: NavController,
    browseId: String,
    browseScope: PlaylistBrowseScope?,
    browseParams: String? = null,
) {
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val currentBinder by rememberUpdatedState(binder)
    val rowActionScope = rememberCoroutineScope()
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    var bookmarkPending by remember(browseId) { mutableStateOf(false) }
    var rowPlaybackJob by remember(browseId, browseScope) { mutableStateOf<Job?>(null) }
    val hapticFeedback = LocalHapticFeedback.current
    val lazyListState = rememberLazyListState()
    val forceSongPlaceholders = forceLoadingShimmerPreview()
    val ltGuestLocked = rememberListenTogetherGuestLock()
    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
    val maxQueueSize by rememberPreference(maxSongsInQueueKey, MaxSongs.Unlimited)

    fun ownsBrowse(): Boolean = browseScope != null &&
        Innertube.browseSessionGeneration.value == browseScope.generation &&
        ProfileWorkOwner.isBound(context, browseScope.profile)
    val isMix = isYouTubeMix(browseId)
    val trackLoad = rememberPlaylistTrackLoad(browseId, browseScope, preview != null, isMix, ::ownsBrowse, browseParams)
    val playlistPage = trackLoad.page
    val initialPlaylistDetails by trackLoad.initialPlaylistDetails
    val initialLoadFailed by trackLoad.initialLoadFailed
    val continuationLoading by trackLoad.continuationLoading
    val playlistSongs = remember(playlistPage, parentalControlEnabled) {
        playlistPage?.songs.orEmpty()
            .fastFilter { !parentalControlEnabled || !it.explicit && it.key !in playlistPage?.songsRatingUnknownIds.orEmpty() }
    }
    val search = key(browseId) { Search.detail() }
    val filter = search.filterQuery
    val batchDownloads = rememberPlaylistBatchDownloads(browseId)
    val translateEnabledState = remember { mutableStateOf(false) }
    val showTranslateLanguageDialogState = remember { mutableStateOf(false) }
    val translator = Translator(NetworkClientFactory.getTranslatorClient())
    val otherLanguageAppState = rememberPreference(otherLanguageAppPlaylistKey, Languages.System)
    val otherLanguageApp by otherLanguageAppState
    val appLang = Locale.getDefault()
    val activeTranslateLang = remember(otherLanguageApp, appLang) {
        if (otherLanguageApp != Languages.System) otherLanguageApp else contentTranslationLanguage(appLang)
    }
    val languageDestination = activeTranslateLang.contentTranslationTarget
    val localPlaylist by rememberOnlinePlaylistBookmark(context, browseId)
    val playlistSongIds = remember(playlistSongs) { playlistSongs.map(Innertube.SongItem::key).distinct() }
    val (downloadsMapState, downloadStatesMap) = rememberPlaylistDownloadStates(playlistSongIds)
    val excludedDislikedMode by rememberPreference(excludeDislikedSongsKey, DislikeMode.Enabled)
    val storedDislikedSongs by remember {
        Database.songTable
                .allDisliked()
                .map { list -> list.map(Song::id) }
                .distinctUntilChanged()
    }.collectAsStateWithLifecycle(emptyList(), context = NzikDispatchers.DATA)
    val dislikedSongs = if (excludedDislikedMode.isEnabled) storedDislikedSongs else emptyList()
    val isInitialLoading = playlistPage == null && !initialLoadFailed
    val showSongPlaceholders = forceSongPlaceholders || isInitialLoading
    val headerPlaylist = (playlistPage ?: initialPlaylistDetails)?.playlist
    val sourceOwner = headerPlaylist?.channel
    fun playlistTrack(song: Innertube.SongItem) = song.asMediaItem.withHistorySource(
        "youtubePlaylist", browseId, headerPlaylist?.title, headerPlaylist?.thumbnail?.url,
    )
    val storedPlaylist = localPlaylist
    LaunchedEffect(
        storedPlaylist?.id, storedPlaylist?.browseId,
        storedPlaylist?.authorBrowseId, storedPlaylist?.authorName,
        sourceOwner,
    ) {
        val ownerName = sourceOwner?.name?.takeIf(String::isNotBlank) ?: return@LaunchedEffect
        val ownerId = sourceOwner.endpoint?.browseId?.takeIf(String::isNotBlank) ?: storedPlaylist?.authorBrowseId
        val storedBrowseId = storedPlaylist?.browseId ?: return@LaunchedEffect
        if (storedPlaylist.authorBrowseId == ownerId && storedPlaylist.authorName == ownerName) return@LaunchedEffect
        val table = Database.playlistTable
        withContext(NzikDispatchers.DATA) {
            if (ownsBrowse()) table.updateSourceAuthor(storedPlaylist.id, storedBrowseId, ownerId, ownerName)
        }
    }
    val thumbnailContent = adaptiveThumbnailContent(
        isLoading = isInitialLoading,
        url = playlistPage?.playlist?.thumbnail?.url
    )
    val likeStatesMap by remember(playlistSongIds) {
        LikeStateManager.getLikeStates(playlistSongIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val itemSelector = key(browseId) { ItemSelector<Song>() }
    val recommendationSource = remember(playlistSongs) { playlistSongs.map(Innertube.SongItem::asSong) }
    val collectionShuffle = rememberCollectionSmartShuffle(
        browseId, recommendationSource,
        enabled = preview == null && !showSongPlaceholders && !ltGuestLocked,
        actionEnabled = !itemSelector.isActive,
    )
    val rowIds = remember(playlistSongIds, collectionShuffle.recommendations) {
        (playlistSongIds + collectionShuffle.recommendations.map(Song::id)).distinct()
    }
    val storedSongs by rememberSongRowMetadata(rowIds)
    val eligibleShuffle = if (!parentalControlEnabled) collectionShuffle else {
        collectionShuffle.withRecommendations(collectionShuffle.recommendations.filter {
            menuAllowsTrack(resolveSongDisplayMetadata(it, storedSongs[it.id]).title, true)
        })
    }
    val visiblePlaylistSongs = remember(playlistSongs, storedSongs, parentalControlEnabled) {
        playlistSongs.parentallyAllowedPlaylistTracks(storedSongs, parentalControlEnabled)
    }
    val filteredPageSongs = remember(filter, visiblePlaylistSongs, storedSongs) {
        visiblePlaylistSongs.applyFilter(filter, storedSongs)
    }
    val trackRows = remember(filteredPageSongs, eligibleShuffle.recommendations, filter, storedSongs) {
        playlistDisplayRows(filteredPageSongs.orEmpty(), eligibleShuffle.recommendations, filter, storedSongs)
    }
    val smartShuffle = eligibleShuffle.forPlaylistPlayback(trackRows, filter)
    val currentParentalControl by rememberUpdatedState(parentalControlEnabled)
    val currentDislikes by rememberUpdatedState(dislikedSongs.toSet())
    val canFinishPlayback by rememberUpdatedState(!ltGuestLocked)
    val visibleDuration = remember(trackRows) { trackRows.visiblePlaylistDuration() }
    val visibleRecommendationCount = remember(trackRows) { trackRows.visibleRecommendationCount() }
    val showEmptyTracks = playlistPage.shouldShowEmptyTracks(
        visibleRows = trackRows.size,
        loading = showSongPlaceholders || continuationLoading || smartShuffle.loading,
    )
    SearchEmptyFeedback(
        query = filter.orEmpty(),
        empty = trackRows.isEmpty(),
        loading = playlistPage == null || continuationLoading || forceSongPlaceholders || smartShuffle.loading,
    )
    val collectionMediaItems = remember(visiblePlaylistSongs) { visiblePlaylistSongs.map(Innertube.SongItem::asMediaItem) }
    val selectedSongs = {
        itemSelector.actionTargets(filteredPageSongs.orEmpty(), Song::id, { collectionFavoriteSongId(it.key) })
    }
    val playableSelection = { selectedSongs().filter { it.key !in dislikedSongs } }
    fun queueRow(song: Innertube.SongItem, playNext: Boolean) {
        if (!ownsBrowse() || song.key in dislikedSongs) return
        rowActionScope.launch {
            queueMediaItemsOffMain(listOf(playlistTrack(song)), context, playNext) {
                currentBinder?.player?.takeIf { ownsBrowse() && song.key !in dislikedSongs }
            }
        }
    }
    fun shuffleSelection() {
        if (!ownsBrowse()) return
        val songs = playableSelection()
        if (songs.isEmpty()) {
            if (!itemSelector.isActive) Toaster.e(R.string.playlist_error_action_on_all_disliked_songs)
            return
        }
        binder?.let {
            val tracks = songs.map(::playlistTrack)
            Shuffler.play(
                it,
                if (itemSelector.isActive) tracks else smartShuffle.mix(tracks),
                onQueueApplied = menuState.shuffleMenuQueueApplied(it::triggerShuffleOkFlash),
            )
        }
    }
    val actionSongs = selectedSongs()
    val hasNonDislikedSongs = actionSongs.any { it.key !in dislikedSongs }
    val radioActive = binder?.isRadioActive == true
    val canUseRadio = binder != null && !ltGuestLocked && (hasNonDislikedSongs || radioActive)
    val favoriteMediaItems = if (itemSelector.isActive) {
        remember(actionSongs) { actionSongs.map(Innertube.SongItem::asMediaItem) }
    } else collectionMediaItems
    val playNext = PlayNext(enabled = hasNonDislikedSongs && !ltGuestLocked && binder != null, dismissOnClick = false) {
        if (!ownsBrowse()) return@PlayNext
        val player = binder?.player ?: return@PlayNext
        val items = playableSelection().map(::playlistTrack).ifEmpty { return@PlayNext }
        val completeSelection = itemSelector.captureSelectionCompletion()
        val menuKey = menuState.transitionKey
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            if (ownsBrowse() && player.addNextOffMain(items, context)) {
                completeSelection()
                if (menuState.isCurrentMenu(menuKey)) menuState.hide()
            }
        }
    }
    val favorites = rememberCollectionFavoritesButton(
        mediaItems = remember(favoriteMediaItems) { favoriteMediaItems.distinctBy { it.mediaId } },
        kind = CollectionFavoritesKind.Playlist,
        enabled = playlistPage != null && !forceSongPlaceholders && preview == null &&
            (itemSelector.isActive || (isMix && !continuationLoading) ||
                !continuationLoading && trackLoad.continuationStop == null && playlistPage?.hasCompleteTracks == true),
        collectionKey = browseId,
        likeStates = likeStatesMap,
        requestAllowed = ::ownsBrowse,
    )
    val renamePlaylist = RenamePlaylistDialog { localPlaylist }
    val renameAuthor = RenamePlaylistAuthorDialog { localPlaylist }
    val changePlaylistId = ChangePlaylistBrowseIdDialog(menuState) { localPlaylist }
    renamePlaylist.RenderAboveMenu(menuState)
    renameAuthor.RenderAboveMenu(menuState)
    changePlaylistId.RenderAboveMenu(menuState)
    val (addAction, offlineMode, importStatus, completeImportTracks) = rememberOnlinePlaylistAddAction(
        navController = navController,
        browseId = browseId,
        browseScope = browseScope,
        context = context,
        menuState = menuState,
        itemSelector = itemSelector,
        playlistPage = playlistPage,
        headerTitle = headerPlaylist?.title,
        sourceOwner = sourceOwner,
        inPreview = preview != null,
        forceSongPlaceholders = forceSongPlaceholders,
        isInitialLoading = isInitialLoading,
        continuationLoading = continuationLoading,
        selectedSongs = selectedSongs,
        hasActionSongs = actionSongs.any { it.key !in playlistPage?.songsRatingUnknownIds.orEmpty() },
        ownsBrowse = ::ownsBrowse,
    )
    val toolbarSurface = ToolbarSurface.ONLINE_PLAYLIST
    val toolbarOrder = toolbarSurface.visibleActions()
    val toolbarLoading = showSongPlaceholders
    val overflowActions = mapOf(
        ToolbarControl.PLAY_NEXT to playNext,
        ToolbarControl.FAVORITES to favorites,
        ToolbarControl.SELECT to itemSelector.selectionButton { filteredPageSongs.orEmpty().isNotEmpty() },
        ToolbarControl.CHANGE_TITLE to renamePlaylist.takeIf { localPlaylist != null },
        ToolbarControl.CHANGE_ARTISTS to renameAuthor.takeIf { localPlaylist != null },
        ToolbarControl.CHANGE_PLAYLIST_BROWSE_ID to changePlaylistId.takeIf { localPlaylist != null },
    ).mapValues { (action, button) ->
        if (toolbarLoading && button != null) collectionToolbarAction(action, enabled = false) else button
    }
    val directToolbarActions = mapOf(
        ToolbarControl.SEARCH to if (toolbarLoading) collectionToolbarAction(ToolbarControl.SEARCH, enabled = false)
            else search,
        ToolbarControl.DOWNLOAD to batchDownloads.downloadAction(
            toolbarLoading, actionSongs, dislikedSongs, downloadsMapState, playableSelection, ::ownsBrowse,
        ),
        ToolbarControl.DELETE_DOWNLOADS to batchDownloads.deleteAction(
            toolbarLoading, actionSongs, downloadsMapState, selectedSongs, ::ownsBrowse,
        ),
        ToolbarControl.ENQUEUE to collectionToolbarAction(
            ToolbarControl.ENQUEUE,
            enabled = !toolbarLoading && hasNonDislikedSongs && !ltGuestLocked && binder != null,
            label = R.string.player_action_enqueue_songs,
            dismissMenu = false,
        ) {
            if (ownsBrowse()) {
                val items = playableSelection().map(::playlistTrack)
                val completeSelection = itemSelector.captureSelectionCompletion()
                val menuKey = menuState.transitionKey
                NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
                    if (ownsBrowse() && queueMediaItemsOffMain(items, context, playNext = false) { binder?.player }) {
                        completeSelection()
                        if (menuState.isCurrentMenu(menuKey)) menuState.hide()
                    }
                }
            }
        },
        ToolbarControl.SHUFFLE to collectionToolbarAction(
            ToolbarControl.SHUFFLE,
            enabled = !toolbarLoading && hasNonDislikedSongs && !ltGuestLocked && binder != null,
            icon = shuffleButtonIcon(),
            dismissMenu = false,
            onClick = ::shuffleSelection,
        ),
        ToolbarControl.RADIO to collectionToolbarAction(
            ToolbarControl.RADIO,
            enabled = canUseRadio && (radioActive || (!toolbarLoading && !offlineMode)),
            icon = radioButtonIcon(),
            label = binder?.radioActionTextRes ?: R.string.radio_action_start,
            selected = radioActive,
            dismissMenu = false,
        ) {
            val applied = ownsBrowse() &&
                currentBinder.toggleCollectionRadio { playableSelection().map(::playlistTrack) }
            if (applied && menuState.isDisplayed) menuState.hide()
        },
        ToolbarControl.ADD_TO_PLAYLIST to addAction,
    )
    val toolbarButtons = toolbarOrder.mapNotNull {
        if (it == ToolbarControl.SMART_SHUFFLE) smartShuffle.action else directToolbarActions[it] ?: overflowActions[it]
    }

    batchDownloads.Confirmations(menuState, context, ::ownsBrowse)
    val playlistStatesMap by remember(playlistSongIds) {
        PlaylistStateManager.getPlaylistStates(playlistSongIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    OnlinePlaylistTrackList(
        thumbnailContent, lazyListState, trackLoad,
        showLoadFailure = playlistPage == null && playlistSongs.isEmpty() && initialLoadFailed,
        offlineMode, isMix, forceSongPlaceholders, isInitialLoading, showSongPlaceholders,
        showEmptyTracks, filter, parentalControlEnabled, filteredPageSongs, trackRows, smartShuffle,
        navController, itemSelector, downloadsMapState, downloadStatesMap, translator, languageDestination,
        translateEnabledState, showTranslateLanguageDialogState, otherLanguageAppState,
        playbackItem = ::playlistTrack,
        recommendationPlayback = {
            filteredPageSongs.orEmpty().filterNot { it.key in dislikedSongs }.map(::playlistTrack)
        },
        canQueueRow = { song -> binder != null && !ltGuestLocked && song.key !in dislikedSongs },
        queueRow = ::queueRow,
        onDownload = { song -> if (ownsBrowse()) startPlaylistRowDownload(context, song.asMediaItem) },
        isLiked = { likeStatesMap[it] },
        inPlaylist = { playlistStatesMap[it] },
        onTrackClick = trackClick@ { song, ytSong, occurrence ->
            if (showSongPlaceholders || !ownsBrowse()) return@trackClick
            if (itemSelector.isActive) {
                itemSelector.toggle(song, Song::id)
            } else if (ytSong.key in dislikedSongs) {
                Toaster.e(R.string.playlist_error_action_on_disliked_song)
            } else {
                val owner = binder ?: return@trackClick
                val player = owner.player
                if (ltGuestLocked || filteredPageSongs.orEmpty().none { it.key == ytSong.key }) return@trackClick
                val query = filter
                val limit = maxQueueSize.takeUnless { it == MaxSongs.Unlimited }?.toInt()
                val choice = smartShuffle
                search.clearAndClose()
                owner.stopRadio()
                rowPlaybackJob?.cancel()
                rowPlaybackJob = rowActionScope.launch {
                    player.playPlaylistRow(
                        selected = ytSong,
                        playbackItem = ::playlistTrack,
                        occurrence = occurrence,
                        remainder = {
                            snapshotFlow { trackLoad.continuationLoading.value }.first { !it }
                            trackLoad.latestPage().playlistQueueRows(query, currentParentalControl, currentDislikes) to choice
                        },
                        maxQueueSize = limit,
                        canApply = { ownsBrowse() && canFinishPlayback && currentBinder?.player === player },
                    )
                }
            }
        },
        shuffleEnabled = !toolbarLoading && (!itemSelector.isActive || hasNonDislikedSongs),
        shuffleSelection = ::shuffleSelection,
        header = {
            OnlinePlaylistHeader(
                browseId = browseId,
                artworkUrl = playlistPage?.playlist?.thumbnail?.url,
                hasLoadedArtwork = playlistPage != null && !forceSongPlaceholders,
                hasHeaderContent = headerPlaylist != null || isInitialLoading,
                title = { localPlaylist?.cleanName() ?: headerPlaylist?.title },
                isInitialLoading = isInitialLoading,
                showSongPlaceholders = showSongPlaceholders,
                loadedEntries = trackLoad.loadedEntries,
                checkedAlternativeEntries = trackLoad.checkedAlternativeEntries,
                songCount = trackRows.size,
                visibleDuration = visibleDuration,
                smartShuffleActive = smartShuffle.active,
                smartShuffleLoading = smartShuffle.loading,
                visibleRecommendationCount = visibleRecommendationCount,
            )
        },
        actions = {
            OnlinePlaylistActions(
                hasPlaylistPage = playlistPage != null,
                isInitialLoading = isInitialLoading,
                localPlaylist = localPlaylist,
                toolbarLoading = toolbarLoading,
                toolbarButtons = toolbarButtons,
                importAction = { addAction.takeIf { importStatus.canOpenImport } },
                canBookmark = { !toolbarLoading && !bookmarkPending },
                onBookmark = { isBookmarked ->
                    val loadedPage = playlistPage ?: return@OnlinePlaylistActions
                    launchOnlinePlaylistBookmark(
                        context = context,
                        browseId = browseId,
                        title = loadedPage.playlist.title.orEmpty(),
                        sourceOwner = headerPlaylist?.channel,
                        wasBookmarked = isBookmarked,
                        completeImportTracks = completeImportTracks,
                        visiblePlaylistSongs = visiblePlaylistSongs,
                        ownsBrowse = ::ownsBrowse,
                        onPendingChanged = { bookmarkPending = it },
                    )
                },
            )
            if (!toolbarLoading) Column { search.SearchBar(this, barPadding = PaddingValues(10.dp)) }
        },
    )
}
