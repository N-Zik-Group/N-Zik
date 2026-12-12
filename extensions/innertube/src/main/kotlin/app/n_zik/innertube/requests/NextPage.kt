package app.n_zik.innertube.requests

import io.ktor.http.isSuccess

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.innertubeBody
import app.n_zik.innertube.models.NextResponse
import app.n_zik.innertube.utils.runCatchingNonCancellable

private typealias PlaylistPanel = NextResponse.MusicQueueRenderer.Content.PlaylistPanelRenderer

/** Resolves the Up Next panel for the requested seed or playlist. */
suspend fun Innertube.nextPage(
    videoId: String?,
    playlistId: String? = null,
    playlistSetVideoId: String? = null,
    index: Int? = null,
    params: String? = null,
): Result<Innertube.NextPage>? = runCatchingNonCancellable {
    val response = next(
        videoId = videoId,
        playlistId = playlistId,
        playlistSetVideoId = playlistSetVideoId,
        index = index,
        params = params,
    )
    check(response.status.isSuccess()) { "Up Next request failed" }
    val panel = response.innertubeBody<NextResponse>().initialPlaylistPanel()

    if (playlistId == null && panel?.continuationToken() == null) {
        val endpoint = panel?.contents.orEmpty().lastOrNull()
            ?.automixPreviewVideoRenderer?.content?.automixPlaylistVideoRenderer
            ?.navigationEndpoint?.watchPlaylistEndpoint
        val mixPlaylistId = endpoint?.playlistId?.takeIf(String::isNotBlank)
        if (mixPlaylistId != null) {
            return nextPage(videoId = videoId, playlistId = mixPlaylistId, params = endpoint?.params)
        }
    }

    Innertube.NextPage(
        playlistId = playlistId ?: panel?.playlistId,
        playlistSetVideoId = playlistSetVideoId,
        params = params,
        itemsPage = panel?.toSongsPage(),
    )
}

/** Requests the next Up Next panel without starting a new recommendation feed. */
suspend fun Innertube.nextPageContinuation(
    continuation: String,
): Result<Innertube.ItemsPage<Innertube.SongItem>>? = runCatchingNonCancellable {
    val response = next(videoId = null, continuation = continuation)
    check(response.status.isSuccess()) { "Up Next continuation request failed" }
    response.innertubeBody<NextResponse>().continuationSongsPage()
}

internal fun NextResponse.continuationSongsPage(): Innertube.ItemsPage<Innertube.SongItem> {
    val panel = continuationContents?.playlistPanelContinuation ?: playlistPanelContinuation
        ?: initialPlaylistPanel() ?: error("Unrecognized Up Next continuation")
    check(panel.contents != null || !panel.continuations.isNullOrEmpty()) {
        "Unrecognized Up Next continuation panel"
    }
    return panel.toSongsPage()
}

private fun NextResponse.initialPlaylistPanel(): PlaylistPanel? =
    contents?.singleColumnMusicWatchNextResultsRenderer?.tabbedRenderer?.watchNextTabbedResultsRenderer
        ?.tabs?.firstNotNullOfOrNull { it.tabRenderer?.content?.musicQueueRenderer?.content?.playlistPanelRenderer }

private fun PlaylistPanel.continuationToken(): String? =
    contents.orEmpty().asReversed().firstNotNullOfOrNull {
        it.continuationItemRenderer?.continuationEndpoint?.continuationCommand?.token?.takeIf(String::isNotBlank)
    } ?: continuations?.firstNotNullOfOrNull { it.nextContinuationData?.continuation?.takeIf(String::isNotBlank) }

private fun PlaylistPanel.toSongsPage(): Innertube.ItemsPage<Innertube.SongItem> {
    val token = continuationToken()
    val rows = contents.orEmpty()
    val expectsContinuation = !continuations.isNullOrEmpty() || rows.any { it.continuationItemRenderer != null }
    check(token != null || !expectsContinuation) { "Missing Up Next continuation token" }
    check(rows.isEmpty() || rows.any {
        it.playlistPanelVideoRenderer != null || it.continuationItemRenderer != null || it.automixPreviewVideoRenderer != null
    }) { "Unrecognized Up Next continuation items" }
    return Innertube.ItemsPage(
        items = rows.mapNotNull { row ->
            row.playlistPanelVideoRenderer?.takeIf {
                !it.navigationEndpoint?.watchEndpoint?.videoId.isNullOrBlank()
            }?.let(Innertube.SongItem::parse)
        },
        continuation = token,
    )
}
