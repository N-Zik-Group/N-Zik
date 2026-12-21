package app.n_zik.android.integration.bridge.library

import app.n_zik.android.bridge.state.TrackLike
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import app.n_zik.android.integration.bridge.library.LibraryRoutesTestFixtures.FakeLibrary
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.TOKEN
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.errorCode
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.json
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.mount
import app.n_zik.android.bridge.library.ArtistFollow

internal object LibraryMutationCases {
    fun `song like write answers the resulting state and writes the fake library`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        val response = client.post("/api/v1/library/songs/id-a/like") {
            bearerAuth(TOKEN)
            setBody("""{"state":"disliked"}""")
        }

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("disliked", response.json()["state"]?.jsonPrimitive?.content)
        assertEquals(TrackLike.DISLIKED, library.songLikes["id-a"])
        assertTrue("setSongLike" in library.calls)

        val neutral = client.post("/api/v1/library/songs/id-a/like") {
            bearerAuth(TOKEN)
            setBody("""{"state":"neutral"}""")
        }
        assertEquals(HttpStatusCode.OK, neutral.status)
        assertEquals("neutral", neutral.json()["state"]?.jsonPrimitive?.content)
        assertEquals(TrackLike.NEUTRAL, library.songLikes["id-a"])
    }

    fun `album bookmark and playlist pin answer the resulting booleans`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        val album = client.post("/api/v1/library/albums/MPREb_1/bookmark") {
            bearerAuth(TOKEN)
            setBody("""{"bookmarked":true}""")
        }
        assertEquals(HttpStatusCode.OK, album.status)
        assertEquals(true, album.json()["bookmarked"]?.jsonPrimitive?.boolean)
        assertEquals(true, library.albumBookmarks["MPREb_1"])

        val pin = client.post("/api/v1/library/playlists/7/pin") {
            bearerAuth(TOKEN)
            setBody("""{"pinned":false}""")
        }
        assertEquals(HttpStatusCode.OK, pin.status)
        assertEquals(false, pin.json()["pinned"]?.jsonPrimitive?.boolean)
        assertEquals(false, library.playlistPins[7L])
    }

    fun `artist follow write answers the resulting tri-state`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        for (state in listOf("followed", "disliked", "neutral")) {
            val response = client.post("/api/v1/library/artists/UC2/follow") {
                bearerAuth(TOKEN)
                setBody("""{"state":"$state"}""")
            }
            assertEquals(HttpStatusCode.OK, response.status, state)
            assertEquals(state, response.json()["state"]?.jsonPrimitive?.content, state)
        }
        assertEquals(ArtistFollow.NEUTRAL, library.artistFollows["UC2"])
        assertTrue("setArtistFollow" in library.calls)
    }

    fun `write routes reject unknown targets and invalid bodies`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        // Unknown targets -> 404 NOT_FOUND
        assertEquals(HttpStatusCode.NotFound, client.post("/api/v1/library/songs/ghost/like") {
            bearerAuth(TOKEN); setBody("""{"state":"liked"}""")
        }.status)
        assertEquals("NOT_FOUND", client.post("/api/v1/library/songs/ghost/like") {
            bearerAuth(TOKEN); setBody("""{"state":"liked"}""")
        }.errorCode())
        assertEquals(HttpStatusCode.NotFound, client.post("/api/v1/library/albums/ghost/bookmark") {
            bearerAuth(TOKEN); setBody("""{"bookmarked":true}""")
        }.status)
        assertEquals(HttpStatusCode.NotFound, client.post("/api/v1/library/artists/ghost/follow") {
            bearerAuth(TOKEN); setBody("""{"state":"followed"}""")
        }.status)
        assertEquals(HttpStatusCode.NotFound, client.post("/api/v1/library/playlists/99/pin") {
            bearerAuth(TOKEN); setBody("""{"pinned":true}""")
        }.status)

        // Invalid bodies -> 400 BAD_REQUEST (no write happened)
        for (body in listOf("""{"state":"bogus"}""", """{"state":42}""", """not json""", """{"other":"liked"}""", "")) {
            assertEquals(HttpStatusCode.BadRequest, client.post("/api/v1/library/songs/id-a/like") {
                bearerAuth(TOKEN); setBody(body)
            }.status, "body $body")
        }
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/v1/library/playlists/abc/pin") {
            bearerAuth(TOKEN); setBody("""{"pinned":true}""")
        }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/v1/library/playlists/7/pin") {
            bearerAuth(TOKEN); setBody("""{"pinned":"bogus"}""")
        }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/v1/library/albums/MPREb_1/bookmark") {
            bearerAuth(TOKEN); setBody("""{"bookmarked":"bogus"}""")
        }.status)
        assertEquals(TrackLike.NEUTRAL, library.songLikes["id-a"])
        assertEquals(false, library.albumBookmarks["MPREb_1"])
        assertEquals(ArtistFollow.NEUTRAL, library.artistFollows["UC2"])
        assertEquals(false, library.playlistPins[7L])
    }
}
