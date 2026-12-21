package app.n_zik.android.playback.services.video

import app.n_zik.android.models.Song
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.models.Artist
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongArtistMapTable
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.Thumbnail
import app.n_zik.innertube.requests.search.guestSearchItems
import kotlin.coroutines.SuspendFunction1
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Tests the conditional artist write with a mocked guest lookup. */
class VideoArtistFallbackWriteTest {

    private val artistTable = mockk<ArtistTable>(relaxed = true)
    private val songTable = mockk<SongTable>(relaxed = true)
    private val songArtistMapTable = mockk<SongArtistMapTable>(relaxed = true)

    @Before
    fun setup() {
        mockkObject(Database)
        every { Database.artistTable } returns artistTable
        every { Database.songTable } returns songTable
        coEvery { artistTable.findBySongIdDirect(any()) } returns emptyList()
        coEvery { songTable.findByIdDirect(any()) } coAnswers {
            Song(id = firstArg<String>(), title = "Some video", artistsText = "Unknown Artist", durationText = null, thumbnailUrl = null)
        }
        every { Database.songArtistMapTable } returns songArtistMapTable
        // A reified suspend receiver lambda loses its runtime type.
        val txBlock = slot<SuspendFunction1<Database, Unit>>()
        coEvery { Database.transaction(capture(txBlock)) } answers {
            // MockK answers run synchronously.
            runBlocking { txBlock.captured(Database) }
        }
        mockkStatic("app.n_zik.innertube.requests.search.SearchPageKt")
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    // MockK unwraps a nested Result in nullable suspend returns.
    @Suppress("UNCHECKED_CAST")
    private fun guestSearchItemsResult(
        value: Result<List<Innertube.VideoItem>>
    ): Result<List<Innertube.VideoItem>>? =
        Result.success(value) as Result<List<Innertube.VideoItem>>?

    private fun stubSearch(items: List<Innertube.VideoItem>) {
        coEvery {
            Innertube.guestSearchItems<Innertube.VideoItem>(any(), any(), any())
        } returns guestSearchItemsResult(
            Result.success(items)
        )
    }

    private fun videoItem(
        resultVideoId: String,
        title: String,
        channelName: String?,
        channelBrowseId: String?,
        thumbnailUrl: String?
    ) = Innertube.VideoItem(
        info = Innertube.Info(
            name = title,
            endpoint = NavigationEndpoint.Endpoint.Watch(videoId = resultVideoId)
        ),
        authors = listOf(
            Innertube.Info(
                name = channelName,
                endpoint = channelBrowseId?.let { NavigationEndpoint.Endpoint.Browse(browseId = it) }
            )
        ),
        viewsText = null,
        durationText = null,
        thumbnail = thumbnailUrl?.let { Thumbnail(url = it, height = null, width = null) }
    )

    // --- writes on a match ---

    @Test
    fun strictMatchCreatesTheChannelArtistRowAndLink() = runBlocking {
        val videoId = "vid_strict"
        val thumb = "https://i.ytimg.com/vi/vid_strict/mqdefault.jpg"
        stubSearch(listOf(videoItem(videoId, "Some video", "SomeChannel", "UC_strict", thumb)))
        coEvery { artistTable.findByIdDirect("UC_strict") } returns null

        resolveVideoArtistFallback(videoId, "Some video", null)

        val row = slot<Artist>()
        coVerify(exactly = 1) { artistTable.insertIgnore(capture(row)) }
        assertEquals("UC_strict", row.captured.id)
        assertEquals("SomeChannel", row.captured.name)
        assertEquals(null, row.captured.thumbnailUrl) // video thumb is NOT the channel avatar
        val link = slot<SongArtistMap>()
        coVerify(exactly = 1) { songArtistMapTable.insertIgnore(capture(link)) }
        assertEquals(videoId, link.captured.songId)
        assertEquals("UC_strict", link.captured.artistId)
        coVerify(exactly = 1) { songTable.updateArtists(videoId, "SomeChannel") }
        coVerify(exactly = 1) { Innertube.guestSearchItems<Innertube.VideoItem>(any(), any(), any()) }
    }

    @Test
    fun sameTitleAndThumbnailWithWrongVideoIdCannotCreateAnAssociation() = runBlocking {
        val videoId = "vid_fb"
        val thumb = "https://i.ytimg.com/vi/vid_fb/mqdefault.jpg"
        stubSearch(listOf(videoItem("other_vid", "some VIDEO", "SomeChannel", "UC_fb", thumb)))
        coEvery { artistTable.findByIdDirect("UC_fb") } returns null

        resolveVideoArtistFallback(videoId, null, "e:Some video")

        val query = slot<String>()
        coVerify(exactly = 1) { Innertube.guestSearchItems<Innertube.VideoItem>(capture(query), any(), any()) }
        assertEquals("Some video", query.captured)
        coVerify(exactly = 0) { artistTable.insertIgnore(any<Artist>()) }
        coVerify(exactly = 0) { songArtistMapTable.insertIgnore(any<SongArtistMap>()) }
        coVerify(exactly = 0) { songTable.updateArtists(any(), any()) }
    }

    @Test
    fun wipedRowIsRepairedWithTheChannelName() = runBlocking {
        val videoId = "vid_repair"
        stubSearch(listOf(videoItem(videoId, "Some video", "SomeChannel", "UC_repair", "https://t")))
        coEvery { artistTable.findByIdDirect("UC_repair") } returns
            Artist(id = "UC_repair", name = null, thumbnailUrl = "https://kept/thumb")

        resolveVideoArtistFallback(videoId, "Some video", "Some video")

        val payload = slot<Artist>()
        coVerify(exactly = 1) { artistTable.upsert(capture(payload)) }
        assertEquals("SomeChannel", payload.captured.name)
        // the repair keeps the rest of the row (copy semantics)
        assertEquals("https://kept/thumb", payload.captured.thumbnailUrl)
        coVerify(exactly = 0) { artistTable.insertIgnore(any<Artist>()) }
        coVerify(exactly = 1) { songArtistMapTable.insertIgnore(any<SongArtistMap>()) }
    }

    @Test
    fun existingNonBlankNameRowIsLeftAloneButTheLinkIsInserted() = runBlocking {
        val videoId = "vid_keep"
        stubSearch(listOf(videoItem(videoId, "Some video", "FetchedChannel", "UC_keep", "https://t")))
        coEvery { artistTable.findByIdDirect("UC_keep") } returns
            Artist(id = "UC_keep", name = "StoredName", thumbnailUrl = null)

        resolveVideoArtistFallback(videoId, "Some video", "Some video")

        // the stored name is authoritative: no create, no repair
        coVerify(exactly = 0) { artistTable.upsert(any<Artist>()) }
        coVerify(exactly = 0) { artistTable.insertIgnore(any<Artist>()) }
        coVerify(exactly = 1) { songArtistMapTable.insertIgnore(any<SongArtistMap>()) }
    }

    // --- no-write branches ---

    @Test
    fun noMatchWritesNothing() = runBlocking {
        val videoId = "vid_nomatch"
        stubSearch(listOf(videoItem("other_vid", "Different title", "SomeChannel", "UC_nom", "https://other")))

        resolveVideoArtistFallback(videoId, "Our title", "Our title")

        coVerify(exactly = 0) { artistTable.upsert(any<Artist>()) }
        coVerify(exactly = 0) { artistTable.insertIgnore(any<Artist>()) }
        coVerify(exactly = 0) { songArtistMapTable.insertIgnore(any<SongArtistMap>()) }
    }

    @Test
    fun searchWithoutResponseWritesNothing() = runBlocking {
        // null page = failed or cancelled search (runCatchingNonCancellable)
        coEvery {
            Innertube.guestSearchItems<Innertube.VideoItem>(any(), any(), any())
        } returns null

        resolveVideoArtistFallback("vid_fail", "Title", "Title")

        coVerify(exactly = 0) { artistTable.upsert(any<Artist>()) }
        coVerify(exactly = 0) { artistTable.insertIgnore(any<Artist>()) }
        coVerify(exactly = 0) { songArtistMapTable.insertIgnore(any<SongArtistMap>()) }
    }

    @Test
    fun blankTitlesSkipTheSearchEntirely() = runBlocking {
        coEvery {
            Innertube.guestSearchItems<Innertube.VideoItem>(any(), any(), any())
        } returns null

        resolveVideoArtistFallback("vid_blank", "   ", "   ")

        coVerify(exactly = 0) { Innertube.guestSearchItems<Innertube.VideoItem>(any(), any(), any()) }
        coVerify(exactly = 0) { songArtistMapTable.insertIgnore(any<SongArtistMap>()) }
    }

    @Test
    fun matchedChannelWithoutAUsableNameWritesNothing() = runBlocking {
        val videoId = "vid_nullname"
        stubSearch(listOf(videoItem(videoId, "Some video", null, "UC_nullname", "https://t")))
        coEvery { artistTable.findByIdDirect("UC_nullname") } returns null

        resolveVideoArtistFallback(videoId, "Some video", "Some video")

        coVerify(exactly = 0) { artistTable.upsert(any<Artist>()) }
        coVerify(exactly = 0) { artistTable.insertIgnore(any<Artist>()) }
        coVerify(exactly = 0) { songArtistMapTable.insertIgnore(any<SongArtistMap>()) }
    }
}
