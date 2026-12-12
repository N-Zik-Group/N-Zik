package app.n_zik.innertube.requests

import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.innertubeBody
import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.Continuation
import app.n_zik.innertube.models.MusicShelfRenderer
import app.n_zik.innertube.models.SearchResponse
import app.n_zik.innertube.utils.runCatchingNonCancellable

/** Requests the selected search results shelf and its first continuation. */
suspend fun <T : Innertube.Item> Innertube.searchPage(
    query: String,
    params: String? = null,
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?,
) = runCatchingNonCancellable {
    val response = search(query = query, params = params)
    check(response.status.isSuccess()) { "Search request failed" }
    response.innertubeBody<SearchResponse>().toSearchPage(fromMusicShelfRendererContent)
}

/** Requests the next page of an existing search, preserving failures for retry. */
suspend fun <T : Innertube.Item> Innertube.searchPageContinuation(
    continuation: String,
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?,
) = runCatchingNonCancellable {
    val response = search(continuation = continuation)
    check(response.status.isSuccess()) { "Search continuation request failed" }
    response.innertubeBody<SearchContinuationResponse>().toSearchPage(fromMusicShelfRendererContent)
}

internal fun <T : Innertube.Item> SearchResponse.toSearchPage(
    mapper: (MusicShelfRenderer.Content) -> T?,
): Innertube.ItemsPage<T>? {
    val section = contents?.tabbedSearchResultsRenderer?.tabs?.firstOrNull()
        ?.tabRenderer?.content?.sectionListRenderer ?: return null
    val shelf = section.contents.orEmpty().asReversed().firstNotNullOfOrNull { it.musicShelfRenderer }
    if (shelf == null && section.continuations.isNullOrEmpty()) return null
    return searchItemsPage(shelf?.contents.orEmpty(), shelf?.continuations, section.continuations, mapper)
}

@Serializable
internal data class SearchContinuationResponse(
    val continuationContents: ContinuationContents? = null,
    val onResponseReceivedActions: List<Command>? = null,
    val onResponseReceivedCommands: List<Command>? = null,
) {
    @Serializable
    data class ContinuationContents(
        val musicShelfContinuation: MusicShelfRenderer? = null,
        val sectionListContinuation: BrowseResponse.ContinuationContents.SectionListContinuation? = null,
    )

    @Serializable
    data class Command(
        val appendContinuationItemsAction: Items? = null,
        val reloadContinuationItemsCommand: Items? = null,
    )

    @Serializable
    data class Items(val continuationItems: List<MusicShelfRenderer.Content>? = null)

    fun <T : Innertube.Item> toSearchPage(
        mapper: (MusicShelfRenderer.Content) -> T?,
    ): Innertube.ItemsPage<T> {
        continuationContents?.musicShelfContinuation?.let { shelf ->
            check(shelf.contents != null || !shelf.continuations.isNullOrEmpty()) {
                "Unrecognized search shelf continuation"
            }
            return searchItemsPage(shelf.contents.orEmpty(), shelf.continuations, null, mapper)
        }
        continuationContents?.sectionListContinuation?.let { section ->
            val shelves = section.contents.orEmpty().mapNotNull { it.musicShelfRenderer }
            check(shelves.isNotEmpty() || section.contents?.isEmpty() == true || !section.continuations.isNullOrEmpty()) {
                "Unrecognized search section continuation"
            }
            return searchItemsPage(
                shelves.flatMap { it.contents.orEmpty() },
                shelves.lastOrNull()?.continuations,
                section.continuations,
                mapper,
            )
        }
        val chunks = (onResponseReceivedActions.orEmpty() + onResponseReceivedCommands.orEmpty())
            .mapNotNull { (it.appendContinuationItemsAction ?: it.reloadContinuationItemsCommand)?.continuationItems }
        check(chunks.isNotEmpty()) { "Unrecognized search continuation" }
        return searchItemsPage(chunks.flatten(), null, null, mapper)
    }
}

private fun <T : Innertube.Item> searchItemsPage(
    contents: List<MusicShelfRenderer.Content>,
    shelfContinuations: List<Continuation>?,
    sectionContinuations: List<Continuation>?,
    mapper: (MusicShelfRenderer.Content) -> T?,
): Innertube.ItemsPage<T> {
    val inlineToken = contents.asReversed().firstNotNullOfOrNull {
        it.continuationItemRenderer?.continuationEndpoint?.continuationCommand?.token?.takeIf(String::isNotBlank)
    }
    val token = inlineToken ?: (shelfContinuations.orEmpty() + sectionContinuations.orEmpty())
        .firstNotNullOfOrNull { it.nextContinuationData?.continuation?.takeIf(String::isNotBlank) }
    val expectsContinuation = !shelfContinuations.isNullOrEmpty() || !sectionContinuations.isNullOrEmpty() ||
        contents.any { it.continuationItemRenderer != null }
    check(token != null || !expectsContinuation) { "Missing search continuation token" }
    check(contents.isEmpty() || contents.any {
        it.musicResponsiveListItemRenderer != null || it.musicMultiRowListItemRenderer != null ||
            it.continuationItemRenderer != null
    }) { "Unrecognized search continuation items" }
    return Innertube.ItemsPage(contents.mapNotNull(mapper), token)
}
