package app.n_zik.innertube

import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.statement.HttpResponse

internal class InnertubeDirectRequests(private val innertube: Innertube) {
    suspend fun search(
        query: String?,
        params: String?,
        continuation: String?,
    ) = innertube.innerTubeX.search(
        client = YouTubeClient.WEB_REMIX,
        query = query,
        params = params,
        continuation = continuation,
        setLogin = searchSetLogin(innertube.useLoginForSearch),
    )

    suspend fun getQueue(
        videoIds: List<String>?,
        playlistId: String?,
    ) = innertube.innerTubeX.getQueue(
        client = YouTubeClient.WEB_REMIX,
        videoIds = videoIds,
        playlistId = playlistId,
    )

    suspend fun getSearchSuggestions(input: String) = innertube.innerTubeX.getSearchSuggestions(
        client = YouTubeClient.WEB_REMIX,
        input = input,
        setLogin = innertube.useLoginForSearch,
    )

    suspend fun registerPlayback(
        url: String,
        playlistId: String?,
    ): HttpResponse {
        val freshCpn = (1..16).map {
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_".random()
        }.joinToString("")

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
