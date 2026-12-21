package app.n_zik.android.playback.services.streaming

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import app.n_zik.android.playback.services.metadata.upsertSongInfoNetworkCheck
import app.n_zik.android.data.database.Database
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.artist.artistPage
import app.n_zik.innertube.requests.playback.nextPage
import app.n_zik.innertube.requests.search.searchPage

internal class StreamResolverPageCacheTest : StreamResolverPageCacheTestBase() {
    @Test
    fun queueWithoutTheRequestedVideoDoesNotWriteAnotherTrack() = runBlocking {
        val videoId = "albumTarget"
        stubNextPage("otherSong01", requestVideoId = videoId)

        assertEquals(null, upsertSongInfo(videoId))
        coVerify(exactly = 0) { Database.upsert(any<Innertube.SongItem>()) }
    }

    @Test
    fun emptyArtistPageKeepsTheStoredNameAndThumbnail() = runBlocking {
        // Device scenario 2026-09-27 (video 5_rs12ThNLc): classic channel
        // without a music header -> artistPage name + thumbnail null.
        val videoId = "vid_empty_artist"
        val artistId = "UCa7ao1c-NUd8zB9kHlIErOw"
        val stored = Artist(
            id = artistId,
            name = "Strike44",
            thumbnailUrl = "https://stored/thumb",
            lastFetch = null // never fetched -> the cache fetch is triggered
        )
        stubNextPage(videoId)
        every { songArtistMapTable.findArtistsOf(videoId) } returns flowOf(listOf(stored))
        every { songAlbumMapTable.findAlbumsOf(videoId) } returns flowOf(emptyList())
        coEvery { artistTable.findByIdDirect(artistId) } returns stored
        coEvery { Innertube.artistPage(browseId = artistId) } returns
            artistPageResult(Result.success(artistPage(name = null, thumbnailUrl = null)))

        upsertSongInfo(videoId)

        val payload = slot<Artist>()
        coVerify(timeout = 15_000) { artistTable.upsert(capture(payload)) }
        // The empty page keeps the stored name + thumbnail...
        assertEquals("Strike44", payload.captured.name)
        assertEquals("https://stored/thumb", payload.captured.thumbnailUrl)
        // ...and still stamps lastFetch (the TTL must not re-fetch forever).
        assertNotNull("lastFetch must be stamped even on an empty page (TTL anti-spam)", payload.captured.lastFetch)
        coVerify(exactly = 0) { Innertube.searchPage<Innertube.VideoItem>(any(), any(), any()) }
    }

    @Test
    fun nonEmptyArtistPageOverwritesTheUnmodifiedStoredRow() = runBlocking {
        val videoId = "vid_full_artist"
        val artistId = "UC_full_artist"
        val stored = Artist(
            id = artistId,
            name = "tanger",
            thumbnailUrl = "https://stored/thumb",
            lastFetch = null
        )
        stubNextPage(videoId)
        every { songArtistMapTable.findArtistsOf(videoId) } returns flowOf(listOf(stored))
        every { songAlbumMapTable.findAlbumsOf(videoId) } returns flowOf(emptyList())
        coEvery { artistTable.findByIdDirect(artistId) } returns stored
        coEvery { Innertube.artistPage(browseId = artistId) } returns
            artistPageResult(Result.success(artistPage(name = "Tanger", thumbnailUrl = "https://fetched/thumb")))

        upsertSongInfo(videoId)

        val payload = slot<Artist>()
        coVerify(timeout = 15_000) { artistTable.upsert(capture(payload)) }
        // A non-blank fetch still wins over an unmodified stored value.
        assertEquals("Tanger", payload.captured.name)
        assertEquals("https://fetched/thumb", payload.captured.thumbnailUrl)
        assertNotNull(payload.captured.lastFetch)
    }

    @Test
    fun emptyAlbumPageKeepsTheStoredAlbumFields() = runBlocking {
        val videoId = "vid_empty_album"
        val albumId = "ALB_empty"
        val stored = Album(
            id = albumId,
            title = "Stored title",
            thumbnailUrl = "https://stored/thumb",
            authorsText = "Stored artists",
            year = "2020",
            lastFetch = null
        )
        stubNextPage(videoId)
        every { songArtistMapTable.findArtistsOf(videoId) } returns flowOf(emptyList())
        every { songAlbumMapTable.findAlbumsOf(videoId) } returns flowOf(listOf(stored))
        coEvery { albumTable.findByIdDirect(albumId) } returns stored
        coEvery { YtMusic.getAlbum(albumId, true) } returns getAlbumResult(
            albumPage(
                albumId = albumId,
                title = null,
                thumbnailUrl = null,
                authorNames = emptyList(),
                year = null,
                trackVideoIds = listOf("trk_ea1", "trk_ea2")
            )
        )

        upsertSongInfo(videoId)

        val payload = slot<Album>()
        coVerify(timeout = 15_000) { albumTable.upsert(capture(payload)) }
        // Await the rest of the transaction block (map clear + upsert) so no
        // mock call lands after the teardown.
        coVerify(timeout = 15_000) { songAlbumMapTable.upsert(any()) }
        assertEquals("Stored title", payload.captured.title)
        assertEquals("https://stored/thumb", payload.captured.thumbnailUrl)
        assertEquals("Stored artists", payload.captured.authorsText)
        assertEquals("2020", payload.captured.year)
        assertNotNull("lastFetch must be stamped even on an empty page (TTL anti-spam)", payload.captured.lastFetch)
    }

    @Test
    // The synchronous JUnit entry waits for the cache write scheduled by playback.
    fun incompleteAlbumPageKeepsExistingMembershipAndFetchTime() = runBlocking {
        val id = "partialAlbum"
        val videoId = "vid_partial_album"
        val stored = Album(id, title = "Stored title", lastFetch = 1L)
        stubNextPage(videoId)
        every { songArtistMapTable.findArtistsOf(videoId) } returns flowOf(emptyList())
        every { songAlbumMapTable.findAlbumsOf(videoId) } returns flowOf(listOf(stored))
        coEvery { albumTable.findByIdDirect(id) } returns stored
        val partial = albumPage(id, "Updated", null, emptyList(), null, listOf("partial-track")).copy(songsComplete = false)
        coEvery { YtMusic.getAlbum(id, true) } returns getAlbumResult(partial)

        upsertSongInfo(videoId)

        val payload = slot<Album>()
        coVerify(timeout = 15_000) { songAlbumMapTable.map("partial-track", id, -1) }
        coVerify { albumTable.upsert(capture(payload)) }
        assertEquals(1L, payload.captured.lastFetch)
        coVerify(exactly = 0) { songAlbumMapTable.clear(id) }
        coVerify(exactly = 0) { songAlbumMapTable.deletePairDirect(any(), id) }
    }

    @Test
    fun nonEmptyAlbumPageOverwritesTheUnmodifiedStoredFields() = runBlocking {
        val videoId = "vid_full_album"
        val albumId = "ALB_full"
        val stored = Album(
            id = albumId,
            title = "Stored title",
            thumbnailUrl = "https://stored/thumb",
            authorsText = "Stored artists",
            year = "2020",
            lastFetch = null
        )
        stubNextPage(videoId)
        every { songArtistMapTable.findArtistsOf(videoId) } returns flowOf(emptyList())
        every { songAlbumMapTable.findAlbumsOf(videoId) } returns flowOf(listOf(stored))
        coEvery { albumTable.findByIdDirect(albumId) } returns stored
        coEvery { YtMusic.getAlbum(albumId, true) } returns getAlbumResult(
            albumPage(
                albumId = albumId,
                title = "Fetched title",
                thumbnailUrl = "https://fetched/thumb",
                authorNames = listOf("Fetched artist"),
                year = "2021",
                trackVideoIds = listOf("trk_fa1")
            )
        )

        upsertSongInfo(videoId)

        val payload = slot<Album>()
        coVerify(timeout = 15_000) { albumTable.upsert(capture(payload)) }
        coVerify(timeout = 15_000) { songAlbumMapTable.upsert(any()) }
        // A non-blank page still overwrites an unmodified stored row.
        assertEquals("Fetched title", payload.captured.title)
        assertEquals("https://fetched/thumb", payload.captured.thumbnailUrl)
        assertEquals("Fetched artist", payload.captured.authorsText)
        assertEquals("2021", payload.captured.year)
        assertNotNull(payload.captured.lastFetch)
    }

    @Test
    fun offlineSkipLaunchesNoFetchAndLeavesTheDedupeStateClean() = runBlocking {
        upsertSongInfoNetworkCheck = { false }
        val videoId = "vid_offline_skip"
        upsertSongInfo(videoId)

        coVerify(exactly = 0) { Innertube.nextPage(videoId = videoId) }
        coVerify(exactly = 0) { Database.upsert(any<Innertube.SongItem>()) }

        // The skip must not pollute the in-flight dedupe state: back online, the same id fetches.
        upsertSongInfoNetworkCheck = { true }
        stubNextPage(videoId)
        every { songArtistMapTable.findArtistsOf(videoId) } returns flowOf(emptyList())
        every { songAlbumMapTable.findAlbumsOf(videoId) } returns flowOf(emptyList())
        upsertSongInfo(videoId)
        coVerify(timeout = 15_000) { Innertube.nextPage(videoId = videoId) }
    }
}
