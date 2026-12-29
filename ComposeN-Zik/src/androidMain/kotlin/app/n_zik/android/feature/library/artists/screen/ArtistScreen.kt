// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.feature.library.artists.screen

import android.content.Context
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAll
import androidx.compose.ui.util.fastFirstOrNull
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.dock.artistDockTabs
import app.n_zik.android.app.navigation.header.rememberTopContentInsetProvider
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.PropUtils
import app.n_zik.android.design.collection.CollectionArtworkHeader
import app.n_zik.android.design.collection.CollectionArtworkShareButton
import app.n_zik.android.design.collection.CollectionButtonToolbar
import app.n_zik.android.design.collection.CollectionPageStatus
import app.n_zik.android.design.collection.CollectionRetryStatus
import app.n_zik.android.design.collection.DynamicOrientationLayout
import app.n_zik.android.design.items.SongItemPlaceholders
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.loading.OfflineContent
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.design.state.persist.PersistMapCleanup
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.library.artists.components.ArtistFollowButton
import app.n_zik.android.feature.library.artists.screen.catalog.ArtistLocalSongs
import app.n_zik.android.feature.library.artists.screen.catalog.artistLibraryToolbarAction
import app.n_zik.android.feature.library.artists.screen.overview.ArtistOverview
import app.n_zik.android.feature.metadata.components.community.InfoAndCommunity
import app.n_zik.android.feature.search.components.paging.ItemsPageScope
import app.n_zik.android.feature.search.components.paging.rememberItemsPageScope
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.themePreviewArtistPage
import app.n_zik.android.feature.settings.components.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.components.ui.visibleActions
import app.n_zik.android.integration.musicbrainz.MBMetadataHelper
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.artist.ArtistPage
import app.n_zik.innertube.requests.artist.completeInlineItems
import app.n_zik.innertube.requests.playback.queue

internal fun artistScreenTabIndex(offlineMode: Boolean, tabIndex: Int): Int =
    if (offlineMode) 1 else tabIndex

/** Displays an artist overview and local library. */
@OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
@UnstableApi
@ExperimentalFoundationApi
@ExperimentalComposeUiApi
@Composable
fun ArtistScreen(
    navController: NavController,
    browseId: String) {
    val preview = LocalThemePreview.current
    PersistMapCleanup("artist/$browseId/")

    val saveableStateHolder = rememberSaveableStateHolder()

    var selectedTabIndex by rememberSaveable(browseId) { mutableStateOf(0) }

    val retained: ArtistScreenData = if (preview == null) viewModel(key = "artist:$browseId", factory = ArtistScreenData.Factory)
    else remember(preview) { ArtistScreenData() }
    var localArtist by retained.localArtist
    var mbSyncing by remember { mutableStateOf(false) }
    var mbPausedSeconds by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        if (preview != null) return@LaunchedEffect
        Database.artistTable
            .findById(browseId)
            .flowOn(NzikDispatchers.DATA)
            .distinctUntilChanged()
            .collect {
                localArtist = it
                retained.localArtistResolved.value = true
            }
    }

    val fetchedPage by retained.artistPage
    val previewPage = remember(preview, browseId) {
        preview?.let { themePreviewArtistPage(browseId) }
    }
    val browseScope = rememberItemsPageScope(isSearch = false)
    val artistPage = fetchedPage?.takeIf { retained.browseOwner == browseScope } ?: previewPage

    val context = LocalContext.current
    val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(context)

    val offlineMode by OfflineMode.rememberEnabled()
    LaunchedEffect(offlineMode) {
        if (offlineMode && selectedTabIndex != 1) selectedTabIndex = 1
    }

    fun fetchArtistPage(resume: Boolean = false) {
        retained.fetchArtistPage(context, browseId, browseScope, resume)
    }

    LaunchedEffect(offlineMode, isOnline, browseScope) {
        if (preview == null && !offlineMode && isOnline && artistPage == null) fetchArtistPage()
    }

    LaunchedEffect(localArtist?.id) {
        val artist = localArtist ?: return@LaunchedEffect
        mbSyncing = true
        try {
            updateArtistChannel(artist, browseId)
        } finally {
            mbSyncing = false
            mbPausedSeconds = MBMetadataHelper.Default.circuitOpenRemainingSeconds()
        }
    }

    val thumbnailPainter = artistThumbnail(preview, browseId, artistPage) { localArtist }

    val topContentInset = rememberTopContentInsetProvider(hasNavBar = !offlineMode)

    Skeleton(
        navController = navController,
        tabIndex = selectedTabIndex,
        onTabChanged = { index -> selectedTabIndex = index },
        topInsetHandledByContent = true,
        topContentInsetProvider = topContentInset,
        navBarContent = { item ->
            artistDockTabs.forEachIndexed { index, tab ->
                if (!offlineMode || index == 1) item(index, stringResource(tab.labelRes), tab.iconRes)
            }
        }
    ) { currentTabIndex ->
        val contentPadding = rememberPageChromeContentPadding(
            PaddingValues(bottom = Dimensions.bottomSpacer), topContentInset
        )
        saveableStateHolder.SaveableStateProvider(currentTabIndex) {
            val listState = rememberLazyListState()
            val tab = artistScreenTabIndex(offlineMode, currentTabIndex)
            val unavailable = retained.unavailable(preview, { offlineMode }, { isOnline })
            val pending = retained.pending(tab, artistPage, browseScope, preview, unavailable) { isOnline }
            Box(Modifier.fillMaxSize()) {
                val transition = rememberShimmerTransition(pending)
                transition.Placeholder {
                    ArtistLoadingContent(
                        if (tab == 0) localArtist?.name else artistPage?.artist?.title,
                        thumbnailPainter, contentPadding, overview = tab == 0, cachedArtist = localArtist,
                    )
                }
                transition.Content {
                    retained.ArtistTab(
                        tab, artistPage, preview, browseScope, unavailable, contentPadding,
                        isOnline = { isOnline },
                        onRetry = { fetchArtistPage() },
                        overview = { page ->
                            ArtistOverview(
                                navController, localArtist, page, thumbnailPainter,
                                mbSyncing, { mbSyncing = it },
                                mbPausedSeconds, { mbPausedSeconds = it }, contentPadding, listState,
                                onRetryInlineSections = { fetchArtistPage(resume = true) },
                            )
                        },
                        library = {
                            ArtistLocalSongs(
                                navController, localArtist, artistPage, thumbnailPainter, retained.songs, contentPadding, listState,
                            )
                        },
                    )
                }
            }
        }
    }
}

private fun ArtistScreenData.fetchArtistPage(
    context: Context,
    browseId: String,
    browseScope: ItemsPageScope,
    resume: Boolean,
) {
    if (fetching.value && fetchOwner == browseScope) return
    val ownsBrowse = { browseScope.isCurrent(context) }
    val previous = artistPage.value?.takeIf { resume && browseOwner == browseScope }
    fetchJob?.cancel()
    fetchOwner = browseScope
    fetching.value = true
    failed.value = false
    fetchJob = viewModelScope.launch {
        try {
            loadArtistPage(previous, browseId, ownsBrowse)
                .onSuccess { online ->
                    if (!ownsBrowse()) return@onSuccess
                    browseOwner = browseScope
                    artistPage.value = online
                    saveArtistPage(online, browseId, ownsBrowse)
                    fillMissingDurations(online, ownsBrowse)
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    failed.value = true
                }
        } finally {
            if (fetchOwner == browseScope) fetching.value = false
        }
    }
}

private suspend fun loadArtistPage(
    previous: ArtistPage?,
    browseId: String,
    ownsBrowse: () -> Boolean,
): Result<ArtistPage> = withContext(NzikDispatchers.DATA) {
    val source = previous?.let { Result.success(it) }
        ?: YtMusic.getArtistPage(browseId.removePrefix(MODIFIED_PREFIX))
    source.mapCatching { page ->
        if (!ownsBrowse()) throw CancellationException("Artist browse access changed")
        page.copy(sections = page.sections.map { it.completeInlineItems(ownsBrowse) })
    }
}

private fun saveArtistPage(online: ArtistPage, browseId: String, ownsBrowse: () -> Boolean) {
    Database.asyncTransaction {
        transaction {
            if (!ownsBrowse()) return@transaction
            val now = System.currentTimeMillis()
            val inserted = artistTable.insertMetadata(
                id = browseId,
                name = online.artist.title,
                thumbnailUrl = online.artist.thumbnail?.url,
                timestamp = now,
                position = -1
            )
            if (inserted == -1L) {
                val current = artistTable.findByIdDirect(browseId)
                artistTable.updateMetadata(
                    id = browseId,
                    name = PropUtils.retainIfModified(current?.name, online.artist.title),
                    thumbnailUrl = PropUtils.retainIfModified(current?.thumbnailUrl, online.artist.thumbnail?.url),
                    position = current?.position ?: -1
                )
            }

            online.sections
                .fastFirstOrNull { section ->
                    section.items.fastAll { it is Innertube.SongItem }
                }
                ?.items
                ?.map { (it as Innertube.SongItem).asMediaItem }
                ?.also {
                    artistTable.findByIdDirect(browseId)?.let { artist -> mapIgnore(artist, *it.toTypedArray()) }
                }

            // Insights can use the YouTube description without requesting the artist page again.
            val ytDescription = online.description?.takeIf { it.isNotBlank() }
            if (ytDescription != null) {
                artistTable.findByIdDirect(browseId)?.let { current ->
                    if (current.description != ytDescription) {
                        artistTable.update(current.copy(description = ytDescription))
                    }
                }
            }
        }
    }
}

private fun ArtistScreenData.fillMissingDurations(online: ArtistPage, ownsBrowse: () -> Boolean) {
    val itemsToFetch = online.sections.flatMap { it.items }
        .filter { (it is Innertube.VideoItem && it.durationText == null) || (it is Innertube.SongItem && it.durationText == null) }
        .map { it.key }
        .distinct()

    if (itemsToFetch.isNotEmpty()) viewModelScope.launch {
        val queueItems = withContext(NzikDispatchers.DATA) {
            Innertube.queue(videoIds = itemsToFetch)?.getOrNull()
        } ?: return@launch
        if (ownsBrowse() && artistPage.value === online) {
            artistPage.value = online.withUpdatedVideoDurations(queueItems.associate { it.key to it.durationText })
        }
    }
}

private suspend fun updateArtistChannel(artist: Artist, browseId: String) {
    withContext(NzikDispatchers.DATA) {
        val channelId = browseId.removePrefix(MODIFIED_PREFIX)
        Database.transaction {
            val current = artistTable.findByIdDirect(artist.id)
            if (current != null && current.youtubeChannelId != channelId) {
                artistTable.update(current.copy(youtubeChannelId = channelId))
            }
        }
        MBMetadataHelper.Default.onArtistViewed(artist.id)
    }
}

@Composable
private fun artistThumbnail(
    preview: ThemePreviewSession?,
    browseId: String,
    artistPage: ArtistPage?,
    localArtist: () -> Artist?,
): Painter {
    val thumbnail = if (preview != null) artistPage?.artist?.thumbnail?.url else localArtist()?.thumbnailUrl
    val capture = preview?.artistArtwork?.takeIf { it.matches(browseId) && !thumbnail.isNullOrBlank() }
    return ImageCacheFactory.Painter(
        thumbnail,
        onLoading = capture?.let { gate -> { _ -> gate.loading() } },
        onSuccess = capture?.let { gate -> { _ -> gate.success() } },
        onError = capture?.let { gate -> { _ -> gate.loading() } },
        onArtworkDrawn = capture?.let { gate -> gate::presented },
    )
}

private fun ArtistScreenData.unavailable(
    preview: ThemePreviewSession?,
    offlineMode: () -> Boolean,
    isOnline: () -> Boolean,
): Boolean = preview != null || localArtistResolved.value && (offlineMode() || !isOnline() || failed.value)

private fun ArtistScreenData.pending(
    tab: Int,
    page: ArtistPage?,
    browseScope: ItemsPageScope,
    preview: ThemePreviewSession?,
    unavailable: Boolean,
    isOnline: () -> Boolean,
): Boolean = when (tab) {
    0 -> if (page == null) isOnline() && !(failed.value && fetchOwner == browseScope)
        else !localArtistResolved.value && preview == null
    1 -> localArtist.value == null && !unavailable
    else -> false
}

@Composable
private fun ArtistScreenData.ArtistTab(
    tab: Int,
    page: ArtistPage?,
    preview: ThemePreviewSession?,
    browseScope: ItemsPageScope,
    unavailable: Boolean,
    contentPadding: PaddingValues,
    isOnline: () -> Boolean,
    onRetry: () -> Unit,
    overview: @Composable (ArtistPage) -> Unit,
    library: @Composable () -> Unit,
) {
    when (tab) {
        0 -> {
            if (page != null && (localArtistResolved.value || preview != null)) {
                overview(page)
            } else if (page == null && !isOnline()) {
                CollectionPageStatus(contentPadding) { OfflineContent() }
            } else if (page == null && failed.value && fetchOwner == browseScope) {
                CollectionPageStatus(contentPadding) {
                    CollectionRetryStatus(message = stringResource(R.string.common_load_failed), onRetry = onRetry)
                }
            }
        }
        1 -> {
            if (localArtist.value != null) {
                library()
            } else if (unavailable) {
                CollectionPageStatus(contentPadding) {
                    Text(stringResource(R.string.artist_songs_unavailable_message))
                }
            }
        }
    }
}

private class ArtistScreenData : ViewModel() {
    val localArtist = mutableStateOf<Artist?>(null)
    val localArtistResolved = mutableStateOf(false)
    val artistPage = mutableStateOf<ArtistPage?>(null)
    var browseOwner: ItemsPageScope? = null
    var fetchOwner: ItemsPageScope? = null
    var fetchJob: Job? = null
    val songs = mutableStateOf<List<Song>?>(null)
    val fetching = mutableStateOf(false)
    val failed = mutableStateOf(false)

    companion object {
        val Factory = viewModelFactory { initializer { ArtistScreenData() } }
    }
}

@AndroidOptIn(UnstableApi::class)
@Composable
private fun ArtistLoadingContent(
    title: String?,
    artwork: Painter,
    contentPadding: PaddingValues,
    overview: Boolean,
    cachedArtist: Artist? = null,
) {
    val offline by OfflineMode.rememberEnabled()
    val follow: @Composable () -> Unit = {
        ArtistFollowButton(likeState = null, onClick = {}, enabled = false)
    }
    DynamicOrientationLayout(artwork, artistThumbnailShape(), contentPadding, isLoading = true) {
        LazyColumn(userScrollEnabled = false, modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item("header") {
                CollectionArtworkHeader(
                    title = title ?: stringResource(R.string.library_artists_title),
                    artwork = artwork,
                    disableScrollingText = true,
                    subtitle = { ItemTextPlaceholder(null, typography().s, width = 0.45f) },
                    isLoading = true,
                    action = {
                        CollectionArtworkShareButton(shareUrl = null)
                    },
                )
            }
            item("action_buttons") {
                val padding = Modifier.padding(top = 12.dp, bottom = 8.dp)
                val surface = if (overview) ToolbarSurface.ARTIST_OVERVIEW else ToolbarSurface.ARTIST_LIBRARY
                val actions = surface.visibleActions().filterNot {
                    it == ToolbarControl.FOLLOW ||
                        (offline && it == ToolbarControl.DOWNLOAD)
                }
                CollectionButtonToolbar(
                    bookmark = follow,
                    buttons = actions.map { artistLibraryToolbarAction(it) },
                    enabled = false,
                    bookmarkWidth = 100.dp,
                    modifier = padding,
                )
            }
            if (overview) item("info_and_community") {
                InfoAndCommunity(
                    rating = cachedArtist?.rating,
                    ratingVotes = cachedArtist?.ratingVotes,
                    year = cachedArtist?.beginYear?.toString(),
                    countryCode = cachedArtist?.countryCode,
                    keywords = cachedArtist?.keywords,
                    links = cachedArtist?.links,
                    bio = cachedArtist?.wikipediaBio,
                    lastSyncAt = cachedArtist?.mbLastFetch,
                    isLoading = true,
                )
            }
            item("songs") { SongItemPlaceholders(count = 6) }
        }
    }
}
