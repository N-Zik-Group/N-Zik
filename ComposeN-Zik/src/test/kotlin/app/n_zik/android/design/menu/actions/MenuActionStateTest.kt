package app.n_zik.android.design.menu.actions

import androidx.compose.runtime.Composable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.R
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.menu.state.withMenuGuestLock
import app.n_zik.android.app.navigation.tabs.playback.shuffleMenuQueueApplied
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock

class MenuActionStateTest {
    @Test
    fun lockedGuestCannotRunWrappedMenuAction() {
        var clicks = 0
        val action = object : MenuIcon {
            override val iconId = R.drawable.shuffle

            @get:Composable
            override val menuIconTitle: String get() = "Shuffle"

            override fun onShortClick() {
                clicks++
            }
        }.withMenuGuestLock()
        val previousLock = listenTogetherGuestLock.value
        try {
            listenTogetherGuestLock.value = false
            val unavailable = action.withMenuGuestLock(enabled = false)
            assertFalse(unavailable.isEnabled)
            unavailable.onShortClick()
            assertEquals(0, clicks)
            assertTrue(action.isEnabled)
            action.onShortClick()

            listenTogetherGuestLock.value = true
            assertFalse(action.isEnabled)
            action.onShortClick()
            assertEquals(1, clicks)
        } finally {
            listenTogetherGuestLock.value = previousLock
        }
    }

    @Test
    fun siblingMenuRejectsPendingActionFromPoppedMenu() {
        val state = MenuState()
        state.display {}
        state.display {}
        val previous = state.transitionKey

        state.pop()
        state.display {}

        assertFalse(state.isCurrentMenu(previous))
        assertTrue(state.isCurrentMenu(state.transitionKey))
    }

    @Test
    fun shuffleKeepsMenuOpenUntilTheQueueIsApplied() {
        val state = MenuState().apply { display {} }
        var flashes = 0
        val queueApplied = state.shuffleMenuQueueApplied { flashes++ }

        assertTrue(state.isDisplayed)
        assertEquals(0, flashes)

        queueApplied()

        assertFalse(state.isDisplayed)
        assertEquals(1, flashes)
    }

    @Test
    fun shuffleKeepsReplacementMenuOpenWhenTheOriginalQueueIsApplied() {
        val state = MenuState().apply { display {} }
        var flashes = 0
        val queueApplied = state.shuffleMenuQueueApplied { flashes++ }
        state.hide()
        state.display {}
        val replacement = state.transitionKey

        queueApplied()

        assertTrue(state.isCurrentMenu(replacement))
        assertEquals(1, flashes)
    }

    @Test
    fun nestedMenuRevealsTheQueueDestinationOnlyAfterNavigating() {
        val state = MenuState()
        val events = mutableListOf<String>()
        state.display(onDestinationOpened = { events += "reveal" }) {}
        state.display {}

        assertTrue(state.openDestination { events += "navigate" })
        assertEquals(listOf("navigate", "reveal"), events)

        state.hide()
        state.display {}
        assertTrue(state.openDestination { events += "unrelated" })
        assertEquals(listOf("navigate", "reveal", "unrelated"), events)
    }

    @Test
    fun failedQueueNavigationKeepsTheNestedMenuAndItsParent() {
        val state = MenuState()
        var reveals = 0
        var failures = 0
        state.display(onDestinationOpened = { reveals++ }) {}
        state.display {}
        val menuKey = state.transitionKey

        assertFalse(state.openDestination(reportFailure = { failures++ }) {
            throw IllegalArgumentException("Unknown route")
        })
        assertEquals(0, reveals)
        assertEquals(1, failures)
        assertTrue(state.isCurrentMenu(menuKey))
        assertTrue(state.hasPrevious)
    }

    @Test
    fun failedNavigationKeepsStandaloneMenuOpen() {
        val state = MenuState().apply { display {} }
        val menuKey = state.transitionKey
        var failures = 0
        assertFalse(state.openDestination(reportFailure = { failures++ }) {
            throw IllegalStateException("Destination is no longer available")
        })
        assertTrue(state.isCurrentMenu(menuKey))
        assertEquals(1, failures)
    }
}
