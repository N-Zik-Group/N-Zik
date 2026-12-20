package app.n_zik.android.components.ui.screens.home.feed.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import timber.log.Timber
import app.n_zik.android.components.ui.screens.home.auto.AutoHomePages
import app.n_zik.android.components.ui.screens.home.auto.publishAutoHomePages

@UnstableApi
@Composable
internal fun HomeFeedOnlineEffects(
    state: HomeFeedState,
    isOnline: Boolean,
    isPreview: Boolean,
    refresh: () -> Unit,
) {
    if (!isPreview && isOnline) {
        val context = LocalContext.current
        val pages = AutoHomePages(
            state.homePageInit.value,
            state.discoverPageInit.value,
            state.chartsPageInit.value,
            state.relatedPageResult.value?.getOrNull(),
        )
        LaunchedEffect(state, pages) {
            publishAutoHomePages(context, state, pages)
        }
    }

    // Recover online shelves without resetting the content already on screen.
    var wasOnline by remember { mutableStateOf(true) }
    LaunchedEffect(isOnline) {
        if (isOnline && !wasOnline) {
            Timber.tag("HomeFeed").d("Network restored, refreshing Quick Picks")
            refresh()
        }
        wasOnline = isOnline
    }
}
