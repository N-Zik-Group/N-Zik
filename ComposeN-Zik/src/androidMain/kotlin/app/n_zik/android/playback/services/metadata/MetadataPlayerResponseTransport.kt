package app.n_zik.android.playback.services.metadata

import timber.log.Timber

import app.n_zik.android.playback.services.streaming.STREAM_RESOLVER_TAG
import app.n_zik.android.core.network.client.Store
import app.n_zik.android.core.security.potoken.PoTokenGenerator
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.models.responses.PlayerResponse

internal class MetadataPlayerResponseTransport {
    private val poTokenGenerator = PoTokenGenerator()

    suspend fun fetch(
        videoId: String,
        playlistId: String?,
    ): Result<PlayerResponse> {
        Timber.tag(STREAM_RESOLVER_TAG).d("Fetching metadata player response for videoId: $videoId")

        val signatureTimestamp: Int? = null

        val sessionId = Store.getIosVisitorData() ?: Innertube.DEFAULT_VISITOR_DATA
        val poToken = runCatching {
            poTokenGenerator.getWebClientPoToken(videoId, sessionId)
        }.getOrNull()

        return Innertube.player(
            videoId = videoId,
            playlistId = playlistId,
            signatureTimestamp = signatureTimestamp,
            poToken = poToken?.playerRequestPoToken,
        ).let { httpResponse ->
            runCatching {
                httpResponse.innertubeBody<PlayerResponse>()
            }.onSuccess {
                Timber.tag(STREAM_RESOLVER_TAG).d("Successfully fetched metadata player response")
            }.onFailure {
                Timber.tag(STREAM_RESOLVER_TAG).e(it, "Failed to fetch metadata player response")
            }
        }
    }

}
