package app.n_zik.android.design.sliders

import android.app.Application
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
internal class SeekGesturesTest {
    @get:Rule val compose = createComposeRule()

    private val dragging = MutableTransitionState(false)
    private val starts = mutableListOf<Long>()
    private val deltas = mutableListOf<Long>()
    private var finishes = 0
    private var cancellations = 0

    private fun track(maximum: Long) {
        compose.setContent {
            Box(
                Modifier.size(200.dp, 40.dp).testTag("track").seekGestures(
                    100L, maximum, dragging, { starts.add(it) }, { deltas.add(it) }, { finishes++ }, { cancellations++ }
                )
            )
        }
    }

    @Test
    fun zeroWidthNeverGeneratesAnInvalidSeek() {
        assertNull(seekPosition(0f, 0, 100L, 300L))
        assertNull(seekPosition(15f, 0, 100L, 300L))
    }

    @Test(expected = CancellationException::class)
    fun detachedViewGuardRethrowsCancellation() {
        seekWidth { throw CancellationException("dispose") }
    }

    @Test
    fun onlyDetachedWidthReadsUseTheZeroWidthFallback() {
        assertEquals(0, seekWidth { error("detached") })
        assertEquals(140, seekWidth { 140 })
    }

    @Test
    fun tapIncludesMinimumAndCompletesOnce() {
        track(300L)
        compose.onNodeWithTag("track").performTouchInput { click(center) }
        compose.runOnIdle {
            assertEquals(listOf(200L), starts)
            assertTrue(deltas.isEmpty())
            assertEquals(1, finishes)
            assertEquals(0, cancellations)
        }
    }

    @Test
    fun `cancelling a press before horizontal drag discards only its preview`() {
        track(300L)
        val track = compose.onNodeWithTag("track")
        track.performTouchInput { down(center) }
        compose.runOnIdle {
            assertEquals(listOf(200L), starts)
            assertEquals(0, cancellations)
        }
        track.performTouchInput { cancel() }
        compose.runOnIdle {
            assertEquals(1, cancellations)
            assertEquals(0, finishes)
            assertTrue(deltas.isEmpty())
        }
        track.performTouchInput { click(center) }
        compose.runOnIdle {
            assertEquals(1, cancellations)
            assertEquals(1, finishes)
        }
    }

    @Test
    fun cancelledDragClearsTheTransitionAndCompletesOnce() {
        track(300L)
        compose.onNodeWithTag("track").performTouchInput {
            down(center)
            moveTo(center + Offset(width * 0.25f, 0f))
            moveTo(center + Offset(width * 0.4f, 0f))
            cancel()
        }
        compose.runOnIdle {
            assertTrue(deltas.sum() > 0L)
            assertFalse(dragging.targetState)
            assertEquals(1, finishes)
            assertEquals(0, cancellations)
        }
    }

    @Test
    fun invertedRangeIgnoresPressAndRelease() {
        track(99L)
        compose.onNodeWithTag("track").performTouchInput { click(center) }
        compose.runOnIdle {
            assertTrue(starts.isEmpty())
            assertEquals(0, finishes)
        }
    }
}
