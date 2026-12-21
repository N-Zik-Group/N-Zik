package app.n_zik.innertube.requests.playback

import com.metrolist.innertubex.pages.SyncedLyrics
import com.metrolist.innertubex.pages.syncedLyricsForVideo

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.browse.readCatalogueSession
import app.n_zik.innertube.commands.requireSuccess
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.responses.NextResponse
import app.n_zik.innertube.utils.runCatchingNonCancellable
import app.n_zik.innertube.requests.catalogue.CatalogueCursor

/** Returns timed lyrics for the active account. */
suspend fun Innertube.timedLyrics(videoId: String): SyncedLyrics? {
    val generation = browseSessionGeneration.value
    ensureVisitorData()
    return readCatalogueSession(permitted = { generation == browseSessionGeneration.value }) { source, _ ->
        source.syncedLyricsForVideo(videoId)
    }
}

internal fun findLyricsTabBrowseId(
    tabs: List<NextResponse.Contents.SingleColumnMusicWatchNextResultsRenderer
        .TabbedRenderer.WatchNextTabbedResultsRenderer.Tab>,
): String? {
    val renderers = tabs.mapNotNull { it.tabRenderer }
    val endpoints = renderers.mapNotNull { it.endpoint?.browseEndpoint }
    return endpoints.firstOrNull { it.browseId?.startsWith("MPLYt") == true }?.browseId
        ?: endpoints.firstOrNull { it.type == "MUSIC_PAGE_TYPE_TRACK_LYRICS" }?.browseId
        ?: renderers.firstOrNull { it.title == "Lyrics" }?.endpoint?.browseEndpoint?.browseId
}

/** Resolves plain lyrics without assuming a fixed tab position. */
suspend fun Innertube.lyrics(videoId: String): Result<String?>? = runCatchingNonCancellable {
    ensureVisitorData()
    val cursor = CatalogueCursor(search = false)
    val nextResponse = next(videoId = videoId).requireSuccess("Next").innertubeBody<NextResponse>()
    cursor.checkCurrent()
    val tabs = nextResponse.contents?.singleColumnMusicWatchNextResultsRenderer
        ?.tabbedRenderer?.watchNextTabbedResultsRenderer?.tabs.orEmpty()
    val browseId = findLyricsTabBrowseId(tabs) ?: return@runCatchingNonCancellable null
    val response = browse(browseId = browseId).requireSuccess("Lyrics").innertubeBody<BrowseResponse>()
    cursor.checkCurrent()
    response.contents?.sectionListRenderer?.contents
        ?.firstNotNullOfOrNull { it.musicDescriptionShelfRenderer?.description?.text }
}
