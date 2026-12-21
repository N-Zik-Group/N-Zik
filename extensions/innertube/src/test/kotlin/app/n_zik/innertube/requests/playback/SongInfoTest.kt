package app.n_zik.innertube.requests.playback

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innerTubeX
import app.n_zik.innertube.transport.innertubeResponseJson

class SongInfoTest {
    @Test
    fun `song information uses WEB next in a guest session and closes it on HTTP failure`() = runTest {
        val shared = mockk<InnerTube>()
        val guest = mockk<InnerTube>(relaxUnitFun = true)
        val response = mockk<HttpResponse>()
        every { shared.createIsolatedSession(includeAccount = false) } returns guest
        every { response.status } returns HttpStatusCode.ServiceUnavailable
        coEvery { guest.next(client = YouTubeClient.WEB, videoId = "abcdefghijk") } returns response

        val original = Innertube.innerTubeX
        Innertube.innerTubeX = shared
        try {
            assertTrue(Innertube.songInfo("abcdefghijk")?.isFailure == true)
            coVerify(exactly = 1) { guest.next(client = YouTubeClient.WEB, videoId = "abcdefghijk") }
            verify(exactly = 1) { guest.close() }
        } finally {
            Innertube.innerTubeX = original
        }
    }

    @Test
    fun `two column WEB response retains description metadata and the dislike fallback`() {
        val web: YouTubeNextResponse = innertubeResponseJson.decodeFromString(
            """{
                "contents": {"twoColumnWatchNextResults": {"results": {"results": {"contents": [
                    {"itemSectionRenderer":{"contents":[
                        {"commentsEntryPointHeaderRenderer":{"commentCount":{"simpleText":"112"}}}
                    ]}},
                    {"videoPrimaryInfoRenderer": {
                        "title": {"runs": [{"text": "Track"}]},
                        "dateText": {"simpleText": "Dec 1, 2026"},
                        "viewCount": {"videoViewCountRenderer": {"shortViewCount": {"simpleText": "3K views"}}}
                    }},
                    {"videoSecondaryInfoRenderer": {
                        "owner": {"videoOwnerRenderer": {
                            "title": {"runs": [{"text": "Artist"}]},
                            "navigationEndpoint": {"browseEndpoint": {"browseId": "UCartist"}},
                            "subscriberCountText": {"simpleText": "20K subscribers"}
                        }},
                        "attributedDescription": {"content": "Description"}
                    }}
                ]}}}}
            }""",
        )

        val fromWeb = parseSongInfo("abcdefghijk", web, dislikeResponse = null)
        assertEquals("Track", fromWeb.title)
        assertEquals("112", fromWeb.commentCount)
        assertEquals("Artist", fromWeb.author)
        assertEquals("UCartist", fromWeb.authorId)
        assertEquals("Description", fromWeb.description)
        assertEquals("20K", fromWeb.subscribers)
        assertEquals("Dec 1, 2026", fromWeb.uploadDate)
        assertEquals("3K views", fromWeb.viewCount)

        val withVotes = parseSongInfo("abcdefghijk", web, ReturnYouTubeDislikeResponse(3_100, 40, 2))
        assertEquals("3100", withVotes.viewCount)
        assertEquals("40", withVotes.like)
        assertEquals("2", withVotes.dislike)
    }
}
