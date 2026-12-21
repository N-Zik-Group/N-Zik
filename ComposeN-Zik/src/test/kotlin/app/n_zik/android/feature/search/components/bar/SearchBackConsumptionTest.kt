package app.n_zik.android.feature.search.components.bar

import java.io.File
import android.app.Application
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.shell.MenuStackContent
import app.n_zik.android.app.navigation.policy.rememberAppBackAction
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

/** Dispatcher and toolbar integration for expandable and permanent search sessions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class SearchBackConsumptionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val activity: ComponentActivity
        get() = (composeRule as AndroidComposeTestRule<*, *>).activity
    private val dispatcher get() = activity.onBackPressedDispatcher
    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    private fun content(block: @Composable () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) { block() }
        }
    }

    private fun settle() {
        repeat(40) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `expandable blank session wins over later parent and hidden sibling`() {
        lateinit var search: Search
        var parentBacks = 0
        content {
            search = Search(initialVisible = false)
            val hidden = Search()
            Column {
                search.SearchBar(this)
                hidden.SearchBar(this)
            }
            BackHandler { parentBacks++ }
        }
        composeRule.runOnIdle { search.onShortClick() }
        settle()
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        settle()
        assertFalse(search.isVisible)
        assertFalse(search.isFocused)
        assertEquals(0, parentBacks)
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        assertEquals(1, parentBacks)
    }

    @Test
    fun `expandable predictive cancellation preserves pending focus and commit closes only search`() {
        lateinit var search: Search
        var parentBacks = 0
        content {
            search = Search()
            Column { search.SearchBar(this) }
            BackHandler { parentBacks++ }
        }
        composeRule.runOnIdle { search.onShortClick() }
        repeat(3) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackCancelled()
        }
        assertTrue(search.isVisible)
        assertTrue(search.isFocused)
        assertEquals(0, parentBacks)
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
            dispatcher.onBackPressed()
        }
        settle()
        assertFalse(search.isVisible)
        assertFalse(search.isFocused)
        assertEquals(0, parentBacks)
    }

    @Test
    fun `submitted expandable search closes while preserving query`() {
        lateinit var search: Search
        var parentBacks = 0
        content {
            search = Search()
            Column { search.SearchBar(this) }
            BackHandler { parentBacks++ }
        }
        composeRule.runOnIdle {
            search.input = TextFieldValue("retained query", TextRange(3, 7))
            search.onShortClick()
        }
        settle()
        composeRule.onNode(hasSetTextAction()).performImeAction()
        settle()
        assertTrue(search.isVisible)
        assertFalse(search.isFocused)
        composeRule.runOnIdle {
            val selectionBeforeBack = search.input.selection
            dispatcher.onBackPressed()
            assertEquals(selectionBeforeBack, search.input.selection)
        }
        settle()
        assertFalse(search.isVisible)
        assertEquals("retained query", search.inputValue)
        assertEquals(0, parentBacks)
        composeRule.runOnIdle { search.onShortClick() }
        settle()
        composeRule.onNode(hasSetTextAction()).assertIsFocused().assertTextEquals("retained query")
    }

    @Test
    fun `untouched permanent pill does not consume and focused pill preserves visibility and text`() {
        lateinit var search: Search
        var parentBacks = 0
        content {
            search = Search(initialVisible = true)
            Column { search.SearchBar(this) }
            BackHandler { parentBacks++ }
        }
        settle()
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        assertEquals(1, parentBacks)
        composeRule.runOnIdle {
            search.input = TextFieldValue("settings")
            search.isFocused = true
        }
        settle()
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        settle()
        assertTrue(search.isVisible)
        assertFalse(search.isFocused)
        assertEquals("settings", search.inputValue)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        assertEquals(1, parentBacks)
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        assertEquals(2, parentBacks)
    }

    @Test
    fun `focused permanent empty submit keeps pill and releases back to parent`() {
        lateinit var search: Search
        var parentBacks = 0
        content {
            search = Search(initialVisible = true)
            Column { search.SearchBar(this) }
            BackHandler { parentBacks++ }
        }
        composeRule.runOnIdle { search.isFocused = true }
        settle()
        composeRule.onNode(hasSetTextAction()).assertIsFocused().performImeAction()
        settle()
        assertTrue(search.isVisible)
        assertFalse(search.isFocused)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        assertEquals("", search.inputValue)
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        assertEquals(1, parentBacks)
    }

    @Test
    fun `same frame dismiss and reopen rearms the active callback`() {
        lateinit var search: Search
        var parentBacks = 0
        content {
            search = Search()
            Column { search.SearchBar(this) }
            BackHandler { parentBacks++ }
        }
        composeRule.runOnIdle { search.onShortClick() }
        settle()
        composeRule.runOnIdle {
            dispatcher.onBackPressed()
            search.onShortClick()
        }
        settle()
        assertTrue(search.isVisible)
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        settle()
        assertFalse(search.isVisible)
        assertEquals(0, parentBacks)
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        assertEquals(1, parentBacks)
    }

    @Test
    fun `controlled direct expandable consumes unfocused sessions`() {
        val searching = mutableStateOf(false)
        var parentBacks = 0
        content {
            if (searching.value) {
                UnifiedSearchBar(
                    input = TextFieldValue("retained filter"),
                    onInputChanged = {},
                    placeholderRes = R.string.search_title,
                    onClear = {},
                    backSessionActive = searching.value,
                    onBackDismiss = { searching.value = false },
                    textFieldTestTag = "controlled",
                )
            }
            BackHandler { parentBacks++ }
        }
        composeRule.runOnIdle { searching.value = true }
        repeat(3) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("controlled").assertIsNotFocused().assertTextEquals("retained filter")
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        settle()
        assertFalse(searching.value)
        assertEquals(0, parentBacks)
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        assertEquals(1, parentBacks)

    }

    @Test
    fun `retained picker search only consumes back for its active entry`() {
        val menu = MenuState()
        val input = mutableStateOf(TextFieldValue("retained filter"))
        val visible = mutableStateOf(true)
        var sheetBacks = 0
        menu.display { Box(Modifier.testTag("root_menu")) }
        menu.display {
            val search = Search.retained(input, visible, menu)
            Column { search.SearchBar(this) }
        }
        content {
            BackHandler {
                sheetBacks++
                menu.hide()
            }
            MenuStackContent(menu, TransitionEffect.Fade)
        }
        settle()

        composeRule.runOnIdle {
            dispatcher.onBackPressed()
            assertFalse(visible.value)
            assertTrue(menu.hasPrevious)
        }
        composeRule.runOnIdle { visible.value = true }
        settle()
        for (predictive in listOf(false, true)) {
            val picker = menu.presentationState.second
            composeRule.runOnIdle {
                if (predictive) {
                    dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
                }
                menu.display { Box(Modifier.testTag("nested_menu")) }
                dispatcher.onBackPressed()
                assertTrue(visible.value)
            }
            settle()
            composeRule.runOnIdle {
                assertTrue(menu.presentationState.second === picker)
                assertTrue(menu.hasPrevious)
                assertTrue(visible.value)
            }
        }

        composeRule.runOnIdle { menu.pop() }
        composeRule.mainClock.advanceTimeBy(64)
        composeRule.runOnIdle {
            dispatcher.onBackPressed()
            assertTrue(visible.value)
        }
        settle()
        composeRule.runOnIdle {
            assertEquals(1, sheetBacks)
            assertTrue(visible.value)
            assertEquals("retained filter", input.value.text)
        }
    }

    @Test
    fun `playlist and podcast use the same expandable search host`() {
        val searchToolbarBinding = Regex("ToolbarControl\\.SEARCH to if \\(toolbarLoading\\)[^\\r\\n]*\\s+else search,")
        fun readScreenSource(relativePath: String): String {
            val sourcePath = "src/androidMain/kotlin/app/n_zik/android/feature/$relativePath"
            return generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
                .flatMap { directory -> sequenceOf(File(directory, sourcePath), File(directory, "ComposeN-Zik/$sourcePath")) }
                .first { it.isFile }.readText()
        }

        val playlistPath = "library/playlists/screen/tracks/PlaylistSongList.kt"
        val podcastPath = "podcast/screen/Podcast.kt"
        val playlist = readScreenSource(playlistPath)
        val podcast = readScreenSource(podcastPath)
        for ((path, source) in listOf(playlistPath to playlist, podcastPath to podcast)) {
            assertTrue(path, source.contains("Search.detail()"))
            assertTrue(path, searchToolbarBinding.containsMatchIn(source))
        }
        assertTrue(playlistPath, playlist.contains("search.SearchBar("))

        val podcastSearchBinding = Regex("""(?m)^\s*podcastActionItem\([\s\S]*?^\s*search\s*=\s*search,\s*\)\s*\{""")
        assertTrue(podcastPath, podcastSearchBinding.containsMatchIn(podcast))
        val podcastPresentation = "podcast/screen/PodcastActionPresentation.kt"
        assertTrue(podcastPresentation, readScreenSource(podcastPresentation).contains("search.SearchBar("))
    }

    @Test
    fun `direct bar consumes predictive commit and actual toolbar after cancellation`() {
        lateinit var nav: NavHostController
        lateinit var toolbarBack: () -> Unit
        content {
            nav = rememberNavController()
            toolbarBack = rememberAppBackAction(nav)
            NavHost(navController = nav, startDestination = "home") {
                composable("home") { Box(Modifier.testTag("previous_destination")) }
                composable("settings") {
                    UnifiedSearchBar(
                        input = TextFieldValue("results"),
                        onInputChanged = {},
                        placeholderRes = R.string.search_title,
                        onClear = {},
                        textFieldTestTag = "direct",
                    )
                }
            }
        }
        composeRule.runOnIdle { nav.navigate("settings") }
        settle()
        composeRule.onNodeWithTag("unified_search_bar").performClick()
        settle()
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
        }
        settle()
        assertEquals("settings", nav.currentDestination?.route)
        composeRule.onNodeWithTag("previous_destination").assertDoesNotExist()
        composeRule.onNodeWithTag("direct").assertIsFocused()
        composeRule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        settle()
        composeRule.onNodeWithTag("direct").assertIsFocused()
        composeRule.runOnIdle { toolbarBack() }
        settle()
        assertEquals("settings", nav.currentDestination?.route)
        composeRule.onNodeWithTag("direct").assertIsNotFocused().assertTextEquals("results")
        composeRule.onNodeWithTag("unified_search_bar").performClick()
        settle()
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
            dispatcher.onBackPressed()
        }
        settle()
        assertEquals("settings", nav.currentDestination?.route)
        composeRule.onNodeWithTag("direct").assertIsNotFocused().assertTextEquals("results")
        composeRule.runOnIdle { toolbarBack() }
        settle()
        assertEquals("home", nav.currentDestination?.route)
    }

    @Test
    fun `outgoing owner stops intercepting immediately when no longer resumed`() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        var parentBacks = 0
        lateinit var search: Search
        composeRule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        content {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                search = Search()
                Column { search.SearchBar(this) }
            }
            BackHandler { parentBacks++ }
        }
        composeRule.runOnIdle { search.onShortClick() }
        settle()
        composeRule.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            dispatcher.onBackPressed()
        }
        assertEquals(1, parentBacks)
        assertTrue(search.isVisible)
        assertTrue(search.isFocused)
        composeRule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        settle()
        assertFalse(search.isVisible)
        assertEquals(1, parentBacks)

        composeRule.runOnIdle { search.onShortClick() }
        settle()
        composeRule.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.CREATED
            dispatcher.onBackPressed()
        }
        assertEquals(2, parentBacks)
        assertTrue(search.isVisible)
        composeRule.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        settle()
        assertFalse(search.isVisible)
        assertEquals(2, parentBacks)
    }
}
