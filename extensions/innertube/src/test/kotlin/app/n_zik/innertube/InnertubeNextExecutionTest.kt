package app.n_zik.innertube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale
import io.ktor.client.statement.HttpResponse
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class InnertubeNextExecutionTest {
    @Test
    fun `shared WEB_REMIX receives every request argument`() = runTest {
        val shared = mockk<InnerTube>()
        every { shared.sessionSnapshot() } returns InnerTube.SessionSnapshot()
        val response = mockk<HttpResponse>()
        coEvery {
            shared.next(
                client = YouTubeClient.WEB_REMIX,
                videoId = "video",
                playlistId = "playlist",
                playlistSetVideoId = "occurrence",
                index = 2,
                params = "params",
                continuation = "continuation",
            )
        } returns response

        val original = Innertube.innerTubeX
        Innertube.innerTubeX = shared
        try {
            assertSame(
                response,
                Innertube.next("video", "playlist", "occurrence", 2, "params", "continuation"),
            )
        } finally {
            Innertube.innerTubeX = original
        }
    }

    @Test
    fun `isolated WEB_REMIX inherits the country and closes on cancellation`() = runTest {
        val shared = mockk<InnerTube>()
        val isolated = mockk<InnerTube>(relaxUnitFun = true)
        every { shared.sessionSnapshot() } returns InnerTube.SessionSnapshot(useLoginForBrowse = true)
        val cancelled = CancellationException("request cancelled")
        val expectedLocale = YouTubeLocale(gl = "CA", hl = "fr")
        every { shared.locale } returns YouTubeLocale(gl = "CA", hl = "en")
        every { shared.createIsolatedSession(includeAccount = true) } returns isolated
        coEvery { isolated.next(client = YouTubeClient.WEB_REMIX, videoId = "video") } throws cancelled

        val original = Innertube.innerTubeX
        Innertube.innerTubeX = shared
        try {
            val result = runCatching { Innertube.next("video", hl = "fr", setLogin = true) }
            assertSame(cancelled, result.exceptionOrNull())
            verify(exactly = 1) { isolated.locale = expectedLocale }
            verify(exactly = 1) { isolated.close() }
        } finally {
            Innertube.innerTubeX = original
        }
    }
}
