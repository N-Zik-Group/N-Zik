package app.n_zik.android.feature.player.screen.queue

import android.app.Application
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@androidx.annotation.OptIn(UnstableApi::class)
class QueueWindowOrderTest {
    private val player = mockk<Player>(relaxed = true)

    @Test
    fun draggingRepeatedTracksUsesOccurrenceKeysAndCommitsOnlyOnce() {
        val order = QueueWindowOrder(timeline("first", "second", "third"))
        order.onDragChanged(true, locked = false, player = player)
        order.move("first", "second", locked = false)
        order.onTimelineChanged(timeline("replacement"))
        order.move("first", "third", locked = false)
        assertEquals(listOf("second", "third", "first"), order.windows.map { it.uid })
        assertTrue(order.hasLocalOrder)
        verify(exactly = 0) { player.moveMediaItem(any(), any()) }
        order.onDragChanged(false, locked = false, player = player)
        order.onDragChanged(false, locked = false, player = player)
        verify(exactly = 1) { player.moveMediaItem(0, 2) }
        order.onTimelineChanged(timeline("replacement"))
        assertEquals("replacement", order.windows.single().uid)
        assertFalse(order.hasLocalOrder)
    }

    @Test
    fun guestAndUnknownRowsDoNotMutateTheQueue() {
        val order = QueueWindowOrder(timeline("first", "second"))
        order.move("missing", "second", locked = false)
        order.move("first", "missing", locked = false)
        order.move("first", "second", locked = true)
        assertEquals(listOf("first", "second"), order.windows.map { it.uid })
        order.onDragChanged(true, locked = false, player = player)
        order.move("first", "second", locked = false)
        order.onDragChanged(false, locked = true, player = player)
        order.onDragChanged(false, locked = false, player = player)
        verify(exactly = 0) { player.moveMediaItem(any(), any()) }
    }

    private fun timeline(vararg keys: String): Timeline {
        val song = MediaItem.Builder().setMediaId("one-song").build()
        val windows = keys.map { key ->
            Timeline.Window().apply {
                uid = key
                mediaItem = song
            }
        }
        return mockk {
            every { windowCount } returns windows.size
            every { getWindow(any(), any()) } answers { windows[firstArg<Int>()] }
        }
    }
}
