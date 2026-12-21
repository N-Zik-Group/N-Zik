package app.n_zik.android.app.navigation.tabs.controls

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ItemSelectorCompletionTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `playback resolves the original selection order after the menu closes`() {
        lateinit var selector: ItemSelector<String>
        compose.setContent {
            val current = ItemSelector<String>()
            SideEffect { selector = current }
        }
        compose.runOnIdle {
            selector.onShortClick()
            selector.add("C")
            selector.add("A")
            var keyReads = 0
            val targets = selector.capturePlaybackTargets(listOf("A", "B", "C")) {
                keyReads++
                it
            }
            assertEquals(0, keyReads)
            selector.onShortClick()
            assertEquals(listOf("C", "A"), targets())
        }
    }

    @Test
    fun `selection cannot start without rows and can exit after the last row is filtered out`() {
        lateinit var selector: ItemSelector<String>
        compose.setContent {
            val current = ItemSelector<String>()
            SideEffect { selector = current }
        }
        compose.runOnIdle {
            var visibleRows = emptyList<String>()
            val button = selector.selectionButton { visibleRows.isNotEmpty() }
            assertFalse(button.isEnabled)
            button.onShortClick()
            assertFalse(selector.isActive)
            visibleRows = listOf("Song")
            button.onShortClick()
            selector.add("Song")
            visibleRows = emptyList()
            assertTrue(button.isEnabled)
            button.onShortClick()
            assertFalse(selector.isActive)
            assertTrue(selector.isEmpty())
        }
    }

    @Test
    fun `queue completion closes only the menu that requested the edit`() {
        val menu = MenuState()
        lateinit var selector: ItemSelector<String>
        compose.setContent {
            CompositionLocalProvider(LocalMenuState provides menu) {
                val current = ItemSelector<String>()
                SideEffect { selector = current }
            }
        }
        compose.runOnIdle {
            menu.display {}
            val first = selector.captureQueueEditCompletion()
            menu.display {}
            first()
            assertTrue(menu.isDisplayed)
            val second = selector.captureQueueEditCompletion()
            second()
            assertFalse(menu.isDisplayed)
        }
    }

    @Test
    fun `a target-dependent action is disabled in an empty browsing view`() {
        lateinit var selector: ItemSelector<String>
        var clicks = 0
        compose.setContent {
            val current = ItemSelector<String>()
            SideEffect { selector = current }
        }
        val icon = object : MenuIcon {
            override val iconId = android.R.drawable.ic_menu_add
            override val menuIconTitle: String @Composable get() = "Action"
            override fun onShortClick() { clicks++ }
        }
        compose.runOnIdle {
            var rows = emptyList<String>()
            val action = selector.guard(icon) { selector.actionTargets(rows).isNotEmpty() }
            assertFalse(action.isEnabled)
            action.onShortClick()
            assertEquals(0, clicks)
            rows = listOf("Track")
            assertTrue(action.isEnabled)
            selector.isActive = true
            assertFalse(action.isEnabled)
            selector.add("Track")
            action.onShortClick()
            assertEquals(1, clicks)
        }
    }

    @Test
    fun `delayed completion keeps the replacement selection`() {
        lateinit var selector: ItemSelector<String>
        compose.setContent {
            val current = ItemSelector<String>()
            SideEffect { selector = current }
        }

        compose.runOnIdle {
            selector.isActive = true
            selector.add("Song being removed")
            val finishRemoval = selector.captureSelectionCompletion()
            selector.isActive = false
            selector.isActive = true
            selector.add("Next selection")

            finishRemoval()

            assertTrue(selector.isActive)
            assertEquals(listOf("Next selection"), selector.toList())

            selector.captureSelectionCompletion()()
            assertFalse(selector.isActive)
            assertTrue(selector.isEmpty())
        }
    }

    @Test
    fun `queue completion leaves subsequent taps in the active selection`() {
        lateinit var selector: ItemSelector<String>
        compose.setContent {
            val current = ItemSelector<String>()
            SideEffect { selector = current }
        }

        compose.runOnIdle {
            selector.isActive = true
            selector.toggle("First track") { it }
            val completeQueueEdit = selector.captureSelectionCompletion()

            selector.toggle("Second track") { it }
            completeQueueEdit()

            assertTrue(selector.isActive)
            assertEquals(listOf("First track", "Second track"), selector.toList())
        }
    }
}
