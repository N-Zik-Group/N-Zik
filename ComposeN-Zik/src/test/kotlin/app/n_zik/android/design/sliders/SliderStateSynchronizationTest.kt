package app.n_zik.android.design.sliders

import android.app.Application
import androidx.compose.material3.SliderState
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SliderStateSynchronizationTest {
    @Test
    fun externalValueAndRangeChangesUpdateTheComposedSliderState() = withSliderFrames { composition, recompose ->
        val externalValue = mutableFloatStateOf(12.5f)
        val externalRange = mutableStateOf(10f..20f)
        var observedState: SliderState? = null

        composition.setContent {
            val state = rememberControlledSliderState(
                externalValue.floatValue,
                externalRange.value,
            )
            SideEffect { observedState = state }
        }
        recompose()
        val initial = requireNotNull(observedState)
        assertEquals(12.5f, initial.value, 0f)
        assertEquals(10f..20f, initial.trackRange)
        assertEquals(0, initial.steps)

        externalValue.floatValue = 17.25f
        recompose()
        assertSame(initial, observedState)
        assertEquals(17.25f, requireNotNull(observedState).value, 0f)

        externalRange.value = -5f..5f
        recompose()
        val changedRange = requireNotNull(observedState)
        assertNotSame(initial, changedRange)
        assertEquals(-5f..5f, changedRange.trackRange)
        assertEquals(5f, changedRange.value, 0f)
        assertEquals(0, changedRange.steps)

        externalValue.floatValue = -2.75f
        recompose()
        assertSame(changedRange, observedState)
        assertEquals(-2.75f, changedRange.value, 0f)
    }

    @Test
    fun waveKeepsMovingWhileFlatteningThenStopsAndRestarts() = withSliderFrames { composition, frame ->
        val height = mutableStateOf(2.dp)
        var phase: State<Float>? = null
        composition.setContent {
            val current = rememberWavePhase(height.value)
            SideEffect { phase = current }
        }

        repeat(5) { frame() }
        val moving = requireNotNull(phase)
        val before = moving.value
        height.value = 0.5.dp
        repeat(3) { frame() }
        assertSame(moving, phase)
        assertTrue(moving.value > before)

        height.value = 0.dp
        repeat(3) { frame() }
        assertNull(phase)
        val stopped = moving.value
        repeat(15) { frame() }
        assertEquals(stopped, moving.value, 0f)

        height.value = 2.dp
        repeat(5) { frame() }
        val resumed = requireNotNull(phase)
        assertNotSame(moving, resumed)
        val start = resumed.value
        repeat(3) { frame() }
        assertTrue(resumed.value > start)
        assertEquals(stopped, moving.value, 0f)
    }

    private fun withSliderFrames(block: (Composition, () -> Unit) -> Unit) = runTest {
        val frameClock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + frameClock)
        val runner = launch(frameClock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(NoNodesApplier(), recomposer)
        var frameTime = 0L

        fun recompose() {
            Snapshot.sendApplyNotifications()
            runCurrent()
            frameTime += 16_000_000L
            frameClock.sendFrame(frameTime)
            runCurrent()
        }

        try {
            block(composition, ::recompose)
        } finally {
            composition.dispose()
            recomposer.cancel()
            runner.cancel()
        }
    }

    private class NoNodesApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
