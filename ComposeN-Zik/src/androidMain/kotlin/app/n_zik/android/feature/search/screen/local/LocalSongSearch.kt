package app.n_zik.android.feature.search.screen.local

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import timber.log.Timber
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.songs.menu.SongItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.search.components.bar.SearchBarBubble
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchEmptySpace
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.search.components.feedback.SearchResultsViewport
import app.n_zik.android.feature.search.components.bar.UnifiedSearchBar
import app.n_zik.android.feature.search.components.history.filterSearchHistory
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.settings.components.common.search.SettingsSearchBarPadding
import app.n_zik.android.feature.settings.components.common.search.rememberSettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.settingsSearchContentVisibility
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.models.Song
import app.n_zik.android.app.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.items.SongItemPlaceholders
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.px
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.feature.search.screen.tabs.SearchTabHeader
import app.n_zik.android.feature.search.screen.tabs.rememberSearchTabContentPadding

@ExperimentalTextApi
@SuppressLint("SuspiciousIndentation")
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@UnstableApi
@Composable
fun LocalSongSearch(
    topContentInsetProvider: () -> Dp,
    navController: NavController,
    textFieldValue: TextFieldValue,
    onTextFieldValueChanged: (TextFieldValue) -> Unit,
    actionBubbles: List<SearchBarBubble>,
    onAction1: () -> Unit,
    onAction2: () -> Unit,
    onAction3: () -> Unit,
    onAction4: () -> Unit,
) {
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val context = LocalContext.current

    // Keyed by the current text: without a key the remember keeps the first
    // flow, so the query stays frozen on the initial (empty) text and typing
    // never updates the results
    val preview = LocalThemePreview.current
    val queryResults by remember(textFieldValue.text, preview) {
        if (preview != null) kotlinx.coroutines.flow.flowOf(textFieldValue.text to ThemePreviewDemo.songs.filter {
            it.title.contains(textFieldValue.text, ignoreCase = true)
        }) else Database.songTable
                .findAllTitleArtistContainsLiteral(textFieldValue.text)
                .distinctUntilChanged()
                .map { textFieldValue.text to it }
    }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    val forceShimmer = forceLoadingShimmerPreview()
    val queryPending = queryResults?.first != textFieldValue.text
    val items = queryResults?.second.orEmpty()
    val rowFade = rememberShimmerRows(forceShimmer || queryPending && items.isEmpty() && textFieldValue.text.isNotBlank(), 0)
    val noSearchResults = textFieldValue.text.isNotBlank() && !queryPending && !forceShimmer && items.isEmpty()
    SearchEmptyFeedback(textFieldValue.text, noSearchResults, queryPending || forceShimmer)

    // Saved searches: this tab's own store (not shared with the other
    // screens); paused by the "pause search history" setting
    val isHistoryPaused by rememberPreference(pauseSearchHistoryKey, false)
    val history = rememberSearchHistory(SearchHistoryStore.PAGE_LOCAL, isHistoryPaused)

    var barFocused by remember { mutableStateOf(false) }
    // Same wipe as the settings pages: the content fades out while the bar is
    // focused with a blank query; results stay visible while typing
    val searchFocus = rememberSettingsSearchFocus(barFocused, textFieldValue.text.isBlank())

    // Debug-only diagnostics to pin down why the section stays hidden at
    // runtime (focus never reported vs. empty per-screen store)
    val historyMatches = filterSearchHistory(history.value, textFieldValue.text)
    val historyVisible = barFocused && historyMatches.isNotEmpty()
    LaunchedEffect(historyVisible) {
        Timber.tag(TAG).d(
            "history section visible=$historyVisible (barFocused=$barFocused, entries=${history.value.size})"
        )
    }


    // Live filtering does not persist a query until the user submits it.
    fun recordSearchQuery(input: String = textFieldValue.text) {
        val query = input.trim()
        if (query.isEmpty() || isHistoryPaused) return
        history.value = SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_LOCAL, query)
        Timber.tag(TAG).d("recorded local search '$query' (entries=${history.value.size})")
    }

    val thumbnailSizeDp = Dimensions.thumbnails.song
    val thumbnailSizePx = thumbnailSizeDp.px

    val lazyListState = rememberLazyListState()

    // Bring the saved-search section back into view on focus.
    LaunchedEffect(barFocused) {
        if (barFocused) {
            lazyListState.scrollToItem(0, 0)
        }
        }

    val songIds = remember(items) { items.map { it.id } }
    val likeStatesMap by remember(songIds) {
        if (preview != null) kotlinx.coroutines.flow.flowOf(emptyMap()) else LikeStateManager.getLikeStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val playlistStatesMap by remember(songIds) {
        if (preview != null) kotlinx.coroutines.flow.flowOf(emptyMap()) else PlaylistStateManager.getPlaylistStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    // Download state cache
    val downloadsMapState by MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(initialValue = MyDownloadHelper.visibleDownloads.value, context = NzikDispatchers.DATA)
    val downloadedIds by remember {
        derivedStateOf {
            downloadsMapState.values
                .filter { it.state == Download.STATE_COMPLETED }
                .mapTo(HashSet()) { it.request.id }
        }
    }
    val downloadStatesMap by remember {
        derivedStateOf {
            items.associate { song ->
                song.id to when {
                    song.id in downloadedIds -> DownloadedStateMedia.DOWNLOADED
                    else -> DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
                }
            }
        }
    }

    SearchResultsViewport(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
    ) {
        CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
            LazyColumn(
                state = lazyListState,
                contentPadding = rememberSearchTabContentPadding(topContentInsetProvider),
                // The wipe (below) is applied per song item so the search
                // history section stays visible while the results fade
                modifier = Modifier
                    .fillMaxSize()
            ) {
                item(key = "search_controls", contentType = "search_controls") {
                    Column {
                        SearchTabHeader(R.string.library_title, R.drawable.library)
                        UnifiedSearchBar(
                            input = textFieldValue,
                            onInputChanged = onTextFieldValueChanged,
                            placeholderRes = R.string.search_title,
                            actionBubbles = actionBubbles,
                            onClear = { onTextFieldValueChanged(TextFieldValue("")) },
                            onSearch = { recordSearchQuery() },
                            onFocused = { focused ->
                                barFocused = focused
                                Timber.tag(TAG).d("search bar focused=$focused")
                            },
                            modifier = Modifier.fillMaxWidth().padding(SettingsSearchBarPadding),
                        )
                    }
                }
                item(key = "search_history") {
                    SearchHistorySection(
                        visible = !forceShimmer && historyVisible,
                        queries = historyMatches,
                        allQueries = history.value,
                        onQueryClick = { onTextFieldValueChanged(TextFieldValue(it)); recordSearchQuery(it) },
                        onQueryDelete = {
                            history.value = SearchHistoryStore.delete(context.preferences, SearchHistoryStore.PAGE_LOCAL, it)
                        },
                        onQueryDeleteAll = {
                            history.value = SearchHistoryStore.deleteAll(context.preferences, SearchHistoryStore.PAGE_LOCAL)
                        },
                    )
                }


                if ((forceShimmer && items.isEmpty()) || (queryPending && items.isEmpty() && textFieldValue.text.isNotBlank())) {
                    item(key = "search_song_loading") { LazyShimmer(rowFade) { SongItemPlaceholders(count = 4) } }
                } else if (noSearchResults) {
                    item(key = "search_no_results") {
                        SearchEmptySpace(fillRemainingViewport = true)
                    }
                }
                items(
                    items = items,
                    key = Song::id,
                ) { song ->
                    if (forceShimmer) {
                        LazyShimmer(rowFade) { SongItemPlaceholder(title = song.cleanTitle(), artist = song.cleanArtistsText()) }
                        return@items
                    }
                    Column(Modifier.settingsSearchContentVisibility(searchFocus.contentAlpha, retainSpace = true).animateItem(fadeInSpec = null).then(rowFade.modifier(0))) {
                        SongItem(
                            song = song,
                            isLiked = likeStatesMap[song.id],
                            inPlaylist = playlistStatesMap[song.id],
                            navController = navController,
                            modifier = Modifier
                                .clip(uiRoundnessShape()),
                            onLongClick = {
                                if (!queryPending) menuState.display {
                                    SongItemMenu(
                                        navController = navController,
                                        song = song,
                                        sourceMediaItem = { song.asMediaItem.fromSurface(PlaybackSurface.LocalSearch) },
                                    ).MenuComponent()
                                }
                            },
                            onClick = {
                                if (!queryPending) {
                                    recordSearchQuery()
                                    binder?.startRadio(song.asMediaItem.fromSurface(PlaybackSurface.LocalSearch))
                                }
                            }
                        )
                    }
                }
            }
        } // CompositionLocalProvider

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)
    }
}

private const val TAG = "LocalSongSearch"
