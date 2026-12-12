package app.n_zik.innertube

import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale as SdkLocale
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException

import app.n_zik.innertube.models.BrowseResponse

/** Reuses the first page's browse policy and visitor for continuation requests. */
class PlaylistBrowseRequest internal constructor(
    internal val generation: Long,
    internal val forceAccount: Boolean,
    internal val visitorData: String?,
    internal val guest: Boolean,
    internal val locale: SdkLocale,
) {
    internal fun checkCurrent() {
        if (Innertube.browseSessionGeneration.value != generation) {
            throw CancellationException("Playlist browse session changed")
        }
    }
}

internal suspend fun Innertube.capturePlaylistBrowseRequest(forceAccount: Boolean = false): PlaylistBrowseRequest {
    val generation = browseSessionGeneration.value
    ensureVisitorData()
    val session = youtubeSessionSnapshot()
    if (forceAccount) check(hasYouTubeAuthCookie(session.cookie)) { "Playlist read requires a YouTube account" }
    val guest = session.cookie.isNullOrBlank() || (!forceAccount && !useLoginForBrowse)
    val locale = innerTubeX.locale
    return PlaylistBrowseRequest(generation, forceAccount, session.visitorData, guest, locale).also { it.checkCurrent() }
}

internal suspend fun Innertube.browsePlaylist(
    request: PlaylistBrowseRequest,
    browseId: String? = null,
    params: String? = null,
    continuation: String? = null,
): BrowseResponse = browseCollection(request, browseId, params, continuation) { it.innertubeBody() }

/** Provides a guest or account-preference Browse response for the caller's podcast decoder. */
suspend fun Innertube.podcastBrowseBody(
    request: PlaylistBrowseRequest,
    browseId: String? = null,
    continuation: String? = null,
): String = browseCollection(request, browseId, null, continuation) { it.bodyAsText() }

/** Captures the same policy and visitor for the complete podcast shelf. */
suspend fun Innertube.capturePodcastBrowseRequest(): PlaylistBrowseRequest = capturePlaylistBrowseRequest()

private suspend fun <T> Innertube.browseCollection(
    request: PlaylistBrowseRequest,
    browseId: String?,
    params: String?,
    continuation: String?,
    decode: suspend (HttpResponse) -> T,
): T {
    val session = isolatedPlaylistBrowseSession(request.generation, request.forceAccount)
        ?: throw CancellationException("Playlist browse session changed")
    try {
        session.locale = request.locale
        val response = session.browse(
            YouTubeClient.WEB_REMIX, browseId, params, continuation,
            setLogin = request.forceAccount, requestVisitorData = request.visitorData,
        )
        return decode(response).also { request.checkCurrent() }
    } finally {
        session.close()
    }
}
