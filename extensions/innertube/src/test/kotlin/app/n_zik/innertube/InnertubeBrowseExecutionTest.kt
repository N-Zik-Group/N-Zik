package app.n_zik.innertube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale as InnerTubeLocale
import io.ktor.client.statement.HttpResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verifyOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.requests.albumVideoItems

class InnertubeBrowseExecutionTest {
    @Test
    fun `album videos and localized recommendations follow browse mode without forcing login`() = runTest {
        val original = Innertube.innerTubeX
        try {
            for (enabled in listOf(false, true)) {
                val shared = mockk<InnerTube>()
                val isolated = mockk<InnerTube>(relaxUnitFun = true)
                val failure = IllegalStateException("test request stopped before body decoding")
                every { shared.visitorData } returns "shared-visitor"
                every { shared.locale } returns InnerTubeLocale(gl = "CA", hl = "fr")
                every { shared.useLoginForBrowse } returns enabled
                every { shared.createIsolatedSession(includeAccount = enabled) } returns isolated
                coEvery { shared.browse(YouTubeClient.WEB_REMIX, "album", null, null, false) } throws failure
                coEvery { isolated.browse(YouTubeClient.WEB_REMIX, "related", null, null, false) } throws failure
                Innertube.innerTubeX = shared

                assertSame(failure, runCatching { Innertube.albumVideoItems("album") }.exceptionOrNull())
                val related = runCatching { Innertube.browse(browseId = "related", hl = "en") }
                assertSame(failure, related.exceptionOrNull())
                verifyOrder {
                    isolated.locale = InnerTubeLocale(gl = "CA", hl = "en")
                    isolated.close()
                }
            }
        } finally {
            Innertube.innerTubeX = original
        }
    }

    @Test
    fun `playlist first page and continuation use the captured guest visitor and locale`() = runTest {
        val shared = mockk<InnerTube>()
        val isolated = mockk<InnerTube>(relaxUnitFun = true)
        val failure = IllegalStateException("test request stopped before body decoding")
        val locale = InnerTubeLocale(gl = "CA", hl = "fr")
        every { shared.useLoginForBrowse } returns false
        every { shared.createIsolatedSession(includeAccount = false) } returns isolated
        coEvery {
            isolated.browse(YouTubeClient.WEB_REMIX, "VLPLtest", null, null, false, "visitor-first")
        } throws failure
        coEvery {
            isolated.browse(YouTubeClient.WEB_REMIX, null, null, "next-token", false, "visitor-first")
        } throws failure
        val original = Innertube.innerTubeX
        Innertube.innerTubeX = shared
        try {
            val request = PlaylistBrowseRequest(
                Innertube.browseSessionGeneration.value, forceAccount = false,
                visitorData = "visitor-first", guest = true, locale = locale,
            )
            assertSame(failure, runCatching { Innertube.browsePlaylist(request, browseId = "VLPLtest") }.exceptionOrNull())
            assertSame(failure, YtMusic.getPlaylistContinuation("next-token", browseRequest = request).exceptionOrNull())
            verifyOrder {
                isolated.locale = locale
                isolated.close()
                isolated.locale = locale
                isolated.close()
            }
        } finally {
            Innertube.innerTubeX = original
        }
    }

    @Test
    fun `shared browse keeps the client and all request arguments`() = runTest {
        val shared = mockk<InnerTube>()
        val response = mockk<HttpResponse>()
        every { shared.visitorData } returns "shared-visitor"
        coEvery { shared.browse(YouTubeClient.WEB, "browse", "params", "continuation", true) } returns response

        val original = Innertube.innerTubeX
        Innertube.innerTubeX = shared
        try {
            assertSame(response, Innertube.browse(YouTubeClient.WEB, "browse", "params", "continuation", true))
            coVerify(exactly = 1) { shared.browse(YouTubeClient.WEB, "browse", "params", "continuation", true) }
        } finally {
            Innertube.innerTubeX = original
        }
    }

    @Test
    fun `localized browse inherits the country and closes on cancellation`() = runTest {
        val shared = mockk<InnerTube>()
        val isolated = mockk<InnerTube>(relaxUnitFun = true)
        val cancelled = CancellationException("request cancelled")
        every { shared.visitorData } returns "shared-visitor"
        every { shared.locale } returns InnerTubeLocale(gl = "CA", hl = "en")
        every { shared.createIsolatedSession(includeAccount = true) } returns isolated
        coEvery { isolated.browse(YouTubeClient.WEB_REMIX, null, null, "continuation", true) } throws cancelled

        val original = Innertube.innerTubeX
        Innertube.innerTubeX = shared
        try {
            val result = runCatching { Innertube.browse(continuation = "continuation", setLogin = true, hl = "fr") }

            assertSame(cancelled, result.exceptionOrNull())
            verifyOrder {
                isolated.locale = InnerTubeLocale(gl = "CA", hl = "fr")
                isolated.close()
            }
        } finally {
            Innertube.innerTubeX = original
        }
    }

    @Test
    fun `guest mix clears visitor data on the supplied transport and closes on failure`() = runTest {
        val supplied = mockk<InnerTube>()
        val guest = mockk<InnerTube>(relaxUnitFun = true)
        val failure = IllegalStateException("request failed")
        every { supplied.createIsolatedSession(includeAccount = false) } returns guest
        coEvery {
            guest.browse(YouTubeClient.WEB_REMIX, browseId = null, continuation = "guest-token")
        } throws failure

        val result = runCatching {
            Innertube.browseGuestMix(YouTubeLocale("FR", "fr"), continuation = "guest-token", transport = supplied)
        }

        assertSame(failure, result.exceptionOrNull())
        verifyOrder {
            guest.locale = InnerTubeLocale(gl = "FR", hl = "fr")
            guest.visitorData = null
            guest.close()
        }
    }
}
