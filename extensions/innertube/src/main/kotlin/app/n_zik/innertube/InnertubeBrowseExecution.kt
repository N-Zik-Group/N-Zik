package app.n_zik.innertube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale as InnerTubeLocale
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse

import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.models.BrowseResponse

/** Executes browse requests with the session and locale required by each caller. */
internal class InnertubeBrowseExecution(private val innertube: Innertube) {
    suspend fun browse(
        client: YouTubeClient,
        browseId: String?,
        params: String?,
        continuation: String?,
        setLogin: Boolean,
        hl: String?,
    ): HttpResponse {
        innertube.ensureVisitorData()
        if (hl != null) {
            // Changing the shared locale would cancel its in-flight requests.
            val isolated = innertube.innerTubeX.createIsolatedSession(includeAccount = setLogin)
            isolated.locale = InnerTubeLocale(
                gl = innertube.innerTubeX.locale.gl, hl = hl
            )
            return try {
                isolated.browse(client, browseId, params, continuation, setLogin)
            } finally {
                isolated.close()
            }
        }
        return innertube.innerTubeX.browse(client, browseId, params, continuation, setLogin)
    }

    suspend fun browseGuestMix(
        locale: YouTubeLocale,
        browseId: String?,
        continuation: String?,
        transport: InnerTube,
    ): BrowseResponse {
        val guest = transport.createIsolatedSession(includeAccount = false)
        try {
            guest.locale = InnerTubeLocale(gl = locale.gl, hl = locale.hl)
            guest.visitorData = null
            return guest.browse(YouTubeClient.WEB_REMIX, browseId = browseId, continuation = continuation).body()
        } finally {
            guest.close()
        }
    }

    suspend fun homeBrowseScope(setLogin: Boolean): Innertube.HomeBrowseScope {
        innertube.ensureVisitorData()
        val transport = innertube.extractionTransport().innerTube
        return Innertube.HomeBrowseScope(transport, transport.sessionSnapshot(), setLogin)
    }

    suspend fun browseHome(scope: Innertube.HomeBrowseScope, continuation: String?): BrowseResponse =
        browseYouTubeHomePage(scope, continuation) { innertube.extractionTransport().innerTube }
}
