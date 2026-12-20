package app.n_zik.android.ui.screens.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.components.ui.buttons.UiRetryButton
import app.n_zik.android.components.ui.loading.ShimmerHost
import app.n_zik.android.components.ui.loading.ShimmerTransition
import app.n_zik.android.ui.items.SongItemPlaceholders
import app.n_zik.android.ui.screens.history.activity.HistoryActivityPlaceholder
import app.n_zik.android.ui.screens.history.activity.HistoryView
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.utils.semiBold

@Composable
internal fun rememberHistoryListState(view: HistoryView, forceShimmer: Boolean): LazyListState =
    remember(view, forceShimmer) { LazyListState() }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HistoryListLoading(
    transition: ShimmerTransition,
    loading: Boolean,
    view: HistoryView,
    forceShimmer: Boolean,
    contentAlpha: () -> Float,
    knownRows: (LazyListScope.() -> Unit)?,
) {
    transition.Placeholder(Modifier.fillMaxSize()) {
        // Preserve the measured preview through its exit without retaining an old data snapshot.
        var lastPreview by remember(view) { mutableStateOf(forceShimmer) }
        if (loading) SideEffect { lastPreview = forceShimmer }
        val preview = if (loading) forceShimmer else lastPreview
        ShimmerHost {
            LazyColumn(
                state = rememberHistoryListState(view, preview),
                userScrollEnabled = false,
                contentPadding = rememberPageChromeContentPadding(topInsetProvider = { 0.dp }),
                modifier = Modifier.fillMaxSize().graphicsLayer { if (!preview) alpha = contentAlpha() },
            ) {
                if (preview && knownRows != null) {
                    knownRows()
                } else {
                    stickyHeader(key = "today") {
                        HistorySectionTitle(stringResource(R.string.calendar_today), shimmer = true)
                    }
                    if (view == HistoryView.Activity) {
                        items(4, key = { "today:$it" }, contentType = { "activity" }) { HistoryActivityPlaceholder() }
                        stickyHeader(key = "yesterday") {
                            HistorySectionTitle(stringResource(R.string.calendar_yesterday), shimmer = true)
                        }
                        items(3, key = { "yesterday:$it" }, contentType = { "activity" }) { HistoryActivityPlaceholder() }
                    } else {
                        item(key = "songs", contentType = "songs") { SongItemPlaceholders(count = 4) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HistoryListFailure(
    lazyListState: LazyListState,
    savedSearchSection: @Composable () -> Unit,
    showRetry: Boolean,
    failureContent: @Composable (Modifier) -> Unit,
) {
    LazyColumn(
        state = lazyListState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = rememberPageChromeContentPadding(topInsetProvider = { 0.dp }),
    ) {
        item(key = "search_history") { savedSearchSection() }
        if (showRetry) item(key = "history_error") {
            failureContent(Modifier.fillParentMaxSize())
        }
    }
}

@Composable
internal fun HistoryListEmpty(contentAlpha: () -> Float) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(rememberPageChromeContentPadding(topInsetProvider = { 0.dp }))
            .graphicsLayer { alpha = contentAlpha() },
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = stringResource(R.string.common_empty_items),
            style = typography().m.semiBold.copy(
                color = colorPalette().textSecondary
            )
        )
    }
}

@Composable
internal fun HistoryRetryStatus(
    modifier: Modifier,
    youtube: Boolean,
    online: Boolean,
    removalFailed: Boolean,
    incomplete: Boolean,
    retry: () -> Unit,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        BasicText(
            text = stringResource(when {
                !youtube -> R.string.common_load_failed
                !online -> R.string.common_load_failed_no_connection
                removalFailed -> R.string.history_youtube_remove_failed
                incomplete -> R.string.history_youtube_incomplete
                else -> R.string.common_load_failed
            }),
            style = typography().m.semiBold.copy(color = colorPalette().textSecondary),
            modifier = Modifier.padding(bottom = 12.dp),
        )
        UiRetryButton(onClick = retry)
    }
}
