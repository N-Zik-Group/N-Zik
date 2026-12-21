package app.n_zik.innertube.browse

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.models.responses.BrowseResponse

internal suspend fun Innertube.fetchLibrary(browseId: String, tabIndex: Int, requireLibraryRenderer: Boolean) = runCatching {
    val response = browse(
        browseId = browseId,
        setLogin = true
    ).innertubeBody<BrowseResponse>()

    parseLibraryFirstPage(response, tabIndex, requireLibraryRenderer)
}

internal suspend fun Innertube.fetchLibraryContinuation(continuation: String, requireLibraryRenderer: Boolean) = runCatching {
    val response = browse(
        continuation = continuation,
        setLogin = true
    ).innertubeBody<BrowseResponse>()

    parseLibraryContinuationPage(response, requireLibraryRenderer)
}
