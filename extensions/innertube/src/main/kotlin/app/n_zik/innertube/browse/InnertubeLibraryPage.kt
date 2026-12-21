package app.n_zik.innertube.browse

import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.common.Continuation
import app.n_zik.innertube.models.renderers.GridRenderer
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.requests.library.LibraryContinuationPage
import app.n_zik.innertube.requests.library.LibraryPage

internal fun parseLibraryFirstPage(
    response: BrowseResponse,
    tabIndex: Int,
    requireLibraryRenderer: Boolean,
): LibraryPage? {
    val tabs = response.contents?.singleColumnBrowseResultsRenderer?.tabs

    val contents = if (tabs != null && tabIndex in tabs.indices) {
        tabs[tabIndex].tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
    } else {
        null
    }

    return when {
        contents?.gridRenderer != null -> {
            contents.gridRenderer.items
                ?.mapNotNull(GridRenderer.Item::musicTwoRowItemRenderer)
                ?.mapNotNull { LibraryPage.fromMusicTwoRowItemRenderer(it) }?.let {
                    LibraryPage(
                        items = it,
                        continuation = libraryContinuationToken(contents.gridRenderer.continuations, strict = requireLibraryRenderer)
                    )
                }
        }

        else -> {
            val shelf = contents?.musicShelfRenderer
            if (requireLibraryRenderer && shelf?.contents == null) return null
            val shelfItems = shelf?.contents
                ?.mapNotNull(MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
                ?.mapNotNull { LibraryPage.fromMusicResponsiveListItemRenderer(it) }
                ?: emptyList()
            LibraryPage(
                items = shelfItems,
                continuation = libraryContinuationToken(shelf?.continuations, shelf?.contents, requireLibraryRenderer)
            )
        }
    }
}

internal fun parseLibraryContinuationPage(
    response: BrowseResponse,
    requireLibraryRenderer: Boolean,
): LibraryContinuationPage? {
    val contents = response.continuationContents

    return when {
        contents?.gridContinuation != null -> {
            contents.gridContinuation.items
                ?.mapNotNull(GridRenderer.Item::musicTwoRowItemRenderer)
                ?.mapNotNull { LibraryPage.fromMusicTwoRowItemRenderer(it) }?.let {
                    LibraryContinuationPage(
                        items = it,
                        continuation = libraryContinuationToken(contents.gridContinuation.continuations, strict = requireLibraryRenderer)
                    )
                }
        }

        else -> {
            val shelf = requireNotNull(contents?.musicShelfContinuation) { "Missing library continuation renderer" }
            LibraryContinuationPage(
                items = requireNotNull(shelf.contents) { "Missing library continuation items" }
                    .mapNotNull(MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
                    .mapNotNull { LibraryPage.fromMusicResponsiveListItemRenderer(it) },
                continuation = libraryContinuationToken(shelf.continuations, shelf.contents, requireLibraryRenderer)
            )
        }
    }
}

private fun libraryContinuationToken(
    continuations: List<Continuation>?,
    contents: List<MusicShelfRenderer.Content>? = null,
    strict: Boolean,
): String? {
    if (!strict) return continuations?.firstOrNull()?.nextContinuationData?.continuation
    val tokens = continuations.orEmpty().map { it.nextContinuationData?.continuation } +
        contents.orEmpty().mapNotNull { it.continuationItemRenderer }.map {
            it.continuationEndpoint?.continuationCommand?.token
        }
    require(tokens.none { it.isNullOrBlank() }) { "Missing library continuation token" }
    return tokens.distinct().let {
        require(it.size <= 1) { "Conflicting library continuation tokens" }
        it.singleOrNull()
    }
}
