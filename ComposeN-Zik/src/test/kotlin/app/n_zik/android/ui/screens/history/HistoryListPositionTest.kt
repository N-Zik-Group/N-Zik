package app.n_zik.android.ui.screens.history

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.components.ui.loading.rememberShimmerTransition
import app.n_zik.android.ui.screens.history.activity.HistoryView

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HistoryListPositionTest {
    @get:Rule
    val compose = createComposeRule()

    @OptIn(ExperimentalFoundationApi::class)
    @Test
    fun `preview and switched tabs align the first row but refreshing retains partial scroll`() {
        val view = mutableStateOf(HistoryView.Activity)
        val preview = mutableStateOf(false)
        val count = mutableStateOf(20)
        lateinit var state: LazyListState
        var headerBottom = Float.NaN
        var firstTop = Float.NaN
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0)) {
                state = rememberHistoryListState(view.value, preview.value)
                val size = count.value
                val rows: LazyListScope.() -> Unit = {
                    stickyHeader(key = "date") {
                        Box(Modifier.fillMaxWidth().height(40.dp).onGloballyPositioned {
                            headerBottom = it.positionInRoot().y + it.size.height
                        })
                    }
                    items(size, key = { "song:$it" }, contentType = { "song" }) { index ->
                        Box(Modifier.fillMaxWidth().height(60.dp).onGloballyPositioned {
                            if (index == 0) firstTop = it.positionInRoot().y
                        })
                    }
                }
                Box(Modifier.size(240.dp)) {
                    val transition = rememberShimmerTransition(preview.value)
                    transition.Content {
                        if (!preview.value) LazyColumn(state = state, content = rows)
                    }
                    HistoryListLoading(transition, preview.value, view.value, preview.value, { 1f }, rows)
                }
            }
        }

        fun settle() {
            compose.mainClock.advanceTimeBy(400)
            compose.waitForIdle()
        }

        fun assertAligned() {
            settle()
            assertTrue(headerBottom > 0f)
            assertEquals(headerBottom, firstTop, 0.5f)
        }

        assertAligned()
        for (next in listOf(HistoryView.Songs, HistoryView.YouTube, HistoryView.Activity)) {
            compose.runOnIdle { state.requestScrollToItem(0, 13) }
            settle()
            change { count.value++ }
            settle()
            assertEquals(13, state.firstVisibleItemScrollOffset)
            change { view.value = next }
            assertAligned()
            compose.runOnIdle { state.requestScrollToItem(0, 13) }
            settle()
            change {
                firstTop = Float.NaN
                preview.value = true
            }
            assertAligned()
            change {
                firstTop = Float.NaN
                preview.value = false
            }
            assertAligned()
        }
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
