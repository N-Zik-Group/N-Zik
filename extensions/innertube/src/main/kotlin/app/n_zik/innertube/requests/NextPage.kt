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
    val cursor = CatalogueCursor(search = false)
    val response = next(
        videoId = videoId,
        playlistId = playlistId,
        playlistSetVideoId = playlistSetVideoId,
        index = index,
        params = params,
    )
    check(response.status.isSuccess()) { "Up Next request failed" }
    val panel = response.innertubeBody<NextResponse>().initialPlaylistPanel(playlistId)
    val slice = panel?.toSongsPage()
    cursor.checkCurrent()

    if (playlistId == null && slice?.tokens.isNullOrEmpty()) {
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
        itemsPage = slice?.let { cursor.page(it.copy(flow = it.flow ?: playlistId?.removePrefix("VL"))) },
    )
}

/** Requests the next Up Next panel without starting a new recommendation feed. */
suspend fun Innertube.nextPageContinuation(
    continuation: String,
): Result<Innertube.ItemsPage<Innertube.SongItem>>? = runCatchingNonCancellable {
    val cursor = CatalogueCursor(search = false)
    val pending = cursor.decode(continuation)
    val response = next(videoId = null, continuation = pending.tokens.first())
    check(response.status.isSuccess()) { "Up Next continuation request failed" }
    cursor.page(response.innertubeBody<NextResponse>().continuationSongsPage(), pending)
}

internal fun NextResponse.continuationSongsPage(): CatalogueSlice<Innertube.SongItem> {
    val panels = listOfNotNull(continuationContents?.playlistPanelContinuation, playlistPanelContinuation).distinct()
    check(panels.size <= 1) { "Ambiguous Up Next continuation" }
    val panel = panels.singleOrNull() ?: initialPlaylistPanel() ?: error("Unrecognized Up Next continuation")
    return panel.toSongsPage()
}

private fun NextResponse.initialPlaylistPanel(playlistId: String? = null): PlaylistPanel? {
    val panels = contents?.singleColumnMusicWatchNextResultsRenderer?.tabbedRenderer?.watchNextTabbedResultsRenderer
        ?.tabs.orEmpty().mapNotNull {
            it.tabRenderer?.content?.musicQueueRenderer?.content?.playlistPanelRenderer
        }.distinct()
    val expected = playlistId?.removePrefix("VL")
    if (panels.size <= 1) {
        val panel = panels.singleOrNull()
        val actual = panel?.playlistId?.takeIf(String::isNotBlank)?.removePrefix("VL")
        check(actual == null || expected == null || expected == actual) { "Unexpected Up Next playlist" }
        return panel
    }
    return panels.singleOrNull { expected != null && it.playlistId?.removePrefix("VL") == expected }
        ?: error("Ambiguous Up Next panels")
}

private fun PlaylistPanel.continuationTokens(): List<String> {
    val inline = contents.orEmpty().mapNotNull { it.continuationItemRenderer }
    // A legacy radio token can be an alternative to the inline token for the same panel.
    val tokens = inline.mapNotNull {
        it.continuationEndpoint?.continuationCommand?.token?.takeIf(String::isNotBlank)
    }.ifEmpty {
        continuations.orEmpty().mapNotNull { it.nextContinuationData?.continuation?.takeIf(String::isNotBlank) }
    }
    check(tokens.isNotEmpty() || inline.isEmpty() && continuations.isNullOrEmpty()) {
        "Missing Up Next continuation token"
    }
    return tokens.distinct()
}

private fun PlaylistPanel.toSongsPage(): CatalogueSlice<Innertube.SongItem> {
    val tokens = continuationTokens()
    check(contents != null || tokens.isNotEmpty()) { "Unrecognized Up Next continuation panel" }
    val rows = contents.orEmpty()
    check(rows.all {
        it.playlistPanelVideoRenderer != null || it.continuationItemRenderer != null || it.automixPreviewVideoRenderer != null
    }) { "Unrecognized Up Next continuation items" }
    return CatalogueSlice(
        items = rows.mapNotNull { row ->
            row.playlistPanelVideoRenderer?.takeIf {
                !it.navigationEndpoint?.watchEndpoint?.videoId.isNullOrBlank()
            }?.let(Innertube.SongItem::parse)
        },
        tokens = tokens,
        flow = playlistId?.takeIf(String::isNotBlank)?.removePrefix("VL"),
    )
}
