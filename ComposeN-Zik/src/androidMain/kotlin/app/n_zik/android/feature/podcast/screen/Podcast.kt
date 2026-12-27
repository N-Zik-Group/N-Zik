package app.n_zik.android.feature.podcast.screen

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.design.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.feature.library.playlists.dialog.ImportPlaylistDialog
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.feature.library.playlists.menu.actions.CollectionImportStatus
import app.n_zik.android.feature.library.playlists.menu.actions.rememberCollectionAddAction
import app.n_zik.android.feature.library.playlists.menu.actions.withSourcePlaylistOwner
import app.n_zik.android.feature.library.songs.menu.SongItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.feature.library.playlists.components.launchLoadedPlaylistImport
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.settings.components.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.components.ui.visibleActions
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.playback.shuffleMenuQueueApplied
import app.n_zik.android.app.navigation.tabs.playback.toggleCollectionRadio
import app.n_zik.android.design.collection.CollectionFavoritesKind
import app.n_zik.android.design.collection.LayoutWithAdaptiveThumbnail
import app.n_zik.android.design.collection.collectionToolbarAction
import app.n_zik.android.design.collection.rememberCollectionFavoritesButton
import app.n_zik.android.design.icons.radioButtonIcon
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.state.collectionFavoriteSongId
import app.n_zik.android.data.database.mappings.findMusicBookmarkByBrowseId
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.app.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.core.media.asPodcastMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.playback.controls.addNextOffMain
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.launchMobileCollectionPlayback
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.playback.controls.queueMediaItemsOffMain
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showFloatingIconKey
import app.n_zik.android.data.downloads.startPlaylistRowDownload
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.innertube.Innertube


@UnstableApi
@Composable
internal fun rememberPodcastItems(
    browseId: String,
    title: String?,
    episodes: List<Innertube.Podcast.EpisodeItem>,
) = remember(browseId, title, episodes) {
    episodes.map { it.asPodcastMediaItem(browseId).withHistorySource("podcast", browseId, title) }
}

@ExperimentalTextApi
@SuppressLint("SuspiciousIndentation")
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalComposeUiApi
@UnstableApi
@Composable
fun Podcast(
    navController: NavController,
    browseId: String,
) {
    val binder = LocalPlayerServiceBinder.current
    val currentBinder by rememberUpdatedState(binder)
    val context = LocalContext.current
    val menuState = LocalMenuState.current

    val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(context)

    val profile = getActiveProfile(context)
    val generation by Innertube.browseSessionGeneration.collectAsStateWithLifecycle()
    val browseGeneration = generation
    val podcastKey = "$browseId/$profile/$browseGeneration"
    var podcastPage by key(podcastKey) { persist<Innertube.Podcast?>("podcast/$podcastKey/listEpisodes") }
    val podcastLoader = remember(podcastKey) { PodcastPageLoader(podcastPage) }
    val podcastLoadState by podcastLoader.state.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val storedPodcast by remember(browseId) { Database.playlistTable.findMusicBookmarkByBrowseId(browseId) }
        .collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    val podcastMetadata = podcastPage ?: podcastLoadState.partialPage
    val podcastTitle = storedPodcast?.cleanName() ?: podcastMetadata?.title
    val podcastAuthor = storedPodcast?.displayAuthorName() ?: podcastMetadata?.author
    var retryAttempt by remember(podcastKey) { mutableIntStateOf(0) }

    val search = key(browseId) { Search.detail() }
    val filter = search.filterQuery
    val hapticFeedback = LocalHapticFeedback.current

    LaunchedEffect(podcastLoader, retryAttempt) {
        if (podcastPage == null) {
            podcastLoader.load(browseId.removePrefix(MODIFIED_PREFIX)) {
                Innertube.browseSessionGeneration.value == browseGeneration && getActiveProfile(context) == profile
            }
            podcastPage = podcastLoader.state.value.page
        }
    }


    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
    val collectionEpisodes = podcastEpisodesForView(
        podcastPage?.listEpisode,
        podcastLoadState.partialEpisodes,
        parentalControlEnabled,
    )
    val totalPlayTimes = remember(collectionEpisodes) {
        collectionEpisodes.sumOf { it.durationString?.let(::durationTextToMillis) ?: 0L }
    }

    val thumbnailContent: @Composable () -> Unit = {
        PodcastBannerThumbnail(
            podcastLoadState.status == PodcastPageStatus.Loading,
            podcastMetadata?.thumbnail?.firstOrNull()?.url,
        )
    }

    val lazyListState = rememberLazyListState()
    val forceShimmer = forceLoadingShimmerPreview()
    val initialLoading = podcastPage == null && podcastLoadState.status == PodcastPageStatus.Loading
    val showShimmer = initialLoading || forceShimmer
    val episodeFade = rememberShimmerRows(showShimmer, 0)
    val itemSelector = key(browseId) { ItemSelector<Song>() }
    val detailScope = rememberCoroutineScope()
    val currentLoader by rememberUpdatedState(podcastLoader)
    val episodeIds = remember(collectionEpisodes) {
        collectionEpisodes.map { collectionFavoriteSongId(it.videoId) }.distinct()
    }
    val storedEpisodes by rememberSongRowMetadata(episodeIds)
    val episodeCredits by rememberSongRowArtistCredits(episodeIds)
    val visibleEpisodes = remember(collectionEpisodes, filter, storedEpisodes) {
        projectPodcastEpisodes(collectionEpisodes, browseId, filter, storedEpisodes)
    }
    SearchEmptyFeedback(
        query = filter.orEmpty(),
        empty = visibleEpisodes.isEmpty(),
        loading = showShimmer,
    )
    val searchTargets = remember(visibleEpisodes) { visibleEpisodes.map { it.third } }
    fun targetEpisodes() = itemSelector.actionTargets(searchTargets, Song::id,
        { collectionFavoriteSongId(it.videoId) })
    fun targetMediaItems() = targetEpisodes().map { it.asPodcastMediaItem(browseId).withHistorySource("podcast", browseId, podcastMetadata?.title) }
    var shufflePending by remember(browseId) { mutableStateOf(false) }
    fun shuffleSelection(dismissOverflow: Boolean) {
        if (shufflePending || !Shuffler.canStart()) return
        val activeBinder = currentBinder ?: return
        val mediaItems = targetMediaItems()
        if (mediaItems.isEmpty()) return
        val flash = activeBinder::triggerShuffleOkFlash
        val onQueueApplied = if (dismissOverflow) menuState.shuffleMenuQueueApplied(flash) else flash
        shufflePending = true
        Shuffler.play(activeBinder, mediaItems, onQueueApplied = onQueueApplied, onComplete = { shufflePending = false })
    }
    val episodes = targetEpisodes()
    val hasEpisodeTargets = episodes.isNotEmpty()
    val radioActive = binder?.isRadioActive == true
    val ltGuestLocked = rememberListenTogetherGuestLock()
    val canUseRadio = binder != null && !ltGuestLocked && (hasEpisodeTargets || radioActive)
    val targetItems = rememberPodcastItems(browseId, podcastMetadata?.title, episodes)
    val downloadTargets = remember(targetItems) { targetItems.map { it.asSong } }
    val downloadDialog = key(browseId) { DownloadAllSongsDialog { downloadTargets } }
    val removeDownloadsDialog = key(browseId) { DeleteAllDownloadedSongsDialog { downloadTargets } }
    val playNext = PlayNext(enabled = hasEpisodeTargets && !ltGuestLocked && binder != null, dismissOnClick = false) {
        val player = binder?.player ?: return@PlayNext
        val items = targetMediaItems().ifEmpty { return@PlayNext }
        val completeSelection = itemSelector.captureSelectionCompletion()
        val menuKey = menuState.transitionKey
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            if (player.addNextOffMain(items, context)) {
                completeSelection()
                if (menuState.isCurrentMenu(menuKey)) menuState.hide()
            }
        }
    }
    val favorites = rememberCollectionFavoritesButton(
        mediaItems = targetItems,
        kind = CollectionFavoritesKind.Podcast,
        enabled = !showShimmer && podcastLoadState.status == PodcastPageStatus.Content,
        collectionKey = browseId,
    )
    val failedLoad = podcastLoadState.takeIf { it.status == PodcastPageStatus.Error && !forceShimmer }
    val hasPartialEpisodeTargets = failedLoad != null && hasEpisodeTargets
    val addToPlaylist = PlaylistsMenu.deferred(
        navController = navController,
        captureMediaItems = {
            if (hasPartialEpisodeTargets) {
                val selected = targetEpisodes()
                suspend {
                    if (!detailScope.isActive || currentLoader !== podcastLoader ||
                        podcastLoader.state.value !== failedLoad
                    ) {
                        null
                    } else {
                        val filterExplicit = context.preferences.getBoolean(parentalControlEnabledKey, false)
                        selected.filterNot { filterExplicit && it.title.hasExplicitPrefix() }
                            .map { it.asPodcastMediaItem(browseId).withHistorySource("podcast", browseId, podcastMetadata?.title) }
                    }
                }
            } else {
                val items = targetMediaItems()
                if (items.isEmpty()) null else suspend { items }
            }
        },
        onFailure = { error, _ -> Timber.tag("Podcast").e(error, "Could not add items to playlist") },
        itemSelector = itemSelector,
        partialSource = hasPartialEpisodeTargets,
    )
    val offlineMode by OfflineMode.rememberEnabled()
    val canImportCollection = browseId.isNotBlank() && !forceShimmer
    val importStatus = when {
        !canImportCollection -> CollectionImportStatus.Unavailable
        podcastLoadState.status == PodcastPageStatus.Content -> CollectionImportStatus.Ready
        podcastLoadState.status == PodcastPageStatus.Empty -> CollectionImportStatus.Empty
        !offlineMode && initialLoading -> CollectionImportStatus.Loading
        else -> CollectionImportStatus.Unavailable
    }
    val importDialog = key(browseId) {
        ImportPlaylistDialog(
            initialValue = podcastTitle.orEmpty(),
            unavailableMessage = importStatus.unavailableMessage,
        ) { text ->
            val page = checkNotNull(podcastLoadState.page)
            val playlist = Playlist(name = text, browseId = browseId).withSourcePlaylistOwner(page.owner)
            val songs = page.listEpisode.map { it.asPodcastMediaItem(browseId).withHistorySource("podcast", browseId, podcastMetadata?.title).asSong }
            launchLoadedPlaylistImport(context, playlist, songs)
        }
    }
    importDialog.RenderAboveMenu(menuState)
    val addAction = rememberCollectionAddAction(
        sourceId = browseId,
        menuState = menuState,
        canImportCollection = importStatus.canOpenImport && !itemSelector.isActive,
        hasTracks = hasEpisodeTargets || hasPartialEpisodeTargets,
        importDialogOpen = importDialog.isActive,
        openImport = importDialog::open,
        openPicker = addToPlaylist::openPicker,
    )
    val toolbarSurface = ToolbarSurface.PODCAST
    val toolbarOrder = toolbarSurface.visibleActions()
    val toolbarLoading = showShimmer
    val overflowActions = mapOf(
        ToolbarControl.PLAY_NEXT to playNext,
        ToolbarControl.FAVORITES to favorites,
        ToolbarControl.SELECT to itemSelector.selectionButton { visibleEpisodes.isNotEmpty() },
    ).mapValues { (action, button) ->
        if (toolbarLoading) collectionToolbarAction(action, enabled = false) else button
    }
    val directToolbarActions = mapOf(
        ToolbarControl.SEARCH to if (toolbarLoading) collectionToolbarAction(ToolbarControl.SEARCH, enabled = false)
            else search,
        ToolbarControl.DOWNLOAD to collectionToolbarAction(
            ToolbarControl.DOWNLOAD,
            enabled = !toolbarLoading && !offlineMode && downloadDialog.isEnabled,
            dismissMenu = false,
            helpFrom = downloadDialog,
            onClick = downloadDialog::onShortClick,
        ),
        ToolbarControl.DELETE_DOWNLOADS to collectionToolbarAction(
            ToolbarControl.DELETE_DOWNLOADS,
            enabled = !toolbarLoading && removeDownloadsDialog.isEnabled,
            dismissMenu = false,
            onClick = removeDownloadsDialog::onShortClick,
        ),
        ToolbarControl.ENQUEUE to collectionToolbarAction(
            ToolbarControl.ENQUEUE,
            enabled = !toolbarLoading && hasEpisodeTargets && !ltGuestLocked && binder != null,
            label = R.string.player_action_enqueue_songs,
            dismissMenu = false,
        ) {
            val items = targetMediaItems()
            val completeSelection = itemSelector.captureSelectionCompletion()
            val menuKey = menuState.transitionKey
            NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
                if (queueMediaItemsOffMain(items, context, playNext = false) { binder?.player }) {
                    completeSelection()
                    if (menuState.isCurrentMenu(menuKey)) menuState.hide()
                }
            }
        },
        ToolbarControl.SHUFFLE to collectionToolbarAction(
            ToolbarControl.SHUFFLE,
            enabled = !toolbarLoading && hasEpisodeTargets && binder != null && !ltGuestLocked && !shufflePending,
            icon = shuffleButtonIcon(),
            dismissMenu = false,
            onClick = { shuffleSelection(dismissOverflow = true) },
        ),
        ToolbarControl.RADIO to collectionToolbarAction(
            ToolbarControl.RADIO,
            enabled = canUseRadio && (radioActive || (!toolbarLoading && !offlineMode)),
            icon = radioButtonIcon(),
            label = binder?.radioActionTextRes ?: R.string.radio_action_start,
            selected = radioActive,
            dismissMenu = false,
        ) {
            val applied = currentBinder.toggleCollectionRadio(::targetMediaItems)
            if (applied && menuState.isDisplayed) menuState.hide()
        },
        ToolbarControl.ADD_TO_PLAYLIST to addAction,
    )
    val toolbarButtons = toolbarOrder.mapNotNull { directToolbarActions[it] ?: overflowActions[it] }

    AboveMenuDialogPresence(menuState, visible = downloadDialog.isActive) {
        ConfirmationDialog(
            title = downloadDialog.confirmationTitle,
            confirmText = downloadDialog.confirmationAction,
            text = downloadDialog.dialogTitle,
            onDismiss = downloadDialog::onDismiss,
            onConfirm = downloadDialog::onConfirm,
            dismissOnConfirm = false,
        )
    }
    removeDownloadsDialog.RenderAboveMenu(menuState)

    LayoutWithAdaptiveThumbnail(
        thumbnailContent = thumbnailContent,
        thumbnailContentPadding = rememberPageChromeContentPadding(),
    ) {
        val downloadStatesMap by rememberPodcastEpisodeDownloadStates(browseId, collectionEpisodes)

        Box(
            modifier = Modifier
                .background(colorPalette().background0)
                .fillMaxHeight()
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            if (podcastMetadata == null && !initialLoading && collectionEpisodes.isEmpty()) {
                Box(episodeFade.modifier(0)) {
                    PodcastLoadingStatus(
                        status = podcastLoadState.status,
                        isOnline = isOnline,
                        onRetry = { retryAttempt++ },
                    )
                }
            } else {
                CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
                LazyColumn(
                contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
                    state = lazyListState,

                    modifier = Modifier
                        .background(colorPalette().background0)
                        .fillMaxSize()
                ) {

                    item(
                        key = "header"
                    ) {
                    PodcastArtworkHeader(
                        browseId = browseId,
                        podcastTitle = podcastTitle,
                        podcastAuthor = podcastAuthor,
                        thumbnailUrl = { podcastMetadata?.thumbnail?.firstOrNull()?.url },
                        episodeCount = collectionEpisodes.size,
                        totalPlayTimes = totalPlayTimes,
                        initialLoading = initialLoading,
                        showShimmer = showShimmer,
                        forceShimmer = forceShimmer,
                        loadedEpisodeCount = { podcastLoadState.loadedEpisodeCount },
                    )
                }

                podcastActionItem(
                    hasPage = { podcastMetadata != null || collectionEpisodes.isNotEmpty() },
                    toolbarButtons = toolbarButtons,
                    toolbarLoading = toolbarLoading,
                    enabledWhileLoading = addAction.takeIf { importStatus.canOpenImport },
                    search = search,
                ) {
                    val fullEpisodes = podcastPage?.listEpisode.orEmpty()
                    val bookmarkItems = if (fullEpisodes == episodes) {
                        targetItems
                    } else {
                        rememberPodcastItems(browseId, podcastMetadata?.title, fullEpisodes)
                    }
                    PodcastBookmarkAction(
                        browseId = browseId,
                        title = podcastPage?.title.orEmpty(),
                        episodes = bookmarkItems,
                        owner = podcastPage?.owner,
                        enabled = podcastPage != null && !forceShimmer,
                        onExistingImport = importDialog::onShortClick,
                    )
                }

                if (failedLoad != null) {
                    item(key = "partial-episode-status") {
                        PodcastLoadError(isOnline, onRetry = { retryAttempt++ }, partial = true)
                    }
                }
                podcastEpisodeRows(
                    episodeFade,
                    rowModifier = episodeFade.modifier(0),
                    showEmptyEpisodes = podcastLoadState.status == PodcastPageStatus.Empty,
                    showLoadingEpisodes = initialLoading,
                    showShimmer = showShimmer,
                    visibleEpisodes = visibleEpisodes,
                    browseId = browseId,
                    storedEpisode = { storedEpisodes[it] },
                    creditsFor = { episodeCredits[it].orEmpty() },
                    navController = navController,
                    itemSelector = itemSelector,
                    onPlayNext = { binder?.player.playNextFromSwipe(it) },
                    onDownload = { startPlaylistRowDownload(context, it) },
                    onEnqueue = { binder?.player?.enqueueFromSwipe(it) },
                    onShowMenu = { episode, episodeMedia ->
                        menuState.display {
                            SongItemMenu(
                                navController = navController,
                                song = episode,
                                podcastBrowseId = browseId,
                                sourceMediaItem = { episodeMedia },
                            ).MenuComponent()
                        }
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onPlayEpisode = { index ->
                        search.clearAndClose()
                        detailScope.launchMobileCollectionPlayback(
                            context, { currentBinder }, collectionEpisodes, index,
                            toMediaItem = { it.asPodcastMediaItem(browseId).withHistorySource("podcast", browseId, podcastMetadata?.title) },
                        )
                    },
                )
            }
            } // CompositionLocalProvider

            val showFloatingIcon by rememberPreference(showFloatingIconKey, false)
            if( showFloatingIcon )
            FloatingActionsContainerWithScrollToTop(
                lazyListState = lazyListState,
                // Issue #866 (gh-866): app-wide shuffle confirmation flash.
                iconId = shuffleButtonIcon(),
                actionEnabled = !shufflePending && (!itemSelector.isActive || hasEpisodeTargets),
                onClick = { shuffleSelection(dismissOverflow = false) }
            )
            }
        }
    }
}
