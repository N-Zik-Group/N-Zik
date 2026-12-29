// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.feature.library.artists.screen.overview

import java.util.Locale
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.header.headerActionEndPadding
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.playback.Radio
import app.n_zik.android.app.navigation.tabs.playback.shuffleMenuQueueApplied
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.configuration.contentTranslationLanguage
import app.n_zik.android.core.configuration.contentTranslationTarget
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.core.formatting.formatAsDuration
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.core.uri.ExternalUris
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.data.settings.otherLanguageAppArtistKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.collection.CollectionArtworkHeader
import app.n_zik.android.design.collection.CollectionArtworkShareButton
import app.n_zik.android.design.collection.CollectionFavoritesKind
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.CollectionSmartShuffleCount
import app.n_zik.android.design.collection.DynamicOrientationLayout
import app.n_zik.android.design.collection.rememberCollectionFavoritesButton
import app.n_zik.android.design.collection.rememberCollectionSmartShuffle
import app.n_zik.android.design.collection.trackRows
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.design.dialog.common.selection.ContentTranslationDialog
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.icons.shuffleButtonIconRes
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.items.rememberVisibleDownloadStates
import app.n_zik.android.design.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.menu.actions.Enqueue
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.albums.screen.community.Translate
import app.n_zik.android.feature.library.artists.components.FollowButton
import app.n_zik.android.feature.library.artists.components.artistStatisticsText
import app.n_zik.android.feature.library.artists.screen.playback.ArtistPlaybackSource
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.launchMobileCollectionPlayback
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.playback.controls.queueMediaItemsOffMain
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.artist.ArtistPage

@OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
@UnstableApi
@ExperimentalFoundationApi
@Composable
internal fun ArtistOverview(
    navController: NavController,
    localArtist: Artist?,
    artistPage: ArtistPage?,
    thumbnailPainter: Painter,
    mbSyncing: Boolean = false,
    onMbSyncingChange: (Boolean) -> Unit = {},
    mbPausedSeconds: Long = 0,
    onMbPausedSecondsChange: (Long) -> Unit = {},
    contentPadding: PaddingValues = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
    lazyListState: LazyListState = rememberLazyListState(),
    onRetryInlineSections: () -> Unit = {},
) {
    artistPage ?: return
    val source = artistPlaybackSource(localArtist, artistPage)
    fun artistTrack(song: Song) = source.tag(song.asMediaItem)
    val forceShimmer = forceLoadingShimmerPreview()

    val binder = LocalPlayerServiceBinder.current
    val currentBinder by rememberUpdatedState(binder)
    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)

    val sectionActionsUseGlass = rememberGlassSettings().usesGlassMaterial(GlassArea.ActionButtons)
    val sectionTextModifier = Modifier
        .padding(start = 12.dp, end = headerActionEndPadding(sectionActionsUseGlass))
        .padding(top = 24.dp, bottom = 8.dp)
    val albumThumbnailSizeDp = 108.dp

    val globalLoading = remember { mutableStateOf(false) }
    val isGlobalLoading by globalLoading
    var sectionLoadingId by remember { mutableStateOf<String?>(null) }

    val songsBySection = rememberArtistOverviewSongs(artistPage, parentalControlEnabled)
    val songIds = remember(songsBySection) { songsBySection.values.flatten().map(Song::id).distinct() }
    val storedSongs by rememberSongRowMetadata(songIds)
    val search = Search.detail()
    val query = search.filterQuery
    val (visibleSongEntriesBySection, visibleSongsBySection, visibleSongs, visibleItemsBySection, visibleSections) =
        rememberArtistOverviewTrackProjection(artistPage, songsBySection, storedSongs, query, parentalControlEnabled)
    SearchEmptyFeedback(query, visibleSections.isEmpty(), loading = forceShimmer)
    val itemSelector = ItemSelector<Song>()
    val scope = rememberCoroutineScope()

    fun getSongs() = itemSelector.actionTargets(visibleSongs, Song::id, Song::id, selectionOrder = true)
    fun hasSelection() = getSongs().isNotEmpty()

    val toolbarEnabled = !forceShimmer && (!isGlobalLoading || menuState.isDisplayed)
    val followButton = localArtist?.let { artist -> FollowButton(enabled = toolbarEnabled) { artist } }
    val isPreview = LocalThemePreview.current != null
    val recommendationSource = remember(songsBySection) { songsBySection.values.flatten().distinctBy(Song::id) }
    val smartShuffle = rememberCollectionSmartShuffle(
        key = localArtist?.id ?: songIds.firstOrNull().orEmpty(),
        source = recommendationSource,
        enabled = !isPreview && !forceShimmer,
        actionEnabled = !itemSelector.isActive,
    )
    val sectionTrackRows = rememberArtistOverviewTrackRows(
        visibleSections, visibleSongEntriesBySection, smartShuffle, query,
    )
    val locator = artistOverviewLocator(lazyListState, query, visibleSections, visibleItemsBySection, sectionTrackRows)
    val followAction: @Composable () -> Unit = {
        ArtistOverviewFollowAction(isPreview, followButton, toolbarEnabled)
    }
    val shuffler = artistShuffler(
        binder, globalLoading, ::getSongs, itemSelector, menuState, scope, ::artistTrack, smartShuffle,
    )

    val addToPlaylist = PlaylistsMenu.deferred(
        navController = navController,
        captureMediaItems = {
            val snapshot = getSongs()
            if (snapshot.isEmpty()) null else suspend { snapshot.map(Song::asMediaItem) }
        },
        onFailure = { error, playlist ->
            timber.log.Timber.tag("ArtistOverview").e(error, "Failed to add songs to playlist %s", playlist.playlist.name)
        },
        itemSelector = itemSelector,
        allowImportChoice = false,
    )
    val downloadAllDialog = DownloadAllSongsDialog(::getSongs)
    val deleteAllDownloadsDialog = DeleteAllDownloadedSongsDialog(::getSongs)
    val radio = Radio.fromMediaItem { getSongs().randomOrNull()?.let(::artistTrack) }
    val queuePending = remember { mutableStateOf(false) }
    val queueEditPending by queuePending
    fun queueSelection(playNext: Boolean) {
        queueArtistSelection(playNext, { currentBinder }, queuePending, ::getSongs, itemSelector, scope, ::artistTrack)
    }
    val playNext = PlayNext(dismissOnClick = false) { queueSelection(playNext = true) }
    val enqueue = Enqueue(dismissOnClick = false) { queueSelection(playNext = false) }
    var showTranslateLanguageDialog by remember { mutableStateOf(false) }
    val translate = Translate.init(onLongClick = { showTranslateLanguageDialog = true })
    val translator = Translator(NetworkClientFactory.getTranslatorClient())
    var otherLanguageApp by rememberPreference(otherLanguageAppArtistKey, Languages.System)
    val appLang = Locale.getDefault()
    val activeTranslateLang = remember(otherLanguageApp, appLang) {
        if (otherLanguageApp != Languages.System) otherLanguageApp
        else contentTranslationLanguage(appLang)
    }
    val languageDestination = activeTranslateLang.contentTranslationTarget

    downloadAllDialog.RenderAboveMenu(menuState)
    deleteAllDownloadsDialog.RenderAboveMenu(menuState)

    ContentTranslationDialog(
        visible = showTranslateLanguageDialog,
        selected = otherLanguageApp,
        onSelected = {
            otherLanguageApp = it
            translate.isActive = it.translatorLanguage != Language.ENGLISH
        },
        onDismiss = { showTranslateLanguageDialog = false },
    )

    val likeStatesMap by remember(songIds) {
        LikeStateManager.getLikeStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val favoriteTargets = getSongs()
    val favorites = rememberCollectionFavoritesButton(
        mediaItems = remember(favoriteTargets) { favoriteTargets.map(Song::asMediaItem) },
        kind = CollectionFavoritesKind.Artist,
        enabled = !forceShimmer && !isPreview,
        collectionKey = artistPage.artist.key,
        likeStates = likeStatesMap,
    )
    val playlistStatesMap by remember(songIds) {
        PlaylistStateManager.getPlaylistStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    val downloadStatesMap by rememberArtistOverviewDownloads(songIds)

    DynamicOrientationLayout(thumbnailPainter, artistThumbnailShape(), thumbnailContentPadding = contentPadding) {
        CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
            LazyColumn(
                state = lazyListState,
                contentPadding = contentPadding,
            ) {
                item("header") {
                    ArtistOverviewArtwork(localArtist, artistPage, thumbnailPainter, forceShimmer) { disableScrollingText }
                }

                item("action_buttons") {
                    ArtistOverviewToolbar(
                        followAction = followAction,
                        toolbarEnabled = toolbarEnabled,
                        search = search,
                        locator = locator,
                        itemSelector = itemSelector,
                        shuffler = shuffler,
                        playNext = playNext,
                        enqueue = enqueue,
                        radio = radio,
                        favorites = favorites,
                        openPlaylistPicker = addToPlaylist::onShortClick,
                        downloadAllDialog = downloadAllDialog,
                        deleteAllDownloadsDialog = deleteAllDownloadsDialog,
                        smartShuffle = smartShuffle.action,
                        hasSelection = { hasSelection() },
                        hasVisibleSongs = { visibleSongs.isNotEmpty() },
                        queueEditPending = { queueEditPending },
                    )
                }

                item("detail-search") {
                    ArtistOverviewSearch(search, smartShuffle, recommendationSource)
                }
                artistOverviewInfoAndCommunity(
                    query = query,
                    artistPage = artistPage,
                    localArtist = localArtist,
                    translate = translate,
                    translator = translator,
                    languageDestination = languageDestination,
                    mbPausedSeconds = mbPausedSeconds,
                    mbSyncing = mbSyncing,
                    scope = scope,
                    navController = navController,
                    onMbSyncingChange = onMbSyncingChange,
                    onMbPausedSecondsChange = onMbPausedSecondsChange,
                )

                visibleSections.forEach { section ->
                    val trackRows = sectionTrackRows.getValue(section)
                    val sectionSongs = visibleSongsBySection[section].orEmpty()
                    val sectionItems = visibleItemsBySection[section].orEmpty()
                    val sectionAlbums = sectionItems.filterIsInstance<Innertube.AlbumItem>()
                    val sectionPlaylists = sectionItems.filterIsInstance<Innertube.PlaylistItem>()
                    val sectionVideos = sectionItems.filterIsInstance<Innertube.VideoItem>()
                    val sectionArtists = sectionItems.filterIsInstance<Innertube.ArtistItem>()
                    artistOverviewSectionHeaderItem(
                        source = source,
                        section = section,
                        sectionSongs = sectionSongs,
                        sectionItems = sectionItems,
                        query = query,
                        itemSelector = itemSelector,
                        sectionTextModifier = sectionTextModifier,
                        binder = binder,
                        sectionLoadingId = { sectionLoadingId },
                        scope = scope,
                        mixForShuffle = smartShuffle::mix,
                        navController = navController,
                        onSectionLoadingIdChange = { sectionLoadingId = it },
                        onRetryInlineSection = onRetryInlineSections,
                    )

                    artistOverviewTrackRows(
                        source = source,
                        sectionTitle = section.title,
                        trackRows = trackRows,
                        smartShuffle = smartShuffle,
                        navController = navController,
                        itemSelector = itemSelector,
                        forceShimmer = forceShimmer,
                        likeState = { likeStatesMap[it] },
                        playlistState = { playlistStatesMap[it] },
                        playbackTracks = { sectionSongs.map(::artistTrack) },
                        onPlayNext = { song -> binder?.player.playNextFromSwipe(artistTrack(song)) },
                        onEnqueue = { song -> binder?.player.enqueueFromSwipe(artistTrack(song), appContext()) },
                        onTrackClick = play@{ index ->
                            if (itemSelector.isActive) return@play
                            scope.launchMobileCollectionPlayback(
                                appContext(), { currentBinder }, sectionSongs, index, ::artistTrack,
                            ) { items, selected -> smartShuffle.mixPlayback(items, selected).first }
                        },
                    )

                    artistOverviewMediaShelves(
                        source = source,
                        sectionTitle = section.title,
                        sectionAlbums = sectionAlbums,
                        sectionPlaylists = sectionPlaylists,
                        sectionVideos = sectionVideos,
                        sectionArtists = sectionArtists,
                        albumThumbnailSizeDp = albumThumbnailSizeDp,
                        forceShimmer = forceShimmer,
                        disableScrollingText = disableScrollingText,
                        navController = navController,
                        menuState = menuState,
                        hapticFeedback = hapticFeedback,
                        binder = binder,
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberArtistOverviewDownloads(songIds: List<String>): State<Map<String, DownloadedStateMedia>> {
    val visibleDownloadStates = rememberVisibleDownloadStates()
    val downloadedIds by visibleDownloadStates.completedIds
    return remember(songIds) {
        derivedStateOf {
            songIds.associateWith { songId ->
                when {
                    songId in downloadedIds -> DownloadedStateMedia.DOWNLOADED
                    else -> DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
                }
            }
        }
    }
}

private fun artistPlaybackSource(localArtist: Artist?, artistPage: ArtistPage) =
    ArtistPlaybackSource(
        localArtist?.id ?: artistPage.artist.info?.endpoint?.browseId ?: artistPage.artist.channelId,
        localArtist?.cleanName() ?: artistPage.artist.info?.name,
        localArtist?.thumbnailUrl,
    )

@UnstableApi
private fun artistShuffler(
    binder: PlayerServiceModern.Binder?,
    loading: MutableState<Boolean>,
    getSongs: () -> List<Song>,
    itemSelector: ItemSelector<Song>,
    menuState: MenuState,
    scope: CoroutineScope,
    artistTrack: (Song) -> MediaItem,
    smartShuffle: CollectionSmartShuffle,
): MenuIcon = object : MenuIcon, Descriptive {
    override val isEnabled: Boolean get() = binder != null && !loading.value
    override val iconId: Int get() = shuffleButtonIconRes(binder)
    override val messageId: Int = R.string.player_action_shuffle_hint
    override val menuLongClick: () -> Unit get() = ::onLongClick
    override val menuLongClickLabel: String
        @Composable get() = stringResource(messageId)
    override val menuIconTitle: String
        @Composable get() = stringResource(R.string.player_action_shuffle)

    override fun onShortClick() {
        if (!isEnabled) return
        val allSongs = getSongs()
        if (itemSelector.isActive && allSongs.isEmpty()) return
        val activeBinder = binder ?: return
        val onQueueApplied = menuState.shuffleMenuQueueApplied(activeBinder::triggerShuffleOkFlash)
        loading.value = true
        scope.launch {
            var shufflerWillClear = false
            try {
                if (allSongs.isNotEmpty()) {
                    shufflerWillClear = true
                    Shuffler.play(
                        activeBinder, allSongs.map(artistTrack).let { tracks ->
                            if (itemSelector.isActive) tracks else smartShuffle.mix(tracks)
                        },
                        onQueueApplied = onQueueApplied,
                        onComplete = { loading.value = false },
                    )
                } else {
                    Toaster.i(R.string.player_shuffle_empty_message)
                }
            } finally {
                if (!shufflerWillClear) loading.value = false
            }
        }
    }
}

@UnstableApi
private fun queueArtistSelection(
    playNext: Boolean,
    currentBinder: () -> PlayerServiceModern.Binder?,
    queueEditPending: MutableState<Boolean>,
    getSongs: () -> List<Song>,
    itemSelector: ItemSelector<Song>,
    scope: CoroutineScope,
    artistTrack: (Song) -> MediaItem,
) {
    if (currentBinder() == null || queueEditPending.value) return
    val allSongs = getSongs().ifEmpty { return }
    val finishQueueEdit = itemSelector.captureQueueEditCompletion()
    queueEditPending.value = true
    scope.launch {
        try {
            val mediaItems = withContext(NzikDispatchers.DATA) { allSongs.map(artistTrack) }
            if (queueMediaItemsOffMain(mediaItems, appContext(), playNext) { currentBinder()?.player }) finishQueueEdit()
        } finally {
            queueEditPending.value = false
        }
    }
}

@OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ArtistOverviewArtwork(
    localArtist: Artist?,
    artistPage: ArtistPage,
    thumbnailPainter: Painter,
    forceShimmer: Boolean,
    disableScrollingText: () -> Boolean,
) {
    CollectionArtworkHeader(
        localArtist?.name ?: artistPage.artist.title ?: "...",
        thumbnailPainter,
        disableScrollingText(),
        subtitle = {
            val statsText = artistStatisticsText(artistPage.subscribers, artistPage.listeners)
            if (statsText.isNotBlank()) {
                if (forceShimmer) {
                    MeasuredMetadataPlaceholder(statsText, typography().s, maxLines = 1)
                } else BasicText(
                    statsText,
                    style = typography().s.copy(colorPalette().textSecondary),
                    maxLines = 1,
                    overflow = if (disableScrollingText()) TextOverflow.Ellipsis else TextOverflow.Clip,
                    modifier = if (disableScrollingText()) Modifier
                        else Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
            }
        },
    ) {
        val channelId = localArtist?.id ?: artistPage.artist.info?.endpoint?.browseId ?: artistPage.artist.channelId
        val shareUrl = channelId?.removePrefix(MODIFIED_PREFIX)?.takeIf(String::isNotBlank)
            ?.let(ExternalUris::youtubeMusicChannel)
        CollectionArtworkShareButton(shareUrl)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistOverviewSearch(
    search: Search,
    smartShuffle: CollectionSmartShuffle,
    recommendationSource: List<Song>,
) {
    Column {
        search.SearchBar(this)
        if (smartShuffle.active) {
            val count = recommendationSource.size + smartShuffle.extraCount
            val duration = remember(recommendationSource) {
                recommendationSource.sumOf { durationTextToMillis(it.durationText.orEmpty()) }
            } + smartShuffle.extraDuration
            val total = if (duration > 0L) {
                pluralStringResource(R.plurals.library_song_count_with_duration, count, count, formatAsDuration(duration))
            } else {
                pluralStringResource(R.plurals.library_song_count, count, count)
            }
            Row(
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(total, style = typography().s)
                CollectionSmartShuffleCount(true, smartShuffle.loading, smartShuffle.extraCount, startPadding = 10.dp)
            }
        }
    }
}
