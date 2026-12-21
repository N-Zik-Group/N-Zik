package app.n_zik.innertube.browse

import app.n_zik.innertube.commands.requireSuccess

import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale as SdkLocale
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.HttpResponse
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.common.ResponseContext
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.hasYouTubeAuthCookie
import app.n_zik.innertube.transport.innerTubeX
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.transport.innertubeResponseJson

@Serializable
private data class PodcastResponseStatus(val responseContext: ResponseContext? = null)

/** Reuses the first page's browse policy and visitor for continuation requests. */
class PlaylistBrowseRequest internal constructor(
    internal val generation: Long,
    internal val forceAccount: Boolean,
    internal val visitorData: String?,
    internal val guest: Boolean,
    internal val locale: SdkLocale,
    internal val playlistId: String? = null,
) {
    internal fun checkAccount(context: ResponseContext?) {
        if (!guest && context?.loggedOut == true) throw YouTubeSignedOut()
    }

    internal fun checkCurrent() {
        if (Innertube.browseSessionGeneration.value != generation) {
            throw CancellationException("Playlist browse session changed")
        }
    }
}

internal suspend fun Innertube.capturePlaylistBrowseRequest(forceAccount: Boolean = false, playlistId: String? = null): PlaylistBrowseRequest {
    val generation = browseSessionGeneration.value
    ensureVisitorData()
    val session = youtubeSessionSnapshot()
    if (forceAccount) check(hasYouTubeAuthCookie(session.cookie)) { "Playlist read requires a YouTube account" }
    val guest = !hasYouTubeAuthCookie(session.cookie) || (!forceAccount && !useLoginForBrowse)
    val locale = innerTubeX.locale
    return PlaylistBrowseRequest(generation, forceAccount, session.visitorData, guest, locale, playlistId).also { it.checkCurrent() }
}

internal suspend fun Innertube.browsePlaylist(
    request: PlaylistBrowseRequest,
    browseId: String? = null,
    params: String? = null,
    continuation: String? = null,
): BrowseResponse = browseCollection(request, browseId, params, continuation) {
    it.innertubeBody<BrowseResponse>().also { page ->
        request.checkAccount(page.responseContext)
    }
}

/** Provides a guest or account-preference Browse response for the caller's podcast decoder. */
suspend fun Innertube.podcastBrowseBody(
    request: PlaylistBrowseRequest,
    browseId: String? = null,
    continuation: String? = null,
): String = browseCollection(request, browseId, null, continuation) { response ->
    response.bodyAsText().also { body ->
        if (!request.guest) request.checkAccount(innertubeResponseJson.decodeFromString<PodcastResponseStatus>(body).responseContext)
    }
}

/** Captures the same policy and visitor for the complete podcast shelf. */
suspend fun Innertube.capturePodcastBrowseRequest(): PlaylistBrowseRequest = capturePlaylistBrowseRequest()

private suspend fun <T> Innertube.browseCollection(
    request: PlaylistBrowseRequest,
    browseId: String?,
    params: String?,
    continuation: String?,
    decode: suspend (HttpResponse) -> T,
): T {
    request.checkCurrent()
    return readCatalogueSession(
        login = { !request.guest && (request.forceAccount || it.useLoginForBrowse) },
        permitted = { browseSessionGeneration.value == request.generation },
    ) { session, authenticated ->
        check(request.guest || authenticated) { "Playlist account expired" }
        session.locale = request.locale
        session.visitorData = request.visitorData
        val response = session.browse(
            YouTubeClient.WEB_REMIX, browseId, params, continuation,
            setLogin = authenticated, requestVisitorData = request.visitorData,
        ).requireSuccess("playlist")
        decode(response).also { request.checkCurrent() }
    }
}
