package app.n_zik.android.design.loading

import android.content.Context
import android.os.Looper
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.core.content.edit
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import app.n_zik.android.feature.home.screen.feed.content.HomeFeedContent
import app.n_zik.android.feature.home.screen.feed.sections.showQuickAccessKey
import app.n_zik.android.feature.home.screen.feed.state.HomeFeedState
import app.n_zik.android.enums.Countries
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.models.Artist
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.BrowseEndpoint
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.Thumbnail
import app.n_zik.innertube.requests.discovery.HomePage

@OptIn(
    ExperimentalAnimationApi::class,
    ExperimentalComposeUiApi::class,
    ExperimentalFoundationApi::class,
    ExperimentalTextApi::class,
)
@UnstableApi
internal class OfflineQuickPicksScenarios(
    private val composeRule: ComposeContentTestRule,
    private val appearance: Appearance,
    private val offlineMessage: String,
    private val tipsTitle: String,
    private val mixedForYouTitle: String,
) {

    /**
     * Bounded real-time wait that also idles Robolectric's paused main looper: the
     * ViewModel coroutines (Main) and the Room queries (real NzikDispatchers.DATA
     * threads) run off the test thread, so the condition must be re-checked against
     * real time, not the compose main clock.
     */
    fun waitUntilReal(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(50)
        }
        assertTrue("condition not met within ${timeoutMs}ms", condition())
    }

    /**
     * Compose variant of [waitUntilReal]: besides idling the main looper it must also
     * advance the fake main clock — recompositions and the `LaunchedEffect` restarts
     * (the fetch effects, the offline→online transition) only fire on a frame, which a
     * plain looper idle never produces (same rationale as
     * `RescueScreenProcessStatusTest.awaitStatus`).
     */
    fun composeWaitUntil(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            composeRule.mainClock.advanceTimeBy(250)
            composeRule.waitForIdle()
            if (condition()) return
            Thread.sleep(25)
        }
        assertTrue("condition not met within ${timeoutMs}ms", condition())
    }

    /** Absence check — `onAllNodesWithText` never throws (unlike `onNodeWithText`). */
    fun assertNoText(text: String, description: String) {
        assertTrue(
            description,
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty(),
        )
    }

    private fun artistItem(): Innertube.ArtistItem =
        Innertube.ArtistItem(
            info = Innertube.Info(
                name = "Test Artist",
                endpoint = NavigationEndpoint.Endpoint.Browse(browseId = "artist-1"),
            ),
            subscribersCountText = null,
            thumbnail = Thumbnail(url = "https://i.ytimg.com/vi/artist-1/hqdefault.jpg", height = null, width = null),
        )

    /** A YTM home page holding one populated "Mixed for you" section. */
    private fun mixedForYouPage(): HomePage =
        HomePage(
            sections = listOf(
                HomePage.Section(
                    title = "Mixed for you",
                    label = null,
                    thumbnail = null,
                    endpoint = BrowseEndpoint(browseId = "FEmusic_mixed_for_you"),
                    items = listOf(artistItem()),
                )
            ),
            chips = emptyList(),
        )

    /**
     * [HomeFeedState] with plain states (no DataStore persistence): the
     * content composable never calls load()/refresh() itself — the screen-level
     * `refresh` lambda is what the tests observe.
     */
    private fun quickPicksState(loadedData: Boolean, homePageInit: HomePage?): HomeFeedState =
        HomeFeedState(
            trendingList = mutableStateOf(emptyList()),
            trending = mutableStateOf(null),
            trendingInit = null,
            relatedPageResult = mutableStateOf(null),
            discoverPageResult = mutableStateOf(null),
            discoverPageInit = mutableStateOf(null),
            homePageResult = mutableStateOf(null),
            homePageInit = mutableStateOf(homePageInit),
            chartsPageResult = mutableStateOf(null),
            chartsPageInit = mutableStateOf(null),
            loadedQuickPicks = mutableStateOf(true),
            loadedData = mutableStateOf(loadedData),
            playEventType = PlayEventsType.MostPlayed,
            selectedCountryCode = Countries.ZZ,
            parentalControlEnabled = false,
            localCount = 6,
            recommendations = mutableStateOf(emptyList()),
            ytmQuickPicks = mutableStateOf(emptyList()),
            refreshing = mutableStateOf(false),
            refreshKey = mutableIntStateOf(0),
        )

    private fun quickPicksContent(
        isOnline: Boolean,
        state: HomeFeedState,
        refresh: () -> Unit = {},
    ) {
        // Each scenario advances the frames needed by its own shelf.
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                HomeFeedContent(
                    state = state,
                    scrollState = rememberLazyListState(),
                    isOnline = isOnline,
                    refresh = refresh,
                    navController = mockk<NavController>(relaxed = true),
                    onAlbumClick = {},
                    onArtistClick = {},
                    onPlaylistClick = {},
                    onSearchClick = {},
                    onMoodClick = {},
                    onChipClick = {},
                    onSettingsClick = {},
                    onPlayEventTypeChange = {},
                    onSelectedCountryCodeChange = {},
                    currentYouTubeLoggedIn = false,
                    playEventType = PlayEventsType.MostPlayed,
                    selectedCountryCode = Countries.ZZ,
                    parentalControlEnabled = false,
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        composeRule.waitForIdle()
    }

    fun quickPicksOfflineShowsTheMessageInsteadOfTheYtmSections() {
        quickPicksContent(
            isOnline = false,
            state = quickPicksState(loadedData = true, homePageInit = mixedForYouPage()),
        )

        composeRule.onNodeWithText(offlineMessage).assertIsDisplayed()
        // The local "For You" header renders directly — it needs no network.
        composeRule.onNodeWithText(tipsTitle).assertIsDisplayed()
        // The YTM section (and its shimmer) is gone, replaced by the message.
        assertNoText(mixedForYouTitle, "the YTM section (and its shimmer) must be replaced by the message")
    }

    fun quickPicksOnlineWithLoadedDataShowsTheContent() {
        // The same artist can also appear in Quick Access. Assert the Mixed for you card itself.
        ApplicationProvider.getApplicationContext<Context>().preferences.edit { putBoolean(showQuickAccessKey, false) }
        quickPicksContent(
            isOnline = true,
            state = quickPicksState(loadedData = true, homePageInit = mixedForYouPage()),
        )

        composeWaitUntil(10_000) {
            composeRule.onAllNodesWithText("Test Artist").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Test Artist").assertIsDisplayed()
        assertNoText(offlineMessage, "online with loaded data must not show the offline message")
    }

    fun quickPicksOnlineWhileLoadingKeepsTheShimmer() {
        quickPicksContent(
            isOnline = true,
            state = quickPicksState(loadedData = false, homePageInit = null),
        )

        composeRule.onNodeWithText(mixedForYouTitle).assertIsDisplayed()
        assertNoText(offlineMessage, "online while loading must keep the shimmer, not the message")
    }

    fun quickPicksReconnectTriggersRefreshOnceAndHidesTheMessage() {
        var isOnline by mutableStateOf(false)
        var refreshCount = 0

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                HomeFeedContent(
                    state = quickPicksState(loadedData = true, homePageInit = mixedForYouPage()),
                    scrollState = rememberLazyListState(),
                    isOnline = isOnline,
                    refresh = { refreshCount++ },
                    navController = mockk<NavController>(relaxed = true),
                    onAlbumClick = {},
                    onArtistClick = {},
                    onPlaylistClick = {},
                    onSearchClick = {},
                    onMoodClick = {},
                    onChipClick = {},
                    onSettingsClick = {},
                    onPlayEventTypeChange = {},
                    onSelectedCountryCodeChange = {},
                    currentYouTubeLoggedIn = false,
                    playEventType = PlayEventsType.MostPlayed,
                    selectedCountryCode = Countries.ZZ,
                    parentalControlEnabled = false,
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        composeRule.waitForIdle()

        // Composed offline from the start: no refresh on the initial composition.
        assertEquals(0, refreshCount)
        composeRule.onNodeWithText(offlineMessage).assertIsDisplayed()

        composeRule.runOnIdle { isOnline = true }
        composeWaitUntil(10_000) { refreshCount == 1 }

        assertEquals(
            "the offline→online transition must trigger exactly one refresh",
            1,
            refreshCount,
        )
        assertNoText(offlineMessage, "the offline message must disappear after the reconnect")
    }
}
