package app.n_zik.android.feature.player.components.timeline

import androidx.compose.runtime.State
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Before
import org.junit.Rule

import app.n_zik.android.playback.controls.POSITION_POLL_INTERVAL_MS
import app.n_zik.android.playback.controls.positionAndDurationState

internal abstract class PositionAndDurationStateTestBase {
    @get:Rule
    val composeRule = createComposeRule()

    protected val player = mockk<Player>(relaxed = true)
    protected var livePosition = 53_795L
    protected var liveDuration = 241_661L
    protected lateinit var state: State<Pair<Long, Long>>

    @Before
    fun setUp() {
        every { player.currentPosition } answers { livePosition }
        every { player.duration } answers { liveDuration }
    }

    @After
    fun tearDown() = unmockkAll()

    protected fun content() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            state = player.positionAndDurationState()
        }
    }

    protected fun tick() {
        composeRule.mainClock.advanceTimeBy(POSITION_POLL_INTERVAL_MS * 2)
        composeRule.waitForIdle()
    }

    protected val listenerSlot = slot<Player.Listener>()

    // media3 1.10.1 Player.PositionInfo has no simple (position, duration) constructor - the
    // listener under test ignores the arguments entirely, so a minimal valid instance suffices.
    protected fun posInfo(positionMs: Long): Player.PositionInfo =
        Player.PositionInfo(null, 0, null, 0, positionMs, positionMs, 0, 1)
}
