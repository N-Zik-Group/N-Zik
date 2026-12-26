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
    fun `requests consume first occurrences in order from one queue scan`() {
        val player = mockk<Player>(relaxed = true)
        val queue = mutableListOf("first/a", "b", "second/a", "playing", "third/a", "c")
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
        val requested = listOf("c", "prefix/a", "a", "missing", "b")

        player.addNext(requested.map(::item))

        assertEquals(listOf(5, 0, 1, 0), removed)
        assertEquals(listOf("playing", "third/a"), queue)
        verify(exactly = 6) { player.getMediaItemAt(any()) }
        verify(exactly = 1) { player.addMediaItems(1, match { it.map(MediaItem::mediaId) == requested }) }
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
