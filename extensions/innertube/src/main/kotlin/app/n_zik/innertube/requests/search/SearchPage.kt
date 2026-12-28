package app.n_zik.innertube.requests.search

import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.common.Continuation
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.models.renderers.SectionListRenderer
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.responses.SearchResponse
import app.n_zik.innertube.requests.catalogue.CatalogueCursor
import app.n_zik.innertube.requests.catalogue.CatalogueSlice
import app.n_zik.innertube.transport.innertubeBody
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
    slice.items
}

/** Requests the matching shelves of the current search tab. */
suspend fun <T : Innertube.Item> Innertube.searchPage(
    query: String,
    params: String? = null,
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?,
): Result<Innertube.ItemsPage<T>?>? = runCatchingNonCancellable {
    val cursor = CatalogueCursor(search = true)
    val response = search(query = query, params = params)
    check(response.status.isSuccess()) { "Search request failed" }
    val slice = response.innertubeBody<SearchResponse>().toSearchPage(fromMusicShelfRendererContent, params)
    cursor.checkCurrent()
    cursor.page(slice)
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
    val slice = response.innertubeBody<SearchContinuationResponse>().toSearchPage(
        fromMusicShelfRendererContent, pending.flow, pending.targets[pending.tokens.first()],
    )
    cursor.page(slice, pending)
}

internal fun <T : Innertube.Item> SearchResponse.toSearchPage(
    mapper: (MusicShelfRenderer.Content) -> T?,
    params: String? = null,
): CatalogueSlice<T> {
    val section = contents?.tabbedSearchResultsRenderer?.tabs?.firstNotNullOfOrNull {
        it.tabRenderer?.content?.sectionListRenderer
    } ?: contents?.sectionListRenderer ?: error("Missing search results section")
    val shelves = section.contents.orEmpty().searchShelves()
    check(shelves.isNotEmpty() || section.contents.isEmptyResult()) {
        "Unrecognized search results section"
    }
    return searchShelves(shelves, section.continuations, mapper, params, section.targetId)
}

private fun List<SectionListRenderer.Content>?.isEmptyResult(): Boolean =
    this != null && all { row ->
        row.messageRenderer != null || row.itemSectionRenderer?.contents?.all { it.messageRenderer != null } == true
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
        target: String? = null,
    ): CatalogueSlice<T> {
        val section = continuationContents?.sectionListContinuation
        val shelves = listOfNotNull(continuationContents?.musicShelfContinuation) +
            section?.contents.orEmpty().searchShelves()
        if (continuationContents != null && (section != null || shelves.isNotEmpty())) {
            check(shelves.isNotEmpty() || section?.contents.isEmptyResult()) {
                "Unrecognized search section continuation"
            }
            return searchShelves(shelves, section?.continuations, mapper, params, section?.targetId, target)
        }
        val chunks = (onResponseReceivedActions.orEmpty() + onResponseReceivedCommands.orEmpty())
            .mapNotNull { it.appendContinuationItemsAction ?: it.reloadContinuationItemsCommand }
        val matching = chunks.filter { target == null || it.targetId.isNullOrBlank() || it.targetId == target }
        check(matching.isNotEmpty() && matching.mapNotNull { it.targetId }.distinct().size <= 1) {
            "Unrecognized or mixed search continuation"
        }
        return searchShelves(
            matching.map { MusicShelfRenderer(null, checkNotNull(it.continuationItems), null, null, it.targetId) },
            null,
            mapper,
            params,
            sectionTarget = null,
            target = target,
        )
    }
}

private fun <T : Innertube.Item> searchShelves(
    shelves: List<MusicShelfRenderer>,
    sectionContinuations: List<Continuation>?,
    mapper: (MusicShelfRenderer.Content) -> T?,
    params: String?,
    sectionTarget: String?,
    target: String? = null,
): CatalogueSlice<T> {
    val items = mutableListOf<T>()
    val tokens = linkedMapOf<String, String?>()
    val outer = sectionTarget?.takeIf(String::isNotBlank)
    val accepted = mutableSetOf<String?>()
    var skipped = false
    val filter = params?.replace("%3D", "=", ignoreCase = true)
    for (shelf in shelves) {
        val id = shelf.targetId?.takeIf(String::isNotBlank)
        val effectiveTarget = id ?: outer
        if (!shelf.matchesSearch(filter, effectiveTarget, target)) {
            skipped = true
            continue
        }
        accepted += id
        val rows = shelf.searchRows()
        items += rows.mapNotNull(mapper)
        for (token in shelf.searchTokens(rows)) tokens[token] = effectiveTarget ?: target
    }
    check(target == null || shelves.isEmpty() || accepted.isNotEmpty()) { "Unrelated search continuation" }
    val fallback = accepted.singleOrNull()?.takeIf { shelves.size == 1 && tokens.isEmpty() && outer == null }
    if (accepted.acceptsSection(outer, target, skipped, fallback)) {
        val sectionTokens = sectionContinuations.usableTokens()
        check(sectionTokens.isNotEmpty() || sectionContinuations.isNullOrEmpty()) { "Missing search section token" }
        for (token in sectionTokens) tokens.putIfAbsent(token, outer ?: target ?: fallback)
    }
    val targets = tokens.mapNotNull { (token, id) -> id?.let { token to it } }.toMap()
    return CatalogueSlice(items, tokens.keys.toList(), params, targets)
}

private fun MusicShelfRenderer.matchesSearch(filter: String?, effectiveTarget: String?, target: String?): Boolean {
    val category = bottomEndpoint?.searchEndpoint?.params?.replace("%3D", "=", ignoreCase = true)
    return (filter == null || category.isNullOrBlank() || category == filter) &&
        (target == null || effectiveTarget == null || effectiveTarget == target)
}

private fun MusicShelfRenderer.searchRows(): List<MusicShelfRenderer.Content> {
    check(contents != null || !continuations.isNullOrEmpty()) { "Missing search shelf contents" }
    val rows = contents.orEmpty()
    check(rows.all {
        it.musicResponsiveListItemRenderer != null || it.musicMultiRowListItemRenderer != null ||
            it.continuationItemRenderer != null
    }) { "Unrecognized search continuation items" }
    return rows
}

private fun MusicShelfRenderer.searchTokens(rows: List<MusicShelfRenderer.Content>): List<String> {
    val inline = rows.mapNotNull { it.continuationItemRenderer }
    val usable = inline.mapNotNull {
        it.continuationEndpoint?.continuationCommand?.token?.takeIf(String::isNotBlank)
    } + continuations.usableTokens()
    check(usable.isNotEmpty() || inline.isEmpty() && continuations.isNullOrEmpty()) {
        "Missing search continuation token"
    }
    return usable
}

private fun Set<String?>.acceptsSection(
    outer: String?,
    target: String?,
    skipped: Boolean,
    fallback: String?,
): Boolean = when {
    target != null && outer != null && target != outer -> false
    skipped -> outer != null && outer in this
    outer == null -> fallback != null || all { it == null }
    else -> outer in this || all { it == null }
}

private fun List<Continuation>?.usableTokens() =
    orEmpty().mapNotNull { it.nextContinuationData?.continuation?.takeIf(String::isNotBlank) }
