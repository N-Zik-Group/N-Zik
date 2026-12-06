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

class InnertubeBrowseExecutionTest {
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
