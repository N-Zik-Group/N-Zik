package app.n_zik.android.feature.player.components.controls

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.FlagSet
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.playback.utils.playNextIfAvailable
import app.n_zik.android.playback.utils.playPreviousIfAvailable
import app.n_zik.android.playback.utils.seekPreviousIfAvailable

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PlayerSkipAvailabilityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `queue and command changes refresh shuffle and skip state without recreating player`() {
        val player = mockk<Player>(relaxed = true)
        var next = false
        var queueSize = 1
        val listener = slot<Player.Listener>()
        val visible = mutableStateOf(true)
        every { player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) } answers { next }
        every { player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) } returns false
        every { player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS) } returns true
        every { player.mediaItemCount } answers { queueSize }
        every { player.addListener(capture(listener)) } returns Unit
        compose.setContent {
            if (visible.value) {
                val state = rememberPlayerSkipAvailability(player).value
                Text("${state.next}/${state.previousItem}/${state.previous}/${state.shuffle}")
            } else Text("gone")
        }
        compose.onNodeWithText("false/false/true/false").assertExists()
        compose.runOnIdle {
            next = true
            queueSize = 2
            listener.captured.onEvents(player, Player.Events(FlagSet.Builder().add(Player.EVENT_TIMELINE_CHANGED).build()))
        }
        compose.onNodeWithText("true/false/true/true").assertExists()
        compose.runOnIdle {
            next = false
            listener.captured.onAvailableCommandsChanged(Player.Commands.EMPTY)
        }
        compose.onNodeWithText("false/false/true/true").assertExists()
        compose.runOnIdle {
            queueSize = 1
            listener.captured.onEvents(player, Player.Events(FlagSet.Builder().add(Player.EVENT_TIMELINE_CHANGED).build()))
        }
        compose.onNodeWithText("false/false/true/false").assertExists()
        compose.runOnIdle { visible.value = false }
        compose.onNodeWithText("gone").assertExists()
        verify { player.removeListener(listener.captured) }
    }

    @Test fun `guests and disabled buttons cannot start a carousel or start native playback`() {
        val player = mockk<Player>()
        val enabled = PlayerSkipAvailability(next = true, previousItem = true, previous = true)
        val disabled = enabled.copy(next = false, previous = false)
        val noCarousel: (Boolean) -> Boolean = { error("Disabled tap") }
        for (forward in listOf(true, false)) {
            assertFalse(enabled.trySkip(player, forward, true, noCarousel) { error("Locked") })
            assertFalse(disabled.trySkip(player, forward, false, noCarousel) { error("Unavailable") })
        }
    }

    @Test fun `a handled carousel tap never seeks twice and a declined tap rechecks the native command`() {
        val player = mockk<Player>()
        val enabled = PlayerSkipAvailability(next = true, previousItem = true, previous = true)
        every { player.currentPosition } returns 0L
        every { player.hasPreviousMediaItem() } returns true
        every { player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) } returns false
        val directions = mutableListOf<Boolean>()
        val carousel: (Boolean) -> Boolean = {
            directions += it
            true
        }

        assertTrue(enabled.trySkip(player, true, false, carousel) { error("Forward") })
        assertTrue(enabled.trySkip(player, false, false, carousel) { "3" })
        assertEquals(listOf(true, false), directions)
        verify(exactly = 0) { player.isCommandAvailable(any()) }
        assertFalse(enabled.trySkip(player, true, false, { false }) { error("Forward") })
        verify(exactly = 1) { player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) }
    }

    @Test fun `unavailable skip blocks seek and all prepare resume side effects`() {
        val player = mockk<Player>(relaxed = true)
        every { player.isCommandAvailable(any()) } returns false
        assertFalse(player.playNextIfAvailable())
        assertFalse(player.playPreviousIfAvailable())
        assertFalse(player.seekPreviousIfAvailable())
        verify(exactly = 0) { player.seekToNextMediaItem() }
        verify(exactly = 0) { player.seekToPreviousMediaItem() }
        verify(exactly = 0) { player.seekToPrevious() }
        verify(exactly = 0) { player.prepare() }
        verify(exactly = 0) { player.playWhenReady = any() }
    }
}
