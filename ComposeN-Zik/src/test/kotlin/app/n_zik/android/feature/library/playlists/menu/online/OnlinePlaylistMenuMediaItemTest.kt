package app.n_zik.android.feature.library.playlists.menu.online

import android.app.Application
import androidx.media3.common.util.UnstableApi
import io.mockk.coEvery
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.models.Song
import app.n_zik.android.core.media.historyEvent
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.innertube.requests.playlist.PlaylistPage

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class OnlinePlaylistMenuMediaItemTest {
    @Test
    fun `generated mixes stop after five continuations while finite lists reach the end`() = runTest {
        fun track(number: Int) = Innertube.SongItem(
            info = Innertube.Info("Track $number", NavigationEndpoint.Endpoint.Watch(videoId = "abcdefghij$number")),
            authors = emptyList(), album = null, durationText = "1:23", thumbnail = null,
        )
        val firstPage = PlaylistPage(
            playlist = Innertube.PlaylistItem(
                info = null, channel = null, songCount = null, isEditable = false, thumbnail = null,
            ),
            description = null, songs = listOf(track(0)), songsContinuation = "1", continuation = null,
        )
        val tokens = mutableListOf<Int>()
        mockkObject(YtMusic)
        try {
            coEvery { YtMusic.getPlaylist(any(), false) } returns Result.success(firstPage)
            coEvery { YtMusic.getPlaylistContinuation(any()) } coAnswers {
                val number = firstArg<String>().toInt()
                tokens.add(number)
                val next = if (number < 6) (number + 1).toString() else null
                Result.success(PlaylistContinuationPage(listOf(track(number)), next))
            }
            val mix = requireNotNull(loadOnlinePlaylistContent("VLRDmix"))
            assertEquals((1..5).toList(), tokens)
            assertNull(mix.songs)
            assertEquals((0..5).map { track(it).key }, mix.availableSongs?.map { it.id })

            tokens.clear()
            val finite = requireNotNull(loadOnlinePlaylistContent("VLPLfinite"))
            assertEquals((1..6).toList(), tokens)
            assertEquals((0..6).map { track(it).key }, finite.songs?.map { it.id })
        } finally {
            unmockkObject(YtMusic)
        }
    }

    @Test
    fun `shuffle excludes explicit source songs and locally marked titles before creating media items`() = runTest {
        val clean = Song("clean", "Source title", durationText = null, thumbnailUrl = null)
        val markedLocally = clean.copy(id = "markedLocally")
        val markedAtSource = clean.copy(id = "markedAtSource", title = "E:Explicit source track")
        val unsaved = clean.copy(id = "unsaved")
        val editedClean = clean.copy(title = "Edited clean title")
        val candidates = listOf(markedLocally, clean, markedAtSource, unsaved, clean)

        val songs = loadParentallyAllowedPlaylistShuffleSongs(candidates) { ids ->
            assertEquals(listOf(markedLocally.id, clean.id, unsaved.id), ids)
            flowOf(listOf(editedClean, markedLocally.copy(title = "${MODIFIED_PREFIX}e:Edited explicit title")))
        }

        assertEquals(listOf(editedClean, unsaved, editedClean), songs)
    }

    @Test
    fun `partial and complete playlist entries retain provider identity with edited metadata`() {
        val artistId = "UC0000000000000000000000"
        val albumId = "MPREbSource"
        val track = Innertube.SongItem(
            info = Innertube.Info("Provider track", NavigationEndpoint.Endpoint.Watch(videoId = "abcdefghijk")),
            authors = listOf(Innertube.Info("Provider artist", NavigationEndpoint.Endpoint.Browse(browseId = artistId))),
            album = Innertube.Info("Provider album", NavigationEndpoint.Endpoint.Browse(browseId = albumId)),
            durationText = "2:00",
            thumbnail = null,
            explicit = false,
        )
        val partial = PlaylistPage(
            playlist = Innertube.PlaylistItem(info = null, channel = null, songCount = null, isEditable = null, thumbnail = null),
            description = null,
            songs = listOf(track),
            songsContinuation = "nextPage",
            continuation = null,
        )
        assertNull(partial.toOnlinePlaylistMenuContent().songs)

        for (page in listOf(partial, partial.copy(songsContinuation = null))) {
            val content = page.toOnlinePlaylistMenuContent()
            val edited = requireNotNull(content.availableSongs).single().copy(title = "Edited title")
            val item = onlinePlaylistMenuMediaItem(edited, content, "VLplaylist")
                .fromOnlinePlaylist("VLplaylist", "My list", null)
            val event = item.historyEvent(item.mediaId, 1L, 5000L, false)
            assertEquals("youtubePlaylist", event.sourceType)
            assertEquals("VLplaylist", event.sourceId)
            assertEquals("My list", event.sourceTitle)
            assertEquals(track.key, item.mediaId)
            assertEquals("Edited title", item.mediaMetadata.title)
            assertEquals("Provider album", item.mediaMetadata.albumTitle)
            assertEquals(albumId, item.mediaMetadata.extras?.getString("albumId"))
            assertEquals(listOf(artistId), item.mediaMetadata.extras?.getStringArrayList("artistIds"))
        }
    }
}
