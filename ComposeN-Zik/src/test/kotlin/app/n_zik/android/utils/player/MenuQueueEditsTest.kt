package app.n_zik.android.utils.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import app.n_zik.android.R
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.utils.player.excludeMediaItems
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MenuQueueEditsTest {
    @Test
    fun `play next preserves the current occurrence and replaces only queued duplicates`() {
        val plan = planMenuPlayNext(
            currentIndex = 1,
            queueIds = listOf("previous", "current", "next", "current", "tail"),
            nextIds = listOf("current", "previous", "new"),
            shuffledIndices = emptyList(),
        )

        assertEquals(listOf(3, 0), plan.removals)
        assertEquals(1, plan.insertionIndex)
    }

    @Test
    fun `play next schedules the requested order immediately after current in shuffle`() {
        val plan = planMenuPlayNext(
            currentIndex = 1,
            queueIds = listOf("previous", "current", "next", "current", "tail"),
            nextIds = listOf("current", "previous", "new"),
            shuffledIndices = listOf(4, 1, 0, 3, 2),
        )

        assertArrayEquals(intArrayOf(5, 0, 1, 2, 3, 4), plan.shuffleOrder)
    }

    @Test
    fun `single track play next starts idle and ended playback on the current player`() = runBlocking {
        val original = mockk<Player>(relaxed = true)
        val context = mockk<Context>()
        val song = MediaItem.Builder().setMediaId("track").build()
        var current = original
        val edits = MenuQueueEdits({ current }, setShuffleOrder = {})

        mockkStatic("app.n_zik.android.utils.player.PlayerKt") {
            mockkObject(Toaster) {
                every { Toaster.s(R.string.player_queue_added_next_message) } just Runs
                for (state in listOf(Player.STATE_IDLE, Player.STATE_ENDED)) {
                    current = original
                    val replacement = mockk<Player>(relaxed = true)
                    every { replacement.playbackState } returns state
                    every { original.excludeMediaItems(listOf(song), context, reportAllExcluded = true) } answers {
                        current = replacement
                        listOf(song)
                    }

                    assertTrue(checkNotNull(edits.capture()).playNext(song, context))
                    verify { replacement.setMediaItem(match { it.mediaId == song.mediaId }, true) }
                    verify { replacement.prepare() }
                    verify { replacement.playWhenReady = true }
                    verify(exactly = 0) { replacement.setMediaItems(any()) }
                }
                verify(exactly = 0) { original.setMediaItem(any(), any<Boolean>()) }
                verify(exactly = 2) { Toaster.s(R.string.player_queue_added_next_message) }
            }
        }
    }

    @Test
    fun `clear during filtering invalidates captured single and batch play next requests`() = runBlocking {
        for (single in listOf(true, false)) {
            val player = mockk<Player>(relaxed = true)
            val context = mockk<Context>()
            val songs = listOf(MediaItem.Builder().setMediaId("track").build())
            val filterStarted = CompletableDeferred<Unit>()
            val filterCanFinish = CompletableDeferred<Unit>()
            val edits = MenuQueueEdits({ player }, setShuffleOrder = {})
            mockkStatic("app.n_zik.android.utils.player.PlayerKt")
            try {
                every { player.excludeMediaItems(songs, context, reportAllExcluded = true) } answers {
                    filterStarted.complete(Unit)
                    runBlocking { withTimeout(5_000) { filterCanFinish.await() } }
                    songs
                }
                val request = checkNotNull(edits.capture())
                val result = async {
                    if (single) request.playNext(songs.single(), context)
                    else request.queue(songs, context, playNext = true)
                }
                withTimeout(5_000) { filterStarted.await() }
                edits.invalidate()
                filterCanFinish.complete(Unit)

                assertFalse(result.await())
                verify(exactly = 0) { player.setMediaItem(any(), any<Boolean>()) }
                verify(exactly = 0) { player.setMediaItems(any()) }
            } finally {
                filterCanFinish.complete(Unit)
                unmockkStatic("app.n_zik.android.utils.player.PlayerKt")
            }
        }
    }
}
