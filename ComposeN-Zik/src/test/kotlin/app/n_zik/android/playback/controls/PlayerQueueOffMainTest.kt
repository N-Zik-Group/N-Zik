package app.n_zik.android.playback.controls

import java.util.concurrent.atomic.AtomicReference

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

import app.n_zik.android.R
import app.n_zik.android.design.toast.ToastRelay
import app.n_zik.android.design.toast.Toaster

/** Selection filters run once on DATA before the live queue is edited. */
class PlayerQueueOffMainTest {

    private fun mediaItem(id: String, title: String? = null) = MediaItem.Builder().setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build()).build()

    @BeforeEach
    fun setup() {
        mockkStatic("app.n_zik.android.playback.controls.PlayerKt")
    }

    @AfterEach
    fun teardown() {
        unmockkAll()
    }

    @Test
    fun `playback preparation cleans each occurrence once and maps duplicates to the first track`() {
        val items = List(2_000) { mediaItem("song-" + it % 50, title = "Track $it") }
        var conversions = 0
        val (queue, index) = preparePlaybackQueue(items, items.lastIndex) {
            conversions++
            it
        }
        assertEquals(items.size, conversions)
        assertEquals(items.take(50), queue)
        assertEquals(49, index)
        assertSame(items[49], queue[index])
        assertEquals(-1, preparePlaybackQueue(emptyList(), 0).second)
        assertEquals(-1, preparePlaybackQueue(items.take(2), -1) { it }.second)
    }

    @Test
    fun `play next swipe reports the completed edit and missing player`() {
        mockkObject(Toaster)
        mockkObject(ToastRelay)
        every {
            ToastRelay.successWithResourceIdentity(
                R.string.player_queue_added_next_title_format, R.string.player_queue_added_next_message, "Next Song",
            )
        } just Runs
        every { Toaster.e(R.string.common_error_title) } just Runs
        val player = mockk<Player>()
        val item = mediaItem("next", "Next Song")
        every { player.addNext(item, null) } just Runs

        player.playNextFromSwipe(item)
        (null as Player?).playNextFromSwipe(item)

        verify(exactly = 1) { player.addNext(item, null) }
        verify(exactly = 1) {
            ToastRelay.successWithResourceIdentity(
                R.string.player_queue_added_next_title_format, R.string.player_queue_added_next_message, "Next Song",
            )
        }
        verify(exactly = 1) { Toaster.e(R.string.common_error_title) }
    }

    @Test
    fun `enqueue swipe honours exclusions and names the queued song`() {
        mockkObject(ToastRelay)
        val player = mockk<Player>()
        val context = mockk<Context>()
        val item = mediaItem("queued", "Queued Song")
        val excluded = mediaItem("excluded", "Excluded Song")
        every { player.excludeMediaItem(item, context) } returns false
        every { player.excludeMediaItem(excluded, context) } returns true
        every { player.enqueue(item, null) } just Runs
        every {
            ToastRelay.successWithResourceIdentity(
                R.string.player_queue_added_title_format, R.string.player_queue_added_message, "Queued Song",
            )
        } just Runs

        player.enqueueFromSwipe(item, context)
        player.enqueueFromSwipe(excluded, context)

        verify(exactly = 1) { player.enqueue(item, null) }
        verify(exactly = 0) { player.enqueue(excluded, null) }
        verify(exactly = 1) {
            ToastRelay.successWithResourceIdentity(
                R.string.player_queue_added_title_format, R.string.player_queue_added_message, "Queued Song",
            )
        }
    }

    @Test
    fun `addNextOffMain calls addNext with the filtered list and a null context`() = runTest {
        val player = mockk<Player>(relaxed = true)
        val context = mockk<Context>()
        val original = listOf(mediaItem("a"), mediaItem("b"))
        val filtered = listOf(mediaItem("a"))
        every { player.excludeMediaItems(original, context, reportAllExcluded = true) } returns filtered
        every { player.addNext(any<List<MediaItem>>(), any()) } just Runs

        player.addNextOffMain(original, context, feedback = false)

        verify(exactly = 1) { player.excludeMediaItems(original, context, reportAllExcluded = true) }
        verify(exactly = 1) { player.addNext(match<List<MediaItem>> { it === filtered }, null) }
        verify(exactly = 0) { player.addNext(match<List<MediaItem>> { it === original }, context) }
    }

    @Test
    fun `enqueueOffMain appends only the filtered list`() = runTest {
        mockkObject(ToastRelay)
        every {
            ToastRelay.successWithResourceIdentity(
                R.string.player_queue_added_title_format, R.string.player_queue_added_message, "Queued Song",
            )
        } just Runs
        val player = mockk<Player>(relaxed = true)
        val context = mockk<Context>()
        val original = listOf(mediaItem("a"), mediaItem("b", "Queued Song"))
        val filtered = original.takeLast(1)
        every { player.excludeMediaItems(original, context, reportAllExcluded = true) } returns filtered
        every { player.playbackState } returns Player.STATE_READY

        assertTrue(player.enqueueOffMain(original, context))

        verify(exactly = 1) { player.excludeMediaItems(original, context, reportAllExcluded = true) }
        verify(exactly = 1) { player.playbackState }
        verify(exactly = 1) { player.addMediaItems(0, match { it.map(MediaItem::mediaId) == listOf("b") }) }
        verify(exactly = 1) {
            ToastRelay.successWithResourceIdentity(
                R.string.player_queue_added_title_format, R.string.player_queue_added_message, "Queued Song",
            )
        }
    }

    @Test
    fun `play next reports filtered count and idle enqueue reports published deduplicated count`() = runTest {
        mockkObject(ToastRelay)
        every { ToastRelay.successWithPlural(any(), any(), any(), relayCount = false) } just Runs
        val player = mockk<Player>(relaxed = true)
        val context = mockk<Context>()
        val selected = listOf(mediaItem("a"), mediaItem("a"), mediaItem("b"), mediaItem("excluded"))
        val filtered = selected.dropLast(1)
        every { player.excludeMediaItems(selected, context, reportAllExcluded = true) } returns filtered
        every { player.playbackState } returns Player.STATE_IDLE
        every { player.launchForcePlayAtIndex(filtered, 0, any(), any()) } answers {
            every { player.mediaItemCount } returns 2
            lastArg<() -> Unit>()()
            CompletableDeferred(Unit)
        }

        assertTrue(player.addNextOffMain(selected, context))
        assertTrue(player.enqueueOffMain(selected, context))

        verify(exactly = 1) {
            ToastRelay.successWithPlural(
                R.plurals.player_queue_added_next_track_count, R.string.player_queue_added_next_message, 3,
                relayCount = false,
            )
        }
        verify(exactly = 1) {
            ToastRelay.successWithPlural(
                R.plurals.player_queue_added_track_count, R.string.player_queue_added_message, 2, relayCount = false,
            )
        }
    }

    @Test
    fun `addNextOffMain runs excludeMediaItems off the caller's thread`() = runTest {
        val player = mockk<Player>(relaxed = true)
        val context = mockk<Context>()
        val items = listOf(mediaItem("a"))
        val callerThreadName = Thread.currentThread().name
        var filterThreadName: String? = null
        every { player.excludeMediaItems(items, context, reportAllExcluded = true) } answers {
            filterThreadName = Thread.currentThread().name
            items
        }
        every { player.addNext(any<List<MediaItem>>(), any()) } just Runs

        player.addNextOffMain(items, context, feedback = false)

        assertNotEquals(
            "excludeMediaItems must not run on the caller's (UI-simulating) thread once dispatched via addNextOffMain",
            callerThreadName,
            filterThreadName
        )
    }

    @Test
    fun `enqueueOffMain runs excludeMediaItems off the caller's thread`() = runTest {
        val player = mockk<Player>(relaxed = true)
        val context = mockk<Context>()
        val items = listOf(mediaItem("a"))
        val callerThreadName = Thread.currentThread().name
        var filterThreadName: String? = null
        every { player.excludeMediaItems(items, context, reportAllExcluded = true) } answers {
            filterThreadName = Thread.currentThread().name
            items
        }
        every { player.playbackState } returns Player.STATE_READY

        player.enqueueOffMain(items, context, feedback = false)

        assertNotEquals(
            "excludeMediaItems must not run on the caller's (UI-simulating) thread once dispatched via enqueueOffMain",
            callerThreadName,
            filterThreadName
        )
    }

    @Test
    fun `empty and filtered out selections do not mutate the queue`() = runTest {
        val player = mockk<Player>(relaxed = true)
        val context = mockk<Context>()
        val items = listOf(mediaItem("excluded"))
        every { player.excludeMediaItems(items, context, reportAllExcluded = true) } returns emptyList()

        assertFalse(player.addNextOffMain(emptyList(), context))
        assertFalse(player.enqueueOffMain(emptyList(), context))
        assertFalse(player.addNextOffMain(items, context))
        assertFalse(player.enqueueOffMain(items, context))
        verify(exactly = 0) { player.addNext(any<List<MediaItem>>(), any()) }
        verify(exactly = 0) { player.addMediaItems(any<Int>(), any<List<MediaItem>>()) }
    }

    @Test
    fun `queue edit targets the replacement player after filtering`() = runTest {
        val oldPlayer = mockk<Player>(relaxed = true)
        val replacement = mockk<Player>(relaxed = true)
        val activePlayer = AtomicReference(oldPlayer)
        val context = mockk<Context>()
        val items = listOf(mediaItem("track"))
        every { oldPlayer.excludeMediaItems(items, context, reportAllExcluded = true) } answers {
            activePlayer.set(replacement)
            items
        }
        every { replacement.addNext(items, null) } just Runs
        every { replacement.playbackState } returns Player.STATE_READY

        for (playNext in listOf(true, false)) {
            activePlayer.set(oldPlayer)
            assertTrue(queueMediaItemsOffMain(items, context, playNext, feedback = false, currentPlayer = activePlayer::get))
        }

        verify(exactly = 1) { replacement.addNext(items, null) }
        verify(exactly = 1) { replacement.addMediaItems(0, match { it.map(MediaItem::mediaId) == listOf("track") }) }
        verify(exactly = 0) { oldPlayer.addNext(any<List<MediaItem>>(), any()) }
        verify(exactly = 0) { oldPlayer.addMediaItems(any<Int>(), any<List<MediaItem>>()) }
    }
}
