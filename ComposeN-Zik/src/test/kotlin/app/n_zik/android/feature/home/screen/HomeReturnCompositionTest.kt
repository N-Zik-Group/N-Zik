package app.n_zik.android.feature.home.screen

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.feature.home.screen.grid.HomeFilterScrollAnchor
import app.n_zik.innertube.requests.discovery.HomePage
import app.n_zik.android.feature.home.screen.grid.rememberHomeFilteredGrid
import app.n_zik.android.feature.home.screen.online.genericYtmSectionItems

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeReturnCompositionTest {
    @get:Rule val composeRule = createComposeRule()

    private fun applyChangesAndAdvanceFrame() {
        // runOnIdle writes are outside the test coroutine snapshot interceptor.
        composeRule.runOnUiThread { Snapshot.sendApplyNotifications() }
        composeRule.mainClock.advanceTimeByFrame()
    }

    @Test
    fun `returning Home restores completed entrance without another loading frame`() {
        val showHome = mutableStateOf(true)
        val renderedReadiness = mutableListOf<Boolean>()
        lateinit var entranceAlpha: State<Float>
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val holder = rememberSaveableStateHolder()
            if (showHome.value) {
                holder.SaveableStateProvider("home") {
                    val ready = rememberHomeEntranceReady("bound-service").value
                    entranceAlpha = rememberHomeEntranceAlpha(ready, animationsEnabled = true)
                    SideEffect { renderedReadiness += ready }
                }
            }
        }
        composeRule.runOnIdle { assertFalse(renderedReadiness.last()) }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitUntil(timeoutMillis = 2_000) { renderedReadiness.lastOrNull() == true }
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            assertTrue(renderedReadiness.last())
            showHome.value = false
        }
        applyChangesAndAdvanceFrame()
        composeRule.runOnIdle {
            renderedReadiness.clear()
            showHome.value = true
        }
        applyChangesAndAdvanceFrame()
        composeRule.runOnIdle {
            assertEquals(listOf(true), renderedReadiness)
            assertEquals(0f, entranceAlpha.value, 0.001f)
        }
        composeRule.mainClock.advanceTimeBy(160)
        composeRule.runOnIdle { assertTrue(entranceAlpha.value > 0f && entranceAlpha.value < 1f) }
        composeRule.mainClock.advanceTimeBy(320)
        composeRule.runOnIdle { assertEquals(1f, entranceAlpha.value, 0.001f) }
    }

    @Test
    fun `ordinary recomposition does not restart or advance entrance`() {
        val unrelated = mutableStateOf(0)
        lateinit var entranceAlpha: State<Float>
        var compositions = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            unrelated.value
            entranceAlpha = rememberHomeEntranceAlpha(ready = true, animationsEnabled = true)
            SideEffect { compositions++ }
        }
        composeRule.mainClock.advanceTimeBy(160)
        val beforeRecomposition = entranceAlpha.value
        composeRule.runOnIdle { unrelated.value++ }
        applyChangesAndAdvanceFrame()
        composeRule.runOnIdle {
            assertTrue(entranceAlpha.value >= beforeRecomposition)
            assertEquals(2, compositions)
        }
        composeRule.mainClock.advanceTimeBy(320)
        composeRule.runOnIdle {
            assertEquals(1f, entranceAlpha.value, 0.001f)
            assertEquals(2, compositions)
            unrelated.value++
        }
        applyChangesAndAdvanceFrame()
        composeRule.runOnIdle { assertEquals(1f, entranceAlpha.value, 0.001f) }
    }

    @Test
    fun `disabled animations show ready content immediately but preserve readiness gate`() {
        val ready = mutableStateOf(false)
        lateinit var entranceAlpha: State<Float>
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            entranceAlpha = rememberHomeEntranceAlpha(ready.value, animationsEnabled = false)
        }
        composeRule.runOnIdle {
            assertEquals(0f, entranceAlpha.value, 0.001f)
            ready.value = true
        }
        applyChangesAndAdvanceFrame()
        composeRule.runOnIdle { assertEquals(1f, entranceAlpha.value, 0.001f) }
    }

    @Test
    fun `filter changes hold current grid until ready and keep the first index at zero`() {
        val ready = mutableStateOf(true)
        val rows = mutableStateOf(listOf("first", "shared", "last"))
        var displayed: List<String>? = null
        lateinit var gridState: LazyGridState
        composeRule.setContent {
            gridState = rememberLazyGridState()
            val result = rememberHomeFilteredGrid("test", gridState, ready.value, rows.value) { it }
            SideEffect { displayed = result }
            LazyVerticalGrid(GridCells.Fixed(1), Modifier.size(120.dp), state = gridState) {
                items(result.orEmpty(), key = { it }) {
                    Box(Modifier.height(80.dp).animateItem())
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 2_000) { displayed == rows.value }
        composeRule.runOnIdle {
            assertEquals(0, gridState.firstVisibleItemIndex)
            ready.value = false
            rows.value = emptyList()
        }
        applyChangesAndAdvanceFrame()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(listOf("first", "shared", "last"), displayed)
            rows.value = listOf("shared", "first", "last")
            ready.value = true
        }
        applyChangesAndAdvanceFrame()
        composeRule.waitUntil(timeoutMillis = 2_000) { displayed == rows.value }
        composeRule.runOnIdle {
            assertEquals(0, gridState.firstVisibleItemIndex)
            assertEquals(0, gridState.firstVisibleItemScrollOffset)
            assertEquals("shared", gridState.layoutInfo.visibleItemsInfo.first().key)
        }
    }

    @Test
    fun `results returning after an empty query recover the prior item and offset`() {
        val anchor = HomeFilterScrollAnchor()
        val scrollRequests = mutableListOf<Pair<Int, Int>>()
        anchor.update(true, emptyList<String>(), { it }, 2, 18, "shared") { index, offset ->
            scrollRequests += index to offset
        }
        assertTrue(scrollRequests.isEmpty())

        anchor.update(false, listOf("other", "shared", "last"), { it }, 0, 0, null) { index, offset ->
            scrollRequests += index to offset
        }
        assertEquals(listOf(1 to 18), scrollRequests)
    }

    @Test
    fun deviceSearchRestoresSongsAndFoldersAfterThePathHeader() {
        val leading = listOf("folder_paths", "folder:a", "folder:b")
        for ((key, expected) in listOf("song" to 4, "folder:b" to 2, "gone" to 4)) {
            val anchor = HomeFilterScrollAnchor()
            anchor.update(true, emptyList<String>(), { it }, 9, 17, key) { _, _ -> error("empty") }
            var restored: Pair<Int, Int>? = null
            anchor.update(false, listOf("first", "song"), { it }, 0, 0, null, leading) { index, offset ->
                restored = index to offset
            }
            assertEquals(expected to 17, restored)
        }
    }

    @Test
    fun `generic carousel rows outside viewport do not compose`() {
        val page = HomePage(
            sections = List(40) { index ->
                HomePage.Section("Recommendations $index", null, null, null, emptyList())
            },
            chips = null
        )
        val composedTitles = mutableSetOf<String>()
        composeRule.setContent {
            LazyColumn(Modifier.size(width = 320.dp, height = 200.dp)) {
                genericYtmSectionItems(page) { sectionPage ->
                    SideEffect { composedTitles += sectionPage.sections.single().title }
                    Box(Modifier.height(100.dp))
                }
            }
        }
        composeRule.runOnIdle {
            assertTrue(composedTitles.contains("Recommendations 0"))
            assertFalse(composedTitles.contains("Recommendations 39"))
            assertTrue("Composed ${composedTitles.size} rows for a two-row viewport", composedTitles.size < 10)
        }
    }
}
