package app.n_zik.android.playback.services.transport

import java.util.concurrent.atomic.AtomicLong

import androidx.media3.common.Player
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import timber.log.Timber

@OptIn(ExperimentalCoroutinesApi::class)
internal abstract class SeekCoalescingPlayerTestBase {
    protected val upstream = mockk<Player>(relaxed = true)
    private val clockMs = AtomicLong(0)
    private val scheduler = TestCoroutineScheduler()
    private val scope = CoroutineScope(UnconfinedTestDispatcher(scheduler))

    protected lateinit var coalescer: SeekCoalescingPlayer
    protected lateinit var listener: Player.Listener

    protected val captured = mutableListOf<String>()

    private val captureTree = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            captured += message
        }
    }

    @BeforeEach
    fun setUp() {
        clockMs.set(0)
        captured.clear()
        Timber.plant(captureTree)
        val slot = slot<Player.Listener>()
        every { upstream.addListener(capture(slot)) } just Runs
        every { upstream.playbackState } returns Player.STATE_BUFFERING
        coalescer = SeekCoalescingPlayer(
            upstream = upstream,
            coalesceWindowMs = 1000L,
            clockMs = { clockMs.get() },
            settleScope = scope,
        )
        listener = slot.captured
    }

    @AfterEach
    fun tearDown() {
        scope.cancel()
        Timber.uproot(captureTree)
        clearMocks(upstream)
    }

    /** Advances both the fake clock and the virtual coroutine time (they track the same timeline). */
    protected fun advance(ms: Long) {
        clockMs.addAndGet(ms)
        scheduler.advanceTimeBy(ms)
    }
}
