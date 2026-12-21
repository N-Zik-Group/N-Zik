package app.n_zik.android.integration.youtubelogin

import kotlin.coroutines.resume

import android.webkit.WebView
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

import app.n_zik.innertube.session.YouTubeSession

private const val CAPTURE_TIMEOUT = 8_000L

internal suspend fun WebView.captureYouTubeSession(
    pageUrl: String,
    isCurrent: () -> Boolean,
): YouTubeSession? {
    val cookies = youtubeLoginCookieManager()
    var partial: YouTubeSession? = null
    val complete = withTimeoutOrNull(CAPTURE_TIMEOUT) {
        while (isCurrent()) {
            val raw = suspendCancellableCoroutine<String?> { continuation ->
                evaluateJavascript(CAPTURE_CONFIG) { result ->
                    if (continuation.isActive) continuation.resume(result)
                }
            }
            if (!isCurrent()) return@withTimeoutOrNull null
            val cookie = cookies.getCookie(pageUrl)
            parseYouTubePageSession(raw, pageUrl, cookie)?.let { return@withTimeoutOrNull it }
            partial = parseYouTubePageSession(raw, pageUrl, cookie, requireRoutingFields = false)
            delay(150)
        }
        null
    }
    return (complete ?: partial)?.takeIf { isCurrent() && cookies.getCookie(pageUrl) == it.cookie }
}

private val CAPTURE_CONFIG = """
    (() => {
        if (location.origin !== "https://music.youtube.com" || document.readyState !== "complete") return null;
        const read = (key) => window.ytcfg?.get?.(key) ?? window.yt?.config_?.[key] ?? null;
        return {
            url: location.href,
            loggedIn: read("LOGGED_IN"),
            visitorData: read("VISITOR_DATA"),
            dataSyncId: read("DATASYNC_ID"),
            delegatedSessionId: read("DELEGATED_SESSION_ID"),
            authUser: read("SESSION_INDEX")
        };
    })()
""".trimIndent()
