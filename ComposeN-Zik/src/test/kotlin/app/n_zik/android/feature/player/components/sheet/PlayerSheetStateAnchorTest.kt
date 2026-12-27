package app.n_zik.android.feature.player.components.sheet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlayerSheetStateAnchorTest {
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun entranceReservesHeightBeforeTheFirstVisibleFrame() = runTest {
        val clock = BroadcastFrameClock()
        val state = sheetState(CoroutineScope(coroutineContext + clock), mutableListOf())
        assertEquals(true, state.isLayoutDismissed)
        state.collapse(androidx.compose.animation.core.tween(200))
        runCurrent()
        assertEquals(dismissedBound, state.value)
        assertEquals(false, state.isLayoutDismissed)
        assertEquals(collapsedBound, state.reservedHeight)
        for (frame in 0L..16L) {
            clock.sendFrame(frame * 16_000_000L)
            runCurrent()
            assertEquals(collapsedBound, state.reservedHeight)
            if (frame <= 2L) assertEquals(dismissedBound, state.value)
        }
        assertEquals(collapsedBound, state.value)
        state.snapToAndWait(dismissedBound)
        assertEquals(true, state.isLayoutDismissed)
        assertEquals(dismissedBound, state.reservedHeight)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun dismissalCancelsThePendingEntrance() = runTest {
        val clock = BroadcastFrameClock()
        val state = sheetState(CoroutineScope(coroutineContext + clock), mutableListOf())
        state.collapse(androidx.compose.animation.core.tween(200))
        runCurrent()
        state.snapToAndWait(dismissedBound)
        repeat(24) {
            clock.sendFrame(it * 16_000_000L)
            runCurrent()
            assertEquals(dismissedBound, state.reservedHeight)
        }
    }

    @Test fun pageHeightRemainsStableWhileClosingOrReversingTheDrag() = runTest {
        val state = sheetState(this, mutableListOf())
        assertEquals(dismissedBound, state.reservedHeight)
        for (height in listOf(expandedBound, collapsedBound, 90.dp, 1.dp, 60.dp, collapsedBound, 1.dp)) {
            state.snapToAndWait(height)
            assertEquals(collapsedBound, state.reservedHeight)
        }
        state.snapToAndWait(dismissedBound)
        assertEquals(dismissedBound, state.reservedHeight)
    }

    @Test fun dragUsesPhysicalDistanceAndReversalAcrossAnchorIsContinuous() {
        assertEquals(20f, sheetAnchorDelta(50f, 0f, 2.5f))
        assertEquals(-30f, sheetAnchorDelta(-60f, 20f, 2.5f))
        assertEquals(30f, sheetAnchorDelta(60f, -10f, 2.5f))
        assertEquals(-50f, sheetAnchorDelta(-50f, -10f, 2.5f))
        assertEquals(50f, sheetAnchorDelta(50f, 0f, 0f))
    }

    @Test fun dismissingMiniNeverStartsFullPlayerExpansion() = runTest {
        val state = sheetState(this, mutableListOf())
        state.snapToAndWait(60.dp)
        assertEquals(0f, state.progress)
        assertEquals(.5f, state.dismissProgress)
        assertEquals(false, state.isAboveCollapsed)
        state.snapToAndWait(460.dp)
        assertEquals(.5f, state.progress)
        assertEquals(0f, state.dismissProgress)
        assertEquals(true, state.isAboveCollapsed)
    }

    private val dismissedBound = 0.dp
    private val collapsedBound = 120.dp
    private val expandedBound = 800.dp

    private fun sheetState(scope: CoroutineScope, anchors: MutableList<Int>) = PlayerSheetState(
        draggableState = DraggableState { },
        coroutineScope = scope,
        animatable = Animatable(dismissedBound, Dp.VectorConverter).also {
            it.updateBounds(dismissedBound, expandedBound)
        },
        onAnchorChanged = { anchors += it },
        collapsedBound = collapsedBound,
    )

    @Test
    fun `snapTo the collapsed bound remembers the collapsed anchor`() = runTest {
        val anchors = mutableListOf<Int>()
        val state = sheetState(this, anchors)

        state.snapTo(collapsedBound)

        assertEquals(listOf(collapsedAnchor), anchors)
    }

    @Test
    fun `snapTo the expanded bound remembers the expanded anchor`() = runTest {
        val anchors = mutableListOf<Int>()
        val state = sheetState(this, anchors)

        state.snapTo(expandedBound)

        assertEquals(listOf(expandedAnchor), anchors)
    }

    @Test
    fun `snapTo the dismissed bound remembers the dismissed anchor`() = runTest {
        val anchors = mutableListOf<Int>()
        val state = sheetState(this, anchors)

        state.snapTo(dismissedBound)

        assertEquals(listOf(dismissedAnchor), anchors)
    }

    @Test
    fun `snapTo a value between anchors keeps the last anchor`() = runTest {
        val anchors = mutableListOf<Int>()
        val state = sheetState(this, anchors)

        state.snapTo(300.dp)

        assertEquals(emptyList<Int>(), anchors)
    }

    @Test
    fun `snapToAndWait remembers the anchor too`() = runTest {
        val anchors = mutableListOf<Int>()
        val state = sheetState(this, anchors)

        state.snapToAndWait(collapsedBound)

        assertEquals(listOf(collapsedAnchor), anchors)
        assertEquals(collapsedBound, state.value)
    }
}
