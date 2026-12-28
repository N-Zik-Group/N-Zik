package app.n_zik.android.feature.search.components.paging

import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.R
import app.n_zik.android.design.state.persist.PersistMap
import app.n_zik.android.design.state.persist.PersistMapOwner
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.innertube.Innertube

@OptIn(ExperimentalAnimationApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class ItemsPageEmptyFeedbackTest {
    @get:Rule val composeRule = createComposeRule()

    private val messages = mutableListOf<String>()
    private val page = mutableStateOf<Innertube.ItemsPage<Innertube.VideoItem>?>(
        Innertube.ItemsPage(emptyList(), null)
    )
    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )
    private val sheetState = mockk<PlayerSheetState> { every { isVisible } returns false }

    private class PageContext(base: Context, page: MutableState<Innertube.ItemsPage<Innertube.VideoItem>?>) :
        ContextWrapper(base), PersistMapOwner {
        override val persistMap: PersistMap = listOf(null, false, true).associateTo(hashMapOf()) { searchMode ->
            val scope = ItemsPageScope(getActiveProfile(base), Innertube.browseSessionGeneration.value, searchMode)
            scope.cacheTag("test-page") to page
        }
    }

    @Composable
    private fun content(
        grid: Boolean,
        contentPadding: PaddingValues = PaddingValues(0.dp),
        header: @Composable () -> Unit = {},
        query: String? = "missing",
        provider: (suspend (String?) -> Result<Innertube.ItemsPage<Innertube.VideoItem>?>?)? = null,
        collectAllPages: Boolean = false,
    ) {
        val base = LocalContext.current
        val context = remember { PageContext(base, page) }
        CompositionLocalProvider(
            LocalContext provides context,
            LocalAppearance provides appearance,
            LocalPlayerSheetState provides sheetState,
            LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
        ) {
            if (grid) {
                ItemsGridPage<Innertube.VideoItem>(
                    tag = "test-page",
                    searchQuery = query,
                    headerContent = { header() },
                    contentPadding = contentPadding,
                    itemContent = {},
                    itemPlaceholderContent = { Box(Modifier.height(20.dp).testTag("pending-page")) },
                    emptyItemsText = "Collection is empty",
                    itemsPageProvider = provider,
                    thumbnailSizeDp = 96.dp,
                    showEmptyMessage = { messages += it },
                )
            } else {
                ItemsPage<Innertube.VideoItem>(
                    tag = "test-page",
                    searchQuery = query,
                    headerContent = { header() },
                    contentPadding = contentPadding,
                    itemContent = { Box(Modifier.fillMaxWidth().height(20.dp).testTag("loaded-row")) },
                    itemPlaceholderContent = { Box(Modifier.height(20.dp).testTag("pending-page")) },
                    emptyItemsText = "Collection is empty",
                    itemsPageProvider = provider,
                    collectAllPages = collectAllPages,
                    showEmptyMessage = { messages += it },
                )
            }
        }
    }

    private fun enableNetwork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = checkNotNull(context.getSystemService(ConnectivityManager::class.java))
        val capabilities = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        Shadows.shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        Shadows.shadowOf(manager).setNetworkCapabilities(checkNotNull(manager.activeNetwork), capabilities)
    }

    @Test
    fun `unrecognized initial search stays retryable until a valid empty page arrives`() {
        enableNetwork()
        page.value = null
        val calls = AtomicInteger()
        val provider: suspend (String?) -> Result<Innertube.ItemsPage<Innertube.VideoItem>?> = {
            if (calls.incrementAndGet() == 1) Result.success(null)
            else Result.success(Innertube.ItemsPage(emptyList(), null))
        }
        val retry = ApplicationProvider.getApplicationContext<Context>().getString(R.string.common_action_retry)
        composeRule.setContent { content(grid = true, provider = provider) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(retry).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnIdle {
            assertEquals(1, calls.get())
            assertEquals(0, messages.size)
        }
        composeRule.onNodeWithText(retry).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { page.value != null }
        composeRule.runOnIdle {
            assertEquals(2, calls.get())
            assertEquals(emptyList<Innertube.VideoItem>(), page.value?.items)
        }
        composeRule.onNodeWithText(retry).assertDoesNotExist()
    }

    @Test
    fun initialRequestShowsPlaceholdersUntilAnEmptyResultInGrid() {
        enableNetwork()
        page.value = null
        val result = CompletableDeferred<Result<Innertube.ItemsPage<Innertube.VideoItem>?>>()
        val provider: suspend (String?) -> Result<Innertube.ItemsPage<Innertube.VideoItem>?> = { result.await() }
        composeRule.setContent { content(grid = true, query = null, provider = provider) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("pending-page", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Collection is empty").assertDoesNotExist()
        result.complete(Result.success(Innertube.ItemsPage(emptyList(), null)))
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Collection is empty").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Collection is empty").assertIsDisplayed()
    }

    @Test
    fun failedContinuationKeepsItsPageAndWaitsForAnExplicitRetry() {
        val item = mockk<Innertube.VideoItem> {
            every { key } returns "saved-video"
            every { isUserGeneratedContent } returns false
        }
        page.value = Innertube.ItemsPage(listOf(item), "next-page")
        val calls = AtomicInteger()
        val firstResult = CompletableDeferred<Result<Innertube.ItemsPage<Innertube.VideoItem>?>>()
        val provider: suspend (String?) -> Result<Innertube.ItemsPage<Innertube.VideoItem>?> = { token ->
            check(token == "next-page")
            when (calls.incrementAndGet()) {
                1 -> firstResult.await()
                2 -> Result.success(null)
                else -> Result.success(Innertube.ItemsPage(emptyList(), null))
            }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val retry = context.getString(R.string.common_action_retry)
        mockkObject(NetworkQualityHelper)
        try {
            every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
            every { NetworkQualityHelper.observeConnection(any()) } returns flowOf(true)
            composeRule.setContent { content(grid = false, provider = provider) }
            composeRule.waitUntil("Continuation requested", timeoutMillis = 5_000) {
                calls.get() == 1 && composeRule.onAllNodesWithTag("pending-page", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            firstResult.complete(Result.failure(IllegalStateException("Page unavailable")))
            composeRule.waitUntil("Localized retry button", timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText(retry).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.runOnIdle {
                assertEquals(1, calls.get())
                assertEquals(listOf(item), page.value?.items)
            }
            composeRule.onAllNodesWithTag("pending-page", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onNodeWithText(retry).performClick()
            composeRule.waitUntil("Unrecognized page remains retryable", timeoutMillis = 5_000) {
                calls.get() == 2 && composeRule.onAllNodesWithText(retry).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.runOnIdle { assertEquals("next-page", page.value?.continuation) }
            composeRule.onNodeWithText(retry).performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) { page.value?.continuation == null }
            composeRule.runOnIdle {
                assertEquals(3, calls.get())
                assertEquals(listOf(item), page.value?.items)
            }
        } finally {
            unmockkObject(NetworkQualityHelper)
        }
    }

    @Test
    fun completeCatalogueKeepsRowsHiddenAndUpdatesCountBetweenPages() {
        fun video(id: String) = mockk<Innertube.VideoItem> {
            every { key } returns id
            every { isUserGeneratedContent } returns false
        }
        val firstVideo = video("first")
        val secondVideo = video("second")
        page.value = Innertube.ItemsPage(listOf(firstVideo), "next", "Artist videos")
        val firstBatch = CompletableDeferred<Innertube.ItemsPage<Innertube.VideoItem>>()
        val lastRequested = CompletableDeferred<Unit>()
        val secondBatch = CompletableDeferred<Innertube.ItemsPage<Innertube.VideoItem>>()
        val provider: suspend (String?) -> Result<Innertube.ItemsPage<Innertube.VideoItem>?> = { token ->
            Result.success(when (token) {
                "next" -> firstBatch.await()
                "last" -> {
                    lastRequested.complete(Unit)
                    secondBatch.await()
                }
                else -> error("Unexpected cursor: $token")
            })
        }
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        val count = resources.getQuantityString(R.plurals.catalogue_loading_count, 2, 2)
        mockkObject(NetworkQualityHelper)
        try {
            every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
            every { NetworkQualityHelper.observeConnection(any()) } returns flowOf(true)
            composeRule.setContent { content(grid = false, query = null, provider = provider, collectAllPages = true) }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("pending-page", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onAllNodesWithTag("loaded-row").assertCountEquals(0)

            firstBatch.complete(Innertube.ItemsPage(listOf(secondVideo), "last"))
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText(count).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onAllNodesWithTag("loaded-row").assertCountEquals(0)

            advance(300)
            composeRule.waitUntil("Last catalogue page requested", timeoutMillis = 5_000) { lastRequested.isCompleted }
            secondBatch.complete(Innertube.ItemsPage(emptyList(), null))
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("loaded-row").fetchSemanticsNodes().size == 2
            }
            composeRule.runOnIdle { assertEquals("Artist videos", page.value?.title) }
            composeRule.onAllNodesWithTag("pending-page", useUnmergedTree = true).assertCountEquals(0)
        } finally {
            unmockkObject(NetworkQualityHelper)
        }
    }

    @Test
    fun repeatedContinuationTokenStopsAutomaticPagingInGrid() {
        enableNetwork()
        page.value = Innertube.ItemsPage(emptyList(), "repeated")
        val calls = AtomicInteger()
        val provider: suspend (String?) -> Result<Innertube.ItemsPage<Innertube.VideoItem>?> = { token ->
            calls.incrementAndGet()
            Result.success(Innertube.ItemsPage(emptyList(), token))
        }
        composeRule.setContent { content(grid = true, provider = provider) }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Retry").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnIdle {
            assertEquals(1, calls.get())
            assertEquals(0, messages.size)
        }
        composeRule.onAllNodesWithTag("pending-page", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun loadingAndTerminalPagesKeepTheSameHeaderClearanceInListAndGrid() {
        val grid = mutableStateOf(false)
        page.value = null
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                Box(Modifier.size(300.dp, 400.dp).testTag("viewport")) {
                    content(
                        grid = grid.value,
                        contentPadding = PaddingValues(start = 40.dp, top = 100.dp, end = 20.dp, bottom = 120.dp),
                        header = { Box(Modifier.fillMaxWidth().height(24.dp).testTag("page-header")) },
                    )
                }
            }
        }
        fun assertHeaderClearance() {
            val viewport = composeRule.onNodeWithTag("viewport").fetchSemanticsNode().boundsInRoot
            val header = composeRule.onNodeWithTag("page-header").fetchSemanticsNode().boundsInRoot
            assertEquals(viewport.top + 100f, header.top, 0f)
            assertEquals(viewport.left + 40f, header.left, 0f)
            assertEquals(viewport.right - 20f, header.right, 0f)
        }
        assertHeaderClearance()
        composeRule.runOnIdle { page.value = Innertube.ItemsPage(emptyList(), null) }
        assertHeaderClearance()
        composeRule.runOnIdle { grid.value = true; page.value = null }
        assertHeaderClearance()
        composeRule.runOnIdle { page.value = Innertube.ItemsPage(emptyList(), null) }
        assertHeaderClearance()
    }

    private fun advance(milliseconds: Long) {
        composeRule.mainClock.advanceTimeBy(milliseconds)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds))
    }

    @Test
    fun terminalListSearchDebouncesOnceAndKeepsTheGenericSentenceOutOfTheLayout() {
        val incidental = mutableStateOf(0)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { incidental.value; content(grid = false) }
        advance(200)
        composeRule.runOnIdle { assertEquals(0, messages.size) }
        composeRule.onNodeWithTag("search_no_results_text").assertDoesNotExist()
        advance(600)
        composeRule.runOnIdle { assertEquals(1, messages.size); incidental.value++ }
        advance(700)
        composeRule.runOnIdle { assertEquals(1, messages.size) }
    }

    @Test
    fun terminalGridSearchUsesTheSameFeedbackWithoutAnInlineSentence() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { content(grid = true) }
        advance(200)
        composeRule.runOnIdle { assertEquals(0, messages.size) }
        composeRule.onNodeWithTag("search_no_results_text").assertDoesNotExist()
        advance(600)
        composeRule.runOnIdle { assertEquals(1, messages.size) }
    }

    @Test
    fun emptyContinuationPageWaitsUntilTheSuccessfulTerminalPage() {
        page.value = Innertube.ItemsPage(emptyList(), "next-page")
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { content(grid = false) }
        advance(800)
        composeRule.runOnIdle {
            assertEquals(0, messages.size)
            page.value = Innertube.ItemsPage(emptyList(), null)
        }
        advance(200)
        composeRule.runOnIdle { assertEquals(0, messages.size) }
        advance(600)
        composeRule.runOnIdle { assertEquals(1, messages.size) }
    }

    @Test
    fun nullQueryPreservesTheInlineCollectionMessageInBothLayouts() {
        val grid = mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { content(grid.value, query = null) }
        advance(800)
        composeRule.onNodeWithText("Collection is empty").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, messages.size); grid.value = true }
        advance(800)
        composeRule.onNodeWithText("Collection is empty").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, messages.size) }
    }

    @Test
    fun initialNetworkFailureCannotBecomeAnEmptySearchToast() {
        page.value = null
        val calls = AtomicInteger()
        val provider: suspend (String?) -> Result<Innertube.ItemsPage<Innertube.VideoItem>?>? = {
            calls.incrementAndGet()
            Result.failure(IllegalStateException("Network unavailable"))
        }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { content(grid = false, provider = provider) }
        composeRule.waitUntil(timeoutMillis = 5_000) { calls.get() > 0 }
        advance(800)
        composeRule.runOnIdle { assertEquals(0, messages.size) }
        composeRule.onNodeWithTag("search_no_results_text").assertDoesNotExist()
    }

    @Test
    fun `a missing provider displays the same non-retryable load status in both layouts`() {
        enableNetwork()
        page.value = null
        val context = ApplicationProvider.getApplicationContext<Context>()
        val failed = context.getString(R.string.common_load_failed)
        val retry = context.getString(R.string.common_action_retry)
        val grid = mutableStateOf(false)
        composeRule.setContent { content(grid = grid.value) }

        fun assertUnavailable() {
            composeRule.onNodeWithText(failed).assertIsDisplayed()
            composeRule.onAllNodesWithText(retry).assertCountEquals(0)
            composeRule.onNodeWithTag("pending-page").assertDoesNotExist()
            composeRule.runOnIdle { assertEquals(0, messages.size) }
        }

        assertUnavailable()
        composeRule.runOnIdle { grid.value = true }
        assertUnavailable()
    }
}
