package app.n_zik.android.feature.listentogether.session.playback.guest

import io.mockk.clearMocks
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.feature.listentogether.session.playback.sync.GuestLocalPauseSyncTestBase
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.feature.listentogether.session.transport.PlaybackActionPayload
import app.n_zik.android.feature.listentogether.session.transport.PlaybackActions
import app.n_zik.android.feature.listentogether.session.transport.TrackInfo
import app.n_zik.android.feature.listentogether.session.transport.queue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
internal class ListenTogetherGuestQueueTest : GuestLocalPauseSyncTestBase() {
    private fun ListenTogetherGuestQueue.clear() {
        applyGuestQueueAction(PlaybackActionPayload(action = PlaybackActions.QUEUE_CLEAR), null, null) {
            error("Legacy clear must not apply a canonical queue")
        }
    }

    private fun playerQueue(index: Int, size: Int = 5): MutableList<Int> {
        val tracks = MutableList(size) { it }
        every { mockPlayer.mediaItemCount } answers { tracks.size }
        every { mockPlayer.currentMediaItemIndex } returns index
        every { mockPlayer.removeMediaItems(any(), any()) } answers {
            tracks.subList(firstArg<Int>(), secondArg<Int>()).clear()
        }
        every { mockPlayer.clearMediaItems() } answers { tracks.clear() }
        return tracks
    }

    @Test
    fun `legacy clear retains the prefix and current track for each queue boundary`() = runTest {
        val queue = ListenTogetherGuestQueue(this, "GuestQueue")
        for ((index, size) in listOf(1 to 5, 0 to 5, 3 to 5, 4 to 5, -1 to 5, 5 to 5, 0 to 0)) {
            clearMocks(mockPlayer, answers = false)
            val tracks = playerQueue(index, size)
            val original = tracks.toList()
            val current = original.getOrNull(index)
            queue.clear()
            testScheduler.runCurrent()

            val remove = index in 0 until (size - 1)
            assertEquals(if (remove) original.take(index + 1) else original, tracks)
            assertEquals(current, tracks.getOrNull(mockPlayer.currentMediaItemIndex))
            verify(exactly = if (remove) 1 else 0) { mockPlayer.removeMediaItems(any(), any()) }
            verify(exactly = 0) { mockPlayer.clearMediaItems() }
        }
    }

    @Test
    fun `pending clears are ignored after invalidation or disconnection`() = runTest {
        val queue = ListenTogetherGuestQueue(this, "GuestQueue")
        val tracks = playerQueue(1)
        val original = tracks.toList()
        queue.clear()
        queue.clear()
        queue.invalidate()
        testScheduler.runCurrent()
        assertEquals(original, tracks)
        assertEquals(1, tracks[mockPlayer.currentMediaItemIndex])

        queue.clear()
        setPrivate(ListenTogetherPlayerBridge, "service", null)
        testScheduler.runCurrent()
        assertEquals(original, tracks)
        assertEquals(1, tracks[mockPlayer.currentMediaItemIndex])
        verify(exactly = 0) { mockPlayer.removeMediaItems(any(), any()) }
        verify(exactly = 0) { mockPlayer.clearMediaItems() }
    }

    @Test
    fun `revisioned clear delegates to canonical playback only`() = runTest {
        val queue = ListenTogetherGuestQueue(this, "GuestQueue")
        val updates = mutableListOf<List<TrackInfo>>()
        queue.applyGuestQueueAction(
            PlaybackActionPayload(action = PlaybackActions.QUEUE_CLEAR, revision = 2L),
            null,
            null,
        ) { updates.add(it) }
        testScheduler.runCurrent()

        assertEquals(listOf(emptyList<TrackInfo>()), updates)
        verify(exactly = 0) { mockPlayer.currentMediaItemIndex }
        verify(exactly = 0) { mockPlayer.removeMediaItems(any(), any()) }
        verify(exactly = 0) { mockPlayer.clearMediaItems() }
    }
}
