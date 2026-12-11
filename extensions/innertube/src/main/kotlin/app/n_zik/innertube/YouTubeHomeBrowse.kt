package app.n_zik.innertube

import app.n_zik.innertube.models.BrowseResponse
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.call.body

internal data class HomeBrowseScope(
    val transport: InnerTube,
    val session: InnerTube.SessionSnapshot,
    val setLogin: Boolean,
)

internal suspend fun captureYouTubeHomeBrowseScope(innertube: Innertube, setLogin: Boolean): HomeBrowseScope {
    innertube.ensureVisitorData()
    val transport = innertube.extractionTransport().innerTube
    return HomeBrowseScope(transport, transport.sessionSnapshot(), setLogin)
}

internal suspend fun browseYouTubeHomePage(
    scope: HomeBrowseScope,
    continuation: String?,
    currentTransport: () -> InnerTube,
): BrowseResponse {
    val (transport, session, setLogin) = scope
    fun checkSession() {
        check(currentTransport() === transport && transport.sessionSnapshot() == session) {
            "YouTube Home browse session changed"
        }
    }

    checkSession()
    val isolated = transport.createIsolatedSession(includeAccount = false)
    return try {
        // Home's section names are matched in English. Bind the locale and credentials to the token's session.
        isolated.locale = session.locale.copy(hl = "en")
        isolated.regionOverrideActive = session.regionOverrideActive
        isolated.replaceSession(
            cookie = session.cookie.takeIf { setLogin },
            visitorData = session.visitorData,
            dataSyncId = session.dataSyncId.takeIf { setLogin },
            authUser = session.authUser.takeIf { setLogin } ?: "0",
            useLoginForBrowse = session.useLoginForBrowse && setLogin,
        )
        isolated.browse(
            client = YouTubeClient.WEB_REMIX,
            browseId = "FEmusic_home".takeIf { continuation == null },
            continuation = continuation,
            setLogin = setLogin,
        ).body<BrowseResponse>().also { checkSession() }
    } finally {
        isolated.close()
    }
}
