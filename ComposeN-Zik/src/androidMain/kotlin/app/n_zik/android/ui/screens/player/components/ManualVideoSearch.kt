package app.n_zik.android.ui.screens.player.components

import app.n_zik.android.utils.PlaybackSurface
import app.n_zik.android.utils.fromSurface
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.MediaItem
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.components.glass.GlassRippleProvider
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.menu.MenuSheetDragHandle
import app.n_zik.android.components.menu.song.SongMenuSurface
import app.n_zik.android.components.search.UnifiedSearchBar
import app.n_zik.android.components.theme.AppearanceMenuSheet
import app.n_zik.android.components.ui.UiTextButton
import app.n_zik.android.core.database.LikeStateManager
import app.n_zik.android.listentogether.rememberListenTogetherGuestLock
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.ui.items.VideoItem
import app.n_zik.android.ui.items.VideoItemPlaceholder
import app.n_zik.android.ui.screens.searchresult.rememberItemsPageScope
import app.n_zik.android.components.search.SearchEmptyFeedback
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.disableScrollingTextKey
import app.n_zik.android.utils.forcePlay
import app.n_zik.android.utils.rememberPreference
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.searchPage
import app.n_zik.innertube.requests.searchPageContinuation
import app.n_zik.innertube.utils.from
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber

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
    var results by remember(query, submission, requestScope) { mutableStateOf(emptyList<Innertube.VideoItem>()) }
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
                if (requestScope.isCurrent(context)) loadPage(term, pageToken) else null
            }
            if (!requestScope.isCurrent(context)) return@LaunchedEffect
            if (result == null) error("Video search did not return a result")
            val page = result.getOrThrow()
            results = (results + page?.items.orEmpty()).distinctBy { it.key }
            pageToken?.let(completedPages::add)
            continuation = page?.continuation?.takeIf { it.isNotBlank() && it !in completedPages }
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
    val videoKeys = remember(results) { results.map(Innertube.VideoItem::key) }
    val videoLikeStates by remember(videoKeys) { LikeStateManager.getLikeStates(videoKeys) }
        .collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val menuLabel = stringResource(R.string.common_menu_label)
    SearchEmptyFeedback(query, results.isEmpty() && !failed, loading = loading || continuation != null || forceShimmer)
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
                items(results, key = { it.key }, contentType = { "video" }) { result ->
                    if (forceShimmer) {
                        VideoItemPlaceholder(
                            thumbnailWidthDp = 128.dp,
                            thumbnailHeightDp = 72.dp,
                            video = result,
                        )
                    } else VideoItem(
                        video = result,
                        likeState = videoLikeStates[result.key],
                        thumbnailWidthDp = 128.dp,
                        thumbnailHeightDp = 72.dp,
                        modifier = Modifier.animateItem().clip(uiRoundnessShape()).combinedClickable(
                            enabled = !guestLocked && (binder != null || onVideoMenu != null),
                            onLongClickLabel = menuLabel,
                            onLongClick = onVideoMenu?.let { open -> { open(result.asMediaItem.fromSurface(PlaybackSurface.Video)) } },
                            onClick = {
                                val playerBinder = binder ?: return@combinedClickable
                                playerBinder.stopRadio()
                                playerBinder.player.forcePlay(result.asMediaItem.fromSurface(PlaybackSurface.Video))
                                videoSession?.chooseMode(true)
                                onDismiss()
                            },
                        ),
                        disableScrollingText = disableScrollingText,
                    )
                }
                if (loading) {
                    items(if (results.isEmpty()) 8 else 3, key = { "manual-video-loading-$it" }, contentType = { "placeholder" }) {
                        VideoItemPlaceholder(thumbnailHeightDp = 72.dp, thumbnailWidthDp = 128.dp)
                    }
                } else if (failed) {
                    item(key = "manual-video-error", contentType = "error") {
                        UiTextButton(onClick = { retry++ }) {
                            Text(stringResource(R.string.common_load_failed))
                            Text(stringResource(R.string.common_action_retry), Modifier.padding(start = 12.dp))
                        }
                    }
                } else {
                    val nextPage = continuation
                    if (nextPage != null && !forceShimmer) {
                        item(key = "manual-video-next-page") {
                            LaunchedEffect(nextPage) { requestedPage = nextPage }
                        }
                    }
                }
            }
        }
    }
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
