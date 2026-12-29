package app.n_zik.android.feature.library.playlists.screen.tracks

import android.content.Context
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showFloatingIconKey
import app.n_zik.android.design.collection.CollectionPageStatus
import app.n_zik.android.design.collection.CollectionRetryStatus
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.LayoutWithAdaptiveThumbnail
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.design.items.SongItemPlaceholders
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.library.playlists.screen.loading.PlaylistTrackLoad
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playlist.PlaylistPage

@UnstableApi
@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun OnlinePlaylistTrackList(
    thumbnailContent: @Composable () -> Unit,
    lazyListState: LazyListState,
    trackLoad: PlaylistTrackLoad,
    showLoadFailure: Boolean,
    offlineMode: Boolean,
    isMix: Boolean,
    forceSongPlaceholders: Boolean,
    isInitialLoading: Boolean,
    showSongPlaceholders: Boolean,
    showEmptyTracks: Boolean,
    filter: String,
    parentalControlEnabled: Boolean,
    filteredPageSongs: List<Innertube.SongItem>?,
    trackRows: List<PlaylistDisplayRow>,
    smartShuffle: CollectionSmartShuffle,
    navController: NavController,
    itemSelector: ItemSelector<Song>,
    downloadsMapState: Map<String, Download>,
    downloadStatesMap: Map<String, DownloadedStateMedia>,
    translator: Translator,
    languageDestination: Language?,
    translateEnabledState: MutableState<Boolean>,
    showTranslateLanguageDialogState: MutableState<Boolean>,
    otherLanguageAppState: MutableState<Languages>,
    playbackItem: (Innertube.SongItem) -> MediaItem,
    recommendationPlayback: () -> List<MediaItem>,
    canQueueRow: (Innertube.SongItem) -> Boolean,
    queueRow: (Innertube.SongItem, Boolean) -> Unit,
    onDownload: (Innertube.SongItem) -> Unit,
    isLiked: (String) -> Boolean?,
    inPlaylist: (String) -> Boolean?,
    onTrackClick: (Song, Innertube.SongItem, Int) -> Unit,
    shuffleEnabled: Boolean,
    shuffleSelection: () -> Unit,
    header: @Composable () -> Unit,
    actions: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val playlistPage = trackLoad.page
    val initialPlaylistDetails by trackLoad.initialPlaylistDetails
    val continuationLoading by trackLoad.continuationLoading
    val rowFade = rememberShimmerRows(
        showSongPlaceholders || continuationLoading,
        if (showSongPlaceholders) 0 else trackRows.size,
    )
    LayoutWithAdaptiveThumbnail(
        thumbnailContent = thumbnailContent,
        thumbnailContentPadding = rememberPageChromeContentPadding(),
    ) {
        Box(
            modifier = Modifier
                .background(colorPalette().background0)
                .fillMaxHeight()
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val playlistSwipeLeftAction by rememberPreference(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite)
            val playlistSwipeRightAction by rememberPreference(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext)

            CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
                LazyColumn(
                    state = lazyListState,
                    contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
                    modifier = Modifier.background(colorPalette().background0).fillMaxSize()
                ) {
                    if (showLoadFailure) return@LazyColumn
                    item(key = "header", contentType = "header") { header() }
                    item(key = "actions", contentType = 0) { actions() }

                    onlinePlaylistStatusItems(
                        description = (playlistPage ?: initialPlaylistDetails)?.description,
                        showSongPlaceholders = showSongPlaceholders,
                        showEmptyTracks = showEmptyTracks && filter.isBlank(),
                        emptyModifier = rowFade.modifier(0),
                        translator = translator,
                        languageDestination = languageDestination,
                        translateEnabledState = translateEnabledState,
                        showTranslateLanguageDialogState = showTranslateLanguageDialogState,
                        otherLanguageAppState = otherLanguageAppState,
                    )
                    if (showSongPlaceholders) {
                        playlistSongPlaceholders(
                            rowFade,
                            isInitialLoading, initialPlaylistDetails?.songs.takeIf { isMix }, parentalControlEnabled,
                            filter, filteredPageSongs,
                        )
                    } else onlinePlaylistTrackRows(
                        trackRows = trackRows,
                        rowFade = rowFade,
                        smartShuffle = smartShuffle,
                        navController = navController,
                        itemSelector = itemSelector,
                        playbackItem = playbackItem,
                        recommendationPlayback = recommendationPlayback,
                        canQueueRow = canQueueRow,
                        queueRow = queueRow,
                        onDownload = onDownload,
                        downloadState = { downloadsMapState[it]?.state ?: Download.STATE_STOPPED },
                        downloadedState = { downloadStatesMap[it] ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED },
                        swipeLeftAction = { playlistSwipeLeftAction },
                        swipeRightAction = { playlistSwipeRightAction },
                        isLiked = isLiked,
                        inPlaylist = inPlaylist,
                        onClick = onTrackClick,
                    )

                    val visibleCount = filteredPageSongs.orEmpty().size
                    if (!forceSongPlaceholders && playlistPage != null) {
                        playlistContinuation(
                            playlistPage, trackLoad, continuationLoading, visibleCount, isMix, rowFade,
                            showSongPlaceholders, trackRows, offlineMode, context,
                        )
                    }
                }
            }

            val showFloatingIcon by rememberPreference(showFloatingIconKey, false)
            if (!showLoadFailure && showFloatingIcon) FloatingActionsContainerWithScrollToTop(
                lazyListState = lazyListState,
                iconId = shuffleButtonIcon(),
                actionEnabled = shuffleEnabled,
                onClick = shuffleSelection
            )
            if (showLoadFailure) {
                PlaylistLoadFailure(rowFade, context, offlineMode, trackLoad)
            }
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
private fun LazyListScope.playlistContinuation(
    playlistPage: PlaylistPage,
    trackLoad: PlaylistTrackLoad,
    continuationLoading: Boolean,
    visibleCount: Int,
    isMix: Boolean,
    rowFade: ShimmerRows,
    showSongPlaceholders: Boolean,
    trackRows: List<PlaylistDisplayRow>,
    offlineMode: Boolean,
    context: Context,
) {
    val continuationStop = trackLoad.continuationStop
    if (continuationLoading || continuationStop != null ||
        !isMix && (playlistPage.declaredSongCount != null || playlistPage.loadedEntries != visibleCount)
    ) {
        if (continuationLoading) {
            item("playlist-continuation-loading", contentType = "loading") {
                LazyShimmer(rowFade) { SongItemPlaceholders(count = 1) }
            }
        } else item("playlist-continuation", contentType = "status") {
            OnlinePlaylistContinuationFooter(
                modifier = if (showSongPlaceholders) Modifier else rowFade.modifier(trackRows.size),
                isMix = isMix,
                stop = continuationStop,
                loaded = playlistPage.loadedEntries,
                declared = playlistPage.declaredSongCount,
                visible = visibleCount,
                onRetry = if (offlineMode) null else {
                    { if (!OfflineMode.enabled(context)) trackLoad.retry() }
                },
            )
        }
    }
}

@Composable
private fun PlaylistLoadFailure(rowFade: ShimmerRows, context: Context, offlineMode: Boolean, trackLoad: PlaylistTrackLoad) {
    Box(rowFade.modifier(0)) {
        CollectionPageStatus {
            val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(context)
            CollectionRetryStatus(
                message = stringResource(
                    if (offlineMode || !isOnline) R.string.common_load_failed_no_connection
                    else R.string.common_load_failed,
                ),
                onRetry = trackLoad.retry.takeUnless { offlineMode },
            )
        }
    }
}
