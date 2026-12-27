package app.n_zik.innertube.commands

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifySequence
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.InnertubeHttpException
import app.n_zik.innertube.transport.innerTubeX

class InnertubeMutationCommandsTest {
    @Test
    fun emptyBatchesAreRejectedBeforeContactingYouTube() = runTest {
        val removal = runCatching { Innertube.removeFromPlaylist(YouTubeClient.WEB, "p", "v", listOf(null, " ")) }
        val append = runCatching { Innertube.addToPlaylist(YouTubeClient.WEB, "p", emptyList()) }
        assertInstanceOf(IllegalArgumentException::class.java, removal.exceptionOrNull())
        assertInstanceOf(IllegalArgumentException::class.java, append.exceptionOrNull())
    }

    @Test
    fun `removal sends non-null occurrence IDs in order and returns the last response`() = runTest {
        val shared = mockk<InnerTube>()
        val ok = mockk<HttpResponse> { every { status } returns HttpStatusCode.OK }
        val last = mockk<HttpResponse> { every { status } returns HttpStatusCode.OK }
        val client = YouTubeClient.WEB
        coEvery { shared.removePlaylistSong(client, "playlist", "first-slot", "same-video") } returns ok
        coEvery { shared.removePlaylistSong(client, "playlist", "second-slot", "same-video") } returns last

        val original = Innertube.innerTubeX
        Innertube.innerTubeX = shared
        try {
            val response = Innertube.removeFromPlaylist(
                client, "playlist", "same-video", listOf("first-slot", null, "second-slot"),
            )

            assertSame(last, response)
            coVerifySequence {
                shared.removePlaylistSong(client, "playlist", "first-slot", "same-video")
                shared.removePlaylistSong(client, "playlist", "second-slot", "same-video")
            }
        } finally {
            Innertube.innerTubeX = original
        }
    }

    @Test
    fun `sequential append attempts to drain the failure and stops before the next video`() = runTest {
        val shared = mockk<InnerTube>()
        val ok = mockk<HttpResponse> { every { status } returns HttpStatusCode.OK }
        val rejected = mockk<HttpResponse> {
            every { status } returns HttpStatusCode.Conflict
            every { call } throws IllegalStateException("response no longer readable")
        }
        val client = YouTubeClient.WEB_REMIX
        coEvery { shared.addToPlaylist(client, "playlist", "first") } returns ok
        coEvery { shared.addToPlaylist(client, "playlist", "second") } returns rejected

        val original = Innertube.innerTubeX
        Innertube.innerTubeX = shared
        try {
            val result = runCatching {
                Innertube.addToPlaylist(playlistId = "playlist", videoIds = listOf("first", "second", "third"))
            }

            val failure = assertInstanceOf(InnertubeHttpException::class.java, result.exceptionOrNull())
            assertEquals("addToPlaylist", failure.operation)
            assertEquals(HttpStatusCode.Conflict, failure.status)
            coVerifySequence {
                shared.addToPlaylist(client, "playlist", "first")
                shared.addToPlaylist(client, "playlist", "second")
            }
            verify(exactly = 1) { rejected.call }
        } finally {
            Innertube.innerTubeX = original
        }
    }

    @Test
    fun `publication and favorite changes use the explicitly supplied session`() = runTest {
        val shared = mockk<InnerTube>()
        val source = mockk<InnerTube>()
        val created = mockk<HttpResponse> { every { status } returns HttpStatusCode.OK }
        val added = mockk<HttpResponse> { every { status } returns HttpStatusCode.OK }
        val favorite = mockk<HttpResponse> { every { status } returns HttpStatusCode.OK }
        val client = YouTubeClient.WEB_REMIX
        coEvery { source.createPlaylist(client, "title") } returns created
        coEvery { source.addToPlaylist(client, "playlist", "video") } returns added
        coEvery { source.unlikeVideo(client, "video") } returns favorite
        coEvery { source.likePlaylist(client, "playlist") } returns favorite

        val original = Innertube.innerTubeX
        Innertube.innerTubeX = shared
        try {
            assertSame(created, Innertube.createPlaylistForPublication(source, "title"))
            assertSame(added, Innertube.appendPlaylistForPublication(source, "playlist", "video"))
            Innertube.changeFavoriteSong(source, "video", like = false)
            Innertube.changeFavoritePlaylist(source, "playlist", like = true)

            coVerify(exactly = 1) { source.unlikeVideo(client, "video") }
            coVerify(exactly = 1) { source.likePlaylist(client, "playlist") }
        } finally {
            Innertube.innerTubeX = original
        }
    }
}
