package app.n_zik.android.feature.podcast.screen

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
import androidx.compose.runtime.State
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.core.media.asPodcastMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.findMusicBookmarkByBrowseId
import app.n_zik.android.data.database.state.collectionFavoriteSongId
import app.n_zik.android.data.downloads.startPlaylistRowDownload
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showFloatingIconKey
import app.n_zik.android.design.collection.CollectionFavoritesKind
import app.n_zik.android.design.collection.LayoutWithAdaptiveThumbnail
import app.n_zik.android.design.collection.rememberCollectionFavoritesButton
import app.n_zik.android.design.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.library.playlists.components.launchLoadedPlaylistImport
import app.n_zik.android.feature.library.playlists.dialog.ImportPlaylistDialog
import app.n_zik.android.feature.library.playlists.menu.actions.rememberCollectionAddAction
import app.n_zik.android.feature.library.playlists.menu.actions.withSourcePlaylistOwner
import app.n_zik.android.feature.library.songs.menu.SongItemMenu
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.launchMobileCollectionPlayback
import app.n_zik.android.playback.controls.playNextFromSwipe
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

private class PodcastSource(
    val loader: PodcastPageLoader,
    val page: State<Innertube.Podcast?>,
    val retry: () -> Unit,
)

@Composable
private fun rememberPodcastSource(browseId: String): PodcastSource {
    val context = LocalContext.current
    val profile = getActiveProfile(context)
    val generation by Innertube.browseSessionGeneration.collectAsStateWithLifecycle()
    val browseGeneration = generation
    val podcastKey = "$browseId/$profile/$browseGeneration"
    val page = key(podcastKey) { persist<Innertube.Podcast?>("podcast/$podcastKey/listEpisodes") }
    var podcastPage by page
    val podcastLoader = remember(podcastKey) { PodcastPageLoader(podcastPage) }
    var retryAttempt by remember(podcastKey) { mutableIntStateOf(0) }
    LaunchedEffect(podcastLoader, retryAttempt) {
        if (podcastPage == null) {
            podcastLoader.load(browseId.removePrefix(MODIFIED_PREFIX)) {
                Innertube.browseSessionGeneration.value == browseGeneration && getActiveProfile(context) == profile
            }
            podcastPage = podcastLoader.state.value.page
        }
    }
    return PodcastSource(podcastLoader, page) { retryAttempt++ }
}

private class PodcastPresentation(
    page: Innertube.Podcast?,
    state: PodcastPageLoadState,
    force: Boolean,
    emptyEpisodes: Boolean,
) {
    val metadata = page ?: state.partialPage
    val initial = page == null && state.status == PodcastPageStatus.Loading
    val shimmer = initial || force
    val canFavorite = !shimmer && state.status == PodcastPageStatus.Content
    val failure = state.takeIf { it.status == PodcastPageStatus.Error && !force }
    val hasPage = metadata != null || !emptyEpisodes
    val showStatus = !hasPage && !initial
    val canBookmark = page != null && !force
}

@ExperimentalTextApi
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

    val source = rememberPodcastSource(browseId)
    val podcastPage by source.page
    val podcastLoader = source.loader
    val podcastLoadState by podcastLoader.state.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val storedPodcast by remember(browseId) { Database.playlistTable.findMusicBookmarkByBrowseId(browseId) }
        .collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

    val search = key(browseId) { Search.detail() }
    val filter = search.filterQuery
    val hapticFeedback = LocalHapticFeedback.current

    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
    val collectionEpisodes = podcastEpisodesForView(
        podcastPage?.listEpisode,
        podcastLoadState.partialEpisodes,
        parentalControlEnabled,
    )
    val totalPlayTimes = remember(collectionEpisodes) {
        collectionEpisodes.sumOf { it.durationString?.let(::durationTextToMillis) ?: 0L }
    }

    val forceShimmer = forceLoadingShimmerPreview()
    val presentation = PodcastPresentation(podcastPage, podcastLoadState, forceShimmer, collectionEpisodes.isEmpty())
    val podcastMetadata = presentation.metadata
    val podcastTitle = storedPodcast?.cleanName() ?: podcastMetadata?.title
    val podcastAuthor = storedPodcast?.displayAuthorName() ?: podcastMetadata?.author
    val thumbnailContent: @Composable () -> Unit = {
        PodcastBannerThumbnail(
            podcastLoadState.status == PodcastPageStatus.Loading,
            podcastMetadata?.thumbnail?.firstOrNull()?.url,
        )
    }

    val lazyListState = rememberLazyListState()
    val initialLoading = presentation.initial
    val showShimmer = presentation.shimmer
    val episodeFade = rememberShimmerRows(showShimmer, 0)
    val itemSelector = key(browseId) { ItemSelector<Song>() }
    val detailScope = rememberCoroutineScope()
    val episodeIds = remember(collectionEpisodes) {
        collectionEpisodes.map { collectionFavoriteSongId(it.videoId) }.distinct()
    }
    val storedEpisodes by rememberSongRowMetadata(episodeIds)
    val episodeCredits by rememberSongRowArtistCredits(episodeIds)
    val visibleEpisodes = remember(collectionEpisodes, browseId, filter, storedEpisodes) {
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
    val shuffle = rememberPodcastShuffle(browseId, ::targetMediaItems)
    val episodes = targetEpisodes()
    val hasEpisodeTargets = episodes.isNotEmpty()
    val targetItems = rememberPodcastItems(browseId, podcastMetadata?.title, episodes)
    val favorites = rememberCollectionFavoritesButton(
        mediaItems = targetItems,
        kind = CollectionFavoritesKind.Podcast,
        enabled = presentation.canFavorite,
        collectionKey = browseId,
    )
    val failedLoad = presentation.failure
    val addToPlaylist = podcastPlaylistPicker(
        navController, itemSelector, browseId, podcastMetadata?.title, podcastLoader, failedLoad,
        hasEpisodeTargets, ::targetEpisodes, ::targetMediaItems,
    )
    val offlineMode by OfflineMode.rememberEnabled()
    val importStatus = podcastImportStatus(browseId, forceShimmer, podcastLoadState.status, offlineMode, initialLoading)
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
        hasTracks = hasEpisodeTargets,
        importDialogOpen = importDialog.isActive,
        openImport = importDialog::open,
        openPicker = addToPlaylist::openPicker,
    )
    val toolbarButtons = podcastToolbarButtons(
        browseId, itemSelector, search, targetItems, ::targetMediaItems, favorites, addAction, shuffle,
        hasVisibleEpisodes = visibleEpisodes.isNotEmpty(),
        showShimmer = showShimmer,
        offlineMode = offlineMode,
    )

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
            if (presentation.showStatus) {
                Box(episodeFade.modifier(0)) {
                    PodcastLoadingStatus(
                        status = podcastLoadState.status,
                        isOnline = isOnline,
                        onRetry = source.retry,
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
                            hasPage = { presentation.hasPage },
                            toolbarButtons = toolbarButtons,
                            toolbarLoading = showShimmer,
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
                                enabled = presentation.canBookmark,
                                onExistingImport = importDialog::onShortClick,
                            )
                        }

                        if (failedLoad != null) {
                            item(key = "partial-episode-status") {
                                PodcastLoadError(isOnline, onRetry = source.retry, partial = true)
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
                if (showFloatingIcon) {
                    FloatingActionsContainerWithScrollToTop(
                        lazyListState = lazyListState,
                        // Issue #866 (gh-866): app-wide shuffle confirmation flash.
                        iconId = shuffleButtonIcon(),
                        actionEnabled = !shuffle.pending && (!itemSelector.isActive || hasEpisodeTargets),
                        onClick = { shuffle.play(false) }
                    )
                }
            }
        }
    }
}
