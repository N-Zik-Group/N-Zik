package app.n_zik.android.feature.player.screen.components.video

import android.content.Context
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.options.ContentType
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.MediaVisibilitySnapshot
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.buttons.UiTextButton
import app.n_zik.android.design.glass.feedback.GlassRippleProvider
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.items.VideoItem
import app.n_zik.android.design.items.VideoItemPlaceholder
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.menu.sheet.MenuSheetDragHandle
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.theme.AppearanceMenuSheet
import app.n_zik.android.feature.library.songs.menu.SongMenuSurface
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.feature.search.components.bar.UnifiedSearchBar
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.paging.ItemsPageScope
import app.n_zik.android.feature.search.components.paging.OnlineSearchTrackRows
import app.n_zik.android.feature.search.components.paging.projectItemsPage
import app.n_zik.android.feature.search.components.paging.rememberItemsPageScope
import app.n_zik.android.feature.search.components.paging.rememberOnlineSearchTrackRows
import app.n_zik.android.playback.controls.forcePlay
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
    val queryState = rememberSaveable(initialQuery) { mutableStateOf(initialQuery.trim()) }
    var query by queryState
    val submissionState = remember { mutableStateOf(0) }
    var submission by submissionState
    val context = LocalContext.current.applicationContext
    val requestScope = rememberItemsPageScope(isSearch = true)
    val pages = remember(query, submission, requestScope) { ManualVideoPages(query) }
    val rawResults by pages::rawResults
    val loading by pages::loading
    val failed by pages::failed
    val continuation by pages::continuation
    val submitSearch = {
        if (input.text.isNotBlank()) {
            query = input.text.trim()
            submission++
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(query, submission, requestScope, pages.requestedPage, pages.retry) {
        pages.load(query, { requestScope.isCurrent(context) }, { visibility.permitsMedia() }, loadPage)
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
    val actions = key(query, submission, requestScope, binder) { rememberCoroutineScope() }
    val withEligibleVideo = videoActions(
        context, actions, visibility, requestScope, rememberUpdatedState(guestLocked),
        rememberUpdatedState(results), queryState, submissionState,
    )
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
                manualVideoFooter(pages, pending, forceShimmer, results.size, rowFade)
            }
        }
    }
}

private suspend fun eligibleVideo(
    context: Context,
    video: Innertube.VideoItem,
    current: () -> Boolean,
): Boolean {
    if (!current()) return false
    if (context.preferences.getBoolean(parentalControlEnabledKey, false)) {
        val row = try {
            withContext(NzikDispatchers.DATA) { Database.songTable.findByIdDirect(video.key) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Timber.tag("ManualVideoSearch").w("Video eligibility unavailable (%s)", failure.javaClass.simpleName)
            return false
        }
        val checked = OnlineSearchTrackRows(setOf(video.key), row?.let { mapOf(video.key to it) }.orEmpty())
        if (projectItemsPage(listOf(video), ContentType.All, true, checked).visibleItems.isEmpty()) return false
    }
    return current()
}

@Stable
private class ManualVideoPages(query: String) {
    var rawResults by mutableStateOf(emptyList<Innertube.VideoItem>())
    var continuation by mutableStateOf<String?>(null)
    var requestedPage by mutableStateOf<String?>(null)
    private val completedPages = mutableSetOf<String>()
    var retry by mutableStateOf(0)
    var failed by mutableStateOf(false)
    var loading by mutableStateOf(query.isNotBlank())

    suspend fun load(
        term: String,
        current: () -> Boolean,
        visible: () -> Boolean,
        loadPage: suspend (String, String?) -> Result<Innertube.ItemsPage<Innertube.VideoItem>?>?,
    ) {
        if (term.isBlank() || !current()) return
        val pageToken = requestedPage
        loading = true
        failed = false
        try {
            val result = withContext(NzikDispatchers.DATA) {
                if (visible() && current()) loadPage(term, pageToken) else null
            }
            if (!current()) return
            if (result == null) error("Video search did not return a result")
            append(pageToken, result.getOrThrow())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (!current()) return
            Timber.tag("ManualVideoSearch").w(error, "Could not load video search results")
            failed = true
        } finally {
            loading = false
        }
    }

    private fun append(pageToken: String?, page: Innertube.ItemsPage<Innertube.VideoItem>?) {
        rawResults = mergeManualVideos(rawResults, page?.items.orEmpty())
        val next = page?.continuation?.takeIf(String::isNotBlank)
        if (next != null && (next == pageToken || next in completedPages)) {
            failed = true
            return
        }
        pageToken?.let(completedPages::add)
        continuation = next
    }
}

private fun LazyListScope.manualVideoFooter(
    pages: ManualVideoPages,
    pending: Boolean,
    forceShimmer: Boolean,
    resultCount: Int,
    rowFade: ShimmerRows,
) {
    if (pages.loading || pending) {
        items(if (resultCount == 0) 8 else 3, key = { "manual-video-loading-$it" }, contentType = { "placeholder" }) {
            LazyShimmer(rowFade) { VideoItemPlaceholder(thumbnailHeightDp = 72.dp, thumbnailWidthDp = 128.dp) }
        }
    } else if (pages.failed) {
        item(key = "manual-video-error", contentType = "error") {
            UiTextButton(onClick = { pages.retry++ }, modifier = rowFade.modifier(resultCount)) {
                Text(stringResource(R.string.common_load_failed))
                Text(stringResource(R.string.common_action_retry), Modifier.padding(start = 12.dp))
            }
        }
    } else {
        val nextPage = pages.continuation
        if (nextPage != null && !forceShimmer) {
            item(key = "manual-video-next-page", contentType = "continuation") {
                LaunchedEffect(nextPage) { pages.requestedPage = nextPage }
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

private fun videoActions(
    context: Context,
    actions: CoroutineScope,
    visibility: MediaVisibilitySnapshot,
    requestScope: ItemsPageScope,
    locked: State<Boolean>,
    latestResults: State<List<Innertube.VideoItem>>,
    query: State<String>,
    submission: State<Int>,
): (Innertube.VideoItem, () -> Unit) -> Unit = { video, action ->
    val submitted = submission.value
    val term = query.value
    actions.launch {
        val eligible = eligibleVideo(context, video) {
            visibility.permitsMedia() && submitted == submission.value && query.value == term && !locked.value &&
                requestScope.isCurrent(context) && video in latestResults.value
        }
        if (eligible) action()
    }
}
