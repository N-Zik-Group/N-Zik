package app.n_zik.innertube.requests.playback

import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.responses.NextResponse
import app.n_zik.innertube.models.responses.PlaylistPanelVideoRenderer
import app.n_zik.innertube.utils.runCatchingNonCancellable
import app.n_zik.innertube.requests.catalogue.CatalogueCursor
import app.n_zik.innertube.requests.catalogue.CatalogueSlice
import app.n_zik.innertube.requests.catalogue.itemsPage
import app.n_zik.innertube.requests.clips.items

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
    val queue = response.innertubeBody<NextResponse>().initialQueue(playlistId)
    val panel = queue?.content?.playlistPanelRenderer
    val slice = panel?.toSongsPage()
    cursor.checkCurrent()

    if (playlistId == null && slice?.tokens.isNullOrEmpty() && slice?.items.orEmpty().all { it.key == videoId }) {
        val endpoint = panel?.contents.orEmpty().lastOrNull()
            ?.automixPreviewVideoRenderer?.content?.automixPlaylistVideoRenderer
            ?.navigationEndpoint?.watchPlaylistEndpoint
        val mixPlaylistId = endpoint?.playlistId?.takeIf(String::isNotBlank)
        if (mixPlaylistId != null) {
            return nextPage(videoId = videoId, playlistId = mixPlaylistId, params = endpoint?.params)
                ?.map { it.copy(followedAutomix = true) }
        }
    }

    Innertube.NextPage(
        playlistId = playlistId ?: panel?.playlistId,
        playlistSetVideoId = playlistSetVideoId,
        params = params,
        radioFilters = queue?.radioFilters().orEmpty(),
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
    val panel = panels.singleOrNull() ?: initialQueue()?.content?.playlistPanelRenderer ?: error("Unrecognized Up Next continuation")
    return panel.toSongsPage()
}

internal fun NextResponse.initialQueue(playlistId: String? = null): NextResponse.MusicQueueRenderer? {
    val panels = contents?.singleColumnMusicWatchNextResultsRenderer?.tabbedRenderer?.watchNextTabbedResultsRenderer
        ?.tabs.orEmpty().mapNotNull {
            it.tabRenderer?.content?.musicQueueRenderer?.takeIf { queue -> queue.content?.playlistPanelRenderer != null }
        }.distinct()
    val expected = playlistId?.removePrefix("VL")
    if (panels.size <= 1) {
        val panel = panels.singleOrNull()
        val actual = panel?.content?.playlistPanelRenderer?.playlistId?.takeIf(String::isNotBlank)?.removePrefix("VL")
        check(actual == null || expected == null || expected == actual) { "Unexpected Up Next playlist" }
        return panel
    }
    return panels.singleOrNull { expected != null && it.content?.playlistPanelRenderer?.playlistId?.removePrefix("VL") == expected }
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
        it.video != null || it.continuationItemRenderer != null || it.automixPreviewVideoRenderer != null
    }) { "Unrecognized Up Next continuation items" }
    return CatalogueSlice(
        items = rows.mapNotNull { row ->
            row.video?.withVideoId()?.let(Innertube.SongItem::parse)
        },
        tokens = tokens,
        flow = playlistId?.takeIf(String::isNotBlank)?.removePrefix("VL"),
    )
}

private fun PlaylistPanelVideoRenderer.withVideoId(): PlaylistPanelVideoRenderer? {
    val endpoint = navigationEndpoint?.watchEndpoint
    if (!endpoint?.videoId.isNullOrBlank()) return this
    val id = videoId?.takeIf(String::isNotBlank) ?: return null
    val watch = endpoint?.copy(videoId = id) ?: NavigationEndpoint.Endpoint.Watch(videoId = id)
    return copy(navigationEndpoint = NavigationEndpoint(watch, null, null, null))
}

internal fun NextResponse.MusicQueueRenderer.radioFilters(): List<Innertube.RadioFilter> {
    fun JsonObject.child(key: String) = get(key) as? JsonObject
    fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }
        ?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

    val chips = subHeaderChipCloud?.child("chipCloudRenderer")?.get("chips") as? JsonArray ?: return emptyList()
    return chips.mapNotNull { chip ->
        val renderer = (chip as? JsonObject)?.child("chipCloudChipRenderer") ?: return@mapNotNull null
        val runs = renderer.child("text")?.get("runs") as? JsonArray ?: return@mapNotNull null
        val title = (runs.firstOrNull() as? JsonObject)?.text("text") ?: return@mapNotNull null
        val watch = renderer.child("navigationEndpoint")?.child("queueUpdateCommand")
            ?.child("fetchContentsCommand")?.child("watchEndpoint") ?: return@mapNotNull null
        val playlistId = watch.text("playlistId") ?: return@mapNotNull null
        val params = watch.text("params")
        Innertube.RadioFilter(
            id = renderer.text("uniqueId") ?: "$playlistId:${params.orEmpty()}",
            title = title,
            playlistId = playlistId,
            params = params,
            selected = (renderer["isSelected"] as? JsonPrimitive)?.booleanOrNull == true,
        )
    }.distinctBy { it.id }
}
