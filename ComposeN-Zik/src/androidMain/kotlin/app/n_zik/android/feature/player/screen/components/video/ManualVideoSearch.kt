package app.n_zik.android.feature.player.screen.components.video

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.design.glass.feedback.GlassRippleProvider
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.menu.sheet.MenuSheetDragHandle
import app.n_zik.android.feature.library.songs.menu.SongMenuSurface
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.bar.UnifiedSearchBar
import app.n_zik.android.design.theme.AppearanceMenuSheet
import app.n_zik.android.design.buttons.UiTextButton
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.core.media.options.ContentType
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.design.items.VideoItem
import app.n_zik.android.design.items.VideoItemPlaceholder
import app.n_zik.android.feature.search.components.paging.OnlineSearchTrackRows
import app.n_zik.android.feature.search.components.paging.projectItemsPage
import app.n_zik.android.feature.search.components.paging.rememberItemsPageScope
import app.n_zik.android.feature.search.components.paging.rememberOnlineSearchTrackRows
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.search.searchPage
import app.n_zik.innertube.requests.search.searchPageContinuation
import app.n_zik.innertube.utils.from

/** Opens the standard menu surface at the expanded anchor. */
@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
internal fun ManualVideoSearchSheet(query: String?, onDismiss: () -> Unit, onVideoMenu: (MediaItem) -> Unit) {
    var lastQuery by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) { if (query != null) lastQuery = query }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    AppearanceMenuSheet(
        showSheet = query != null,
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        expandOnShow = true,
    ) {
        (query ?: lastQuery)?.let { initialQuery ->
            ManualVideoSearch(initialQuery, onDismiss, Modifier.fillMaxWidth().fillMaxHeight(), onVideoMenu = onVideoMenu)
        }
    }
}

/** Opens an editable video-only search from the player. */
@UnstableApi
@Composable
internal fun ManualVideoSearch(
    initialQuery: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onVideoMenu: ((MediaItem) -> Unit)? = null,
    loadPage: suspend (String, String?) -> Result<Innertube.ItemsPage<Innertube.VideoItem>?>? = ::loadManualVideoPage,
) {
    val visibility = MediaVisibility.current
    if (visibility.hidden) return
    val binder = LocalPlayerServiceBinder.current
    val videoSession = LocalPlayerMusicVideo.current
    val guestLocked = rememberListenTogetherGuestLock()
    val focusManager = LocalFocusManager.current
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    var input by rememberSaveable(initialQuery, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initialQuery, selection = TextRange(initialQuery.length)))
    }
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery.trim()) }
    var submission by remember { mutableStateOf(0) }
    val context = LocalContext.current.applicationContext
    val requestScope = rememberItemsPageScope(isSearch = true)
    var rawResults by remember(query, submission, requestScope) { mutableStateOf(emptyList<Innertube.VideoItem>()) }
    var continuation by remember(query, submission, requestScope) { mutableStateOf<String?>(null) }
    var requestedPage by remember(query, submission, requestScope) { mutableStateOf<String?>(null) }
    val completedPages = remember(query, submission, requestScope) { mutableSetOf<String>() }
    var retry by remember(query, submission, requestScope) { mutableStateOf(0) }
    var failed by remember(query, submission, requestScope) { mutableStateOf(false) }
    var loading by remember(query, submission, requestScope) { mutableStateOf(query.isNotBlank()) }
    val submitSearch = {
        if (input.text.isNotBlank()) {
            query = input.text.trim()
            submission++
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(query, submission, requestScope, requestedPage, retry) {
        if (query.isBlank() || !requestScope.isCurrent(context)) return@LaunchedEffect
        val pageToken = requestedPage
        loading = true
        failed = false
        val term = query
        try {
            val result = withContext(NzikDispatchers.DATA) {
                if (visibility.permitsMedia() && requestScope.isCurrent(context)) loadPage(term, pageToken) else null
            }
            if (!requestScope.isCurrent(context)) return@LaunchedEffect
            if (result == null) error("Video search did not return a result")
            val page = result.getOrThrow()
            rawResults = mergeManualVideos(rawResults, page?.items.orEmpty())
            val next = page?.continuation?.takeIf(String::isNotBlank)
            if (next != null && (next == pageToken || next in completedPages)) {
                failed = true
                return@LaunchedEffect
            }
            pageToken?.let(completedPages::add)
            continuation = next
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (!requestScope.isCurrent(context)) return@LaunchedEffect
            Timber.tag("ManualVideoSearch").w(error, "Could not load video search results")
            failed = true
        } finally {
            loading = false
        }
    }

    val glass = rememberGlassSettings()
    val forceShimmer = forceLoadingShimmerPreview()
    val parental by rememberPreference(parentalControlEnabledKey, false)
    val ids = remember(rawResults) { rawResults.mapTo(linkedSetOf(), Innertube.VideoItem::key) }
    val tracks = key(requestScope, submission) { rememberOnlineSearchTrackRows(ids, query) }
    val (results, pending) = remember(rawResults, tracks, parental) {
        projectItemsPage(rawResults, ContentType.All, parental, tracks)
    }
    val rowFade = rememberShimmerRows(forceShimmer || loading || pending, if (forceShimmer) 0 else results.size)
    val latestResults by rememberUpdatedState(results)
    val locked by rememberUpdatedState(guestLocked)
    val actions = key(query, submission, requestScope, binder) { rememberCoroutineScope() }
    fun withEligibleVideo(video: Innertube.VideoItem, action: () -> Unit) {
        val submitted = submission
        val term = query
        actions.launch {
            fun current() = visibility.permitsMedia() && submitted == submission && query == term && !locked &&
                requestScope.isCurrent(context) && video in latestResults
            if (!current()) return@launch
            if (context.preferences.getBoolean(parentalControlEnabledKey, false)) {
                val row = try {
                    withContext(NzikDispatchers.DATA) { Database.songTable.findByIdDirect(video.key) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Timber.tag("ManualVideoSearch").w("Video eligibility unavailable (%s)", failure.javaClass.simpleName)
                    return@launch
                }
                val checked = OnlineSearchTrackRows(setOf(video.key), row?.let { mapOf(video.key to it) }.orEmpty())
                if (projectItemsPage(listOf(video), ContentType.All, true, checked).visibleItems.isEmpty()) return@launch
            }
            if (current()) action()
        }
    }
    val videoKeys = remember(results) { results.map(Innertube.VideoItem::key) }
    val videoLikeStates by remember(videoKeys) { LikeStateManager.getLikeStates(videoKeys) }
        .collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val menuLabel = stringResource(R.string.common_menu_label)
    SearchEmptyFeedback(query, results.isEmpty() && !failed, loading = loading || pending || continuation != null || forceShimmer)
    val navigationPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    GlassRippleProvider(glass) {
        SongMenuSurface(
            modifier = modifier,
            opaqueWhenNonGlass = true,
            header = {
                MenuSheetDragHandle()
                UnifiedSearchBar(
                    input = input,
                    onInputChanged = { input = it },
                    placeholderRes = R.string.search_title,
                    onClear = {
                        input = TextFieldValue()
                        query = ""
                    },
                    onSearch = submitSearch,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                )
            },
        ) {
            LazyColumn(
                Modifier.fillMaxWidth().fillMaxHeight().clipToBounds(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp, bottom = navigationPadding + 24.dp,
                ),
            ) {
                itemsIndexed(results, key = { _, video -> video.key }, contentType = { _, _ -> "video" }) { index, result ->
                    if (forceShimmer) {
                        LazyShimmer(rowFade) {
                            VideoItemPlaceholder(
                                thumbnailWidthDp = 128.dp,
                                thumbnailHeightDp = 72.dp,
                                video = result,
                            )
                        }
                    } else VideoItem(
                        video = result,
                        likeState = videoLikeStates[result.key],
                        thumbnailWidthDp = 128.dp,
                        thumbnailHeightDp = 72.dp,
                        modifier = Modifier.animateItem(fadeInSpec = null).then(rowFade.modifier(index)).clip(uiRoundnessShape()).combinedClickable(
                            enabled = !guestLocked && (binder != null || onVideoMenu != null),
                            onLongClickLabel = menuLabel,
                            onLongClick = onVideoMenu?.let { open ->
                                { withEligibleVideo(result) { open(result.asMediaItem.fromSurface(PlaybackSurface.Video)) } }
                            },
                            onClick = {
                                val playerBinder = binder ?: return@combinedClickable
                                withEligibleVideo(result) {
                                    playerBinder.stopRadio()
                                    playerBinder.player.forcePlay(result.asMediaItem.fromSurface(PlaybackSurface.Video))
                                    videoSession?.chooseMode(true)
                                    onDismiss()
                                }
                            },
                        ),
                        disableScrollingText = disableScrollingText,
                    )
                }
                if (loading || pending) {
                    items(if (results.isEmpty()) 8 else 3, key = { "manual-video-loading-$it" }, contentType = { "placeholder" }) {
                        LazyShimmer(rowFade) { VideoItemPlaceholder(thumbnailHeightDp = 72.dp, thumbnailWidthDp = 128.dp) }
                    }
                } else if (failed) {
                    item(key = "manual-video-error", contentType = "error") {
                        UiTextButton(onClick = { retry++ }, modifier = rowFade.modifier(results.size)) {
                            Text(stringResource(R.string.common_load_failed))
                            Text(stringResource(R.string.common_action_retry), Modifier.padding(start = 12.dp))
                        }
                    }
                } else {
                    val nextPage = continuation
                    if (nextPage != null && !forceShimmer) {
                        item(key = "manual-video-next-page", contentType = "continuation") {
                            LaunchedEffect(nextPage) { requestedPage = nextPage }
                        }
                    }
                }
            }
        }
    }
}

internal fun mergeManualVideos(
    current: List<Innertube.VideoItem>,
    page: List<Innertube.VideoItem>,
): List<Innertube.VideoItem> {
    val merged = current.associateByTo(linkedMapOf()) { it.key }
    for (video in page) {
        if (video.explicit || video.key !in merged) merged[video.key] = video
    }
    return merged.values.toList()
}

private suspend fun loadManualVideoPage(query: String, token: String?): Result<Innertube.ItemsPage<Innertube.VideoItem>?>? =
    if (token == null) {
        Innertube.searchPage(
            query = query,
            params = Innertube.SearchFilter.Video.value,
            fromMusicShelfRendererContent = Innertube.VideoItem::from,
        )
    } else {
        Innertube.searchPageContinuation(
            continuation = token,
            fromMusicShelfRendererContent = Innertube.VideoItem::from,
        )
    }
