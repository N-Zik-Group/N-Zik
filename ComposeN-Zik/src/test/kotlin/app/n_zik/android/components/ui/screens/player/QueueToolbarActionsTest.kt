package app.n_zik.android.components.ui.screens.player

import android.app.Application
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import app.n_zik.android.components.tab.ItemSelector
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class QueueToolbarActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `shuffle reacts to queue length and checked entry count`() {
        val listener = slot<Player.Listener>()
        val player = mockk<Player>(relaxed = true) {
            every { mediaItemCount } returns 0
            every { addListener(capture(listener)) } answers {}
        }
        lateinit var selection: ItemSelector<Any>
        compose.setContent {
            selection = ItemSelector<Any>()
            val shuffle = ShuffleQueue(player, rememberLazyListState(), rememberCoroutineScope(), selection)
            BasicText(if (shuffle.isEnabled) "Shuffle enabled" else "Shuffle disabled")
        }

        fun publishTrackCount(count: Int) {
            val timeline = mockk<Timeline> { every { windowCount } returns count }
            compose.runOnIdle { listener.captured.onTimelineChanged(timeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) }
        }

        compose.onNodeWithText("Shuffle disabled").assertExists()
        publishTrackCount(1)
        compose.onNodeWithText("Shuffle disabled").assertExists()
        publishTrackCount(2)
        compose.onNodeWithText("Shuffle enabled").assertExists()

        compose.runOnIdle {
            selection.isActive = true
            selection.toggle("first") { it }
        }
        compose.onNodeWithText("Shuffle disabled").assertExists()
        compose.runOnIdle { selection.toggle("second") { it } }
        compose.onNodeWithText("Shuffle enabled").assertExists()
        compose.runOnIdle { selection.isActive = false }
        publishTrackCount(1)
        compose.onNodeWithText("Shuffle disabled").assertExists()
    }
}
