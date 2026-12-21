package app.n_zik.innertube.transport

import app.n_zik.innertube.browse.HomeBrowseScope
import app.n_zik.innertube.browse.readCatalogueSession
import app.n_zik.innertube.commands.requireSuccess

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.statement.HttpResponse

import app.n_zik.innertube.models.responses.PlayerResponse
import app.n_zik.innertube.Innertube

internal class InnertubeDirectRequests(private val innertube: Innertube) {
    private suspend fun searchRequest(guest: Boolean, block: suspend (InnerTube, Boolean) -> HttpResponse): HttpResponse {
        val generation = innertube.searchSessionGeneration.value
        val login = innertube.useLoginForSearch
        return innertube.readCatalogueSession(
            login = { login && !guest },
            permitted = { generation == innertube.searchSessionGeneration.value && login == innertube.useLoginForSearch },
            block = block,
        )
    }

    suspend fun search(
        query: String?,
        params: String?,
        continuation: String?,
        guest: Boolean = false,
    ) = searchRequest(guest) { source, login ->
        source.search(
            client = YouTubeClient.WEB_REMIX,
            query = query,
            params = params,
            continuation = continuation,
            setLogin = searchSetLogin(login),
        )
    }

    suspend fun getQueue(
        videoIds: List<String>?,
        playlistId: String?,
        guest: Boolean = false,
    ) = innertube.readCatalogueSession(login = { !guest && it.useLoginForBrowse }) { source, _ ->
        source.getQueue(
            client = YouTubeClient.WEB_REMIX,
            videoIds = videoIds,
            playlistId = playlistId,
        )
    }

    suspend fun getSearchSuggestions(input: String) = searchRequest(guest = input.isNotBlank()) { source, login ->
        source.getSearchSuggestions(YouTubeClient.WEB_REMIX, input, setLogin = login)
    }

    suspend fun registerPlayback(
        url: String,
        playlistId: String?,
    ): HttpResponse {
        val freshCpn = playbackNonce()

        return innertube.innerTubeX.registerPlayback(
            client = YouTubeClient.WEB_REMIX,
            url = url,
            cpn = freshCpn,
            playlistId = playlistId,
        )
    }

    suspend fun feedback(tokens: List<String>) = innertube.innerTubeX.feedback(
        client = YouTubeClient.WEB_REMIX,
        tokens = tokens,
    )

    suspend fun accountsList() = innertube.innerTubeX.accountsList(
        client = YouTubeClient.WEB,
    )

    suspend fun player(
        client: YouTubeClient,
        videoId: String,
        playlistId: String?,
        signatureTimestamp: Int?,
        poToken: String?,
    ) = innertube.innerTubeX.player(client, videoId, playlistId, signatureTimestamp, poToken)
}

/** Returns null to preserve the upstream login default, or false for an explicit guest search. */
internal fun searchSetLogin(useLoginForSearch: Boolean): Boolean? =
    if (useLoginForSearch) null else false

private fun playbackNonce() = (1..16).map {
    "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_".random()
}.joinToString("")

/** Registers a play only. Local elapsed time does not describe watchtime intervals. */
suspend fun Innertube.publishPlayback(
    videoId: String,
    original: String,
    remix: Boolean,
    generation: Long,
    allowed: () -> Boolean,
) {
    if (generation != browseSessionGeneration.value || !allowed()) return
    val transport = innerTubeX
    val scope = HomeBrowseScope(transport, transport.sessionSnapshot(), true, generation)
    if (!scope.current() || !transport.hasSapCookieAuth(scope.session)) return
    scope.read(allowed) { source ->
        val client = YouTubeClient.WEB_REMIX
        val url = if (remix) original else source.player(client, videoId)
            .requireSuccess("player").innertubeBody<PlayerResponse>()
            .playbackTracking?.videostatsPlaybackUrl?.baseUrl ?: return@read
        if (!scope.current() || !allowed()) return@read
        source.registerPlayback(client, url, playbackNonce(), null).requireSuccess("registerPlayback")
    }
}
