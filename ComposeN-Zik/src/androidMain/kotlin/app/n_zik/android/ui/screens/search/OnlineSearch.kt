package app.n_zik.android.ui.screens.search

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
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
import app.n_zik.android.colorPalette
import app.n_zik.android.components.SongItem
import app.n_zik.android.components.menu.album.OnlineAlbumItemMenu
import app.n_zik.android.components.menu.artist.OnlineArtistItemMenu
import app.n_zik.android.components.menu.playlist.OnlinePlaylistItemMenu
import app.n_zik.android.components.menu.video.VideoItemMenu
import app.n_zik.android.components.navigation.header.HeaderNativeActionIconSize
import app.n_zik.android.components.navigation.onlinePlaylistRoute
import app.n_zik.android.components.search.SearchBarBubble
import app.n_zik.android.components.search.SearchEmptyFeedback
import app.n_zik.android.components.search.SearchEmptySpace
import app.n_zik.android.components.search.SearchHistorySection
import app.n_zik.android.components.search.SearchHistoryStore
import app.n_zik.android.components.search.SearchNoResults
import app.n_zik.android.components.search.SearchResultsViewport
import app.n_zik.android.components.search.SearchSuggestionEditAction
import app.n_zik.android.components.search.UnifiedSearchBar
import app.n_zik.android.components.search.filterSearchHistory
import app.n_zik.android.components.search.hasContent
import app.n_zik.android.components.search.rememberSearchHistory
import app.n_zik.android.components.settings.common.SettingsSearchBarPadding
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.enums.SearchDisplayOrder
import app.n_zik.android.typography
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.ui.components.rememberShimmerRows
import app.n_zik.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.ui.components.themed.TitleMiniSection
import app.n_zik.android.ui.items.AlbumItem
import app.n_zik.android.ui.items.ArtistItem
import app.n_zik.android.ui.items.PlaylistItem
import app.n_zik.android.ui.items.VideoItem
import app.n_zik.android.ui.screens.searchresult.rememberItemsPageScope
import app.n_zik.android.ui.screens.searchresult.rememberOnlineSearchTrackRows
import app.n_zik.android.ui.screens.searchresult.visibleRecommendations
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.px
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.PlaybackSurface
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.disableScrollingTextKey
import app.n_zik.android.utils.forcePlay
import app.n_zik.android.utils.fromSurface
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.pauseSearchHistoryKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.searchDisplayOrderKey
import app.n_zik.android.utils.secondary
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.searchSuggestionsWithItems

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
    val suggestionScope = rememberItemsPageScope(isSearch = true)
    var suggestionResponse by remember(suggestionScope) {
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
        suggestionQuery.isNotBlank() && (!queryPending || it.isSuccess)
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

    val forceShimmer = forceLoadingShimmerPreview()
    val showSuggestionPlaceholders = suggestionsPending &&
        suggestionsResult?.getOrNull()?.hasContent() != true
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
    val songThumbnailSizePx = songThumbnailSizeDp.px
    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current
    val binder = LocalPlayerServiceBinder.current

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    SearchResultsViewport(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
    ) {
        val rowFade = rememberShimmerRows(forceShimmer || showSuggestionPlaceholders, 0)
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
            if (forceShimmer || showSuggestionPlaceholders) {
                if (searchDisplayOrder == SearchDisplayOrder.SavedSearchesFirst) {
                    item(key = "search_history", contentType = "history") { searchHistoryContent() }
                }
                onlineSuggestionPlaceholders(
                    rowFade,
                    suggestions = suggestionsResult?.getOrNull(),
                    suggestionsPending = suggestionsPending,
                    songThumbnailSizeDp = songThumbnailSizeDp,
                )
                if (searchDisplayOrder == SearchDisplayOrder.SuggestionsFirst) {
                    item(key = "search_history", contentType = "history") { searchHistoryContent() }
                }
                return@LazyColumn
            }
            if (suggestionsResult?.isFailure == true && historyMatches.isEmpty()) {
                item(key = "search_suggestions_error", contentType = "empty") {
                    SearchNoResults(fillRemainingViewport = true, text = stringResource(R.string.common_load_failed))
                }
                return@LazyColumn
            }
            if (textFieldValue.text.isNotBlank() && suggestionsResult?.getOrNull()?.hasContent() == false && historyMatches.isEmpty()) {
                item(key = "search_no_results", contentType = "empty") {
                    SearchEmptySpace(fillRemainingViewport = true)
                }
            }
            if (searchDisplayOrder == SearchDisplayOrder.SavedSearchesFirst) {
                item(key = "search_history", contentType = "history") { searchHistoryContent() }
            }
            if (remoteHistory != null) {
                item(key = "youtube_history", contentType = "youtube_history") { remoteHistory() }
            }
            suggestionsResult?.getOrNull()?.takeIf { it.hasContent() }?.let { suggestions ->
                item(key = "search_suggestions_title", contentType = "section_title") {
                    TitleMiniSection(title = stringResource(R.string.search_suggestions_title),
                        modifier = Modifier.animateItem(fadeInSpec = null).then(rowFade.modifier(0)).padding(start = 24.dp)
                    )
                }

                suggestions.recommendedSong?.asMediaItem?.let { mediaItem ->
                    item(key = "search_recommended_song:${mediaItem.mediaId}", contentType = "song") {
                        SongItem(
                            song = mediaItem.asSong,
                            sourceMediaItem = { mediaItem.fromSurface(PlaybackSurface.OnlineSearch) },
                            navController = navController,
                            modifier = Modifier.animateItem(fadeInSpec = null).then(rowFade.modifier(0))
                                .clip(uiRoundnessShape()),
                            onClick = {
                                if (!queryPending) {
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
                            thumbnailSizePx = songThumbnailSizePx,
                            thumbnailSizeDp = songThumbnailSizeDp,
                            modifier = Modifier.animateItem(fadeInSpec = null).then(rowFade.modifier(0))
                                .clip(uiRoundnessShape()).combinedClickable(
                                    enabled = !queryPending,
                                    onLongClick = {
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                        menuState.display {
                                            OnlineAlbumItemMenu(
                                                navController = navController,
                                                album = album
                                            ).MenuComponent()
                                        }
                                    },
                                    onClick = {
                                        recordOnlineQuery()
                                        navController.navigate(route = "${NavRoutes.album.name}/${album.key}")
                                    }
                                ),
                            disableScrollingText = disableScrollingText
                        )
                    }
                }
                suggestions.recommendedArtist?.let { artist ->
                    item(key = "search_recommended_artist:${artist.key}", contentType = "artist") {
                        ArtistItem(
                            artist = artist,
                            thumbnailSizePx = songThumbnailSizePx,
                            thumbnailSizeDp = songThumbnailSizeDp,
                            modifier = Modifier.animateItem(fadeInSpec = null).then(rowFade.modifier(0))
                                .clip(uiRoundnessShape()).combinedClickable(
                                    enabled = !queryPending,
                                    onLongClick = {
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                        menuState.display {
                                            OnlineArtistItemMenu(
                                                navController = navController,
                                                artist = artist
                                            ).MenuComponent()
                                        }
                                    },
                                    onClick = {
                                        recordOnlineQuery()
                                        navController.navigate(route = "${NavRoutes.artist.name}/${artist.key}")
                                    }
                                ),
                            disableScrollingText = disableScrollingText
                        )
                    }
                }
                suggestions.recommendedPlaylist?.let { playlist ->
                    item(key = "search_recommended_playlist:${playlist.key}", contentType = "playlist") {
                        PlaylistItem(
                            playlist = playlist,
                            thumbnailSizePx = songThumbnailSizePx,
                            thumbnailSizeDp = songThumbnailSizeDp,
                            modifier = Modifier.animateItem(fadeInSpec = null).then(rowFade.modifier(0))
                                .clip(uiRoundnessShape()).combinedClickable(
                                    enabled = !queryPending,
                                    onLongClick = {
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                        menuState.display {
                                            OnlinePlaylistItemMenu(
                                                navController = navController,
                                                playlist = playlist
                                            ).MenuComponent()
                                        }
                                    },
                                    onClick = {
                                        recordOnlineQuery()
                                        navController.navigate(route = onlinePlaylistRoute(playlist.key))
                                    }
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
                            modifier = Modifier.animateItem(fadeInSpec = null).then(rowFade.modifier(0))
                                .clip(uiRoundnessShape()).combinedClickable(
                                    enabled = !queryPending,
                                    onLongClick = {
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                        menuState.display {
                                            VideoItemMenu(
                                                navController = navController,
                                                mediaItem = video.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch)
                                            ).MenuComponent()
                                        }
                                    },
                                    onClick = {
                                        recordOnlineQuery()
                                        binder?.player?.forcePlay(video.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch))
                                    }
                                ),
                            disableScrollingText = disableScrollingText
                        )
                    }
                }

                items(
                    items = suggestions.queries.distinct(),
                    key = { "search_query:$it" },
                    contentType = { "search_query" },
                ) { query ->
                    val editQuery: () -> Unit = {
                        onTextFieldValueChanged(
                            TextFieldValue(
                                text = query,
                                selection = TextRange(query.length)
                            )
                        )
                        coroutineScope.launch {
                            lazyListState.animateScrollToItem(0)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.animateItem(fadeInSpec = null).then(rowFade.modifier(0))
                            .clip(uiRoundnessShape()).clickable (
                                onClick = {
                                    recordOnlineQuery(query)
                                    onSearch(query)
                                }
                            )
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(all = 16.dp)
                    ) {
                        Spacer(
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .size(20.dp)
                        )

                        BasicText(
                            text = query,
                            style = typography().s.secondary,
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .weight(1f)
                        )

                        SearchSuggestionEditAction(onClick = editQuery) {
                            Image(
                                painter = painterResource(R.drawable.pencil),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(colorPalette().textDisabled),
                                modifier = Modifier
                                    .size(HeaderNativeActionIconSize)
                            )
                        }
                    }
                }
            } ?: suggestionsResult?.exceptionOrNull()?.let {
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
            if (searchDisplayOrder == SearchDisplayOrder.SuggestionsFirst) {
                item(key = "search_history", contentType = "history") { searchHistoryContent() }
            }
        }

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)
    }

}
