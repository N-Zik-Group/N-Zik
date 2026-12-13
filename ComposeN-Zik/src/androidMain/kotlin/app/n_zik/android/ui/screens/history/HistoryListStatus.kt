package app.n_zik.android.ui.screens.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.OfflineContent
import app.n_zik.android.components.navigation.rememberPageChromeContentPadding
import app.n_zik.android.typography
import app.n_zik.android.ui.items.SongItemPlaceholders
import app.n_zik.android.utils.semiBold

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.HistoryListLoading(
    activity: Boolean,
    showOffline: Boolean,
    forceShimmer: Boolean,
    lazyListState: LazyListState,
    contentAlpha: () -> Float,
) {
    if (showOffline) {
        OfflineContent(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(rememberPageChromeContentPadding(topInsetProvider = { 0.dp }))
                .graphicsLayer { alpha = contentAlpha() }
        )
    } else {
        LazyColumn(
            state = lazyListState,
            contentPadding = rememberPageChromeContentPadding(topInsetProvider = { 0.dp }),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .graphicsLayer { if (!forceShimmer) alpha = contentAlpha() },
        ) {
            stickyHeader {
                HistorySectionTitle(
                    title = stringResource(R.string.calendar_today),
                    shimmer = true,
                )
            }
            if (activity) {
                items(4) { HistoryActivityPlaceholder() }
                stickyHeader { HistorySectionTitle(stringResource(R.string.calendar_yesterday), shimmer = true) }
                items(3) { HistoryActivityPlaceholder() }
            } else item { SongItemPlaceholders(count = 4) }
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
internal fun ColumnScope.HistoryListEmpty(contentAlpha: () -> Float) {
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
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
