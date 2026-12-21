@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.home.screen.feed

import app.n_zik.android.design.state.saveable.TolerantEnumStateSaver

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.design.pullrefresh.OfflineGatedPullRefresh
import app.n_zik.android.integration.youtubelogin.isYouTubeLoggedIn
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.design.state.persist.LocalPersistMap
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.enums.Countries
import app.n_zik.android.data.settings.options.LocalRecommendationsNumber
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.playEventsTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.selectedCountryCodeKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.queue
import app.n_zik.android.feature.home.screen.feed.state.quickPicksResetRevision
import app.n_zik.android.feature.home.screen.feed.state.rememberHomeFeedState
import app.n_zik.android.feature.home.screen.loading.HomeInitialLoadEffect
import app.n_zik.android.feature.home.screen.feed.content.HomeFeedContent
import app.n_zik.android.data.settings.options.LOCAL_RECOMMENDATIONS_NUMBER_KEY

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@ExperimentalTextApi
@SuppressLint("SuspiciousIndentation")
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalComposeUiApi
@UnstableApi
@Composable
fun HomeFeed(
    navController: NavController,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onSearchClick: () -> Unit,
    onMoodClick: (mood: Innertube.Mood.Item) -> Unit,
    onChipClick: (chip: Innertube.Chip) -> Unit,
    onSettingsClick: () -> Unit,
    topContentInsetProvider: () -> Dp = { 0.dp },
) {
    val resetRevision = LocalPersistMap.current?.let { quickPicksResetRevision(it).intValue } ?: 0
    key(resetRevision) {
        val preview = LocalThemePreview.current
        val windowInsets = LocalPlayerAwareWindowInsets.current
        val context = LocalContext.current
        val isOnline = if (preview != null) true else NetworkQualityHelper.isNetworkAvailableComposable(context).value

        var playEventType by rememberPreference(playEventsTypeKey, PlayEventsType.MostPlayed)
        var selectedCountryCode by rememberPreference(selectedCountryCodeKey, Countries.ZZ)
        val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
        val localCount = rememberLocalRecommendationCount()

        val state = rememberHomeFeedState(
            playEventType = playEventType,
            selectedCountryCode = selectedCountryCode,
            parentalControlEnabled = parentalControlEnabled,
            localCount = localCount,
            resetRevision = resetRevision,
        )

        var lastPlayEventType by rememberSaveable(saver = TolerantEnumStateSaver(playEventType)) { mutableStateOf(playEventType) }
        var lastSelectedCountry by rememberSaveable(saver = TolerantEnumStateSaver(selectedCountryCode)) { mutableStateOf(selectedCountryCode) }
        var currentYouTubeLoggedIn by rememberSaveable { mutableStateOf(false) }

        if (preview == null) HomeInitialLoadEffect(
            stateKey = state,
            resolveLoggedIn = { withContext(NzikDispatchers.DATA) { isYouTubeLoggedIn() } },
            onLoggedInResolved = { currentYouTubeLoggedIn = it },
            load = {
                val invalidate = playEventType != lastPlayEventType || selectedCountryCode != lastSelectedCountry
                lastPlayEventType = playEventType
                lastSelectedCountry = selectedCountryCode
                state.load(invalidate = invalidate)
            },
        )

        val fetchedHome = state.homePageResult.value?.getOrNull()
        LaunchedEffect(state, state.loadedData.value, fetchedHome) {
            val page = state.homePageInit.value ?: return@LaunchedEffect
            if (!state.loadedData.value || !state.isCurrentAccount()) return@LaunchedEffect
            val itemsToFetch = page.sections.flatMap { it.items }
                .filterIsInstance<Innertube.VideoItem>()
                .filter { it.durationText == null }
                .map { it.key }
                .distinct()
            if (itemsToFetch.isEmpty()) return@LaunchedEffect

            val durations = withContext(NzikDispatchers.DATA) {
                Innertube.queue(videoIds = itemsToFetch)?.getOrNull()
                    ?.associate { it.key to it.durationText }.orEmpty()
            }
            if (durations.isNotEmpty() && state.homePageInit.value === page && state.isCurrentAccount()) {
                state.homePageInit.value = page.copy(sections = page.sections.map { section ->
                    section.copy(items = section.items.map { item ->
                        when (item) {
                            is Innertube.VideoItem -> durations[item.key]?.let { item.copy(durationText = it) } ?: item
                            is Innertube.SongItem -> durations[item.key]?.let { item.copy(durationText = it) } ?: item
                            else -> item
                        }
                    })
                })
            }
        }

        val scrollState = rememberLazyListState()

        LaunchedEffect(state.refreshKey.value) {
            if (state.refreshKey.value > 0) {
                scrollState.animateScrollToItem(0)
            }
        }

        OfflineGatedPullRefresh(
            isOnline = isOnline,
            isRefreshing = state.refreshing.value,
            onRefresh = { if (preview == null) state.refresh() }
        ) {
            HomeFeedContent(
                state = state,
                scrollState = scrollState,
                isOnline = isOnline,
                refresh = { if (preview == null) state.refresh(manual = false) },
                navController = navController,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onPlaylistClick = onPlaylistClick,
                onSearchClick = onSearchClick,
                onMoodClick = onMoodClick,
                onChipClick = onChipClick,
                onSettingsClick = onSettingsClick,
                onPlayEventTypeChange = { playEventType = it },
                onSelectedCountryCodeChange = { selectedCountryCode = it },
                currentYouTubeLoggedIn = currentYouTubeLoggedIn,
                playEventType = playEventType,
                selectedCountryCode = selectedCountryCode,
                parentalControlEnabled = parentalControlEnabled,
                windowInsets = windowInsets,
                topContentInsetProvider = topContentInsetProvider,
            )
        }
    }
}

@Composable
internal fun rememberLocalRecommendationCount(): Int {
    val number by rememberPreference(LOCAL_RECOMMENDATIONS_NUMBER_KEY, LocalRecommendationsNumber.SixQ)
    return number.value
}
