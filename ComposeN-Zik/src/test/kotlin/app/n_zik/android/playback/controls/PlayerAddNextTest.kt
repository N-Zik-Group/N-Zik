package app.n_zik.android.playback.controls

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@OptIn(UnstableApi::class)
class PlayerAddNextTest {
    private fun item(id: String) = MediaItem.Builder().setMediaId(id).build()

    @Test
    fun `twenty requests at the front of a large queue read only those twenty items`() {
        val player = mockk<Player>(relaxed = true)
        val requested = List(20) { item("song/$it") }
        every { player.playbackState } returns Player.STATE_READY
        every { player.mediaItemCount } returns 5000
        every { player.getMediaItemAt(any()) } answers { item("queue/${firstArg<Int>()}") }

        player.addNext(requested)

        verify(exactly = 20) { player.getMediaItemAt(any()) }
        verify(exactly = 20) { player.removeMediaItem(0) }
    }

    private fun verifyRemovals(
        initial: List<String>,
        requested: List<String>,
        expectedReads: Int,
        expectedRemovals: List<Int>,
        expectedQueue: List<String>,
    ) {
        val player = mockk<Player>(relaxed = true)
        val queue = initial.toMutableList()
        val removed = mutableListOf<Int>()
        every { player.playbackState } returns Player.STATE_READY
        every { player.mediaItemCount } answers { queue.size }
        every { player.currentMediaItemIndex } answers { queue.indexOf("playing") }
        every { player.getMediaItemAt(any()) } answers { item(queue[firstArg<Int>()]) }
        every { player.removeMediaItem(any()) } answers {
            val index = firstArg<Int>()
            removed += index
            queue.removeAt(index)
            Unit
        }

        player.addNext(requested.map(::item))

        assertEquals(expectedRemovals, removed)
        assertEquals(expectedQueue, queue)
        verify(exactly = expectedReads) { player.getMediaItemAt(any()) }
        val insertion = expectedQueue.indexOf("playing") + 1
        verify(exactly = 1) { player.addMediaItems(insertion, match { it.map(MediaItem::mediaId) == requested }) }
    }

    @Test
    fun `surplus copies cannot satisfy another id or hide a requested duplicate`() {
        verifyRemovals(
            initial = listOf("a", "a", "a", "b", "c", "playing"),
            requested = listOf("c", "a", "prefix/a", "b"),
            expectedReads = 5,
            expectedRemovals = listOf(4, 0, 0, 1),
            expectedQueue = listOf("a", "playing"),
        )
    }

    @Test
    fun `requests consume first occurrences in order from one queue scan`() {
        verifyRemovals(
            initial = listOf("first/a", "b", "second/a", "playing", "third/a", "c"),
            requested = listOf("c", "prefix/a", "a", "missing", "b"),
            expectedReads = 6,
            expectedRemovals = listOf(5, 0, 1, 0),
            expectedQueue = listOf("playing", "third/a"),
        )
    }

    @Test
    fun `idle and ended queues restart with every requested occurrence`() {
        for (state in listOf(Player.STATE_IDLE, Player.STATE_ENDED)) {
            val player = mockk<Player>(relaxed = true)
            every { player.playbackState } returns state
            val ids = listOf("b", "a", "b")
            player.addNext(ids.map(::item))
            verify(exactly = 1) { player.setMediaItems(match { it.map(MediaItem::mediaId) == ids }) }
            verify(exactly = if (state == Player.STATE_IDLE) 1 else 0) { player.prepare() }
            verify(exactly = 1) { player.play() }
        }
    }
}
