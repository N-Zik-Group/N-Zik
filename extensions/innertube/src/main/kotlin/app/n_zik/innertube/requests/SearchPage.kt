package app.n_zik.innertube.requests

import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.innertubeBody
import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.Continuation
import app.n_zik.innertube.models.MusicShelfRenderer
import app.n_zik.innertube.models.SearchResponse
import app.n_zik.innertube.models.SectionListRenderer
import app.n_zik.innertube.utils.runCatchingNonCancellable

/** Automatic lookups never return a continuation that could later be sent with login. */
suspend fun <T : Innertube.Item> Innertube.guestSearchItems(
    query: String,
    params: String,
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?,
) = runCatchingNonCancellable {
    val cursor = CatalogueCursor(search = true)
    val response = directRequests.search(query, params, null, guest = true)
    check(response.status.isSuccess()) { "Guest search request failed" }
    val slice = response.innertubeBody<SearchResponse>().toSearchPage(fromMusicShelfRendererContent, params)
    cursor.checkCurrent()
    slice?.items.orEmpty()
}

/** Requests the matching shelves of the current search tab. */
suspend fun <T : Innertube.Item> Innertube.searchPage(
    query: String,
    params: String? = null,
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?,
) = runCatchingNonCancellable {
    val cursor = CatalogueCursor(search = true)
    val response = search(query = query, params = params)
    check(response.status.isSuccess()) { "Search request failed" }
    val slice = response.innertubeBody<SearchResponse>().toSearchPage(fromMusicShelfRendererContent, params)
    cursor.checkCurrent()
    slice?.let { cursor.page(it) }
}

/** Requests the next page of an existing search, preserving failures for retry. */
suspend fun <T : Innertube.Item> Innertube.searchPageContinuation(
    continuation: String,
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?,
) = runCatchingNonCancellable {
    val cursor = CatalogueCursor(search = true)
    val pending = cursor.decode(continuation)
    val response = search(continuation = pending.tokens.first())
    check(response.status.isSuccess()) { "Search continuation request failed" }
    val slice = response.innertubeBody<SearchContinuationResponse>().toSearchPage(fromMusicShelfRendererContent, pending.flow)
    cursor.page(slice, pending)
}

internal fun <T : Innertube.Item> SearchResponse.toSearchPage(
    mapper: (MusicShelfRenderer.Content) -> T?,
    params: String? = null,
): CatalogueSlice<T>? {
    val section = contents?.tabbedSearchResultsRenderer?.tabs?.firstNotNullOfOrNull {
        it.tabRenderer?.content?.sectionListRenderer
    } ?: contents?.sectionListRenderer ?: return null
    val shelves = section.contents.orEmpty().searchShelves()
    if (shelves.isEmpty() && section.continuations.isNullOrEmpty()) return null
    return searchShelves(shelves, section.continuations, mapper, params)
}

private fun List<SectionListRenderer.Content>.searchShelves() = flatMap { section ->
    listOfNotNull(section.musicShelfRenderer) +
        section.itemSectionRenderer?.contents.orEmpty().mapNotNull { it.musicShelfRenderer }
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
    data class Items(
        val continuationItems: List<MusicShelfRenderer.Content>? = null,
        val targetId: String? = null,
    )

    fun <T : Innertube.Item> toSearchPage(
        mapper: (MusicShelfRenderer.Content) -> T?,
        params: String? = null,
    ): CatalogueSlice<T> {
        val section = continuationContents?.sectionListContinuation
        val shelves = listOfNotNull(continuationContents?.musicShelfContinuation) +
            section?.contents.orEmpty().searchShelves()
        if (continuationContents != null && (section != null || shelves.isNotEmpty())) {
            check(shelves.isNotEmpty() || section?.contents?.isEmpty() == true || !section?.continuations.isNullOrEmpty()) {
                "Unrecognized search section continuation"
            }
            return searchShelves(shelves, section?.continuations, mapper, params)
        }
        val chunks = (onResponseReceivedActions.orEmpty() + onResponseReceivedCommands.orEmpty())
            .mapNotNull { it.appendContinuationItemsAction ?: it.reloadContinuationItemsCommand }
        check(chunks.isNotEmpty() && chunks.mapNotNull { it.targetId }.distinct().size <= 1) {
            "Unrecognized or mixed search continuation"
        }
        return searchShelves(
            chunks.map { MusicShelfRenderer(null, checkNotNull(it.continuationItems), null, null) },
            null,
            mapper,
            params,
        )
    }
}

private fun <T : Innertube.Item> searchShelves(
    shelves: List<MusicShelfRenderer>,
    sectionContinuations: List<Continuation>?,
    mapper: (MusicShelfRenderer.Content) -> T?,
    params: String?,
): CatalogueSlice<T> {
    val items = mutableListOf<T>()
    val tokens = linkedSetOf<String>()
    val filter = params?.replace("%3D", "=", ignoreCase = true)
    for (shelf in shelves) {
        val category = shelf.bottomEndpoint?.searchEndpoint?.params?.replace("%3D", "=", ignoreCase = true)
        if (filter != null && !category.isNullOrBlank() && category != filter) continue
        check(shelf.contents != null || !shelf.continuations.isNullOrEmpty()) { "Missing search shelf contents" }
        val rows = shelf.contents.orEmpty()
        check(rows.all {
            it.musicResponsiveListItemRenderer != null || it.musicMultiRowListItemRenderer != null ||
                it.continuationItemRenderer != null
        }) { "Unrecognized search continuation items" }
        items += rows.mapNotNull(mapper)
        val inline = rows.mapNotNull { it.continuationItemRenderer }
        val usable = inline.mapNotNull {
            it.continuationEndpoint?.continuationCommand?.token?.takeIf(String::isNotBlank)
        } + shelf.continuations.usableTokens()
        check(usable.isNotEmpty() || inline.isEmpty() && shelf.continuations.isNullOrEmpty()) {
            "Missing search continuation token"
        }
        tokens += usable
    }
    val sectionTokens = sectionContinuations.usableTokens()
    check(sectionTokens.isNotEmpty() || sectionContinuations.isNullOrEmpty()) { "Missing search section token" }
    tokens += sectionTokens
    return CatalogueSlice(items, tokens.toList(), params)
}

private fun List<Continuation>?.usableTokens() =
    orEmpty().mapNotNull { it.nextContinuationData?.continuation?.takeIf(String::isNotBlank) }
