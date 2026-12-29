@file:JvmName("PlaylistSongListKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.library.playlists.screen.tracks

import java.util.Locale
import android.content.Context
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFilter
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.configuration.contentTranslationLanguage
import app.n_zik.android.core.configuration.contentTranslationTarget
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.database.state.collectionFavoriteSongId
import app.n_zik.android.data.downloads.startPlaylistRowDownload
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.maxSongsInQueueKey
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.data.settings.otherLanguageAppPlaylistKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.youtube.playlist.PlaylistBrowseScope
import app.n_zik.android.data.youtube.playlist.isYouTubeMix
import app.n_zik.android.design.collection.CollectionFavoritesKind
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.collectionToolbarAction
import app.n_zik.android.design.collection.rememberCollectionFavoritesButton
import app.n_zik.android.design.collection.rememberCollectionSmartShuffle
import app.n_zik.android.design.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.design.icons.radioButtonIcon
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.layout.adaptiveThumbnailContent
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.menu.state.menuAllowsTrack
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.feature.library.playlists.components.launchOnlinePlaylistBookmark
import app.n_zik.android.feature.library.playlists.components.rememberOnlinePlaylistBookmark
import app.n_zik.android.feature.library.playlists.components.rememberPlaylistDownloadStates
import app.n_zik.android.feature.library.playlists.dialog.ChangePlaylistBrowseIdDialog
import app.n_zik.android.feature.library.playlists.dialog.RenamePlaylistAuthorDialog
import app.n_zik.android.feature.library.playlists.dialog.RenamePlaylistDialog
import app.n_zik.android.feature.library.playlists.menu.actions.PlaylistOwner
import app.n_zik.android.feature.library.playlists.screen.actions.OnlinePlaylistActions
import app.n_zik.android.feature.library.playlists.screen.actions.PlaylistBatchDownloads
import app.n_zik.android.feature.library.playlists.screen.actions.rememberOnlinePlaylistAddAction
import app.n_zik.android.feature.library.playlists.screen.actions.rememberPlaylistBatchDownloads
import app.n_zik.android.feature.library.playlists.screen.header.OnlinePlaylistHeader
import app.n_zik.android.feature.library.playlists.screen.loading.PlaylistTrackLoad
import app.n_zik.android.feature.library.playlists.screen.loading.rememberPlaylistTrackLoad
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.components.ui.visibleActions
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playlist.PlaylistPage

@ExperimentalTextApi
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
    val rowPlaybackJob = remember(browseId, browseScope) { mutableStateOf<Job?>(null) }
    val lazyListState = rememberLazyListState()
    val forceSongPlaceholders = forceLoadingShimmerPreview()
    val ltGuestLocked = rememberListenTogetherGuestLock()
    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
    val maxQueueSize by rememberPreference(maxSongsInQueueKey, MaxSongs.Unlimited)

    fun ownsBrowse() = browseScope.isActiveIn(context)
    val isMix = isYouTubeMix(browseId)
    val trackLoad = rememberPlaylistTrackLoad(browseId, browseScope, preview != null, isMix, ::ownsBrowse, browseParams)
    val playlistPage = trackLoad.page
    val loading = PlaylistLoading(trackLoad, forceSongPlaceholders, preview != null)
    val continuationLoading = loading.continuation
    val playlistSongs = remember(playlistPage, parentalControlEnabled) {
        parentallyAllowedTracks(playlistPage, parentalControlEnabled)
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
    val dislikedSongs = rememberDislikedPlaylistSongs()
    val isInitialLoading = loading.initial
    val showSongPlaceholders = loading.placeholders
    val headerPlaylist = loading.header
    val sourceOwner = headerPlaylist?.channel
    fun playlistTrack(song: Innertube.SongItem) = song.asMediaItem.withHistorySource(
        "youtubePlaylist", browseId, headerPlaylist?.title, headerPlaylist?.thumbnail?.url,
    )
    UpdateStoredPlaylistAuthor(localPlaylist, sourceOwner, ::ownsBrowse)
    val thumbnailContent = adaptiveThumbnailContent(
        isLoading = isInitialLoading,
        url = playlistPage?.playlist?.thumbnail?.url
    )
    val likeStatesMap by remember(playlistSongIds) {
        LikeStateManager.getLikeStates(playlistSongIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val itemSelector = key(browseId) { ItemSelector<Song>() }
    val (visiblePlaylistSongs, filteredPageSongs, trackRows, smartShuffle) = rememberPlaylistProjection(
        browseId, playlistSongIds, playlistSongs, parentalControlEnabled, filter,
        enabled = loading.canSuggest(ltGuestLocked),
        itemSelector = itemSelector,
    )
    val currentParentalControl by rememberUpdatedState(parentalControlEnabled)
    val currentDislikes by rememberUpdatedState(dislikedSongs.toSet())
    val canFinishPlayback by rememberUpdatedState(!ltGuestLocked)
    val visibleDuration = remember(trackRows) { trackRows.visiblePlaylistDuration() }
    val visibleRecommendationCount = remember(trackRows) { trackRows.visibleRecommendationCount() }
    val showEmptyTracks = loading.showEmptyTracks(trackRows.size, smartShuffle.loading)
    SearchEmptyFeedback(
        query = filter.orEmpty(),
        empty = trackRows.isEmpty(),
        loading = loading.awaitingFeedback(smartShuffle.loading),
    )
    val selectedSongs = {
        itemSelector.actionTargets(filteredPageSongs.orEmpty(), Song::id, { collectionFavoriteSongId(it.key) })
    }
    val playableSelection = { selectedSongs().filter { it.key !in dislikedSongs } }
    val playback = OnlinePlaylistPlayback(
        context, ::ownsBrowse, binder, { currentBinder }, menuState, rowActionScope, itemSelector, smartShuffle,
        ::playlistTrack, playableSelection, dislikedSongs, rowPlaybackJob, trackLoad,
        { currentParentalControl }, { currentDislikes }, { canFinishPlayback },
    )
    val actionSongs = selectedSongs()
    val queue = PlaylistQueueAvailability(
        binderAvailable = binder != null,
        locked = ltGuestLocked,
        hasSelection = actionSongs.any { it.key !in dislikedSongs },
        radioActive = binder?.isRadioActive == true,
    )
    val playNext = PlayNext(enabled = queue.canQueueSelection, dismissOnClick = false) {
        playback.queueSelection(playNext = true)
    }
    val favorites = rememberPlaylistFavorites(
        itemSelector.isActive, actionSongs, visiblePlaylistSongs, loading, isMix, browseId, likeStatesMap, ::ownsBrowse,
    )
    val toolbarLoading = showSongPlaceholders
    val overflowActions = rememberPlaylistOverflow(
        playNext, favorites, itemSelector, filteredPageSongs, { localPlaylist }, menuState, toolbarLoading,
    )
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
    val toolbarButtons = playlistToolbarButtons(
        overflowActions, search, batchDownloads, toolbarLoading, actionSongs, dislikedSongs, downloadsMapState,
        playableSelection, selectedSongs, ::ownsBrowse, queue.canQueueSelection, queue.canUseRadio, queue.radioActive, offlineMode,
        binder, addAction, smartShuffle, playback,
    )

    batchDownloads.Confirmations(menuState, context, ::ownsBrowse)
    val playlistStatesMap by remember(playlistSongIds) {
        PlaylistStateManager.getPlaylistStates(playlistSongIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    OnlinePlaylistTrackList(
        thumbnailContent, lazyListState, trackLoad,
        showLoadFailure = loading.failedWithoutSongs(playlistSongs.isEmpty()),
        offlineMode, isMix, forceSongPlaceholders, isInitialLoading, showSongPlaceholders,
        showEmptyTracks, filter, parentalControlEnabled, filteredPageSongs, trackRows, smartShuffle,
        navController, itemSelector, downloadsMapState, downloadStatesMap, translator, languageDestination,
        translateEnabledState, showTranslateLanguageDialogState, otherLanguageAppState,
        playbackItem = ::playlistTrack,
        recommendationPlayback = {
            filteredPageSongs.orEmpty().filterNot { it.key in dislikedSongs }.map(::playlistTrack)
        },
        canQueueRow = { song -> queue.canQueueRow(song, dislikedSongs) },
        queueRow = playback::queueRow,
        onDownload = { song -> if (ownsBrowse()) startPlaylistRowDownload(context, song.asMediaItem) },
        isLiked = { likeStatesMap[it] },
        inPlaylist = { playlistStatesMap[it] },
        onTrackClick = { song, ytSong, occurrence ->
            playback.clickTrack(
                song, ytSong, occurrence, showSongPlaceholders, ltGuestLocked, filteredPageSongs, filter, maxQueueSize, search,
            )
        },
        shuffleEnabled = queue.canShuffle(toolbarLoading, itemSelector.isActive),
        shuffleSelection = playback::shuffleSelection,
        header = {
            OnlinePlaylistHeader(
                browseId = browseId,
                artworkUrl = playlistPage?.playlist?.thumbnail?.url,
                hasLoadedArtwork = loading.hasArtwork,
                hasHeaderContent = loading.hasHeader,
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

private fun PlaylistBrowseScope?.isActiveIn(context: Context): Boolean =
    this != null && Innertube.browseSessionGeneration.value == generation && ProfileWorkOwner.isBound(context, profile)

private class PlaylistLoading(
    private val load: PlaylistTrackLoad,
    private val force: Boolean,
    private val preview: Boolean,
) {
    val initial = load.page == null && !load.initialLoadFailed.value
    val placeholders = force || initial
    val header = (load.page ?: load.initialPlaylistDetails.value)?.playlist
    val hasArtwork = load.page != null && !force
    val hasHeader = header != null || initial
    val continuation = load.continuationLoading.value

    fun canSuggest(locked: Boolean) = !preview && !placeholders && !locked

    fun showEmptyTracks(count: Int, shuffling: Boolean) =
        load.page.shouldShowEmptyTracks(count, placeholders || continuation || shuffling)

    fun awaitingFeedback(shuffling: Boolean) = load.page == null || continuation || force || shuffling

    fun failedWithoutSongs(empty: Boolean) = load.page == null && empty && load.initialLoadFailed.value

    fun canFavorite(selecting: Boolean, mix: Boolean) =
        !force && !preview && load.page.canFavoriteTracks(selecting, continuation, mix, load.continuationStop != null)
}

private class PlaylistQueueAvailability(
    binderAvailable: Boolean,
    locked: Boolean,
    private val hasSelection: Boolean,
    val radioActive: Boolean,
) {
    private val canControl = binderAvailable && !locked
    val canQueueSelection = canControl && hasSelection
    val canUseRadio = canControl && (hasSelection || radioActive)

    fun canQueueRow(song: Innertube.SongItem, disliked: List<String>) = canControl && song.key !in disliked

    fun canShuffle(loading: Boolean, selecting: Boolean) = !loading && (!selecting || hasSelection)
}

@UnstableApi
@Composable
private fun rememberPlaylistFavorites(
    selecting: Boolean,
    selected: List<Innertube.SongItem>,
    visible: List<Innertube.SongItem>,
    loading: PlaylistLoading,
    mix: Boolean,
    browseId: String,
    likeStates: Map<String, Boolean?>,
    ownsBrowse: () -> Boolean,
): Button {
    val targets = if (selecting) selected else visible
    return rememberCollectionFavoritesButton(
        mediaItems = remember(targets) { targets.map(Innertube.SongItem::asMediaItem).distinctBy { it.mediaId } },
        kind = CollectionFavoritesKind.Playlist,
        enabled = loading.canFavorite(selecting, mix),
        collectionKey = browseId,
        likeStates = likeStates,
        requestAllowed = ownsBrowse,
    )
}

@Composable
private fun rememberDislikedPlaylistSongs(): List<String> {
    val excludedDislikedMode by rememberPreference(excludeDislikedSongsKey, DislikeMode.Enabled)
    val storedDislikedSongs by remember {
        Database.songTable
                .allDisliked()
                .map { list -> list.map(Song::id) }
                .distinctUntilChanged()
    }.collectAsStateWithLifecycle(emptyList(), context = NzikDispatchers.DATA)
    return if (excludedDislikedMode.isEnabled) storedDislikedSongs else emptyList()
}

@Composable
private fun UpdateStoredPlaylistAuthor(
    storedPlaylist: Playlist?,
    sourceOwner: PlaylistOwner?,
    ownsBrowse: () -> Boolean,
) {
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
}

private data class PlaylistProjection(
    val visible: List<Innertube.SongItem>,
    val filtered: List<Innertube.SongItem>?,
    val rows: List<PlaylistDisplayRow>,
    val shuffle: CollectionSmartShuffle,
)

@UnstableApi
@Composable
private fun rememberPlaylistProjection(
    browseId: String,
    playlistSongIds: List<String>,
    playlistSongs: List<Innertube.SongItem>,
    parentalControlEnabled: Boolean,
    filter: String,
    enabled: Boolean,
    itemSelector: ItemSelector<Song>,
): PlaylistProjection {
    val recommendationSource = remember(playlistSongs) { playlistSongs.map(Innertube.SongItem::asSong) }
    val collectionShuffle = rememberCollectionSmartShuffle(
        browseId, recommendationSource,
        enabled = enabled,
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
    return PlaylistProjection(visiblePlaylistSongs, filteredPageSongs, trackRows, smartShuffle)
}

private fun parentallyAllowedTracks(page: PlaylistPage?, parentalControl: Boolean) =
        page?.songs.orEmpty()
            .fastFilter { !parentalControl || !it.explicit && it.key !in page?.songsRatingUnknownIds.orEmpty() }

@Composable
private fun rememberPlaylistOverflow(
    playNext: Button,
    favorites: Button,
    itemSelector: ItemSelector<Song>,
    filteredPageSongs: List<Innertube.SongItem>?,
    playlist: () -> Playlist?,
    menuState: MenuState,
    toolbarLoading: Boolean,
): Map<ToolbarControl, Button?> {
    val renamePlaylist = RenamePlaylistDialog { playlist() }
    val renameAuthor = RenamePlaylistAuthorDialog { playlist() }
    val changePlaylistId = ChangePlaylistBrowseIdDialog(menuState) { playlist() }
    renamePlaylist.RenderAboveMenu(menuState)
    renameAuthor.RenderAboveMenu(menuState)
    changePlaylistId.RenderAboveMenu(menuState)
    return mapOf(
        ToolbarControl.PLAY_NEXT to playNext,
        ToolbarControl.FAVORITES to favorites,
        ToolbarControl.SELECT to itemSelector.selectionButton { filteredPageSongs.orEmpty().isNotEmpty() },
        ToolbarControl.CHANGE_TITLE to renamePlaylist.takeIf { playlist() != null },
        ToolbarControl.CHANGE_ARTISTS to renameAuthor.takeIf { playlist() != null },
        ToolbarControl.CHANGE_PLAYLIST_BROWSE_ID to changePlaylistId.takeIf { playlist() != null },
    ).mapValues { (action, button) ->
        if (toolbarLoading && button != null) collectionToolbarAction(action, enabled = false) else button
    }
}

@UnstableApi
@Composable
private fun playlistToolbarButtons(
    overflowActions: Map<ToolbarControl, Button?>,
    search: Search,
    batchDownloads: PlaylistBatchDownloads,
    toolbarLoading: Boolean,
    actionSongs: List<Innertube.SongItem>,
    dislikedSongs: List<String>,
    downloadsMapState: Map<String, Download>,
    playableSelection: () -> List<Innertube.SongItem>,
    selectedSongs: () -> List<Innertube.SongItem>,
    ownsBrowse: () -> Boolean,
    canQueueSelection: Boolean,
    canUseRadio: Boolean,
    radioActive: Boolean,
    offlineMode: Boolean,
    binder: PlayerServiceModern.Binder?,
    addAction: MenuIcon,
    smartShuffle: CollectionSmartShuffle,
    playback: OnlinePlaylistPlayback,
): List<Button> {
    val toolbarSurface = ToolbarSurface.ONLINE_PLAYLIST
    val toolbarOrder = toolbarSurface.visibleActions()
    val directToolbarActions = mapOf(
        ToolbarControl.SEARCH to if (toolbarLoading) collectionToolbarAction(ToolbarControl.SEARCH, enabled = false)
            else search,
        ToolbarControl.DOWNLOAD to batchDownloads.downloadAction(
            toolbarLoading, actionSongs, dislikedSongs, downloadsMapState, playableSelection, ownsBrowse,
        ),
        ToolbarControl.DELETE_DOWNLOADS to batchDownloads.deleteAction(
            toolbarLoading, actionSongs, downloadsMapState, selectedSongs, ownsBrowse,
        ),
        ToolbarControl.ENQUEUE to collectionToolbarAction(
            ToolbarControl.ENQUEUE,
            enabled = !toolbarLoading && canQueueSelection,
            label = R.string.player_action_enqueue_songs,
            dismissMenu = false,
        ) { playback.queueSelection(playNext = false) },
        ToolbarControl.SHUFFLE to collectionToolbarAction(
            ToolbarControl.SHUFFLE,
            enabled = !toolbarLoading && canQueueSelection,
            icon = shuffleButtonIcon(),
            dismissMenu = false,
            onClick = playback::shuffleSelection,
        ),
        ToolbarControl.RADIO to collectionToolbarAction(
            ToolbarControl.RADIO,
            enabled = canUseRadio && (radioActive || (!toolbarLoading && !offlineMode)),
            icon = radioButtonIcon(),
            label = binder?.radioActionTextRes ?: R.string.radio_action_start,
            selected = radioActive,
            dismissMenu = false,
        ) {
            playback.toggleRadio()
        },
        ToolbarControl.ADD_TO_PLAYLIST to addAction,
    )
    return toolbarOrder.mapNotNull {
        if (it == ToolbarControl.SMART_SHUFFLE) smartShuffle.action else directToolbarActions[it] ?: overflowActions[it]
    }
}
