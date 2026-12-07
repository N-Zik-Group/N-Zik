package app.n_zik.innertube

import io.ktor.client.call.body

import app.n_zik.innertube.models.BrowseResponse

internal suspend fun Innertube.fetchLibrary(browseId: String, tabIndex: Int, requireLibraryRenderer: Boolean) = runCatching {
    val response = browse(
        browseId = browseId,
        setLogin = true
    ).body<BrowseResponse>()

    parseLibraryFirstPage(response, tabIndex, requireLibraryRenderer)
}

internal suspend fun Innertube.fetchLibraryContinuation(continuation: String, requireLibraryRenderer: Boolean) = runCatching {
    val response = browse(
        continuation = continuation,
        setLogin = true
    ).body<BrowseResponse>()

    parseLibraryContinuationPage(response, requireLibraryRenderer)
}
