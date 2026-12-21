package app.n_zik.android.integration.bridge.library

import app.n_zik.android.integration.bridge.server.BridgeServerCore
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.integration.bridge.library.LibraryRoutesTestFixtures.FakeLibrary
import app.n_zik.android.integration.bridge.library.LibraryRoutesTestFixtures.SongQuery
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.acceptOnly
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.errorCode
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.getAuthed
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.itemIds
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.json
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.mount

class LibraryRoutesTest {

    @Test
    fun `songs filter, sort and reverse pass through to the provider`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        getAuthed("/api/v1/library/songs")
        assertEquals(SongQuery(SongFilter.ALL, SongSort.TITLE, false, null), library.songRequest)
        getAuthed("/api/v1/library/songs?filter=liked&sort=playCount&reverse=true")
        assertEquals(SongQuery(SongFilter.LIKED, SongSort.PLAY_COUNT, true, null), library.songRequest)
        getAuthed("/api/v1/library/songs?filter=downloaded&sort=downloaded")
        assertEquals(SongQuery(SongFilter.DOWNLOADED, SongSort.DOWNLOADED, false, null), library.songRequest)
        getAuthed("/api/v1/library/songs?filter=disliked")
        assertEquals(SongQuery(SongFilter.DISLIKED, SongSort.TITLE, false, null), library.songRequest)
        getAuthed("/api/v1/library/songs?filter=offline&sort=duration")
        assertEquals(SongQuery(SongFilter.OFFLINE, SongSort.DURATION, false, null), library.songRequest)
        getAuthed("/api/v1/library/songs?filter=top")
        assertEquals(SongQuery(SongFilter.TOP, SongSort.TITLE, false, null), library.songRequest)
        // The period selector of the phone's Top tab overrides the phone's own period
        getAuthed("/api/v1/library/songs?filter=top&period=week")
        assertEquals(SongQuery(SongFilter.TOP, SongSort.TITLE, false, TopPeriod.WEEK), library.songRequest)
        getAuthed("/api/v1/library/songs?filter=top&period=3months")
        assertEquals(SongQuery(SongFilter.TOP, SongSort.TITLE, false, TopPeriod.THREE_MONTHS), library.songRequest)

        getAuthed("/api/v1/library/playlists/7/songs")
        assertEquals(PlaylistSongSort.CUSTOM to false, library.playlistSongsRequest)
        getAuthed("/api/v1/library/playlists/7/songs?sort=albumYear&reverse=true")
        assertEquals(PlaylistSongSort.ALBUM_YEAR to true, library.playlistSongsRequest)
    }

    @Test
    fun `songs are paginated and sorted by title with the total after filters`() = testApplication {
        mount(FakeLibrary())

        val first = getAuthed("/api/v1/library/songs?offset=0&limit=2")
        assertEquals(HttpStatusCode.OK, first.status)
        val page = first.json()
        assertEquals(listOf("id-a", "id-b"), page.itemIds())
        assertEquals(3, page.getValue("total").jsonPrimitive.int)
        assertEquals(0, page.getValue("offset").jsonPrimitive.int)
        assertEquals(2, page.getValue("limit").jsonPrimitive.int)
        // Since 1.11.0 the songs pages carry no phone menus
        assertNull(page["sortMenu"])
        assertNull(page["toolbar"])

        val second = getAuthed("/api/v1/library/songs?offset=2&limit=2").json()
        assertEquals(listOf("local:1"), second.itemIds())

        val liked = getAuthed("/api/v1/library/songs?filter=liked").json()
        assertEquals(listOf("id-b"), liked.itemIds())
        assertEquals(1, liked.getValue("total").jsonPrimitive.int)
        assertTrue(liked.getValue("items").jsonArray[0].jsonObject.getValue("isLiked").jsonPrimitive.boolean)

        val searched = getAuthed("/api/v1/library/songs?query=CHAR&filter=local&sort=artist").json()
        assertEquals(listOf("local:1"), searched.itemIds())
    }

    @Test
    fun `invalid library parameters are BAD_REQUEST and never read the library`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        for (path in listOf(
            "/api/v1/library/songs?limit=0",
            "/api/v1/library/songs?limit=201",
            "/api/v1/library/songs?offset=-1",
            "/api/v1/library/songs?filter=unknown",
            "/api/v1/library/songs?sort=unknown",
            "/api/v1/library/songs?sort=title&reverse=nope",
            "/api/v1/library/songs?query=${"a".repeat(101)}",
            "/api/v1/library/songs?period=weekly",
            "/api/v1/library/playlists?limit=abc",
            "/api/v1/library/playlists?filter=favorites",
            "/api/v1/library/albums?filter=all",
            "/api/v1/library/artists?filter=liked",
            "/api/v1/library/albums?sort=name",
            "/api/v1/library/albums?sort=playTime",
            "/api/v1/library/artists?sort=title",
            "/api/v1/library/playlists?sort=songs",
            "/api/v1/library/albums?reverse=1",
            "/api/v1/library/playlists?reverse=maybe",
            "/api/v1/artwork/id-a?size=10",
            "/api/v1/library/albums/MPREb_1/artwork?size=5000",
            "/api/v1/library/songs?offset=%2B1",
            "/api/v1/library/playlists/7/songs?limit=0",
            "/api/v1/library/playlists/7/songs?sort=rewindTop",
            "/api/v1/library/playlists/7/songs?reverse=yes",
            "/api/v1/library/albums/MPREb_1/songs?offset=-2",
            "/api/v1/library/artists/UC1/songs?limit=500",
            "/api/v1/library/artists/UC2/artwork?size=abc",
        )) {
            val response = getAuthed(path)
            assertEquals(HttpStatusCode.BadRequest, response.status, path)
            assertEquals("BAD_REQUEST", response.errorCode(), path)
        }
        assertTrue(library.calls.isEmpty())
    }

    @Test
    fun `playlists are sorted by name and their songs keep the playlist order`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        val playlists = getAuthed("/api/v1/library/playlists").json()
        assertEquals(listOf("3", "7"), playlists.itemIds())
        val zebra = playlists.getValue("items").jsonArray[1].jsonObject
        assertEquals(2, zebra.getValue("trackCount").jsonPrimitive.int)
        assertEquals("id-a", zebra.getValue("artworkTrackId").jsonPrimitive.content)

        val songs = getAuthed("/api/v1/library/playlists/7/songs").json()
        assertEquals(listOf("local:1", "id-b"), songs.itemIds())
        assertEquals(PlaylistSongSort.CUSTOM to false, library.playlistSongsRequest)
    }

    @Test
    fun `unknown or non-decimal playlist, album or artist is NOT_FOUND`() = testApplication {
        mount(FakeLibrary())

        for (path in listOf(
            "/api/v1/library/playlists/99/songs",
            "/api/v1/library/playlists/abc/songs",
            "/api/v1/library/playlists/-7/songs",
            "/api/v1/library/albums/unknown/songs",
            "/api/v1/library/artists/unknown/songs",
        )) {
            val response = getAuthed(path)
            assertEquals(HttpStatusCode.NotFound, response.status, path)
            assertEquals("NOT_FOUND", response.errorCode(), path)
        }
    }

    @Test
    fun `collection sort and reverse default to ascending name and pass through to the provider`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        getAuthed("/api/v1/library/playlists")
        assertEquals(Triple(PlaylistsFilter.ALL, PlaylistSort.NAME, false), library.playlistRequest)
        getAuthed("/api/v1/library/albums")
        assertEquals(Triple(CollectionFilter.LIBRARY, AlbumSort.TITLE, false), library.albumRequest)
        getAuthed("/api/v1/library/artists")
        assertEquals(Triple(CollectionFilter.LIBRARY, ArtistSort.NAME, false), library.artistRequest)

        getAuthed("/api/v1/library/playlists?sort=playCount&reverse=true")
        assertEquals(Triple(PlaylistsFilter.ALL, PlaylistSort.PLAY_COUNT, true), library.playlistRequest)
        getAuthed("/api/v1/library/albums?filter=bookmarked&sort=year&reverse=true")
        assertEquals(Triple(CollectionFilter.BOOKMARKED, AlbumSort.YEAR, true), library.albumRequest)
        getAuthed("/api/v1/library/artists?sort=custom&reverse=false")
        assertEquals(Triple(CollectionFilter.LIBRARY, ArtistSort.CUSTOM, false), library.artistRequest)

        // The home-tab chips of the phone: the filter travels to the provider
        getAuthed("/api/v1/library/playlists?filter=pinned")
        assertEquals(Triple(PlaylistsFilter.PINNED, PlaylistSort.NAME, false), library.playlistRequest)
        getAuthed("/api/v1/library/playlists?filter=rewind&sort=songCount")
        assertEquals(Triple(PlaylistsFilter.REWIND, PlaylistSort.SONG_COUNT, false), library.playlistRequest)
        getAuthed("/api/v1/library/playlists?filter=youtube&reverse=true")
        assertEquals(Triple(PlaylistsFilter.YOUTUBE, PlaylistSort.NAME, true), library.playlistRequest)
        getAuthed("/api/v1/library/albums?filter=disliked")
        assertEquals(Triple(CollectionFilter.DISLIKED, AlbumSort.TITLE, false), library.albumRequest)
        getAuthed("/api/v1/library/artists?filter=disliked&sort=custom")
        assertEquals(Triple(CollectionFilter.DISLIKED, ArtistSort.CUSTOM, false), library.artistRequest)

        // The provider answers already sorted; reverse=true reverses its order
        assertEquals(listOf("7", "3"), getAuthed("/api/v1/library/playlists?reverse=true").json().itemIds())
        assertEquals(listOf("MPREb_2", "MPREb_1"), getAuthed("/api/v1/library/albums?reverse=true").json().itemIds())
        assertEquals(listOf("UC2", "UC1"), getAuthed("/api/v1/library/artists?reverse=true").json().itemIds())
    }

    @Test
    fun `playlists accept a text search that keeps the pre-text total`() = testApplication {
        mount(FakeLibrary())

        val all = getAuthed("/api/v1/library/playlists").json()
        assertEquals(2, all.getValue("total").jsonPrimitive.int)

        val searched = getAuthed("/api/v1/library/playlists?text=zebra").json()
        // total keeps the pre-search count; items hold the matched listing
        assertEquals(2, searched.getValue("total").jsonPrimitive.int)
        assertEquals(listOf("7"), searched.itemIds())

        val blank = getAuthed("/api/v1/library/playlists?text=   ").json()
        assertEquals(2, blank.getValue("total").jsonPrimitive.int)
    }

    @Test
    fun `the rewind filter is applied to the provider and an unknown one is rejected`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        getAuthed("/api/v1/library/playlists?filter=rewind&rewind=year")
        assertEquals(RewindPlaylists.Filter.Year, library.playlistRewind)
        getAuthed("/api/v1/library/playlists?filter=rewind&rewind=all")
        assertEquals(RewindPlaylists.Filter.All, library.playlistRewind)
        // Absent `rewind` reaches the provider as `null` (the phone keeps its own setting)
        getAuthed("/api/v1/library/playlists?filter=rewind")
        assertNull(library.playlistRewind)

        val bad = getAuthed("/api/v1/library/playlists?rewind=week")
        assertEquals(HttpStatusCode.BadRequest, bad.status)
        assertEquals("BAD_REQUEST", bad.errorCode())
        // The rejected call never reaches the provider: 3 valid calls
        assertEquals(3, library.playlistCalls)
    }

    @Test
    fun `the rewind state and dislike mode routes answer the phone settings`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        val rewind = getAuthed("/api/v1/library/rewind").json()
        assertEquals(true, rewind.getValue("monthlyEnabled").jsonPrimitive.boolean)
        assertEquals(false, rewind.getValue("yearlyEnabled").jsonPrimitive.boolean)
        assertEquals("year", rewind.getValue("filter").jsonPrimitive.content)

        val mode = getAuthed("/api/v1/library/dislikeMode").json()
        assertEquals(true, mode.getValue("songs").jsonPrimitive.boolean)
        assertEquals(false, mode.getValue("albums").jsonPrimitive.boolean)
        assertEquals(true, mode.getValue("artists").jsonPrimitive.boolean)

        assertTrue("rewindState" in library.calls)
        assertTrue("dislikeMode" in library.calls)
    }

    @Test
    fun `playlist songs carry the full-list duration and keep the pre-text total`() = testApplication {
        mount(FakeLibrary())

        val all = getAuthed("/api/v1/library/playlists/7/songs").json()
        assertEquals(2, all.getValue("total").jsonPrimitive.int)
        assertEquals(320_000L, all.getValue("totalDurationMs").jsonPrimitive.long)

        val searched = getAuthed("/api/v1/library/playlists/7/songs?text=charlie").json()
        assertEquals(2, searched.getValue("total").jsonPrimitive.int)
        assertEquals(listOf("local:1"), searched.itemIds())
        // The duration is the whole list's, apart from the text filter
        assertEquals(320_000L, searched.getValue("totalDurationMs").jsonPrimitive.long)

        val bad = getAuthed("/api/v1/library/playlists/7/songs?text=${"x".repeat(101)}")
        assertEquals(HttpStatusCode.BadRequest, bad.status)
    }

    @Test
    fun `the playlist custom artwork route serves the cover bytes or 404s without one`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        val cover = getAuthed("/api/v1/library/playlists/7/artwork")
        assertEquals(HttpStatusCode.OK, cover.status)
        assertEquals("image/png", cover.headers[HttpHeaders.ContentType])
        assertEquals("private, max-age=86400", cover.headers[HttpHeaders.CacheControl])
        assertArrayEquals(FakeLibrary.PNG, cover.readRawBytes())

        assertEquals(HttpStatusCode.NotFound, getAuthed("/api/v1/library/playlists/3/artwork").status)
        assertEquals(HttpStatusCode.NotFound, getAuthed("/api/v1/library/playlists/abc/artwork").status)
    }

    @Test
    fun `album like writes set the explicit tri-state on the phone`() = LibraryCollectionWriteCases.`album like writes set the explicit tri-state on the phone`()

    @Test
    fun `playlist bookmark writes set the phone isYoutubePlaylist column`() = LibraryCollectionWriteCases.`playlist bookmark writes set the phone isYoutubePlaylist column`()

    @Test
    fun `albums and artists are sorted A to Z with their songs and the library filter by default`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        val albums = getAuthed("/api/v1/library/albums").json()
        assertEquals(listOf("MPREb_1", "MPREb_2"), albums.itemIds())
        assertEquals(CollectionFilter.LIBRARY, library.albumFilter)
        getAuthed("/api/v1/library/albums?filter=bookmarked")
        assertEquals(CollectionFilter.BOOKMARKED, library.albumFilter)

        val artists = getAuthed("/api/v1/library/artists?filter=library").json()
        assertEquals(listOf("UC1", "UC2"), artists.itemIds())

        assertEquals(listOf("id-a"), getAuthed("/api/v1/library/albums/MPREb_1/songs").json().itemIds())
        assertEquals(listOf("id-b"), getAuthed("/api/v1/library/artists/UC1/songs").json().itemIds())
    }

    @Test
    fun `artwork returns the image bytes, its real type and the cache header`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        val online = getAuthed("/api/v1/artwork/id-a?size=300")
        assertEquals(HttpStatusCode.OK, online.status)
        assertEquals("image/png", online.headers[HttpHeaders.ContentType])
        assertEquals("private, max-age=86400", online.headers[HttpHeaders.CacheControl])
        assertArrayEquals(FakeLibrary.PNG, online.readRawBytes())
        assertEquals(300, library.artworkSize)

        val local = getAuthed("/api/v1/artwork/local%3A1")
        assertEquals(HttpStatusCode.OK, local.status)
        assertEquals("image/jpeg", local.headers[HttpHeaders.ContentType])
        assertEquals(544, library.artworkSize)

        val album = getAuthed("/api/v1/library/albums/MPREb_1/artwork")
        assertEquals(HttpStatusCode.OK, album.status)
        assertEquals("private, max-age=86400", album.headers[HttpHeaders.CacheControl])
    }

    @Test
    fun `missing artwork is NOT_FOUND and an unreachable upstream is AUDIO_UPSTREAM_FAILED`() = testApplication {
        mount(FakeLibrary())

        val missing = getAuthed("/api/v1/artwork/unknown")
        assertEquals(HttpStatusCode.NotFound, missing.status)
        assertEquals("NOT_FOUND", missing.errorCode())

        val upstream = getAuthed("/api/v1/artwork/id-b")
        assertEquals(HttpStatusCode.BadGateway, upstream.status)
        assertEquals("AUDIO_UPSTREAM_FAILED", upstream.errorCode())

        assertEquals(HttpStatusCode.NotFound, getAuthed("/api/v1/library/artists/UC1/artwork").status)
        assertEquals(HttpStatusCode.BadGateway, getAuthed("/api/v1/library/artists/UC2/artwork").status)
    }

    @Test
    fun `library and artwork routes check the Bearer token before anything else`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        for (path in listOf(
            "/api/v1/library/songs",
            "/api/v1/library/songs/recommendations",
            "/api/v1/library/playlists",
            "/api/v1/library/playlists/7/songs",
            "/api/v1/library/playlists/7/artwork",
            "/api/v1/library/rewind",
            "/api/v1/library/dislikeMode",
            "/api/v1/library/albums",
            "/api/v1/library/albums/MPREb_1/songs",
            "/api/v1/library/albums/MPREb_1/artwork",
            "/api/v1/library/artists",
            "/api/v1/library/artists/UC1/songs",
            "/api/v1/library/artists/UC2/artwork",
            "/api/v1/library/cache",
            "/api/v1/library/locate",
            "/api/v1/artwork/id-a",
        )) {
            val missing = client.get(path)
            assertEquals(HttpStatusCode.Unauthorized, missing.status, path)
            assertEquals("UNAUTHORIZED", missing.errorCode(), path)
            val revoked = client.get(path) { bearerAuth("revoked-token") }
            assertEquals(HttpStatusCode.Unauthorized, revoked.status, path)
            assertEquals("DEVICE_REVOKED", revoked.errorCode(), path)
        }
        // The §10.2 writes (since 1.7) answer the same auth errors before touching the library
        for (path in listOf(
            "/api/v1/library/songs/id-a/like",
            "/api/v1/library/albums/MPREb_1/bookmark",
            "/api/v1/library/albums/MPREb_1/like",
            "/api/v1/library/artists/UC1/follow",
            "/api/v1/library/playlists/7/pin",
            "/api/v1/library/playlists/7/bookmark",
        )) {
            val missing = client.post(path) { setBody("{}") }
            assertEquals(HttpStatusCode.Unauthorized, missing.status, path)
            assertEquals("UNAUTHORIZED", missing.errorCode(), path)
            val revoked = client.post(path) { bearerAuth("revoked-token"); setBody("{}") }
            assertEquals(HttpStatusCode.Unauthorized, revoked.status, path)
            assertEquals("DEVICE_REVOKED", revoked.errorCode(), path)
        }
        assertTrue(library.calls.isEmpty())
        assertEquals(0, library.cacheSpaceRequest)
        assertNull(library.artworkSize)
    }

    @Test
    fun `song like write answers the resulting state and writes the fake library`() = LibraryMutationCases.`song like write answers the resulting state and writes the fake library`()

    @Test
    fun `album bookmark and playlist pin answer the resulting booleans`() = LibraryMutationCases.`album bookmark and playlist pin answer the resulting booleans`()

    @Test
    fun `artist follow write answers the resulting tri-state`() = LibraryMutationCases.`artist follow write answers the resulting tri-state`()

    @Test
    fun `write routes reject unknown targets and invalid bodies`() = LibraryMutationCases.`write routes reject unknown targets and invalid bodies`()

    @Test
    fun `songs carry the like tri-state and playlists their origin, pin and bookmark`() = testApplication {
        mount(FakeLibrary())

        val songs = getAuthed("/api/v1/library/songs").json()
        val tracks = songs.getValue("items").jsonArray.associate { it.jsonObject.getValue("id").jsonPrimitive.content to it.jsonObject }
        assertEquals("liked", tracks["id-b"]?.getValue("like")?.jsonPrimitive?.content)
        assertEquals(true, tracks["id-b"]?.getValue("isLiked")?.jsonPrimitive?.boolean)
        assertEquals("neutral", tracks["id-a"]?.getValue("like")?.jsonPrimitive?.content)
        assertEquals(false, tracks["id-a"]?.getValue("isLiked")?.jsonPrimitive?.boolean)
        assertEquals("neutral", tracks["local:1"]?.getValue("like")?.jsonPrimitive?.content)

        val playlists = getAuthed("/api/v1/library/playlists").json()
        val byName = playlists.getValue("items").jsonArray.associate { it.jsonObject.getValue("name").jsonPrimitive.content to it.jsonObject }
        val zebra = byName.getValue("Zebra")
        assertEquals("ytmusic", zebra.getValue("origin").jsonPrimitive.content)
        assertEquals(true, zebra.getValue("isPinned").jsonPrimitive.boolean)
        assertEquals(true, zebra.getValue("isBookmarked").jsonPrimitive.boolean)
        val apple = byName.getValue("apple")
        assertEquals("local", apple.getValue("origin").jsonPrimitive.content)
        assertEquals(false, apple.getValue("isPinned").jsonPrimitive.boolean)
        assertEquals(false, apple.getValue("isBookmarked").jsonPrimitive.boolean)
        // Since 1.7.2: the phone's raw browse id (the playlist-menu guards)
        assertEquals("VLCOMPLEX", zebra.getValue("browseId").jsonPrimitive.content)
        assertEquals(JsonNull, apple["browseId"])
    }

    @Test
    fun `cache route answers the phone used and configured caps`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        val cache = getAuthed("/api/v1/library/cache").json()
        val cached = cache.getValue("cached").jsonObject
        assertEquals(1_000L, cached.getValue("usedBytes").jsonPrimitive.long)
        assertEquals(2_000L, cached.getValue("maxBytes").jsonPrimitive.long)
        // Since 1.11.0 the cap label is no longer served: the client formats `maxBytes` itself
        assertNull(cached["maxText"])
        val downloaded = cache.getValue("downloaded").jsonObject
        assertEquals(3_000L, downloaded.getValue("usedBytes").jsonPrimitive.long)
        // maxBytes null = unlimited (the phone hides its bar in that case)
        assertEquals(JsonNull, downloaded["maxBytes"])
        assertEquals(1, library.cacheSpaceRequest)
    }

    @Test
    fun `server without a library answers empty pages`() = testApplication {
        application { BridgeServerCore(serverName = "Pixel test", authenticator = acceptOnly).install(this) }

        val page = getAuthed("/api/v1/library/songs").json()
        assertEquals(0, page.getValue("total").jsonPrimitive.int)
        assertEquals(HttpStatusCode.NotFound, getAuthed("/api/v1/artwork/id-a").status)
    }
}
