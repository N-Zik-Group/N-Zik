package app.n_zik.innertube.requests

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.innerTubeX
import com.metrolist.innertubex.pages.SyncedLyrics
import com.metrolist.innertubex.pages.syncedLyricsForVideo
import app.n_zik.innertube.innertubeBody
import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.NextResponse
import app.n_zik.innertube.utils.runCatchingNonCancellable

suspend fun Innertube.timedLyrics(videoId: String): SyncedLyrics? {
    val generation = browseSessionGeneration.value
    ensureVisitorData()
    return innerTubeX.syncedLyricsForVideo(videoId)?.takeIf { generation == browseSessionGeneration.value }
}

suspend fun Innertube.lyrics(videoId: String): Result<String?>? = runCatchingNonCancellable {
    val nextResponse = next(videoId = videoId).innertubeBody<NextResponse>()

    val browseId = nextResponse
        .contents
        ?.singleColumnMusicWatchNextResultsRenderer
        ?.tabbedRenderer
        ?.watchNextTabbedResultsRenderer
        ?.tabs
        ?.getOrNull(1)
        ?.tabRenderer
        ?.endpoint
        ?.browseEndpoint
        ?.browseId
        ?: return@runCatchingNonCancellable null

    val response = browse(browseId = browseId).innertubeBody<BrowseResponse>()

    response.contents
        ?.sectionListRenderer
        ?.contents
        ?.firstOrNull()
        ?.musicDescriptionShelfRenderer
        ?.description
        ?.text
}
