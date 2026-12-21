package app.n_zik.innertube.requests.catalogue

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.browse.continueAlbumTrackPages
import app.n_zik.innertube.browse.readAlbumTrackPages
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.SectionListRenderer
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.requests.artist.ArtistItemsContinuationPage
import app.n_zik.innertube.requests.artist.ArtistItemsPage
import app.n_zik.innertube.requests.artist.ArtistPage
import app.n_zik.innertube.requests.artist.ArtistSection
import app.n_zik.innertube.requests.artist.completeInlineItems
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.innertube.requests.playlist.parsePlaylistOrAlbumPage
import app.n_zik.innertube.utils.pagination.collectArtistItems

class AlbumArtistContinuationTest {
    private val json = Json { explicitNulls = false; ignoreUnknownKeys = true }

    private fun albumResponse(firstRows: String = ""): BrowseResponse = json.decodeFromString(
        """{
            "contents":{"sectionListRenderer":{
                "contents":[{"musicPlaylistShelfRenderer":{"playlistId":"PLalbum","contents":[$firstRows]}}],
                "continuations":[{"nextContinuationData":{"continuation":"0"}}]
            }}
        }"""
    )

    @Test
    fun `legacy album decodes a token carried inside the track shelf`() {
        val response: BrowseResponse = json.decodeFromString(
            """{
                "contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{
                    "sectionListRenderer":{"contents":[{"musicPlaylistShelfRenderer":{"contents":[
                        {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"album-next"}}}}
                    ]}}]}
                }}}]}}
            }"""
        )
        assertEquals("album-next", parsePlaylistOrAlbumPage("MPREalbum", response).songsPage?.continuation)
    }

    @Test
    fun `modern album playlist follows its track shelf instead of the recommendations cursor`() {
        val response: BrowseResponse = json.decodeFromString(
            """{
                "contents":{"twoColumnBrowseResultsRenderer":{"secondaryContents":{"sectionListRenderer":{
                    "targetId":"VLOLAKalbum",
                    "contents":[{"musicPlaylistShelfRenderer":{
                        "targetId":"OLAKalbum", "contents":[],
                        "continuations":[{"nextContinuationData":{"continuation":"tracks"}}]
                    }}],
                    "continuations":[{"nextContinuationData":{"continuation":"recommendations"}}]
                }}}}
            }"""
        )
        assertEquals("tracks", parsePlaylistOrAlbumPage("VLOLAKalbum", response).songsPage?.continuation)
    }

    @Test
    fun `album follows its outer continuation beyond fifty pages`() = runTest {
        val requests = mutableListOf<Int>()
        val album = readAlbumTrackPages("PLalbum", albumResponse()) { token ->
            val number = token.toInt()
            requests += number
            Result.success(PlaylistContinuationPage(listOf(song("track-$number")), (number + 1).toString().takeIf { number < 60 }))
        }
        assertEquals((0..60).toList(), requests)
        assertTrue(album.complete)
    }

    @Test
    fun `album keeps a first page track without a thumbnail and follows its continuation`() = runTest {
        val response = albumResponse(
            """{"musicResponsiveListItemRenderer":{"flexColumns":[],"playlistItemData":{"videoId":"first"}}}"""
        )
        val album = readAlbumTrackPages("PLalbum", response) { token ->
            assertEquals("0", token)
            Result.success(PlaylistContinuationPage(listOf(song("last")), null))
        }
        assertEquals(listOf("first", "last"), album.songs.map { it.key })
        assertNull(album.songs.first().thumbnail)
        assertTrue(album.complete)
    }

    @Test
    fun `declared shortfall survives a failed continuation and resume`() = runTest {
        val response = json.decodeFromString<BrowseResponse>(
            """{"contents":{"twoColumnBrowseResultsRenderer":{
                "tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                    {"musicResponsiveHeaderRenderer":{"title":{},"subtitle":{},"secondSubtitle":{"runs":[{"text":"1 view • 3 songs • 7 min"}]}}}
                ]}}}}],
                "secondaryContents":{"sectionListRenderer":{"contents":[{"musicPlaylistShelfRenderer":{
                    "contents":[],"continuations":[{"nextContinuationData":{"continuation":"next"}}]
                }}]}}
            }}}"""
        )
        val partial = readAlbumTrackPages("PLalbum", response) { Result.failure(IllegalStateException()) }
        val resumed = continueAlbumTrackPages(emptyList(), requireNotNull(partial.checkpoint), null, { true }) {
            Result.success(PlaylistContinuationPage(listOf(song("first")), null))
        }
        assertFalse(resumed.complete)
    }

    @Test
    fun `primary album count remains binding after resuming an uncounted playlist`() = runTest {
        val partial = readAlbumTrackPages("PLalbum", albumResponse(), primaryCount = 3) {
            Result.failure(IllegalStateException("offline"))
        }
        val resumed = continueAlbumTrackPages(partial.songs, requireNotNull(partial.checkpoint), null, { true }) {
            Result.success(PlaylistContinuationPage(listOf(song("first")), null))
        }
        assertFalse(resumed.complete)
    }

    @Test
    fun `album retries its failed token once and stops immediately on a cycle`() = runTest {
        val requests = mutableListOf<String>()
        val album = readAlbumTrackPages("PLalbum", albumResponse()) { token ->
            requests += token
            if (requests.size == 1) Result.failure(IllegalStateException("Transient failure"))
            else Result.success(PlaylistContinuationPage(emptyList(), token))
        }
        assertEquals(listOf("0", "0"), requests)
        assertFalse(album.complete)
    }

    @Test
    fun `album resumption starts at its failed cursor and preserves acquired order`() = runTest {
        val attempts = mutableListOf<String>()
        val partial = readAlbumTrackPages("PLalbum", albumResponse()) { token ->
            attempts += token
            if (token == "0") Result.success(PlaylistContinuationPage(listOf(song("first")), "retry"))
            else Result.failure(IllegalStateException("Network interrupted"))
        }
        assertFalse(partial.complete)
        assertEquals(listOf("0", "retry", "retry"), attempts)
        val resumed = continueAlbumTrackPages(partial.songs, requireNotNull(partial.checkpoint), null, { true }) { token ->
            attempts += token
            Result.success(PlaylistContinuationPage(listOf(song("last")), null))
        }
        assertEquals(listOf("0", "retry", "retry", "retry"), attempts)
        assertEquals(listOf("first", "last"), resumed.songs.map { it.key })
        assertTrue(resumed.complete)
        assertNull(resumed.checkpoint)
    }

    @Test
    fun `artist shelf with only a cursor loads its first visible tracks`() = runTest {
        val shelf = json.decodeFromString<SectionListRenderer.Content>(
            """{"musicShelfRenderer":{"contents":[
                {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next"}}}}
            ]}}"""
        )
        val section = requireNotNull(ArtistPage.fromSectionListRendererContent(shelf))
        assertTrue(section.items.isEmpty())
        val completed = section.completeInlineItems({ true }) { source ->
            source.collectArtistItems({ true }) { token ->
                assertEquals("next", token)
                Result.success(ArtistItemsContinuationPage(listOf(song("first")), null))
            }
        }
        assertEquals(listOf("first"), completed.items.map { it.key })
        assertNull(completed.continuation)
    }

    @Test
    fun `artist inline retry retains completed cursors and stops on a cycle`() = runTest {
        val requests = mutableListOf<String>()
        val section = ArtistSection("Tracks", emptyList(), null, "one")
        val partial = section.completeInlineItems({ true }) { source ->
            source.collectArtistItems({ true }) { token ->
                requests += token
                if (token == "one") Result.success(ArtistItemsContinuationPage(listOf(song("first")), "two"))
                else Result.failure(IllegalStateException("Network interrupted"))
            }
        }
        assertTrue(partial.canResumeInlineItems)
        val stopped = partial.completeInlineItems({ true }) { source ->
            source.collectArtistItems({ true }) { token ->
                requests += token
                Result.success(ArtistItemsContinuationPage(listOf(song("last")), "one"))
            }
        }
        assertEquals(listOf("one", "two", "two", "two", "two"), requests)
        assertEquals(listOf("first", "last"), stopped.items.map { it.key })
        assertEquals("one", stopped.continuation)
        assertFalse(stopped.canResumeInlineItems)
        assertEquals(stopped, stopped.completeInlineItems({ true }) { error("Cycle must stay stopped") })
    }

    @Test
    fun `artist uses inline cursor only when no separate browse endpoint exists`() = runTest {
        val inline = ArtistSection("Tracks", emptyList(), null, "page-two")
        var calls = 0
        val result = inline.completeInlineItems({ true }) { first ->
            calls++
            assertEquals("page-two", first.continuation)
            first.copy(continuation = null)
        }
        assertEquals(1, calls)
        assertNull(result.continuation)
        val linked = inline.copy(moreEndpoint = NavigationEndpoint.Endpoint.Browse(browseId = "VLartist"))
        assertEquals(linked, linked.completeInlineItems({ true }) { error("Separate endpoint must be preserved") })
    }

    @Test
    fun `artist collector keeps advancing and reports remaining token on a cycle`() = runTest {
        val requests = mutableListOf<Int>()
        val first = ArtistItemsPage("Discography", emptyList(), "0")
        val page = first.collectArtistItems({ true }) { token ->
            val number = token.toInt()
            requests += number
            Result.success(ArtistItemsContinuationPage(emptyList(), (number + 1).toString().takeIf { number < 60 }))
        }
        assertEquals((0..60).toList(), requests)
        assertNull(page.continuation)

        val repeated = first.collectArtistItems({ true }) { token ->
            Result.success(ArtistItemsContinuationPage(emptyList(), token))
        }
        assertEquals("0", repeated.continuation)
        assertFalse(repeated.canResume)
    }

    @Test
    fun `artist collector retries only the interrupted token and rejects an earlier token after resuming`() = runTest {
        val requests = mutableListOf<String>()
        val first = ArtistItemsPage("Discography", emptyList(), "one")
        val partial = first.collectArtistItems({ true }) { token ->
            requests += token
            if (token == "one") Result.success(ArtistItemsContinuationPage(emptyList(), "two"))
            else Result.success(null)
        }
        assertTrue(partial.canResume)
        assertEquals("two", partial.continuation)
        val resumed = partial.collectArtistItems({ true }) { token ->
            requests += token
            Result.success(ArtistItemsContinuationPage(emptyList(), "one"))
        }
        assertEquals(listOf("one", "two", "two", "two", "two"), requests)
        assertEquals("one", resumed.continuation)
        assertFalse(resumed.canResume)
    }

    private fun song(id: String) = Innertube.SongItem(
        Innertube.Info(id, NavigationEndpoint.Endpoint.Watch(videoId = id)),
        null, null, null, null,
    )
}
