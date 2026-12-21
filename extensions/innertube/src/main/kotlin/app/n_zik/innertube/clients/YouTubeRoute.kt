package app.n_zik.innertube.clients

import java.io.IOException
import com.metrolist.innertubex.InnerTube
import okhttp3.Interceptor
import okhttp3.Response
import app.n_zik.innertube.session.YouTubeSession

internal fun YouTubeSession.route() = YouTubeRoute(authUser ?: "0", dataSyncId.takeIf { delegated })

internal fun InnerTube.bindAccount(session: YouTubeSession) = replaceSession(
    cookie = session.cookie,
    visitorData = session.visitorData,
    dataSyncId = session.dataSyncId,
    authUser = session.authUser ?: "0",
    useLoginForBrowse = true,
    delegatedSessionId = session.dataSyncId.takeIf { session.delegated },
)

// InnerTubeX 0.14 appends the delegated page for player requests but omits it on ordinary authenticated POSTs.
internal class YouTubeRoute(private val index: String, private val page: String?) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val account = request.header("X-Goog-AuthUser")
        val url = request.url
        val supplied = request.header("X-Goog-PageId")
        if (!url.isHttps || url.port != 443 || request.header("Authorization").isNullOrBlank() ||
            url.host !in setOf("music.youtube.com", "www.youtube.com", "upload.youtube.com") ||
            account != index || supplied != null && supplied != page
        ) throw IOException("YouTube account route changed")
        if (page == null || supplied == page) return chain.proceed(request)
        return chain.proceed(request.newBuilder().header("X-Goog-PageId", page).build())
    }
}
