package app.n_zik.android.integration.bridge.library

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import app.n_zik.android.integration.bridge.library.LibraryRoutesTestFixtures.FakeLibrary
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.TOKEN
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.json
import app.n_zik.android.integration.bridge.library.LibraryRouteTestClient.mount
import app.n_zik.android.bridge.library.AlbumLike

internal object LibraryCollectionWriteCases {
    fun `album like writes set the explicit tri-state on the phone`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        val disliked = client.post("/api/v1/library/albums/MPREb_1/like") {
            bearerAuth(TOKEN); setBody("""{"state":"disliked"}""")
        }
        assertEquals(HttpStatusCode.OK, disliked.status)
        assertEquals("disliked", disliked.json().getValue("state").jsonPrimitive.content)
        assertEquals(AlbumLike.DISLIKED, library.albumLikes["MPREb_1"])

        val bookmarked = client.post("/api/v1/library/albums/MPREb_2/like") {
            bearerAuth(TOKEN); setBody("""{"state":"bookmarked"}""")
        }
        assertEquals(HttpStatusCode.OK, bookmarked.status)
        assertEquals("bookmarked", bookmarked.json().getValue("state").jsonPrimitive.content)

        assertEquals(HttpStatusCode.NotFound, client.post("/api/v1/library/albums/MPREb_9/like") {
            bearerAuth(TOKEN); setBody("""{"state":"neutral"}""")
        }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/v1/library/albums/MPREb_1/like") {
            bearerAuth(TOKEN); setBody("""{"state":"bogus"}""")
        }.status)
        // The rejected writes left the states untouched
        assertEquals(AlbumLike.DISLIKED, library.albumLikes["MPREb_1"])
        assertEquals(AlbumLike.BOOKMARKED, library.albumLikes["MPREb_2"])
    }

    fun `playlist bookmark writes set the phone isYoutubePlaylist column`() = testApplication {
        val library = FakeLibrary()
        mount(library)

        val off = client.post("/api/v1/library/playlists/7/bookmark") {
            bearerAuth(TOKEN); setBody("""{"bookmarked":false}""")
        }
        assertEquals(HttpStatusCode.OK, off.status)
        assertEquals(false, off.json().getValue("bookmarked").jsonPrimitive.boolean)
        assertEquals(false, library.playlistBookmarks[7L])

        val on = client.post("/api/v1/library/playlists/3/bookmark") {
            bearerAuth(TOKEN); setBody("""{"bookmarked":true}""")
        }
        assertEquals(HttpStatusCode.OK, on.status)
        assertEquals(true, on.json().getValue("bookmarked").jsonPrimitive.boolean)

        assertEquals(HttpStatusCode.NotFound, client.post("/api/v1/library/playlists/99/bookmark") {
            bearerAuth(TOKEN); setBody("""{"bookmarked":true}""")
        }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/v1/library/playlists/abc/bookmark") {
            bearerAuth(TOKEN); setBody("""{"bookmarked":true}""")
        }.status)
    }
}
