package app.n_zik.innertube.requests.playback

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.models.responses.GetQueueResponse
import app.n_zik.innertube.utils.runCatchingNonCancellable

suspend fun Innertube.queue(videoIds: List<String>, playlistId: String? = null, guest: Boolean = false) = runCatchingNonCancellable {
    val response = directRequests.getQueue(videoIds, playlistId, guest).innertubeBody<GetQueueResponse>()

    response
        .queueDatas
        ?.mapNotNull { queueData ->
            queueData
                .content
                ?.playlistPanelVideoRenderer
                ?.let(Innertube.SongItem::parse)
        }
}

suspend fun Innertube.song(videoId: String, guest: Boolean = false): Result<Innertube.SongItem?>? =
    queue(videoIds = listOf(videoId), guest = guest)?.map { it?.firstOrNull() }
