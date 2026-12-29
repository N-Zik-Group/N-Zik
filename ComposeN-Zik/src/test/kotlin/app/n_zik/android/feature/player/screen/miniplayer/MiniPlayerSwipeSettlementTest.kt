package app.n_zik.android.feature.player.screen.miniplayer

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import timber.log.Timber

@OptIn(ExperimentalMaterial3Api::class)
class MiniPlayerSwipeSettlementTest {
    private val state = mockk<SwipeToDismissBoxState>()
    private val logged = mutableListOf<Throwable>()
    private val capture = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (tag == "MiniPlayer" && t != null) logged += t
        }
    }

    @Before
    fun setUp() {
        every { state.targetValue } returns SwipeToDismissBoxValue.EndToStart
        Timber.plant(capture)
    }

    @After
    fun tearDown() {
        Timber.uproot(capture)
    }

    @Test
    fun interruptedSwipePropagatesCancellationWithoutReportingAnError() = runTest {
        val cancelled = CancellationException("Gesture superseded")
        coEvery { state.snapTo(SwipeToDismissBoxValue.Settled) } throws cancelled

        try {
            state.settleForPlayerOpening()
            fail("The interrupted gesture must propagate cancellation")
        } catch (caught: CancellationException) {
            assertSame(cancelled, caught)
        }
        assertTrue(logged.isEmpty())
    }

    @Test
    fun failedSettlementReportsTheOriginalErrorOnce() = runTest {
        val failure = IllegalStateException("Missing anchor")
        coEvery { state.snapTo(SwipeToDismissBoxValue.Settled) } throws failure

        state.settleForPlayerOpening()

        assertSame(failure, logged.single())
    }

    @Test
    fun settledSwipeDoesNotStartAnotherMutation() = runTest {
        every { state.targetValue } returns SwipeToDismissBoxValue.Settled

        state.settleForPlayerOpening()

        coVerify(exactly = 0) { state.snapTo(any()) }
        assertTrue(logged.isEmpty())
    }
}
