package app.n_zik.android.playback.services.streaming

import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.models.Song
import app.n_zik.android.data.metadata.renamedSongTitle
import app.n_zik.android.core.media.EXPLICIT_BUNDLE_TAG
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import io.mockk.verifyOrder
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.playback.exceptions.ExplicitContentException

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LocalPlaybackPolicyTest {
    @Test
    fun `automatic advance in shuffled order receives fresh upcoming local sources`() {
        val current = localItem(1)
        val repeated = localItem(7)
        val remote = item("remote", "https://example.test/stream", "local:90")
        val keyless = item("foreign", "file:///local:8.flac", null)
        val outsidePreparedRun = localItem(9)
        val opening = localItem(10)
        val initialItems = listOf(repeated, remote, keyless, current, repeated, outsidePreparedRun, opening)
        val preparedOrder = listOf(3, 4, 1, 0, 2, 6, 5)
        val untouchedOrder = ShuffleOrder.DefaultShuffleOrder(preparedOrder.toIntArray(), 3L)
        val sourceQueue = initialItems.map { BufferedSource(it, true) }.toMutableList()
        val currentSource = sourceQueue[3]
        val timeline = timeline(initialItems, preparedOrder, setOf(6, 5))
        val player = mockk<ExoPlayer> {
            every { currentTimeline } returns timeline
            every { currentMediaItemIndex } returns 3
            every { playbackState } returns Player.STATE_READY
            every { repeatMode } returns Player.REPEAT_MODE_ALL
            every { shuffleModeEnabled } returns true
            every { shuffleOrder } returns untouchedOrder
            every { shuffleOrder = untouchedOrder } returns Unit
            every { getMediaItemAt(any()) } answers { sourceQueue[firstArg()].item }
            every { removeMediaItems(any(), any()) } answers { sourceQueue.subList(firstArg(), secondArg()).clear() }
            every { addMediaItems(any(), any()) } answers {
                sourceQueue.addAll(firstArg(), secondArg<List<MediaItem>>().map { BufferedSource(it, false) })
            }
        }

        assertTrue(player.refreshPendingPlaybackSources())

        assertEquals(initialItems, sourceQueue.map(BufferedSource::item))
        assertSame(currentSource, sourceQueue[3])
        assertSame(repeated, sourceQueue[4].item)
        assertFalse(sourceQueue[preparedOrder[1]].openedBeforePolicyChange)
        assertFalse(sourceQueue[0].openedBeforePolicyChange)
        assertFalse(sourceQueue[6].openedBeforePolicyChange)
        assertTrue(sourceQueue[1].openedBeforePolicyChange)
        assertTrue(sourceQueue[2].openedBeforePolicyChange)
        assertTrue(sourceQueue[5].openedBeforePolicyChange)
        verify(exactly = 1) { player.shuffleOrder = untouchedOrder }
        verify(exactly = 0) { player.seekTo(any(), any()); player.pause(); player.stop() }
    }

    @Test
    fun `repeat one leaves its current window intact`() {
        val items = listOf(localItem(1), localItem(7))
        val player = mockk<ExoPlayer> {
            every { playbackState } returns Player.STATE_READY
            every { currentTimeline } returns timeline(items, listOf(0, 1), emptySet())
            every { currentMediaItemIndex } returns 0
            every { repeatMode } returns Player.REPEAT_MODE_ONE
            every { shuffleModeEnabled } returns false
        }

        assertFalse(player.refreshPendingPlaybackSources())
        verify(exactly = 0) { player.removeMediaItems(any(), any()); player.addMediaItems(any(), any()) }
    }

    @Test
    fun `policy toggle reloads a prepared paused local selection without playing or seeking`() {
        val player = mockk<ExoPlayer>(relaxed = true) {
            every { currentMediaItem } returns localItem(7)
            every { playerError } returns null
            every { playbackState } returns Player.STATE_READY
            every { isPlaying } returns false
        }

        assertTrue(player.refreshPlaybackPolicy(enabled = true))
        verifyOrder { player.stop(); player.prepare() }
        verify(exactly = 0) { player.play(); player.seekTo(any(), any()); player.removeMediaItems(any(), any()) }
    }

    @Test
    fun `policy toggle clears a buffered repeat without stopping the current playing item`() {
        val current = localItem(7)
        val timeline = timeline(listOf(current), listOf(0), emptySet())
        val player = mockk<ExoPlayer>(relaxed = true) {
            every { currentMediaItem } returns current
            every { currentTimeline } returns timeline
            every { playerError } returns null
            every { playbackState } returns Player.STATE_READY
            every { isPlaying } returns true
            every { repeatMode } returns Player.REPEAT_MODE_ONE
            every { currentMediaItemIndex } returns 0
            every { shuffleModeEnabled } returns false
            every { timeline.getNextWindowIndex(0, Player.REPEAT_MODE_ONE, false) } returns 0
        }

        assertTrue(player.refreshPlaybackPolicy(enabled = true))
        verifyOrder { player.repeatMode = Player.REPEAT_MODE_OFF; player.repeatMode = Player.REPEAT_MODE_ONE }
        verify(exactly = 0) { player.stop(); player.seekTo(any(), any()) }
    }

    @Test
    fun `disabling policy retries only its local refusal and keeps playback paused`() {
        val explicit = ExplicitContentException()
        val refused = mockk<ExoPlaybackException> { every { cause } returns explicit }
        val player = mockk<ExoPlayer>(relaxed = true) {
            every { currentMediaItem } returns localItem(7)
            every { playerError } returns refused
            every { playbackState } returns Player.STATE_IDLE
            every { playWhenReady } returns true
        }

        assertTrue(player.refreshPlaybackPolicy(enabled = false))
        verifyOrder { player.playWhenReady = false; player.prepare() }
        verify(exactly = 0) { player.play(); player.stop() }

        every { player.playerError } returns mockk { every { cause } returns null }
        assertFalse(player.refreshPlaybackPolicy(enabled = false))
        every { player.playerError } returns refused
        every { player.currentMediaItem } returns item("online", "https://example.test/stream", "local:7")
        assertFalse(player.refreshPlaybackPolicy(enabled = false))
        verify(exactly = 1) { player.prepare() }
    }

    @Test
    fun `a newly blocked canonical remote current item discards its buffered repeat without seeking`() {
        val current = item("abcdefghijk", "abcdefghijk", "abcdefghijk")
        val player = mockk<ExoPlayer>(relaxed = true) {
            every { currentMediaItem } returns current
            every { playerError } returns null
            every { playbackState } returns Player.STATE_BUFFERING
            every { playWhenReady } returns true
            every { repeatMode } returns Player.REPEAT_MODE_ONE
        }

        assertTrue(player.refreshPlaybackPolicy(true, committed = mapOf(current.mediaId to CommittedExplicitMarker.Explicit)))
        verifyOrder { player.pause(); player.stop(); player.prepare() }
        verify(exactly = 0) { player.play(); player.seekTo(any(), any()); player.removeMediaItems(any(), any()) }
    }

    @Test
    fun `an allowed remote current item and allowed preloads keep their prepared periods`() {
        val current = item("abcdefghijk", "abcdefghijk", "abcdefghijk")
        val blocked = item("lmnopqrstuv", "lmnopqrstuv", "lmnopqrstuv")
        val allowed = item("123456789ab", "123456789ab", "123456789ab")
        val rows = listOf(current, allowed, blocked)
        val originalShuffle = ShuffleOrder.DefaultShuffleOrder(rows.size, 3L)
        val timeline = timeline(rows, listOf(0, 1, 2), emptySet())
        val player = mockk<ExoPlayer>(relaxed = true) {
            every { currentMediaItem } returns current
            every { currentTimeline } returns timeline
            every { playerError } returns null
            every { playbackState } returns Player.STATE_READY
            every { shuffleOrder } returns originalShuffle
            every { getMediaItemAt(2) } returns blocked
        }

        val markers = mapOf(
            current.mediaId to CommittedExplicitMarker.Unmarked,
            allowed.mediaId to CommittedExplicitMarker.Unmarked,
            blocked.mediaId to CommittedExplicitMarker.Explicit,
        )
        assertTrue(player.refreshPlaybackPolicy(true, committed = markers))
        assertTrue(blocked.blocksPreparedPlayback(markers, preparedWithPolicy = false))
        assertTrue(blocked.blocksPreparedPlayback(markers, preparedWithPolicy = true))
        assertFalse(allowed.blocksPreparedPlayback(markers, preparedWithPolicy = false))
        val legacy = item(blocked.mediaId, "https://example.test/stream", blocked.mediaId)
        assertFalse(legacy.blocksPreparedPlayback(markers, preparedWithPolicy = false))
        verify(exactly = 1) { player.removeMediaItems(2, 3); player.addMediaItems(2, listOf(blocked)) }
        verify(exactly = 0) { player.removeMediaItems(1, 2); player.pause(); player.stop() }
    }

    @Test
    fun `opening audio checks the matching provisional marker until a manual override is committed`() = runTest {
        val id = "abcdefghijk"
        val marked = item(id, id, id).buildUpon().setMediaMetadata(
            MediaMetadata.Builder().setExtras(Bundle().apply { putBoolean(EXPLICIT_BUNDLE_TAG, true) }).build(),
        ).build()
        val clean = item(id, id, id)
        val songs = mockk<SongTable>()
        var stored: Song? = null
        coEvery { songs.findByIdDirect(id) } answers { stored }
        mockkObject(Database)
        try {
            every { Database.songTable } returns songs
            assertFailsWith<ExplicitContentException> { requireAllowedPlaybackAsync(id, marked) }
            for (title in listOf("", "Unmarked provider title")) {
                stored = Song(id = id, title = title, artistsText = null, durationText = null, thumbnailUrl = null)
                assertFailsWith<ExplicitContentException> { requireAllowedPlaybackAsync(id, marked) }
                requireAllowedPlaybackAsync(id, clean)
            }
            stored = stored?.copy(title = "modified:explicit-clear:Legacy literal title")
            assertFailsWith<ExplicitContentException> { requireAllowedPlaybackAsync(id, marked) }
            stored = stored?.copy(title = renamedSongTitle("e:Original", "Cleared by the user", explicitChoice = false))
            requireAllowedPlaybackAsync(id, marked)
            stored = stored?.copy(title = "modified:e:Marked by the user")
            assertFailsWith<ExplicitContentException> { requireAllowedPlaybackAsync(id, clean) }
            stored = null
            val mismatched = marked.buildUpon().setUri("lmnopqrstuv").setCustomCacheKey("lmnopqrstuv").build()
            requireAllowedPlaybackAsync(id, mismatched)
        } finally {
            unmockkObject(Database)
        }
    }

    private fun timeline(items: List<MediaItem>, order: List<Int>, placeholders: Set<Int>): Timeline = mockk {
        every { windowCount } returns items.size
        every { getNextWindowIndex(any(), any(), any()) } answers {
            val position = order.indexOf(firstArg<Int>()) + 1
            order.getOrNull(position) ?: if (secondArg<Int>() == Player.REPEAT_MODE_ALL) order.first() else C.INDEX_UNSET
        }
        every { getWindow(any(), any()) } answers {
            val index = firstArg<Int>()
            secondArg<Timeline.Window>().apply {
                mediaItem = items[index]
                isPlaceholder = index in placeholders
            }
        }
    }

    private fun localItem(id: Int) = item("local:$id", "content://media/external/audio/media/$id", "local:$id")

    private fun item(id: String, uri: String, key: String?): MediaItem =
        MediaItem.Builder().setMediaId(id).setUri(uri).setCustomCacheKey(key).build()

    private data class BufferedSource(val item: MediaItem, val openedBeforePolicyChange: Boolean)
}
