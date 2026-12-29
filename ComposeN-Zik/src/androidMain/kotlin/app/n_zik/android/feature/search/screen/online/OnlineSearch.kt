package app.n_zik.android.feature.search.screen.online

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.app.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.options.SearchDisplayOrder
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.searchDisplayOrderKey
import app.n_zik.android.design.header.TitleMiniSection
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.items.PlaylistItem
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.VideoItem
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.feature.library.artists.menu.OnlineArtistItemMenu
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistItemMenu
import app.n_zik.android.feature.player.video.menu.VideoItemMenu
import app.n_zik.android.feature.search.components.bar.SearchBarBubble
import app.n_zik.android.feature.search.components.bar.UnifiedSearchBar
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchEmptySpace
import app.n_zik.android.feature.search.components.feedback.SearchNoResults
import app.n_zik.android.feature.search.components.feedback.SearchResultsViewport
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.search.components.history.filterSearchHistory
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.feature.search.components.paging.ItemsPageScope
import app.n_zik.android.feature.search.components.paging.rememberItemsPageScope
import app.n_zik.android.feature.search.components.paging.rememberOnlineSearchTrackRows
import app.n_zik.android.feature.search.components.paging.visibleRecommendations
import app.n_zik.android.feature.search.components.suggestions.hasContent
import app.n_zik.android.feature.search.screen.tabs.SearchTabHeader
import app.n_zik.android.feature.search.screen.tabs.rememberSearchTabContentPadding
import app.n_zik.android.feature.settings.components.common.search.SettingsSearchBarPadding
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.search.searchSuggestionsWithItems

internal fun isCurrentSuggestion(query: String, current: String): Boolean =
    query.isNotBlank() && query == current

/** Online search with independent local and YouTube histories. */
@UnstableApi
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalTextApi
@Composable
fun OnlineSearch(
    topContentInsetProvider: () -> Dp,
    navController: NavController,
    textFieldValue: TextFieldValue,
    onTextFieldValueChanged: (TextFieldValue) -> Unit,
    onSearch: (String) -> Unit,
    actionBubbles: List<SearchBarBubble>,
) {
    val isHistoryPaused by rememberPreference( pauseSearchHistoryKey, false )
    val searchDisplayOrder by rememberPreference( searchDisplayOrderKey, SearchDisplayOrder.SuggestionsFirst )

    val context = LocalContext.current
    val history = rememberSearchHistory( SearchHistoryStore.PAGE_ONLINE, isHistoryPaused )
    val historyMatches = filterSearchHistory(history.value, textFieldValue.text)

    val barFocusRequester = remember { FocusRequester() }

    // Only explicit submissions belong in local history.
    fun recordOnlineQuery(input: String = textFieldValue.text) {
        recordOnlineSearchQuery(context, history, isHistoryPaused, input)
    }

    val suggestionQuery = textFieldValue.text
    val currentQuery by rememberUpdatedState(suggestionQuery)
    val suggestionScope = rememberItemsPageScope(isSearch = true)
    fun canUseSuggestion() = isCurrentSuggestion(suggestionQuery, currentQuery) && suggestionScope.isCurrent(context)
    val (queryPending, suggestionsPending, suggestionsResult) =
        rememberOnlineSuggestions(suggestionQuery, suggestionScope)

    val forceShimmer = forceLoadingShimmerPreview()
    val showPlaceholders = forceShimmer || suggestionsPending && suggestionsResult?.getOrNull()?.hasContent() != true
    SearchEmptyFeedback(
        query = textFieldValue.text,
        empty = suggestionsResult?.getOrNull()?.hasContent() == false && historyMatches.isEmpty(),
        loading = forceShimmer || suggestionsPending
    )

    val coroutineScope = rememberCoroutineScope()

    val lazyListState = rememberLazyListState()
    suspend fun focusSearchBar() {
        lazyListState.scrollToItem(0)
        withFrameNanos { }
        barFocusRequester.requestFocus()
    }

    LaunchedEffect(Unit) { focusSearchBar() }

    val remoteHistory = if (
        suggestionQuery.isEmpty() && !isHistoryPaused && !forceShimmer && suggestionScope.searchWithAccount == true
    ) {
        rememberRemoteSearchHistory(suggestionScope, onSearch)
    } else null

    val searchHistoryContent: @Composable () -> Unit = {
        SearchHistorySection(
            visible = historyMatches.isNotEmpty(),
            queries = historyMatches,
            allQueries = history.value,
            onQueryClick = { query ->
                recordOnlineQuery(query)
                onSearch(query)
            },
            onQueryDelete = {
                history.value = SearchHistoryStore.delete(context.preferences, SearchHistoryStore.PAGE_ONLINE, it)
            },
            onQueryDeleteAll = {
                history.value = SearchHistoryStore.deleteAll(context.preferences, SearchHistoryStore.PAGE_ONLINE)
            },
            onQueryEdit = { query ->
                onTextFieldValueChanged(TextFieldValue(query, selection = TextRange(query.length)))
                coroutineScope.launch { focusSearchBar() }
            },
            shimmer = forceShimmer,
        )
    }

    val songThumbnailSizeDp = Dimensions.thumbnails.song
    val recommendations = onlineRecommendationItems(
        navController = navController,
        queryPending = queryPending,
        canUseSuggestion = ::canUseSuggestion,
        recordOnlineQuery = { recordOnlineQuery() },
    )

    SearchResultsViewport(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
    ) {
        val rowFade = rememberShimmerRows(showPlaceholders, 0)
        LazyColumn(
            state = lazyListState,
            contentPadding = rememberSearchTabContentPadding(topContentInsetProvider),
            modifier = Modifier
                .fillMaxSize()
        ) {
            item(key = "search_controls", contentType = "search_controls") {
                Column {
                    SearchTabHeader(R.string.search_online, R.drawable.globe)
                    UnifiedSearchBar(
                        input = textFieldValue,
                        onInputChanged = onTextFieldValueChanged,
                        placeholderRes = R.string.search_title,
                        actionBubbles = actionBubbles,
                        onClear = { onTextFieldValueChanged(TextFieldValue("")) },
                        onSearch = {
                            if (textFieldValue.text.isNotEmpty()) {
                                recordOnlineQuery()
                                onSearch(textFieldValue.text)
                            }
                        },
                        focusRequester = barFocusRequester,
                        modifier = Modifier.fillMaxWidth().padding(SettingsSearchBarPadding),
                    )
                }
            }
            if (showPlaceholders) {
                onlinePendingRows(
                    rowFade, searchDisplayOrder, suggestionsResult?.getOrNull(),
                    suggestionsPending, songThumbnailSizeDp, searchHistoryContent,
                )
                return@LazyColumn
            }
            onlineResultRows(
                suggestionQuery, suggestionsResult, historyMatches.isEmpty(),
                searchDisplayOrder, searchHistoryContent, remoteHistory,
            ) { suggestions ->
                recommendations(suggestions, rowFade)
                onlineQueryItems(
                    suggestions, rowFade, ::canUseSuggestion,
                    onEdit = { query ->
                        onTextFieldValueChanged(TextFieldValue(query, selection = TextRange(query.length)))
                        coroutineScope.launch { lazyListState.animateScrollToItem(0) }
                    },
                    onOpen = { query ->
                        recordOnlineQuery(query)
                        onSearch(query)
                    },
                )
            }
        }

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)
    }
}

private fun LazyListScope.onlineResultRows(
    suggestionQuery: String,
    suggestionsResult: Result<Innertube.SearchSuggestions>?,
    historyEmpty: Boolean,
    searchDisplayOrder: SearchDisplayOrder,
    searchHistoryContent: @Composable () -> Unit,
    remoteHistory: (@Composable () -> Unit)?,
    showSuggestions: LazyListScope.(Innertube.SearchSuggestions) -> Unit,
) {
    val suggestions = suggestionsResult?.getOrNull()
    if (historyEmpty) {
        if (suggestionsResult?.isFailure == true) {
            item(key = "search_suggestions_error", contentType = "empty") {
                SearchNoResults(fillRemainingViewport = true, text = stringResource(R.string.common_load_failed))
            }
            return
        }
        if (suggestionQuery.isNotBlank() && suggestions?.hasContent() == false) {
            item(key = "search_no_results", contentType = "empty") {
                SearchEmptySpace(fillRemainingViewport = true)
            }
        }
    }
    if (searchDisplayOrder == SearchDisplayOrder.SavedSearchesFirst) {
        item(key = "search_history", contentType = "history") { searchHistoryContent() }
    }
    if (remoteHistory != null) {
        item(key = "youtube_history", contentType = "youtube_history") { remoteHistory() }
    }
    if (suggestions != null && suggestions.hasContent()) {
        showSuggestions(suggestions)
    } else if (suggestionsResult?.isFailure == true) {
        onlineSuggestionError(searchDisplayOrder)
    }
    if (searchDisplayOrder == SearchDisplayOrder.SuggestionsFirst) {
        item(key = "search_history", contentType = "history") { searchHistoryContent() }
    }
}

private data class OnlineSuggestions(
    val queryPending: Boolean,
    val suggestionsPending: Boolean,
    val result: Result<Innertube.SearchSuggestions>?,
)

@Composable
private fun rememberOnlineSuggestions(suggestionQuery: String, suggestionScope: ItemsPageScope): OnlineSuggestions {
    val context = LocalContext.current
    var suggestionResponse by remember(suggestionScope, suggestionQuery) {
        mutableStateOf<Pair<String, Result<Innertube.SearchSuggestions>?>?>(null)
    }
    LaunchedEffect(suggestionQuery, suggestionScope) {
        if (suggestionQuery.isBlank()) {
            suggestionResponse = null
        } else {
            delay(200)
            if (!suggestionScope.isCurrent(context)) return@LaunchedEffect
            val result = withContext(NzikDispatchers.DATA) {
                Innertube.searchSuggestionsWithItems(input = suggestionQuery)
            }
            if (suggestionScope.isCurrent(context)) suggestionResponse = suggestionQuery to result
        }
    }
    val queryPending = suggestionQuery.isNotBlank() && suggestionResponse?.first != suggestionQuery
    val response = suggestionResponse?.second?.takeIf {
        suggestionQuery.isNotBlank() && !queryPending
    }
    val parental by rememberPreference(parentalControlEnabledKey, false)
    val recommendations = response?.getOrNull()
    val trackIds = if (parental) {
        setOfNotNull(recommendations?.recommendedSong?.key, recommendations?.recommendedVideo?.key)
    } else emptySet()
    val rows = if (trackIds.isNotEmpty()) key(suggestionScope) {
        rememberOnlineSearchTrackRows(trackIds, suggestionQuery)
    } else null
    val suggestionsPending = queryPending || (rows != null && !rows.readyIds.containsAll(trackIds))
    val suggestionsResult = if (rows == null) response else response?.map { it.visibleRecommendations(rows) }
    return OnlineSuggestions(queryPending, suggestionsPending, suggestionsResult)
}

private fun LazyListScope.onlinePendingRows(
    rowFade: ShimmerRows,
    searchDisplayOrder: SearchDisplayOrder,
    suggestions: Innertube.SearchSuggestions?,
    suggestionsPending: Boolean,
    songThumbnailSizeDp: Dp,
    searchHistoryContent: @Composable () -> Unit,
) {
    if (searchDisplayOrder == SearchDisplayOrder.SavedSearchesFirst) {
        item(key = "search_history", contentType = "history") { searchHistoryContent() }
    }
    onlineSuggestionPlaceholders(
        rowFade,
        suggestions = suggestions,
        suggestionsPending = suggestionsPending,
        songThumbnailSizeDp = songThumbnailSizeDp,
    )
    if (searchDisplayOrder == SearchDisplayOrder.SuggestionsFirst) {
        item(key = "search_history", contentType = "history") { searchHistoryContent() }
    }
}

@UnstableApi
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalTextApi
@Composable
private fun onlineRecommendationItems(
    navController: NavController,
    queryPending: Boolean,
    canUseSuggestion: () -> Boolean,
    recordOnlineQuery: () -> Unit,
): LazyListScope.(Innertube.SearchSuggestions, ShimmerRows) -> Unit {
    val songThumbnailSizeDp = Dimensions.thumbnails.song
    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current

    fun Modifier.suggestionActions(menu: @Composable () -> Unit, open: () -> Unit) = combinedClickable(
        enabled = !queryPending,
        onLongClick = {
            if (canUseSuggestion()) {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                menuState.display(menu)
            }
        },
        onClick = {
            if (canUseSuggestion()) {
                recordOnlineQuery()
                open()
            }
        },
    )

    val binder = LocalPlayerServiceBinder.current

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    return { suggestions, rowFade ->
        item(key = "search_suggestions_title", contentType = "section_title") {
            TitleMiniSection(title = stringResource(R.string.search_suggestions_title),
                modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).then(rowFade.modifier(0)).padding(start = 24.dp)
            )
        }

        suggestions.recommendedSong?.asMediaItem?.let { mediaItem ->
            item(key = "search_recommended_song:${mediaItem.mediaId}", contentType = "song") {
                SongItem(
                    song = mediaItem.asSong,
                    sourceMediaItem = { mediaItem.fromSurface(PlaybackSurface.OnlineSearch) },
                    navController = navController,
                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).then(rowFade.modifier(0))
                        .clip(uiRoundnessShape()),
                    onClick = {
                        if (canUseSuggestion()) {
                            recordOnlineQuery()
                            binder?.player?.forcePlay(mediaItem.fromSurface(PlaybackSurface.OnlineSearch))
                        }
                    }
                )
            }
        }
        suggestions.recommendedAlbum?.let { album ->
            item(key = "search_recommended_album:${album.key}", contentType = "album") {
                AlbumItem(
                    yearCentered = false,
                    album = album,
                    thumbnailSizeDp = songThumbnailSizeDp,
                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).then(rowFade.modifier(0))
                        .clip(uiRoundnessShape()).suggestionActions(
                            menu = {
                                OnlineAlbumItemMenu(
                                    navController = navController,
                                    album = album
                                ).MenuComponent()
                            },
                            open = { navController.navigate(route = "${NavRoutes.album.name}/${album.key}") },
                        ),
                    disableScrollingText = disableScrollingText
                )
            }
        }
        suggestions.recommendedArtist?.let { artist ->
            item(key = "search_recommended_artist:${artist.key}", contentType = "artist") {
                ArtistItem(
                    artist = artist,
                    thumbnailSizeDp = songThumbnailSizeDp,
                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).then(rowFade.modifier(0))
                        .clip(uiRoundnessShape()).suggestionActions(
                            menu = {
                                OnlineArtistItemMenu(
                                    navController = navController,
                                    artist = artist
                                ).MenuComponent()
                            },
                            open = { navController.navigate(route = "${NavRoutes.artist.name}/${artist.key}") },
                        ),
                    disableScrollingText = disableScrollingText
                )
            }
        }
        suggestions.recommendedPlaylist?.let { playlist ->
            item(key = "search_recommended_playlist:${playlist.key}", contentType = "playlist") {
                PlaylistItem(
                    playlist = playlist,
                    thumbnailSizeDp = songThumbnailSizeDp,
                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).then(rowFade.modifier(0))
                        .clip(uiRoundnessShape()).suggestionActions(
                            menu = {
                                OnlinePlaylistItemMenu(
                                    navController = navController,
                                    playlist = playlist
                                ).MenuComponent()
                            },
                            open = { navController.navigate(route = onlinePlaylistRoute(playlist.key)) },
                        ),
                    disableScrollingText = disableScrollingText
                )
            }
        }
        suggestions.recommendedVideo?.let { video ->
            item(key = "search_recommended_video:${video.key}", contentType = "video") {
                VideoItem(
                    video = video,
                    thumbnailHeightDp = songThumbnailSizeDp,
                    thumbnailWidthDp = songThumbnailSizeDp,
                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).then(rowFade.modifier(0))
                        .clip(uiRoundnessShape()).suggestionActions(
                            menu = {
                                VideoItemMenu(
                                    navController = navController,
                                    mediaItem = video.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch)
                                ).MenuComponent()
                            },
                            open = { binder?.player?.forcePlay(video.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch)) },
                        ),
                    disableScrollingText = disableScrollingText
                )
            }
        }
    }
}

@UnstableApi
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalTextApi
private fun LazyListScope.onlineQueryItems(
    suggestions: Innertube.SearchSuggestions,
    rowFade: ShimmerRows,
    canUseSuggestion: () -> Boolean,
    onEdit: (String) -> Unit,
    onOpen: (String) -> Unit,
) {
    items(
        items = suggestions.queries,
        key = { "search_query:$it" },
        contentType = { "search_query" },
    ) { query ->
        OnlineSuggestionRow(
            query,
            Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).then(rowFade.modifier(0)),
            { if (canUseSuggestion()) onEdit(query) },
        ) {
            if (canUseSuggestion()) onOpen(query)
        }
    }
}

private fun LazyListScope.onlineSuggestionError(searchDisplayOrder: SearchDisplayOrder) {
    item(key = "search_suggestions_error", contentType = "error") {
        val historyFirst = searchDisplayOrder == SearchDisplayOrder.SavedSearchesFirst
        val sectionGap = SettingsSearchBarPadding.calculateBottomPadding()
        TitleMiniSection(
            title = stringResource(R.string.common_load_failed),
            modifier = Modifier.padding(
                start = 24.dp,
                top = if (historyFirst) sectionGap else 0.dp,
                bottom = if (historyFirst) 0.dp else sectionGap,
            ),
        )
    }
}
