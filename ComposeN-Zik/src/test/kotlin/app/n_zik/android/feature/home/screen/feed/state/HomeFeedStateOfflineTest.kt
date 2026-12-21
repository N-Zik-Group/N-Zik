package app.n_zik.android.feature.home.screen.feed.state

import app.n_zik.android.data.recommendations.currentHomeAccountIdentity
import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.enums.Countries
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.models.Song
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.integration.youtubelogin.isYouTubeLoggedIn
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.EventTable
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.discovery.chartsPageComplete
import app.n_zik.innertube.requests.discovery.discoverPage
import app.n_zik.innertube.requests.discovery.HomePage
import app.n_zik.innertube.requests.discovery.relatedPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import app.n_zik.android.data.recommendations.HomeAccountIdentity
import app.n_zik.android.data.recommendations.quickPicksAccountIdentity

/**
 * Robolectric unit tests for the offline gating in [HomeFeedState]:
 * while the network is down, load/refresh must run the local-only phase (event
 * table) and skip the charts, discover, quick-picks and home-page requests —
 * while still marking the load as done (loadedData is what the revisit skip
 * consumes) and without flashing the pull-to-refresh indicator.
 *
 * The trending related page is the one intentional exception: the local phase
 * still requests it (seeded by the local trending song, or the app's fallback
 * seed when the history is empty) and handles its offline failure — pinned by
 * `verify(exactly = 1)`. The other network functions are stubbed to fail, so
 * any accidental call would show up as a failure result in addition to
 * breaking the `verify(exactly = 0)` assertions.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeFeedStateOfflineTest {

    private lateinit var app: Application
    private lateinit var eventTable: EventTable

    private val offlineError = RuntimeException("network disabled in this test")

    /**
     * MockK's suspend stubbing unwraps a `returns` value that is itself a
     * kotlin.Result one level — wrap the intended failure in an extra
     * Result.success so a (disallowed) call returns the intended failure
     * result (same trick as QuickPicksBrowseHandlerTest.relatedPageResult).
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T> offlineFailureStub(value: Result<T>): T = Result.success(value) as T

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns app
        Dependencies.init(mainApplication)

        // Real isNetworkConnected against the shadow ConnectivityManager: the
        // default shadow state holds an active network with no INTERNET
        // capability (reads as offline — the same premise NetworkGateTest
        // relies on), set explicitly so the test does not depend on defaults.
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        shadowOf(cm).setNetworkCapabilities(
            checkNotNull(cm.activeNetwork) { "the shadow must hold a default active network" },
            caps,
        )

        eventTable = mockk()
        every { eventTable.findSongsMostPlayedBetween(any(), any(), any()) } returns flowOf(emptyList())
        mockkObject(Database)
        every { Database.eventTable } returns eventTable

        // The Innertube request functions are top-level extensions — mock them
        // through their file facades, not through the Innertube object.
        mockkStatic("app.n_zik.innertube.requests.discovery.ChartsPageCompleteKt")
        coEvery { Innertube.chartsPageComplete(any()) } returns offlineFailureStub(Result.failure(offlineError))
        mockkStatic("app.n_zik.innertube.requests.discovery.DiscoverPageKt")
        coEvery { Innertube.discoverPage(forceRefresh = any()) } returns offlineFailureStub(Result.failure(offlineError))
        mockkStatic("app.n_zik.innertube.requests.discovery.RelatedPageKt")
        coEvery { Innertube.relatedPage(any(), any()) } returns offlineFailureStub(Result.failure(offlineError))

        mockkObject(YtMusic)
        coEvery { YtMusic.getHomePage(any(), any(), any()) } returns offlineFailureStub(Result.failure(offlineError))
        coEvery { YtMusic.getHomeFirstPage(any()) } returns offlineFailureStub(Result.failure(offlineError))

        // isYouTubeLoggedIn() reads EncryptedSharedPreferences (AndroidKeyStore —
        // unavailable on the Robolectric JVM); the offline load never needs a
        // logged-in session.
        mockkStatic("app.n_zik.android.integration.youtubelogin.YouTubeLoginStateKt")
        every { isYouTubeLoggedIn() } returns false
        // Account identity also reads the encrypted cookie; JVM tests substitute
        // isolated preferences because AndroidKeyStore is unavailable here.
        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
        every { any<Context>().encryptedPreferences } returns
            app.getSharedPreferences("quick_picks_offline_auth", Context.MODE_PRIVATE)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    /** A fresh state instance: plain mutable states stand in for the persisted ones. */
    private fun newState(account: HomeAccountIdentity = currentHomeAccountIdentity()) = HomeFeedState(
        trendingList = mutableStateOf(emptyList()),
        trending = mutableStateOf(null),
        trendingInit = null,
        relatedPageResult = mutableStateOf(null),
        discoverPageResult = mutableStateOf(null),
        discoverPageInit = mutableStateOf(null),
        homePageResult = mutableStateOf(null),
        homePageInit = mutableStateOf(null),
        chartsPageResult = mutableStateOf(null),
        chartsPageInit = mutableStateOf(null),
        loadedQuickPicks = mutableStateOf(false),
        loadedData = mutableStateOf(false),
        playEventType = PlayEventsType.MostPlayed,
        selectedCountryCode = Countries.FR,
        parentalControlEnabled = false,
        localCount = 10,
        recommendations = mutableStateOf(emptyList()),
        ytmQuickPicks = mutableStateOf(emptyList()),
        refreshing = mutableStateOf(false),
        refreshKey = mutableIntStateOf(0),
        account = account,
    )

    /**
     * The companion-level sharedLoadJob outlives each state instance
     * (single-flight load), so a test that starts a load/refresh settles it
     * before finishing — otherwise the next test's load would only mark a
     * deferred refresh instead of running.
     */
    private fun settleSharedLoad() {
        Thread.sleep(SETTLE_MS)
    }

    private fun awaitLocalPhase(state: HomeFeedState, timeoutMs: Long = 10_000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (state.loadedQuickPicks.value) return
            Thread.sleep(25)
        }
        fail("local phase (loadedQuickPicks) not reached within ${timeoutMs}ms")
    }

    private fun verifyNetworkPhasesSkipped() {
        // MockK's verify lambda is not suspend — runBlocking lets the suspend
        // calls be recorded inside it (AGENTS.md runBlocking exception).
        verify(exactly = 0) {
            runBlocking {
                Innertube.chartsPageComplete(any())
                Innertube.discoverPage(forceRefresh = any())
            }
        }
        verify(exactly = 0) {
            runBlocking {
                YtMusic.getHomeFirstPage(any())
                YtMusic.getHomePage(any(), any(), any())
            }
        }
    }

    @Test
    fun `invalidation restarts observation after clearing an unchanged database snapshot`() {
        settleSharedLoad()
        val songs = MutableStateFlow<List<Song>>(emptyList())
        every { eventTable.findSongsMostPlayedBetween(any(), any(), any()) } returns songs
        val state = newState()
        // runBlocking adapts the suspend loadData entry point to JUnit 4.
        runBlocking { state.loadData() }
        awaitLocalPhase(state)

        state.load(invalidate = true)

        awaitLocalPhase(state)
        assertTrue(state.loadedQuickPicks.value)
        settleSharedLoad()
    }

    @Test
    fun `constructing an unused replacement leaves the committed observer running`() {
        settleSharedLoad()
        val songs = MutableStateFlow<List<Song>>(emptyList())
        every { eventTable.findSongsMostPlayedBetween(any(), any(), any()) } returns songs
        val state = newState()
        // runBlocking adapts the suspend loadData entry point to JUnit 4.
        runBlocking { state.loadData() }
        awaitLocalPhase(state)

        newState()
        songs.value = listOf(Song(
            id = "updated", title = "Updated", durationText = null, thumbnailUrl = null,
            likedAt = null, totalPlayTimeMs = 1000,
        ))
        val deadline = System.currentTimeMillis() + 10_000
        while (state.trending.value?.id != "updated" && System.currentTimeMillis() < deadline) {
            Thread.sleep(25)
        }
        assertEquals("updated", state.trending.value?.id)
    }

    @Test
    fun `local picks are ready while the related request is still suspended`() {
        settleSharedLoad()
        val relatedStarted = CompletableDeferred<Unit>()
        val releaseRelated = CompletableDeferred<Unit>()
        coEvery { Innertube.relatedPage(any(), any()) } coAnswers {
            relatedStarted.complete(Unit)
            releaseRelated.await()
            offlineFailureStub(Result.failure(offlineError))
        }
        val state = newState()
        try {
            // runBlocking adapts the suspend test entry points to JUnit 4.
            runBlocking {
                state.loadData()
                withTimeout(10_000) { relatedStarted.await() }
            }
            assertTrue(state.loadedQuickPicks.value)
            assertNull(state.relatedPageResult.value)
        } finally {
            releaseRelated.complete(Unit)
        }
        settleSharedLoad()
    }

    @Test
    fun `offline loadData skips the network phases and marks the load done without home data`() {
        settleSharedLoad()
        val state = newState()
        // runBlocking is forced by the suspend test entry point (AGENTS.md
        // runBlocking exception).
        val loaded = runBlocking { state.loadData() }

        assertTrue(loaded)
        awaitLocalPhase(state)
        assertTrue("an offline load must still count as done", state.loadedData.value)
        assertNull("the offline load must not fabricate home page data", state.homePageInit.value)
        verifyNetworkPhasesSkipped()
        // The local phase did run: the event table flow was queried, and the
        // related page was requested with the fallback seed (the event table
        // is empty, so there is no local trending song to seed from).
        verify(exactly = 1) { eventTable.findSongsMostPlayedBetween(any(), any(), any()) }
        verify(exactly = 1, timeout = 10_000) {
            runBlocking { Innertube.relatedPage(any(), any()) }
        }
    }

    @Test
    fun `offline load never flashes the refreshing indicator`() {
        settleSharedLoad()
        val state = newState()
        state.load()

        var everRefreshing = false
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            if (state.refreshing.value) everRefreshing = true
            if (state.loadedData.value && !state.refreshing.value) break
            Thread.sleep(20)
        }
        settleSharedLoad()

        assertFalse(
            "an offline (local-only) load must not flash the pull-to-refresh indicator",
            everRefreshing,
        )
        assertTrue(state.loadedData.value)
        assertTrue(state.loadedQuickPicks.value)
        verifyNetworkPhasesSkipped()
    }

    @Test
    fun `offline refresh retains the cached online page while rerunning the local loads`() {
        settleSharedLoad()
        val state = newState()
        // Pre-seed as if a previous online load had populated the persisted state.
        val cachedHome = HomePage(
            sections = listOf(HomePage.Section("Charts", null, null, null, emptyList())),
            chips = null,
        )
        state.homePageInit.value = cachedHome
        state.trendingList.value = listOf(
            Song(
                id = "seed-1",
                title = "Seeded",
                durationText = null,
                thumbnailUrl = "https://i.ytimg.com/vi/s1/hqdefault.jpg",
                likedAt = null,
                totalPlayTimeMs = 1000,
            ),
        )
        state.loadedData.value = true
        state.loadedQuickPicks.value = true

        state.refresh()

        assertEquals(1, state.refreshKey.value)
        assertEquals(cachedHome, state.homePageInit.value)
        assertTrue(state.loadedData.value)
        assertTrue(state.loadedQuickPicks.value)

        awaitLocalPhase(state)
        assertEquals(cachedHome, state.homePageInit.value)
        assertTrue("the offline reload must mark the load done", state.loadedData.value)
        verifyNetworkPhasesSkipped()
        settleSharedLoad()
    }

    private fun enableNetwork() {
        val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        shadowOf(manager).setNetworkCapabilities(checkNotNull(manager.activeNetwork), capabilities)
    }

    @Test
    fun `a cancelled discovery request does not leave Home loading`() {
        enableNetwork()
        coEvery { Innertube.discoverPage(forceRefresh = any()) } throws
            CancellationException("YouTube Explore session changed")
        val home = HomePage(sections = emptyList(), chips = emptyList())
        coEvery { YtMusic.getHomePage(any(), any(), any()) } returns Result.success(home)
        val state = newState()
        state.relatedPageResult.value = Result.failure(offlineError)

        // runBlocking adapts the suspend loadData entry point to JUnit 4.
        runBlocking { state.loadData() }

        assertTrue(state.discoverPageResult.value?.exceptionOrNull() is CancellationException)
        assertEquals(home, state.homePageResult.value?.getOrThrow())
        assertEquals(home, state.homePageInit.value)
        coVerify(exactly = 1) { YtMusic.getHomePage(any(), any(), any()) }
        assertTrue(state.loadedData.value)
        awaitLocalPhase(state)
    }

    @Test
    fun `a Home cache hit still retries failed Charts and Discover shelves`() {
        enableNetwork()
        val charts = mockk<Innertube.ChartsPage>()
        val discover = mockk<Innertube.DiscoverPage>()
        coEvery { Innertube.chartsPageComplete(any()) } returns Result.success(charts)
        coEvery { Innertube.discoverPage(forceRefresh = any()) } returns Result.success(discover)
        val cachedHome = HomePage(emptyList(), null)
        val state = newState()
        state.homePageInit.value = cachedHome
        state.homePageResult.value = Result.success(cachedHome)
        state.loadedData.value = true
        state.relatedPageResult.value = Result.success(null)
        state.chartsPageResult.value = Result.failure(offlineError)
        state.discoverPageResult.value = Result.failure(offlineError)
        assertTrue(state.hasVisibleLoadFailure())

        assertTrue(runBlocking { state.loadData() })

        assertEquals(cachedHome, state.homePageInit.value)
        assertEquals(charts, state.chartsPageInit.value)
        assertEquals(discover, state.discoverPageInit.value)
        assertFalse(state.hasVisibleLoadFailure())
        coVerify(exactly = 0) { YtMusic.getHomePage(any(), any(), any()) }
    }

    @Test
    fun `Home publishes a shelf before continuation and keeps earlier results on interruption`() {
        enableNetwork()
        val state = newState()
        state.relatedPageResult.value = Result.success(null)
        state.chartsPageResult.value = Result.success(null)
        state.discoverPageResult.value = Result.success(null)
        val first = HomePage(
            listOf(HomePage.Section("Received", null, null, null, emptyList())),
            emptyList(), isComplete = false,
        )
        var visibleBeforeReturn = false
        coEvery { YtMusic.getHomePage(any(), any(), any()) } coAnswers {
            thirdArg<(HomePage) -> Unit>()(first)
            visibleBeforeReturn = state.homePageInit.value == first && state.homePageResult.value == null
            throw offlineError
        }
        // runBlocking adapts the suspend loadData entry point to JUnit 4.
        runBlocking { state.loadData() }
        assertTrue(visibleBeforeReturn)
        assertEquals(first, state.homePageInit.value)
        assertTrue(state.hasVisibleLoadFailure())
        assertFalse(state.loadedData.value)
        coVerify(exactly = 3) { YtMusic.getHomePage(any(), any(), any()) }
    }

    @Test
    fun `Home with unfinished pagination stays retryable after the last automatic attempt`() {
        enableNetwork()
        val incomplete = HomePage(emptyList(), emptyList(), isComplete = false)
        coEvery { YtMusic.getHomePage(any(), any(), any()) } returns Result.success(incomplete)
        val state = newState()
        state.relatedPageResult.value = Result.success(null)
        state.chartsPageResult.value = Result.success(null)
        state.discoverPageResult.value = Result.success(null)

        assertTrue(runBlocking { state.loadData() })

        assertEquals(incomplete, state.homePageInit.value)
        assertFalse(state.loadedData.value)
        assertTrue(state.hasVisibleLoadFailure())
        coVerify(exactly = 3) { YtMusic.getHomePage(any(), any(), any()) }
    }

    @Test
    fun `a pull clears the loaded feed but reconnect keeps it`() {
        settleSharedLoad()
        enableNetwork()

        val cachedHome = HomePage(sections = emptyList(), chips = null)
        val state = newState()
        state.homePageInit.value = cachedHome
        state.homePageResult.value = Result.success(cachedHome)
        state.loadedData.value = true
        state.recommendations.value = listOf(Song.makePlaceholder("previous"))

        state.refresh(manual = false)
        assertEquals(cachedHome, state.homePageInit.value)
        assertEquals(0, state.refreshKey.value)
        assertEquals(0, state.manualRefreshRevision.value)
        settleSharedLoad()

        state.refresh()
        assertNull(state.homePageInit.value)
        assertTrue(state.recommendations.value.isEmpty())
        assertEquals(1, state.refreshKey.value)
        assertEquals(1, state.manualRefreshRevision.value)
        state.publishRecommendations(0, listOf(Song.makePlaceholder("stale")))
        assertTrue(state.recommendations.value.isEmpty())

        settleSharedLoad()
        assertTrue(state.homePageResult.value?.isFailure == true)
        assertFalse(state.onlineRecommendationsPending(online = true, loggedIn = false))
    }

    @Test
    fun `logging in alone does not keep YouTube recommendation placeholders pending`() {
        val publicState = newState(quickPicksAccountIdentity("SAPISID=test-session", useLoginForBrowse = false))
        val personalizedState = newState(quickPicksAccountIdentity("SAPISID=test-session", useLoginForBrowse = true))
        publicState.relatedPageResult.value = Result.failure(offlineError)
        personalizedState.relatedPageResult.value = Result.failure(offlineError)

        assertFalse(publicState.onlineRecommendationsPending(online = true, loggedIn = true))
        assertTrue(personalizedState.onlineRecommendationsPending(online = true, loggedIn = true))
        personalizedState.homePageResult.value = Result.failure(offlineError)
        assertFalse(personalizedState.onlineRecommendationsPending(online = true, loggedIn = true))
    }

    companion object {
        // The load job carries a built-in 500ms settle delay; 800ms covers it
        // plus the local-phase emission.
        private const val SETTLE_MS = 800L
    }
}
