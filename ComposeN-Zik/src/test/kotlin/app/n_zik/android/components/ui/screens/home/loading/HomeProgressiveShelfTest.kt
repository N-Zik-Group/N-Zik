package app.n_zik.android.components.ui.screens.home.loading

import android.app.Application
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.coil.LocalArtworkLoadingGroup
import app.n_zik.android.components.ui.screens.home.feed.sections.rememberMoodSlots
import app.n_zik.android.components.ui.screens.home.feed.state.HomeShelfMemory
import app.n_zik.android.components.ui.screens.home.playback.remainingShelfItems

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class HomeProgressiveShelfTest {
    @Test
    fun `selected occurrence is not appended again and other occurrences remain`() {
        val selected = Any()
        val other = Any()
        val visible = listOf(other, selected, selected)
        assertEquals(listOf(other, selected), visible.remainingShelfItems(selected, Int.MAX_VALUE))
        assertEquals(emptyList<Any>(), listOf(selected).remainingShelfItems(selected, Int.MAX_VALUE))
    }

    @Test
    fun `tapped item occupies the first slot even beyond the queue cap`() {
        val shelf = List(51) { Any() }
        for (index in listOf(0, 25, 50)) {
            val selected = shelf[index]
            val queue = listOf(selected) + shelf.remainingShelfItems(selected, 50)
            assertEquals(50, queue.size)
            assertEquals(selected, queue.first())
            assertEquals((shelf - selected).take(49), queue.drop(1))
            assertEquals(shelf - selected, shelf.remainingShelfItems(selected, Int.MAX_VALUE))
            assertEquals(emptyList<Any>(), shelf.remainingShelfItems(selected, 1))
        }
    }

    @get:Rule val compose = createComposeRule()

    @Test
    fun `mood grids retain only departing slots through short and empty responses`() {
        val pending = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val partial = rememberMoodSlots(3, pending.value, forced = false)
            val empty = rememberMoodSlots(0, pending = false, forced = pending.value)
            BasicText("slots ${partial.size} ${empty.size} ready ${partial.take(3).none { it.placeholderVisible }}")
        }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("slots 8 8 ready true").assertExists()
        compose.runOnIdle { pending.value = false }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("slots 8 8 ready true").assertExists()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("slots 3 0 ready true").assertExists()
    }

    @Test
    fun `first appearance below the fold after load skips the reveal queue`() {
        val loading = mutableStateOf(true)
        val imageLoading = mutableStateOf(true)
        compose.setContent {
            ProgressiveShelfHost(loading = loading.value) {
                if (!loading.value) ProgressiveShelfItem("offscreen", placeholder = { BasicText("pending") }) {
                    checkNotNull(LocalArtworkLoadingGroup.current).Track(imageLoading)
                    BasicText("already loaded")
                }
            }
        }
        compose.runOnIdle { loading.value = false }
        compose.onNodeWithText("already loaded").assertIsDisplayed()
        compose.onNodeWithText("pending", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `returning cards stay revealed until the next manual refresh`() {
        val memory = HomeShelfMemory()
        val visible = mutableStateOf(true)
        val revision = mutableStateOf(0)
        val loading = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            if (visible.value) ProgressiveShelfHost(memory.forRevision(revision.value)) {
                ProgressiveShelfItem("cover", placeholder = { BasicText("pending") }) {
                    checkNotNull(LocalArtworkLoadingGroup.current).Track(loading)
                    BasicText("visible")
                }
            }
        }
        // A delayed reveal can be idle before the first animation frame.
        compose.mainClock.advanceTimeBy(400)
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("visible").assertIsDisplayed()
        compose.runOnIdle { visible.value = false }
        compose.onNodeWithText("visible").assertDoesNotExist()
        compose.runOnIdle { loading.value = true; visible.value = true }
        compose.onNodeWithText("pending", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("visible").assertIsDisplayed()
        compose.runOnIdle { revision.value++ }
        compose.onNodeWithText("pending", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `last response fades in separately but later scrolling skips the queue`() {
        val loading = mutableStateOf(true)
        val later = mutableStateOf(false)
        val placeholders = mutableSetOf<Int>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ProgressiveShelfHost(loading = homeRevealPending(loading.value)) {
                if (loading.value) BasicText("loading") else Row {
                    // Scrolling replaces the visible slots instead of growing a non-scrolling row.
                    val visible = if (later.value) 2..2 else 0..1
                    for (index in visible) {
                        ProgressiveShelfItem(index, placeholder = {
                            SideEffect { placeholders.add(index) }
                            BasicText("pending")
                        }) {
                            BasicText("card$index")
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("loading").assertIsDisplayed()
        compose.runOnIdle { loading.value = false }
        // Check the sequence, independent of the frame on which composition starts.
        val remaining = mutableListOf<Int>()
        repeat(40) {
            compose.mainClock.advanceTimeByFrame()
            if (compose.onAllNodesWithText("loading").fetchSemanticsNodes().isEmpty()) {
                remaining.add(compose.onAllNodesWithText("pending", useUnmergedTree = true).fetchSemanticsNodes().size)
            }
        }
        assertEquals(listOf(2, 1, 0), remaining.distinct())
        compose.onNodeWithText("card0").assertIsDisplayed()
        compose.onNodeWithText("card1").assertIsDisplayed()
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { later.value = true }
        compose.waitForIdle()
        assertEquals(setOf(0, 1), placeholders)
        compose.onNodeWithText("pending", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("card2").assertIsDisplayed()
    }

    @Test
    fun `cached covers reveal separately even when ready together`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ProgressiveShelfHost {
                Row {
                    repeat(4) { index ->
                        ProgressiveShelfItem(index, placeholder = { BasicText("pending") }) {
                            BasicText("ready")
                        }
                    }
                }
            }
        }
        val remaining = mutableListOf<Int>()
        repeat(40) {
            remaining.add(compose.onAllNodesWithText("pending", useUnmergedTree = true).fetchSemanticsNodes().size)
            compose.mainClock.advanceTimeByFrame()
        }
        assertEquals(listOf(4, 3, 2, 1, 0), remaining.distinct())
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun `a late shelf reveals ready cards while a slow cover stays pending and scrolling skips the queue`() {
        val page = mutableStateOf(0)
        val scroll = mutableStateOf(false)
        val slow = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ProgressiveShelfHost(loading = shelfResponseArrived(page.value)) {
                if (page.value > 0) Row {
                    for (id in if (scroll.value) 2..2 else 0..1) {
                        ProgressiveShelfItem(id, placeholder = { BasicText("pending$id") }) {
                            if (id == 0) checkNotNull(LocalArtworkLoadingGroup.current).Track(slow)
                            BasicText("ready$id")
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(300)
        change { page.value = 1 }
        compose.mainClock.advanceTimeBy(150)
        compose.onNodeWithText("pending1", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("pending1").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("pending1", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("ready1").assertIsDisplayed()
        compose.onNodeWithText("pending0", useUnmergedTree = true).assertIsDisplayed()
        change { slow.value = false }
        compose.mainClock.advanceTimeBy(150)
        compose.onNodeWithText("pending0", useUnmergedTree = true).assertExists()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("pending0", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("ready0").assertIsDisplayed()
        change { scroll.value = true }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("pending2", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("ready2").assertIsDisplayed()
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun `only missing entries keep their slots until completion or failure`() {
        assertEquals(3, pendingShelfSlots(2, 5, true))
        assertEquals(0, pendingShelfSlots(2, 5, false))
        assertEquals(0, pendingShelfSlots(12, 9, true))
        assertEquals(5, pendingShelfSlots(3, 8, true))
    }

    @Test
    fun `card three can finish first and an absent cover never blocks the row`() {
        val requests = List(3) { mutableStateOf(true) }
        val tile = mutableStateOf(true)
        val showTile = mutableStateOf(true)
        compose.setContent {
            Row {
                repeat(4) { index ->
                    ProgressiveShelfItem(index, placeholder = { BasicText("P$index") }) {
                        val group = checkNotNull(LocalArtworkLoadingGroup.current)
                        if (index < requests.size) group.Track(requests[index])
                        if (index == 0 && showTile.value) group.Track(tile)
                        BasicText("C$index")
                    }
                }
            }
        }
        compose.onNodeWithText("C3").assertIsDisplayed()
        compose.onNodeWithText("P2", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { requests[2].value = false }
        compose.onNodeWithText("C2").assertIsDisplayed()
        compose.onNodeWithText("P2", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("P1", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle {
            requests[0].value = false
            requests[1].value = false
        }
        compose.onNodeWithText("P0", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("C1").assertIsDisplayed()
        compose.runOnIdle { showTile.value = false }
        compose.onNodeWithText("C0").assertIsDisplayed()
        compose.onNodeWithText("P0", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun change(update: () -> Unit) {
        compose.runOnIdle {
            update()
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }
}
