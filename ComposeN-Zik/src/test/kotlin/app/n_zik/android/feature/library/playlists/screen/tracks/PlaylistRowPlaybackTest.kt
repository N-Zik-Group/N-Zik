package app.n_zik.android.feature.library.playlists.screen.tracks

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.collectionQueueRemainder
import app.n_zik.android.playback.controls.playCollectionSelection
import app.n_zik.android.playback.controls.positionedQueueRemainder
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.playlist.PlaylistPage

@RunWith(RobolectricTestRunner::class)
class PlaylistRowPlaybackTest {
    @Test
    fun `whole playlist favorites wait for complete tracks while explicit selections and mixes use their own rules`() {
        val page = PlaylistPage(
            playlist = Innertube.PlaylistItem(null, null, null, false, thumbnail = null),
            description = null,
            songs = emptyList(),
            songsContinuation = null,
            continuation = null,
        )
        val partial = page.copy(declaredSongCount = 2)
        assertFalse(null.canFavoriteTracks(selecting = true, loading = false, mix = false, stopped = false))
        assertTrue(page.canFavoriteTracks(selecting = false, loading = false, mix = false, stopped = false))
        assertFalse(page.canFavoriteTracks(selecting = false, loading = false, mix = false, stopped = true))
        assertFalse(partial.canFavoriteTracks(selecting = false, loading = false, mix = false, stopped = false))
        assertTrue(partial.canFavoriteTracks(selecting = true, loading = true, mix = false, stopped = true))
        assertFalse(partial.canFavoriteTracks(selecting = false, loading = true, mix = true, stopped = false))
        assertTrue(partial.canFavoriteTracks(selecting = false, loading = false, mix = true, stopped = true))
    }

    @Test
    fun `repeated playlist rows have independent keys and playback starts at the clicked occurrence`() {
        fun track(id: String) = Innertube.SongItem(
            info = Innertube.Info(id, NavigationEndpoint.Endpoint.Watch(videoId = id)),
            authors = null, album = null, durationText = null, thumbnail = null,
        )
        val first = track("A")
        val songs = listOf(first, first, track("B"))
        val rows = playlistDisplayRows(songs, emptyList(), "", emptyMap())
        assertEquals(listOf("A", "A", "B"), rows.map { it.song.id })
        assertEquals(3, rows.map { it.key }.distinct().size)
        val index = requireNotNull(songs.playlistSongPlayback("A", emptySet(), rows[1].occurrence)).second
        assertEquals(1, index)
        val items = rows.map { item(it.song.id) }
        val queue = positionedQueueRemainder(items, index, null)
        assertEquals(listOf("A"), queue.before.map { it.mediaId })
        assertEquals(listOf("B"), queue.after.map { it.mediaId })
        assertTrue(positionedQueueRemainder(items, index, 2).before.isEmpty())
    }

    @Test
    fun `local selection retains song 65 of 80 within 50 and ignores an absent selection`() {
        val songs = (1..80).map { item(it.toString()) }
        val queue = collectionQueueRemainder(songs, selectedId = "65", maxQueueSize = 50)
        assertEquals(songs.takeLast(50), queue.before + songs[64] + queue.after)
        val missing = collectionQueueRemainder(songs, selectedId = "81", maxQueueSize = 50)
        assertTrue(missing.before.isEmpty() && missing.after.isEmpty())
    }

    @Test
    fun `finite queue includes the selected late row and keeps the remaining order`() {
        val songs = listOf("A", "B", "C", "D", "E").map(::item)
        val queue = collectionQueueRemainder(songs, selectedId = "D", maxQueueSize = 3)

        assertEquals(listOf("C"), queue.before.map(MediaItem::mediaId))
        assertEquals(listOf("E"), queue.after.map(MediaItem::mediaId))
    }

    @Test
    fun `unlimited queue retains every eligible distinct row around selection`() {
        val songs = listOf("A", "B", "C", "B", "D").map(::item)
        val queue = collectionQueueRemainder(songs, selectedId = "B", maxQueueSize = null)

        assertEquals(listOf("A"), queue.before.map(MediaItem::mediaId))
        assertEquals(listOf("C", "D"), queue.after.map(MediaItem::mediaId))
    }

    @Test
    fun `a 50 song limit bounds the album queue without changing the album size`() {
        val songs = (1..141).map { item(it.toString()) }
        val finite = collectionQueueRemainder(songs, selectedId = "110", maxQueueSize = 50)
        val unlimited = collectionQueueRemainder(songs, selectedId = "110", maxQueueSize = null)
        assertEquals(50, finite.before.size + 1 + finite.after.size)
        assertEquals("109", finite.before.last().mediaId)
        assertEquals("111", finite.after.first().mediaId)
        assertEquals(141, unlimited.before.size + 1 + unlimited.after.size)
        assertEquals(141, songs.size)
    }

    @UnstableApi
    @Test
    fun `a lone recommendation starts immediately and counts toward the configured limit`() = runTest {
        val selected = item("recommendation")
        val originals = (1..50).map { item(it.toString()) }
        for (limit in listOf(50, null)) {
            val player = mockk<Player>(relaxed = true)
            var current: MediaItem? = null
            every { player.currentMediaItem } answers { current }
            every { player.mediaItemCount } returns 1
            every { player.setMediaItem(any(), true) } answers { current = firstArg() }
            val smartShuffle = CollectionSmartShuffle(
                available = true,
                active = true,
                loading = false,
                recommendations = listOf(Song(selected.mediaId, "Recommendation", durationText = null, thumbnailUrl = null)),
                action = mockk(),
                deactivate = {},
                maxQueueSize = limit,
            )

            player.playCollectionSelection(selected, maxQueueSize = limit, canApply = { true }) {
                assertTrue(Thread.currentThread().name.startsWith("nzik-media-"))
                assertEquals(selected.mediaId, current?.mediaId)
                verify(exactly = 1) { player.playWhenReady = true }
                val sources = originals + selected
                smartShuffle.mixPlayback(sources, sources.lastIndex).first
            }

            val expected = if (limit == null) originals else originals.drop(1)
            verify(exactly = 1) { player.addMediaItems(0, match { rows ->
                rows.map(MediaItem::mediaId) == expected.map(MediaItem::mediaId)
            }) }
            verify(exactly = 0) { player.addMediaItems(any<List<MediaItem>>()) }
        }
    }

    @UnstableApi
    @Test
    fun `updating the playing track metadata does not discard the rest of the queue`() = runTest {
        val player = mockk<Player>(relaxed = true)
        var current = item("Old track")
        every { player.currentMediaItem } answers { current }
        every { player.mediaItemCount } returns 1
        every { player.setMediaItem(any(), true) } answers { current = firstArg() }

        player.playCollectionSelection(item("B"), maxQueueSize = 3, canApply = { true }) {
            current = current.buildUpon().setMediaMetadata(
                current.mediaMetadata.buildUpon().setTitle("Updated title").build()
            ).build()
            listOf(item("A"), item("B"), item("C"))
        }

        verify(exactly = 1) { player.addMediaItems(0, match { it.map(MediaItem::mediaId) == listOf("A") }) }
        verify(exactly = 1) { player.addMediaItems(match { it.map(MediaItem::mediaId) == listOf("C") }) }
    }

    @UnstableApi
    @Test
    fun `a fresh playback request for the same track does not receive an old queue`() = runTest {
        val player = mockk<Player>(relaxed = true)
        var current = item("Old track")
        every { player.currentMediaItem } answers { current }
        every { player.mediaItemCount } returns 1
        every { player.setMediaItem(any(), true) } answers { current = firstArg() }

        player.playCollectionSelection(item("B"), maxQueueSize = null, canApply = { true }) {
            current = item("B")
            listOf(item("A"), item("B"), item("C"))
        }

        verify(exactly = 0) { player.addMediaItems(any<List<MediaItem>>()) }
        verify(exactly = 0) { player.addMediaItems(any<Int>(), any<List<MediaItem>>()) }
    }

    @UnstableApi
    @Test
    fun `the selected track starts before queue preparation and stale completions are ignored`() = runTest {
        val player = mockk<Player>(relaxed = true)
        var current: MediaItem? = null
        every { player.currentMediaItem } answers { current }
        every { player.mediaItemCount } returns 1
        every { player.setMediaItem(any(), true) } answers { current = firstArg() }

        player.playCollectionSelection(item("B"), maxQueueSize = 2, canApply = { true }) {
            assertEquals("B", current?.mediaId)
            verify(exactly = 1) { player.prepare() }
            verify(exactly = 1) { player.playWhenReady = true }
            current = item("New selection")
            listOf(item("A"), item("B"), item("C"))
        }

        assertTrue(current?.mediaId == "New selection")
        verify(exactly = 0) { player.addMediaItems(any<List<MediaItem>>()) }
        verify(exactly = 0) { player.addMediaItems(any<Int>(), any<List<MediaItem>>()) }
    }

    private fun item(id: String): MediaItem = MediaItem.Builder().setMediaId(id).build()
}
