package app.n_zik.android.feature.player.screen.queue

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

@OptIn(UnstableApi::class)
class QueueSelectionShuffleTest {
    @Test
    fun `shuffling selected queue entries keeps all other entries in their slots`() {
        val queue = ('a'..'h').toMutableList()
        val selectedIndices = listOf(1, 2, 5, 7)

        shuffleQueueSelection(selectedIndices, listOf(7, 1, 2, 5)) { from, to ->
            queue.add(to, queue.removeAt(from))
        }

        assertEquals(listOf('a', 'h', 'b', 'd', 'e', 'c', 'g', 'f'), queue)
    }

    @Test
    fun `queue mutations resolve checked occurrences after reorder without touching a duplicate`() {
        val sharedTrack = MediaItem.Builder().setMediaId("repeat").build()
        val differentTrack = MediaItem.Builder().setMediaId("different").build()
        val windows = listOf(
            window("unchecked-occurrence", sharedTrack),
            window("different-occurrence", differentTrack),
            window("checked-occurrence", sharedTrack),
        )
        val timeline = mockk<Timeline> {
            every { windowCount } returns windows.size
            every { getWindow(any(), any()) } answers { windows[firstArg()] }
        }

        val selected = selectedQueueIndices(
            timeline,
            setOf("checked-occurrence", "different-occurrence", "removed-occurrence"),
        )
        assertEquals(listOf(1, 2), selected)

        val shuffled = windows.map { it.uid }.toMutableList()
        shuffleQueueSelection(selected, selected.reversed()) { from, to ->
            shuffled.add(to, shuffled.removeAt(from))
        }
        assertEquals(listOf("unchecked-occurrence", "checked-occurrence", "different-occurrence"), shuffled)

        val remaining = windows.map { it.uid }.toMutableList()
        selected.asReversed().forEach { remaining.removeAt(it) }
        assertEquals(listOf("unchecked-occurrence"), remaining)
    }

    @Test
    fun `full queue removal rejects an empty changed or replaced timeline`() {
        val removal = QueueRemoval(setOf("first", "second"), wholeQueue = true)
        assertEquals(listOf(0, 1), removal.matchingIndices(timeline("second", "first")))
        assertNull(removal.matchingIndices(timeline()))
        assertNull(removal.matchingIndices(timeline("first", "second", "new")))
        assertNull(removal.matchingIndices(timeline("first", "new")))
    }

    @Test
    fun `selected removal follows live indices and rejects a missing checked occurrence`() {
        val removal = QueueRemoval(setOf("first", "second"), wholeQueue = false)
        assertEquals(listOf(1, 3), removal.matchingIndices(timeline("new", "second", "unchecked", "first")))
        assertNull(removal.matchingIndices(timeline("first", "unchecked", "replacement")))
    }

    @Test
    fun `sparse swaps issue the same Media3 move sequence as linear selection`() {
        val selected = listOf(1, 2, 5, 7)
        val moves = mutableListOf<Pair<Int, Int>>()
        shuffleQueueSelection(selected, listOf(7, 1, 2, 5)) { from, destination -> moves += from to destination }
        assertEquals(listOf(7 to 1, 2 to 7, 7 to 2, 3 to 7, 7 to 5, 6 to 7), moves)
    }

    @Test
    fun `an unknown selected slot still fails before its move`() {
        assertThrows(IndexOutOfBoundsException::class.java) {
            shuffleQueueSelection(listOf(1, 3), listOf(4, 1)) { _, _ -> error("invalid move") }
        }
    }

    private fun timeline(vararg uids: String): Timeline {
        val windows = uids.map { window(it, MediaItem.EMPTY) }
        return mockk {
            every { windowCount } returns windows.size
            every { getWindow(any(), any()) } answers { windows[firstArg()] }
        }
    }

    private fun window(uid: String, item: MediaItem) = Timeline.Window().apply {
        this.uid = uid
        mediaItem = item
    }
}
