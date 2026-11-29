package app.n_zik.android.ui.screens.playlist

import app.n_zik.android.components.glass.GlassArtworkBackdrop
import app.n_zik.android.components.ui.screens.CollectionPageStatus
import app.n_zik.android.components.navigation.rememberPageChromeContentPadding
import androidx.compose.ui.draw.clip

import app.n_zik.android.components.dialog.common.AboveMenuDialogPresence
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.RenderAboveMenu
import app.n_zik.android.listentogether.rememberListenTogetherGuestLock
import app.n_zik.android.uiRoundnessShape


import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import app.n_zik.android.components.glass.GlassDescriptionExpansion
import app.n_zik.android.components.glass.GlassDescriptionTranslate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastDistinctBy
import androidx.compose.ui.util.fastFilter
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.components.menu.isCurrentMenu
import app.n_zik.android.components.menu.menuAllowsTrack
import app.n_zik.android.components.tab.shuffleMenuQueueApplied
import app.n_zik.android.R
import app.n_zik.android.components.menu.playlist.withSourcePlaylistOwner
import app.n_zik.android.components.playlist.launchLoadedPlaylistImport
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.resize
import app.n_zik.android.compose.persist.persist
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.PlaylistPage
import app.n_zik.android.components.ui.UiButton
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.services.ProfileDownloadCommands
import app.n_zik.android.components.dialog.tab.requestBatchDownloadRemoval
import app.n_zik.android.download.utils.canStartManualDownload
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.isPlaylistBookmarked
import app.n_zik.android.components.playlist.PlaylistBookmarkRequest
import app.n_zik.android.components.playlist.rememberOnlinePlaylistBookmark
import app.n_zik.android.components.playlist.toggleOnlinePlaylistBookmark
import app.n_zik.android.LocalPlayerServiceBinder

import app.n_zik.android.colorPalette
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.models.Playlist
import app.n_zik.android.core.rewind.RewindPlaylists.portablePlaylistName
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.typography
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.ui.components.SwipeablePlaylistItem
import app.n_zik.android.ui.components.themed.AutoResizeText
import app.n_zik.android.components.dialog.common.ConfirmationDialog
import app.n_zik.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.ui.components.themed.FontSizeRange
import app.n_zik.android.ui.components.themed.HeaderIconButton
import app.n_zik.android.components.ui.screens.CollectionArtworkShareButton
import app.n_zik.android.components.ui.screens.CollectionArtworkTopAction
import app.n_zik.android.components.ui.CollectionButtonToolbar
import app.n_zik.android.components.ui.collectionToolbarAction
import app.n_zik.android.components.settings.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.components.settings.ui.ToolbarSurface
import app.n_zik.android.components.settings.ui.visibleActions
import app.n_zik.android.components.ui.CollectionFavoritesKind
import app.n_zik.android.components.ui.CollectionSmartShuffle
import app.n_zik.android.components.ui.CollectionSmartShuffleCount
import app.n_zik.android.components.ui.CollectionRecommendationSong
import app.n_zik.android.components.ui.CollectionTrackRow
import app.n_zik.android.components.ui.collectionTrackRows
import app.n_zik.android.components.ui.rememberCollectionSmartShuffle
import app.n_zik.android.components.ui.rememberCollectionFavoritesButton
import app.n_zik.android.ui.components.themed.PlayNext
import app.n_zik.android.utils.player.addNextOffMain
import app.n_zik.android.utils.player.queueMediaItemsOffMain
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.components.tab.toggleCollectionRadio
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.components.dialog.playlist.ChangePlaylistBrowseIdDialog
import app.n_zik.android.components.dialog.playlist.ImportPlaylistDialog
import app.n_zik.android.components.menu.playlist.CollectionImportStatus
import app.n_zik.android.components.menu.playlist.rememberCollectionAddAction
import app.n_zik.android.components.dialog.playlist.RenamePlaylistAuthorDialog
import app.n_zik.android.components.dialog.playlist.RenamePlaylistDialog
import app.n_zik.android.components.ui.screens.LayoutWithAdaptiveThumbnail
import app.n_zik.android.ui.components.themed.PlaylistsMenu
import app.n_zik.android.ui.components.themed.adaptiveThumbnailContent
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.enums.DislikeMode
import app.n_zik.android.utils.excludeDislikedSongsKey
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.ui.components.ArtworkShimmerPlaceholder
import app.n_zik.android.ui.components.themed.ItemTextPlaceholder
import app.n_zik.android.ui.components.themed.MeasuredMetadataPlaceholder
import app.n_zik.android.ui.components.forceLoadingShimmerPreview

import app.n_zik.android.ui.items.FullSongListPlaceholderCount
import app.n_zik.android.ui.items.SongItemPlaceholder
import app.n_zik.android.ui.items.SongItemPlaceholders
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.favoritesIcon
import app.n_zik.android.utils.align
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.color
import app.n_zik.android.utils.disableScrollingTextKey
import app.n_zik.android.utils.durationTextToMillis
import app.n_zik.android.utils.fadingEdge
import app.n_zik.android.utils.forcePlayAtIndex
import app.n_zik.android.utils.formatAsTime
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.utils.isLandscape
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.enums.Languages
import app.n_zik.android.utils.otherLanguageAppPlaylistKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.components.dialog.media.prepareSongDownload
import app.n_zik.android.utils.startPlaylistRowDownload
import app.n_zik.android.utils.medium
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.secondary
import app.n_zik.android.utils.semiBold
import app.n_zik.android.utils.showFloatingIconKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.ExternalUris
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import app.n_zik.android.components.SongItem
import app.n_zik.android.components.radioButtonIcon
import app.n_zik.android.components.shuffleButtonIcon
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.core.database.LikeStateManager
import app.n_zik.android.core.database.collectionFavoriteSongId
import app.n_zik.android.core.database.PlaylistStateManager
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.components.dialog.common.ValueSelectorDialog
import app.n_zik.android.components.playlist.rememberPlaylistDownloadStates
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.enums.PlaylistSwipeAction
import app.n_zik.android.utils.playlistSwipeLeftActionKey
import app.n_zik.android.utils.playlistSwipeRightActionKey
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.offline.Download
import timber.log.Timber
import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.components.tab.Search
import app.n_zik.android.components.rememberSongRowMetadata

import app.n_zik.android.components.search.SearchEmptyFeedback
import app.n_zik.android.components.search.SearchNoResults
import app.n_zik.android.components.search.matchesCollectionSearch
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import app.n_zik.android.utils.contentTranslationChoices
import app.n_zik.android.utils.contentTranslationLanguage
import app.n_zik.android.utils.contentTranslationTarget
import java.util.Locale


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
) {
    // Context
    val preview = app.n_zik.android.components.settings.appearance.preview.LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val currentBinder by rememberUpdatedState(binder)
    val rowActionScope = rememberCoroutineScope()
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    var bookmarkPending by remember(browseId) { mutableStateOf(false) }
    val hapticFeedback = LocalHapticFeedback.current
    val lazyListState = rememberLazyListState()
    val forceSongPlaceholders = forceLoadingShimmerPreview()

    // Listen Together guest lock (spec-listen-together-guest-lock-hardening): the
    // playlist radio control is a host-owned stateful control.

    // Grayed out and non-interactive for a guest.
    val ltGuestLocked = rememberListenTogetherGuestLock()

    // Settings
    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    fun ownsBrowse(): Boolean = browseScope != null &&
        Innertube.browseSessionGeneration.value == browseScope.generation &&
        ProfileWorkOwner.isBound(context, browseScope.profile)

    val isMix = isYouTubeMix(browseId)
    var cachedBrowse by persist<PlaylistBrowseCache>("playlist/$browseId/scopedPage")
    val currentBrowse = cachedBrowse?.forScope(browseScope)
    val playlistPage = currentBrowse?.page
    val playlistSongs = remember(playlistPage, parentalControlEnabled) {
        playlistPage?.songs.orEmpty()
            .fastFilter { !parentalControlEnabled || !it.explicit }
            .fastDistinctBy(Innertube.SongItem::key)
    }
    var initialPlaylistDetails by remember(browseId) { mutableStateOf<PlaylistPage?>(null) }
    var loadedSongsCount by remember(browseId) { mutableIntStateOf(0) }
    var initialLoadFailed by remember(browseId) { mutableStateOf(false) }
    var continuationLoading by remember(browseId) { mutableStateOf(false) }
    var continuationStop by remember(browseId) { mutableStateOf<PlaylistContinuationStop?>(null) }
    var retryLoad by remember(browseId) { mutableIntStateOf(0) }

    LaunchedEffect(browseId, browseScope, retryLoad) {
        if (preview != null) {
            val demo = app.n_zik.android.components.settings.appearance.preview.themePreviewOnlinePlaylist()
            cachedBrowse = PlaylistBrowseCache(null, demo)
            loadedSongsCount = demo.songs.size
            return@LaunchedEffect
        }
        val scope = browseScope ?: return@LaunchedEffect
        val cachedPage = playlistPage
        if (cachedPage != null && cachedPage.songsContinuation == null) return@LaunchedEffect

        initialLoadFailed = false
        try {
            val firstPage = cachedPage ?: withCurrentPlaylistBrowse(::ownsBrowse) {
                loadPlaylistFirstPage(browseId, allowGuestMixFallback = isMix)
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                Timber.tag("PlaylistSongList").w(error, "Unable to load playlist tracks")
                initialLoadFailed = true
                return@LaunchedEffect
            }

            if (!ownsBrowse()) return@LaunchedEffect
            initialPlaylistDetails = firstPage
            val loadedKeys = mutableSetOf<String>()
            val showProgress: (List<Innertube.SongItem>) -> Unit = { songs ->
                songs.forEach { song ->
                    if (!parentalControlEnabled || !song.explicit) loadedKeys.add(song.key)
                }
                loadedSongsCount = loadedKeys.size
            }
            showProgress(firstPage.songs)
            continuationLoading = firstPage.songsContinuation != null
            continuationStop = null
            val completedTokens = currentBrowse?.completedMixTokens.orEmpty().toMutableSet()
            if (isMix) cachedBrowse = PlaylistBrowseCache(scope, firstPage, completedTokens.toSet())
            val page = loadPlaylistContinuations(
                firstPage,
                maxPages = if (isMix) MIX_CONTINUATION_BATCH_SIZE else PLAYLIST_CONTINUATION_LIMIT,
                completedTokens = completedTokens,
                onIncomplete = { continuationStop = it },
                onSongsLoaded = showProgress,
                requestAllowed = ::ownsBrowse,
            )
            if (ownsBrowse()) {
                cachedBrowse = PlaylistBrowseCache(scope, page, if (isMix) completedTokens.toSet() else emptySet())
            }
        } finally {
            continuationLoading = false
        }
    }

    val search = key(browseId) { Search.detail() }
    val filter = search.filterQuery
    var pendingDownloadSongs by remember(browseId) { mutableStateOf<List<Innertube.SongItem>?>(null) }
    var pendingDeleteDownloads by remember(browseId) { mutableStateOf<List<Innertube.SongItem>?>(null) }

    val sectionTextModifier = Modifier
        .padding(horizontal = 16.dp)
        .padding(top = 24.dp, bottom = 8.dp)

    var translateEnabled by remember {
        mutableStateOf(false)
    }
    var showTranslateLanguageDialog by remember { mutableStateOf(false) }

    val translator = Translator(NetworkClientFactory.getTranslatorClient())
    var otherLanguageApp by rememberPreference(otherLanguageAppPlaylistKey, Languages.System)
    val appLang = Locale.getDefault()
    val activeTranslateLang = remember(otherLanguageApp, appLang) {
        if (otherLanguageApp != Languages.System) otherLanguageApp
        else contentTranslationLanguage(appLang)
    }
    val languageDestination = activeTranslateLang.contentTranslationTarget

    val localPlaylist by rememberOnlinePlaylistBookmark(context, browseId)

    // Derived from playlistSongs (parental-control filtered + deduplicated), not the raw page songs
    val playlistSongIds = remember(playlistSongs) { playlistSongs.map(Innertube.SongItem::key) }
    val (downloadsMapState, downloadStatesMap) = rememberPlaylistDownloadStates(playlistSongIds)



    val excludedDislikedMode by rememberPreference(excludeDislikedSongsKey, DislikeMode.Enabled)
    val storedDislikedSongs by remember {
        Database.songTable
                .allDisliked()
                .map { list ->
                    list.map( Song::id )
                }
                .distinctUntilChanged()
    }.collectAsStateWithLifecycle(emptyList(), context = NzikDispatchers.DATA)

    val dislikedSongs = if (excludedDislikedMode.isEnabled) storedDislikedSongs else emptyList()
    val isInitialLoading = playlistPage == null && playlistSongs.isEmpty() && !initialLoadFailed
    val showSongPlaceholders = forceSongPlaceholders || isInitialLoading
    val headerPlaylist = (playlistPage ?: initialPlaylistDetails)?.playlist
    val sourceOwner = headerPlaylist?.channel
    val storedPlaylist = localPlaylist
    LaunchedEffect(
        storedPlaylist?.id,
        storedPlaylist?.browseId,
        storedPlaylist?.authorBrowseId,
        storedPlaylist?.authorName,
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
        url = playlistPage?.playlist?.thumbnail?.url,
        isYoutubePlaylist = true
    )

    val likeStatesMap by remember(playlistSongIds) {
        LikeStateManager.getLikeStates(playlistSongIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val itemSelector = key(browseId) { ItemSelector<Song>() }
    val recommendationSource = remember(playlistSongs) { playlistSongs.map(Innertube.SongItem::asSong) }
    val collectionShuffle = rememberCollectionSmartShuffle(
        browseId,
        recommendationSource,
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
    fun selectedSongs() = itemSelector.actionTargets(filteredPageSongs.orEmpty(), Song::id,
        { collectionFavoriteSongId(it.key) })
    fun playableSelection() = selectedSongs().filter { it.key !in dislikedSongs }
    fun queueRow(song: Innertube.SongItem, playNext: Boolean) {
        if (!ownsBrowse() || song.key in dislikedSongs) return
        rowActionScope.launch {
            queueMediaItemsOffMain(listOf(song.asMediaItem), context, playNext, feedback = false) {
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
            val tracks = songs.map(Innertube.SongItem::asMediaItem)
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
        val items = playableSelection().map(Innertube.SongItem::asMediaItem).ifEmpty { return@PlayNext }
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
        mediaItems = favoriteMediaItems,
        kind = CollectionFavoritesKind.Playlist,
        enabled = playlistPage != null && !forceSongPlaceholders && preview == null &&
            (itemSelector.isActive || (isMix && !continuationLoading) || playlistPage?.songsContinuation == null),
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

    // Once pagination settles, the picker can add the tracks already available; full import still requires every page.
    val canAddLoadedSongs = playlistPage != null && !continuationLoading && !forceSongPlaceholders
    val addToPlaylist = PlaylistsMenu.deferred(
        navController = navController,
        captureMediaItems = {
            val items = if (ownsBrowse() && (itemSelector.isActive || canAddLoadedSongs)) {
                selectedSongs().map(Innertube.SongItem::asMediaItem)
            } else emptyList()
            if (items.isEmpty()) null else suspend { items.takeIf { ownsBrowse() } }
        },
        onFailure = { error, _ -> Timber.tag("PlaylistSongList").e(error, "Could not add items to playlist") },
        itemSelector = itemSelector,
        partialSource = !itemSelector.isActive && playlistPage?.songsContinuation != null,
    )
    var scopedPickerEntry by remember { mutableStateOf<MenuState.Entry?>(null) }
    DisposableEffect(menuState, browseScope) {
        onDispose {
            if (!ownsBrowse() && scopedPickerEntry?.let(menuState::containsEntry) == true) menuState.hide()
        }
    }
    val offlineMode by OfflineMode.rememberEnabled()
    val completeImportTracks = playlistPage?.completeImportTracks()
    val canImportCollection = browseId.isNotBlank() && preview == null && !forceSongPlaceholders
    val importStatus = when {
        !canImportCollection -> CollectionImportStatus.Unavailable
        completeImportTracks?.isEmpty() == true -> CollectionImportStatus.Empty
        completeImportTracks != null -> CollectionImportStatus.Ready
        !offlineMode && (isInitialLoading || continuationLoading) -> CollectionImportStatus.Loading
        else -> CollectionImportStatus.Unavailable
    }
    val importPlaylistDialog = key(browseId) {
        ImportPlaylistDialog(
            initialValue = headerPlaylist?.title.orEmpty(),
            unavailableMessage = importStatus.unavailableMessage,
        ) { text ->
            val playlist = Playlist(name = text, browseId = browseId).withSourcePlaylistOwner(sourceOwner)
            launchLoadedPlaylistImport(context, playlist, completeImportTracks?.map(Innertube.SongItem::asSong), ::ownsBrowse)
        }
    }
    importPlaylistDialog.RenderAboveMenu(menuState)
    val addAction = rememberCollectionAddAction(
        sourceId = browseId,
        menuState = menuState,
        canImportCollection = importStatus.canOpenImport && !itemSelector.isActive,
        hasTracks = actionSongs.isNotEmpty() && (itemSelector.isActive || canAddLoadedSongs),
        importDialogOpen = importPlaylistDialog.isActive,
        openImport = importPlaylistDialog::open,
        openPicker = { onReturn ->
            if (ownsBrowse()) {
                val menuKey = menuState.transitionKey
                addToPlaylist.openPicker(onReturn?.let { returnToSource -> { if (ownsBrowse()) returnToSource() } })
                if (menuState.transitionKey != menuKey) scopedPickerEntry = menuState.presentationState.second
            }
        },
    )
    val toolbarSurface = ToolbarSurface.ONLINE_PLAYLIST
    val toolbarOrder = toolbarSurface.visibleActions()
    val toolbarLoading = isInitialLoading || forceSongPlaceholders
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
        ToolbarControl.DOWNLOAD to collectionToolbarAction(
            ToolbarControl.DOWNLOAD,
            enabled = !toolbarLoading && !offlineMode && actionSongs.any {
                it.key !in dislikedSongs && canStartManualDownload(downloadsMapState[it.key]?.state)
            },
            dismissMenu = false,
        ) {
            val requests = MyDownloadHelper.downloads.value
            val targets = playableSelection().filter { canStartManualDownload(requests[it.key]?.state) }
            if (targets.isEmpty()) Toaster.i(R.string.downloads_empty_message) else pendingDownloadSongs = targets
        },
        ToolbarControl.DELETE_DOWNLOADS to collectionToolbarAction(
            ToolbarControl.DELETE_DOWNLOADS,
            enabled = !toolbarLoading && actionSongs.removablePlaylistDownloads(downloadsMapState.keys).any(),
            dismissMenu = false,
        ) {
            val downloadRequests = MyDownloadHelper.downloads.value
            val targets = selectedSongs().removablePlaylistDownloads(downloadRequests.keys).toList()
            if (targets.isEmpty()) Toaster.i(R.string.downloads_nothing_to_delete)
            else pendingDeleteDownloads = targets
        },
        ToolbarControl.ENQUEUE to collectionToolbarAction(
            ToolbarControl.ENQUEUE,
            enabled = !toolbarLoading && hasNonDislikedSongs && !ltGuestLocked && binder != null,
            label = R.string.player_action_enqueue_songs,
            dismissMenu = false,
        ) {
            if (ownsBrowse()) {
                val items = playableSelection().map(Innertube.SongItem::asMediaItem)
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
                currentBinder.toggleCollectionRadio { playableSelection().map(Innertube.SongItem::asMediaItem) }
            if (applied && menuState.isDisplayed) menuState.hide()
        },
        ToolbarControl.ADD_TO_PLAYLIST to addAction,
    )
    val toolbarButtons = toolbarOrder.mapNotNull {
        if (it == ToolbarControl.SMART_SHUFFLE) smartShuffle.action
        else directToolbarActions[it] ?: overflowActions[it]
    }

    AboveMenuDialogPresence(menuState, target = pendingDownloadSongs) { capturedSongs ->
        ConfirmationDialog(
            title = stringResource(R.string.downloads_action_download_all),
            confirmText = stringResource(R.string.downloads_title),
            text = stringResource(R.string.downloads_download_all_count_confirmation, capturedSongs.size),
            onDismiss = { pendingDownloadSongs = null },
            dismissOnConfirm = false,
            onConfirm = {
                if (!ownsBrowse() || pendingDownloadSongs !== capturedSongs) return@ConfirmationDialog
                if (!isNetworkConnected(context)) {
                    Toaster.noInternet()
                    return@ConfirmationDialog
                }
                val requests = MyDownloadHelper.downloads.value
                val songs = capturedSongs.filter { canStartManualDownload(requests[it.key]?.state) }
                pendingDownloadSongs = null
                if (songs.isEmpty()) {
                    Toaster.i(R.string.downloads_empty_message)
                    return@ConfirmationDialog
                }
                NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                    processPlaylistBatch(
                        songs = songs,
                        binder = binder,
                        context = context,
                        downloadState = false,
                        requestAllowed = ::ownsBrowse,
                    )
                }
            }
        )
    }

    AboveMenuDialogPresence(menuState, target = pendingDeleteDownloads) { songs ->
        ConfirmationDialog(
            title = stringResource(R.string.downloads_delete_dialog_title),
            confirmText = stringResource(R.string.common_action_delete),
            text = stringResource(
                R.string.downloads_delete_all_count_confirmation,
                songs.size,
            ),
            onDismiss = { pendingDeleteDownloads = null },
            onConfirm = {
                pendingDeleteDownloads = null
                if (songs.isNotEmpty())
                    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                        processPlaylistBatch(
                            songs = songs,
                            binder = binder,
                            context = context,
                            downloadState = true,
                            requestAllowed = ::ownsBrowse,
                        )
                    }
            }
        )
    }

    val playlistStatesMap by remember(playlistSongIds) {
        PlaylistStateManager.getPlaylistStates(playlistSongIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    LayoutWithAdaptiveThumbnail(
        thumbnailContent = thumbnailContent,
        thumbnailContentPadding = rememberPageChromeContentPadding(),
    ) {
        Box(
            modifier = Modifier
                .background(colorPalette().background0)
                //.fillMaxSize()
                .fillMaxHeight()
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            if (playlistPage == null && playlistSongs.isEmpty() && initialLoadFailed) {
                CollectionPageStatus {
                    val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(context)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BasicText(
                            text = stringResource(if (offlineMode || !isOnline) R.string.common_load_failed_no_connection else R.string.common_load_failed),
                            style = typography().s.copy(color = colorPalette().textSecondary),
                        )
                        if (!offlineMode) UiButton(onClick = { retryLoad++ }) { Text(stringResource(R.string.common_action_retry)) }
                    }
                }
            } else {
                // Hoisted swipe action preferences
                val playlistSwipeLeftAction by rememberPreference(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite)
                val playlistSwipeRightAction by rememberPreference(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext)

                CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
                LazyColumn(
                    state = lazyListState,
                    contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
                    modifier = Modifier.background( colorPalette().background0 )
                                       .fillMaxSize()
                ) {
                    item(
                        key = "header"
                    ) {
                    val modifierArt = Modifier.fillMaxWidth()

                    GlassArtworkBackdrop(hasArtwork = !isLandscape && playlistPage != null && !forceSongPlaceholders) { artworkBackdrop ->
                    Box(
                        modifier = modifierArt
                    ) {
                        if (headerPlaylist != null || isInitialLoading) {
                            if (!isLandscape && showSongPlaceholders) {
                                ArtworkShimmerPlaceholder()
                            } else if (!isLandscape)
                                Box {
                                    ImageCacheFactory.AsyncImage(
                                        shape = null,
                                        thumbnailUrl = playlistPage?.playlist?.thumbnail?.url?.resize(
                                            1000,
                                            1000
                                        ),
                                        contentDescription = stringResource(R.string.accessibility_loading),
                                        modifier = Modifier.then(artworkBackdrop)
                                            .fillMaxWidth()
                                            .align(Alignment.Center)
                                            .fadingEdge(
                                                top = WindowInsets.systemBars
                                                    .asPaddingValues()
                                                    .calculateTopPadding() + Dimensions.fadeSpacingTop,
                                                bottom = Dimensions.fadeSpacingBottom
                                            )
                                    )
                                }
                                Image(
                                    painter = when {
                                        browseId?.startsWith("SPOTIFY_IMPORT") == true -> painterResource(R.drawable.spotify)
                                        browseId?.startsWith("RIPLAY_IMPORT") == true -> painterResource(R.drawable.riplay)
                                        browseId.isNullOrEmpty() -> painterResource(R.drawable.musical_notes)
                                        else -> painterResource(R.drawable.ytmusic)
                                    },
                                    contentDescription = null,
                                    colorFilter = when {
                                        browseId?.startsWith("SPOTIFY_IMPORT") == true || browseId?.startsWith("RIPLAY_IMPORT") == true -> null
                                        else -> ColorFilter.tint(Color.Red.copy(0.75f).compositeOver(Color.White))
                                    },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .offset(5.dp, 5.dp)
                                )

                            val headerTitle = localPlaylist?.cleanName() ?: headerPlaylist?.title
                            if (showSongPlaceholders && headerTitle.isNullOrBlank()) {
                                ItemTextPlaceholder(
                                    text = null,
                                    style = typography().l.semiBold.copy(fontSize = 38.sp),
                                    modifier = Modifier.align(Alignment.BottomCenter)
                                        .padding(horizontal = 30.dp)
                                        .padding(bottom = 20.dp),
                                )
                            } else AutoResizeText(
                                text = headerTitle.orEmpty(),
                                style = typography().l.semiBold,
                                fontSizeRange = FontSizeRange(32.sp, 38.sp),
                                fontWeight = typography().l.semiBold.fontWeight,
                                fontFamily = typography().l.semiBold.fontFamily,
                                color = typography().l.semiBold.color,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                shimmer = showSongPlaceholders,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 30.dp)
                                    .padding(bottom = 20.dp)
                            )

                            val playlistSummary = if (isInitialLoading) {
                                if (loadedSongsCount > 0) {
                                    pluralStringResource(R.plurals.album_loading_song_count, loadedSongsCount, loadedSongsCount)
                                } else stringResource(R.string.common_loading_message)
                            } else {
                                val songCount = trackRows.size
                                pluralStringResource(
                                    R.plurals.library_song_count_with_duration,
                                    songCount,
                                    songCount,
                                    formatAsTime(visibleDuration),
                                )
                            }
                            if (!isInitialLoading && showSongPlaceholders) {
                                ItemTextPlaceholder(
                                    text = playlistSummary,
                                    style = typography().xs.medium,
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                    width = 0.32f,
                                )
                            } else Row(
                                modifier = Modifier.align(Alignment.BottomCenter),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BasicText(
                                    text = playlistSummary,
                                    style = if (isInitialLoading) typography().xs.medium.copy(color = colorPalette().textSecondary)
                                        else typography().xs.medium,
                                    maxLines = 1,
                                )
                                CollectionSmartShuffleCount(smartShuffle.active, smartShuffle.loading, visibleRecommendationCount, startPadding = 10.dp)
                            }


                            CollectionArtworkTopAction {
                                CollectionArtworkShareButton(
                                    ExternalUris.youtubeMusicPlaylist(browseId.removePrefix(MODIFIED_PREFIX).removePrefix("VL")),
                                )
                            }

                        }
                    }
                    }

                }

                item(
                    key = "actions",
                    contentType = 0
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(top = 10.dp)
                            .fillMaxWidth()
                    ) {

                        if (playlistPage != null) {
                            val bookmarkAction: @Composable () -> Unit = {
                                val isBookmarked = isPlaylistBookmarked(localPlaylist)
                                val bookmarkEnabled = !forceSongPlaceholders && !bookmarkPending
                                val bookmarkLabel = if (isBookmarked) R.string.library_action_remove_bookmark
                                    else R.string.library_action_bookmark
                                HeaderIconButton(
                                    icon = if (isBookmarked) R.drawable.bookmark else R.drawable.bookmark_outline,
                                    color = when {
                                        !bookmarkEnabled -> colorPalette().textDisabled
                                        isBookmarked -> colorPalette().favoritesIcon
                                        else -> colorPalette().text
                                    },
                                    contentDescription = stringResource(bookmarkLabel),
                                    enabled = bookmarkEnabled,
                                    modifier = Modifier.padding(horizontal = 5.dp).clip(uiRoundnessShape()),
                                    onClick = {
                                        if (!bookmarkEnabled || !ownsBrowse()) return@HeaderIconButton
                                        val request = PlaylistBookmarkRequest.capture(context) ?: return@HeaderIconButton
                                        val loadedPage = playlistPage ?: return@HeaderIconButton
                                        val draft = Playlist(
                                            name = request.app.portablePlaylistName(loadedPage.playlist.title.orEmpty()),
                                            browseId = browseId,
                                        ).withSourcePlaylistOwner(headerPlaylist?.channel)
                                        val completeTracks = completeImportTracks?.map(Innertube.SongItem::asMediaItem)
                                        val completeVisibleTracks = visiblePlaylistSongs.takeIf { completeTracks != null }
                                            ?.map(Innertube.SongItem::asMediaItem)
                                        bookmarkPending = true
                                        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                                            try {
                                                if (!ownsBrowse()) return@launch
                                                val result = toggleOnlinePlaylistBookmark(request, draft, isBookmarked, completeTracks)
                                                    ?: return@launch
                                                val saved = result.playlist
                                                if (!request.isCurrent()) return@launch
                                                if (saved.isYoutubePlaylist) {
                                                    MyDownloadHelper.downloadBookmarkedPlaylist(
                                                        request.app, saved.browseId, saved, completeVisibleTracks,
                                                    )
                                                }
                                                if (request.isCurrent()) {
                                                    if (result.remoteSyncFailed) {
                                                        Toaster.w(R.string.library_collection_favorites_sync_failed)
                                                    } else {
                                                        Toaster.s(if (saved.isYoutubePlaylist) R.string.library_favorites_added
                                                            else R.string.library_favorites_removed)
                                                    }
                                                }
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (error: Exception) {
                                                Timber.tag("PlaylistBookmark").e(error, "Unable to update the online playlist bookmark")
                                                if (request.isCurrent()) Toaster.e(R.string.common_error_title)
                                            } finally {
                                                withContext(NzikDispatchers.UI) { bookmarkPending = false }
                                            }
                                        }
                                    },
                                    onLongClick = { Toaster.i(bookmarkLabel) }
                                )
                            }

                            CollectionButtonToolbar(
                                bookmark = bookmarkAction,
                                buttons = toolbarButtons,
                                enabled = !toolbarLoading,
                                availableWhileDisabled = addAction.takeIf { importStatus.canOpenImport },
                            )
                        } else if (isInitialLoading) {
                            CollectionButtonToolbar(
                                bookmark = {
                                    DisabledPlaylistAction(
                                        if (localPlaylist?.isYoutubePlaylist == true) R.drawable.bookmark
                                        else R.drawable.bookmark_outline,
                                    )
                                },
                                buttons = toolbarButtons,
                                enabled = false,
                                availableWhileDisabled = addAction.takeIf { importStatus.canOpenImport },
                            )
                        } else {
                            BasicText(
                                text = stringResource(R.string.playlist_operation_wait_message),
                                style = typography().xxs.medium,
                                maxLines = 1
                            )
                        }
                    }
                    Column { search.SearchBar(this, barPadding = PaddingValues(10.dp)) }
                }

                (playlistPage ?: initialPlaylistDetails)?.description?.let { description ->
                    if( description.isNotBlank() ) {
                        item(
                            key = "playlistInfo"
                        ) {
                            var isDescriptionExpanded by remember { mutableStateOf(false) }
                            val attributionsIndex = description.lastIndexOf("\n\nFrom Wikipedia")
                            val nonTranslatedText = if (attributionsIndex == -1) description
                            else description.substring(0, attributionsIndex)

                            val translationTarget = languageDestination.takeIf { translateEnabled == true }
                            var translatedText by remember(nonTranslatedText, translationTarget) {
                                mutableStateOf<String?>(null)
                            }
                            if (translationTarget != null && !showSongPlaceholders) {
                                LaunchedEffect(nonTranslatedText, translationTarget) {
                                    translatedText = withContext(NzikDispatchers.DATA) {
                                        try {
                                            translator.translate(
                                                nonTranslatedText,
                                                translationTarget,
                                                Language.AUTO
                                            ).translatedText.takeIf { it.isNotBlank() }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            Timber.tag("PlaylistSongList").e(e, "Failed to translate text")
                                            null
                                        }
                                    }
                                }
                            }

                            var showMoreButton by remember { mutableStateOf(false) }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .animateContentSize()
                                    .clip(uiRoundnessShape())
                                    .clickable(enabled = showMoreButton || isDescriptionExpanded) { isDescriptionExpanded = !isDescriptionExpanded }
                                    .padding(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.Top) {
                                    GlassDescriptionTranslate(
                                        color = if (translateEnabled == true) colorPalette().text else colorPalette().textDisabled,
                                        onClick = { translateEnabled = !translateEnabled },
                                        onLongClick = { showTranslateLanguageDialog = true },
                                    ) {
                                        IconButton(
                                            icon = R.drawable.translate,
                                            color = if (translateEnabled == true) colorPalette().text else colorPalette().textDisabled,
                                            enabled = true,
                                            contentDescription = stringResource(R.string.common_action_translate),
                                            onLongClickLabel = stringResource(R.string.library_action_choose_translation_language),
                                            modifier = Modifier.padding(all = 8.dp).size(18.dp).clip(uiRoundnessShape()),
                                            onClick = { translateEnabled = !translateEnabled },
                                            onLongClick = { showTranslateLanguageDialog = true }
                                        )
                                    }

                                    DialogPresence(visible = showTranslateLanguageDialog) {
                                        ValueSelectorDialog(
                                            title = stringResource(R.string.common_translation_title),
                                            selectedValue = otherLanguageApp,
                                            onValueSelected = {
                                                otherLanguageApp = it
                                                translateEnabled = it.translatorLanguage != Language.ENGLISH
                                                showTranslateLanguageDialog = false
                                            },
                                            valueText = { it.text },
                                            values = contentTranslationChoices,
                                            onDismiss = { showTranslateLanguageDialog = false }
                                        )
                                    }

                                    BasicText(
                                        text = "“",
                                        style = typography().xxl.semiBold,
                                        modifier = Modifier.offset(y = (-8).dp)
                                    )

                                    if (showSongPlaceholders) {
                                        MeasuredMetadataPlaceholder(
                                            text = translatedText ?: nonTranslatedText,
                                            style = typography().xs.secondary.align(TextAlign.Justify),
                                            maxLines = if (isDescriptionExpanded) Int.MAX_VALUE else 3,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 8.dp).weight(1f),
                                        )
                                    } else BasicText(
                                        text = translatedText ?: nonTranslatedText,
                                        style = typography().xs.secondary.align(TextAlign.Justify),
                                        maxLines = if (isDescriptionExpanded) Int.MAX_VALUE else 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp).weight(1f),
                                        onTextLayout = { textLayoutResult ->
                                            if (textLayoutResult.hasVisualOverflow) {
                                                showMoreButton = true
                                            } else if (!isDescriptionExpanded) {
                                                showMoreButton = false
                                            }
                                        }
                                    )

                                    BasicText(
                                        text = "”",
                                        style = typography().xxl.semiBold,
                                        modifier = Modifier.offset(y = 4.dp).align(Alignment.Bottom)
                                    )
                                }

                                if (showMoreButton || isDescriptionExpanded) {
                                    GlassDescriptionExpansion(
                                        label = stringResource(if (isDescriptionExpanded) R.string.common_action_show_less else R.string.common_action_show_more),
                                        onClick = { isDescriptionExpanded = !isDescriptionExpanded },
                                        modifier = Modifier.align(Alignment.CenterHorizontally),
                                    )
                                }

                                if (isDescriptionExpanded && attributionsIndex != -1) {
                                    BasicText(
                                        text = stringResource(R.string.metadata_wikipedia_attribution),
                                        style = typography().xxs
                                            .color(colorPalette().textDisabled)
                                            .align(TextAlign.Start),
                                        modifier = Modifier.padding(top = 8.dp, start = 8.dp)
                                    )
                                }
                            }
                    }
                }
                }

                if (showEmptyTracks && filter.isBlank()) {
                    item(key = "empty_playlist") {
                        SearchNoResults(
                            modifier = Modifier.padding(vertical = 16.dp),
                            text = stringResource(R.string.playlist_empty_no_songs),
                        )
                    }
                }
                if (showSongPlaceholders) {
                    val knownSongs = if (isInitialLoading) {
                        initialPlaylistDetails?.songs
                            ?.fastFilter { !parentalControlEnabled || !it.explicit }
                            ?.fastDistinctBy(Innertube.SongItem::key)
                            .applyFilter(filter)
                    } else filteredPageSongs
                    items(
                        count = if (isInitialLoading && knownSongs.isNullOrEmpty()) FullSongListPlaceholderCount
                            else knownSongs?.size ?: FullSongListPlaceholderCount,
                        key = { index -> knownSongs?.getOrNull(index)?.key ?: "playlist-song-loading-$index" },
                        contentType = { "song-placeholder" },
                    ) { index ->
                        val song = knownSongs?.getOrNull(index)?.asSong
                        SongItemPlaceholder(title = song?.cleanTitle(), artist = song?.cleanArtistsText())
                    }
                } else items(
                    items = trackRows,
                    key = { it.source.key(Innertube.SongItem::key) },
                    contentType = { "song" },
                ) { row ->
                    row.source.recommendation?.let { recommendation ->
                        CollectionRecommendationSong(
                            recommendation, smartShuffle, navController, itemSelector.isActive, Modifier.animateItem(),
                            displaySong = row.song,
                        ) { filteredPageSongs.orEmpty().filterNot { it.key in dislikedSongs }.map(Innertube.SongItem::asMediaItem) }
                        return@items
                    }
                    val ytSong = requireNotNull(row.source.original).value
                    val song = row.song
                    val canQueueRow = binder != null && !ltGuestLocked && ytSong.key !in dislikedSongs

                    SwipeablePlaylistItem(
                        mediaItem = ytSong.asMediaItem,
                        modifier = Modifier.animateItem(),
                        onPlayNext = { queueRow(ytSong, playNext = true) },
                        onDownload = {
                            if (ownsBrowse()) startPlaylistRowDownload(context, ytSong.asMediaItem, binder?.cache)
                        },
                        onEnqueue = { queueRow(ytSong, playNext = false) },
                        downloadStateParam = downloadsMapState[ytSong.key]?.state ?: Download.STATE_STOPPED,
                        downloadedStateMediaParam = downloadStatesMap[ytSong.key] ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED,
                        swipeLeftActionParam = playlistSwipeLeftAction.withQueueAvailability(canQueueRow),
                        swipeRightActionParam = playlistSwipeRightAction.withQueueAvailability(canQueueRow)
                    ) {
                        SongItem(
                            song = song,
                            observeStoredMetadata = false,
                            isLiked = likeStatesMap[ytSong.key],
                            inPlaylist = playlistStatesMap[ytSong.key],
                            sourceMediaItem = { ytSong.asMediaItem },
                            itemSelector = itemSelector,
                            navController = navController,

                            onClick = {
                                if (!ownsBrowse()) return@SongItem
                                if (itemSelector.isActive) {
                                    itemSelector.toggle(song, Song::id)
                                } else if (ytSong.key in dislikedSongs) {
                                    Toaster.e( R.string.playlist_error_action_on_disliked_song )
                                } else {
                                    filteredPageSongs.orEmpty()
                                        .playlistSongPlayback(ytSong.key, dislikedSongs)
                                        ?.let { (tracks, index) ->
                                            search.clearAndClose()
                                            binder?.stopRadio()
                                            val (playback, start) = smartShuffle.mixPlayback(tracks.map(Innertube.SongItem::asMediaItem), index)
                                            if (start >= 0) binder?.player?.forcePlayAtIndex(playback, start)
                                        }
                                }
                            }
                        )
                    }
                }

                if (!offlineMode && !forceSongPlaceholders && playlistPage?.songsContinuation != null &&
                    !(isMix && continuationStop == PlaylistContinuationStop.RepeatedToken)
                ) {
                    item("playlist-continuation") {
                        if (continuationLoading) {
                            SongItemPlaceholders(count = 1)
                        } else {
                            val canLoadMore = isMix && continuationStop != PlaylistContinuationStop.RequestFailed
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (!canLoadMore) {
                                    BasicText(stringResource(R.string.common_load_failed), style = typography().s.secondary)
                                }
                                UiButton(onClick = { if (!OfflineMode.enabled(context)) retryLoad++ }) {
                                    Text(stringResource(if (canLoadMore) R.string.common_action_show_more else R.string.common_action_retry))
                                }
                            }
                        }
                    }
                }
            }
                }

            val showFloatingIcon by rememberPreference(showFloatingIconKey, false)
            if( showFloatingIcon )
            FloatingActionsContainerWithScrollToTop(
                lazyListState = lazyListState,
                // Issue #866 (gh-866): app-wide shuffle confirmation flash.
                iconId = shuffleButtonIcon(),
                actionEnabled = !itemSelector.isActive || hasNonDislikedSongs,
                onClick = ::shuffleSelection
            )
            }
        }
    }
}

@Composable
private fun DisabledPlaylistAction(icon: Int) {
    HeaderIconButton(
        icon = icon,
        color = colorPalette().textDisabled,
        enabled = false,
        iconSize = if (icon == R.drawable.search_circle) 24.dp else 20.dp,
        modifier = Modifier.padding(horizontal = 5.dp),
        onClick = {},
    )
}

internal fun PlaylistPage?.shouldShowEmptyTracks(visibleRows: Int, loading: Boolean): Boolean =
    this != null && !loading && songsContinuation == null && continuation == null && visibleRows == 0

internal fun List<Innertube.SongItem>.removablePlaylistDownloads(requestIds: Set<String>): Sequence<Innertube.SongItem> =
    asSequence().filter { it.key in requestIds }.distinctBy { it.key }

internal data class PlaylistDisplayRow(val source: CollectionTrackRow<Innertube.SongItem>, val song: Song)

internal fun playlistDisplayRows(
    filteredSongs: List<Innertube.SongItem>,
    recommendations: List<Song>,
    query: String,
    storedSongs: Map<String, Song>,
): List<PlaylistDisplayRow> {
    fun displaySong(song: Song) = resolveSongDisplayMetadata(song, storedSongs[song.id])
    val matchingRecommendations = if (query.isBlank()) recommendations else recommendations.filter {
        displaySong(it).matchesCollectionSearch(query)
    }
    return collectionTrackRows(filteredSongs, matchingRecommendations).map { row ->
        val incoming = row.recommendation ?: requireNotNull(row.original).value.asSong
        PlaylistDisplayRow(row, displaySong(incoming))
    }
}

internal fun CollectionSmartShuffle.forPlaylistPlayback(
    rows: List<PlaylistDisplayRow>,
    query: String,
): CollectionSmartShuffle {
    if (query.isBlank()) return this
    val visibleIds = rows.mapNotNull { it.source.recommendation?.id }.toSet()
    return withRecommendations(recommendations.filter { it.id in visibleIds })
}

internal fun List<PlaylistDisplayRow>.visiblePlaylistDuration(): Long =
    sumOf { durationTextToMillis(it.song.durationText.orEmpty()) }

internal fun List<PlaylistDisplayRow>.visibleRecommendationCount(): Int =
    count { it.source.recommendation != null }

internal fun List<Innertube.SongItem>.parentallyAllowedPlaylistTracks(
    storedSongs: Map<String, Song>,
    parentalControlEnabled: Boolean,
): List<Innertube.SongItem> = if (!parentalControlEnabled) this else filter { item ->
    !item.explicit && menuAllowsTrack(resolveSongDisplayMetadata(item.asSong, storedSongs[item.key]).title, true)
}

/** Filters the full playlist so successive search queries do not narrow prior results. */
internal fun List<Innertube.SongItem>?.applyFilter(
    filter: String?,
    storedSongs: Map<String, Song> = emptyMap(),
): List<Innertube.SongItem>? {
    if (this == null || filter.isNullOrBlank()) return this
    return filter { songItem ->
        resolveSongDisplayMetadata(songItem.asSong, storedSongs[songItem.key]).matchesCollectionSearch(filter) ||
            songItem.album?.name.orEmpty().contains(filter, ignoreCase = true)
    }
}

internal fun PlaylistSwipeAction.withQueueAvailability(available: Boolean): PlaylistSwipeAction =
    if (!available && (this == PlaylistSwipeAction.PlayNext || this == PlaylistSwipeAction.Enqueue)) {
        PlaylistSwipeAction.NoAction
    } else this

internal fun List<Innertube.SongItem>.playlistSongPlayback(
    clickedKey: String,
    dislikedSongs: Collection<String>,
): Pair<List<Innertube.SongItem>, Int>? {
    val playableSongs = filter { it.key !in dislikedSongs }
    val index = playableSongs.indexOfFirst { it.key == clickedKey }
    return if (index >= 0) playableSongs to index else null
}

/**
 * Runs the download batch on the caller's dispatcher so all songs share one scope.
 *
 * @param downloadState `false` queues downloads and `true` removes them.
 */
@UnstableApi
internal suspend fun processPlaylistBatch(
    songs: List<Innertube.SongItem>?,
    binder: PlayerServiceModern.Binder?,
    context: Context,
    downloadState: Boolean,
    requestAllowed: () -> Boolean = { true },
) {
    if (songs.isNullOrEmpty()) return

    if (!requestAllowed()) return
    if (!downloadState && !isNetworkConnected(context)) return Toaster.noInternet()
    val owner = ProfileDownloadCommands.capture(context) ?: return Toaster.e(
        if (downloadState) R.string.downloads_removal_request_failed else R.string.common_error_title,
    )
    if (downloadState) {
        requestBatchDownloadRemoval(context, songs.map(Innertube.SongItem::asMediaItem), owner, requestAllowed = requestAllowed)
        return
    }
    val downloads = MyDownloadHelper.downloads.value
    val eligible = songs.filter { canStartManualDownload(downloads[it.key]?.state) }.distinctBy(Innertube.SongItem::key)
    if (eligible.isEmpty()) return
    val submitted = mutableSetOf<String>()
    MyDownloadHelper.startBatchDownload(eligible.size)
    try {
        Database.awaitWriteBatch(retries = 1) {
            for (songItem in eligible) {
                if (!requestAllowed()) break
                if (!isNetworkConnected(context)) {
                    Toaster.noInternet()
                    break
                }
                val mediaItem = songItem.asMediaItem
                val scheduled = MyDownloadHelper.addDownloadInBatch(context, mediaItem, owner) {
                    prepareSongDownload(mediaItem.mediaId, binder?.cache)
                }
                if (scheduled) submitted += songItem.key
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("PlaylistSongList").e(error, "Unable to submit playlist downloads")
        Toaster.e(R.string.downloads_failed)
    } finally {
        if (submitted.isEmpty()) MyDownloadHelper.resetBatch()
        else MyDownloadHelper.skipBatchCompleted(eligible.size - submitted.size)
    }
}








