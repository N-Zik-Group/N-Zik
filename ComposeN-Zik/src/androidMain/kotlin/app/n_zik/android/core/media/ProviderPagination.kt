package app.n_zik.android.core.media

import timber.log.Timber

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.browse.PlaylistBrowseRequest
import app.n_zik.innertube.requests.library.LibraryContinuationPage
import app.n_zik.innertube.requests.library.LibraryPage
import app.n_zik.innertube.requests.playlist.playlistPageContinuation

@JvmName("ResultInnertubeItemsPageCompleted")
suspend fun Result<Innertube.ItemsPage<Innertube.SongItem>?>.completed(
    maxDepth: Int = Int.MAX_VALUE,
    browseRequest: PlaylistBrowseRequest? = null,
): Result<Innertube.ItemsPage<Innertube.SongItem>?> = runCatching {
    val page = getOrThrow()
    val songs = page?.items.orEmpty().toMutableList()
    var continuation = page?.continuation

    var depth = 0
    val continuations = mutableSetOf<String>()
    val seenSongs = songs.toHashSet()

    Timber.tag("Utils").d("mediaItem playlist completed() continuation? $continuation")

    while (continuation != null && depth++ < maxDepth) {
        val newSongs = Innertube
            .playlistPageContinuation(continuation = continuation, browseRequest = browseRequest)
            .getOrNull()
            ?.takeUnless { it.items.isNullOrEmpty() } ?: break

        // Duplicates within one page survive until the next page, as in the original merge.
        val additions = newSongs.items.orEmpty().filterNot(seenSongs::contains)
        songs.addAll(additions)
        seenSongs.addAll(additions)
        continuation = newSongs.continuation ?: break
        if (!continuations.add(continuation)) break
    }

    page?.copy(items = songs, continuation = null)
}.onFailure { e -> Timber.tag("Utils").e(e, "Failed to complete items page") }

@JvmName("ResultInnertubePlaylistOrAlbumPageCompleted")
suspend fun Result<Innertube.PlaylistOrAlbumPage>.completed(
    maxDepth: Int =  Int.MAX_VALUE
): Result<Innertube.PlaylistOrAlbumPage> = runCatching {
    val page = getOrThrow()
    val songsPage = runCatching {
        page.songsPage
    }.onFailure {
        Timber.tag("Utils").d("Innertube songsPage PlaylistOrAlbumPage>.completed ${it.stackTraceToString()}")
    }
    val itemsPage = songsPage.completed(maxDepth, browseRequest = page.browseRequest).getOrThrow()
    page.copy(songsPage = itemsPage)
}.onFailure {
    Timber.tag("Utils").d("Innertube PlaylistOrAlbumPage>.completed ${it.stackTraceToString()}")
}

suspend fun Result<LibraryPage?>.completed(
    loadNext: suspend (String) -> Result<LibraryContinuationPage?> = { token ->
        Innertube.libraryContinuation(token, requireLibraryRenderer = true)
    },
): Result<LibraryPage> = runCatching {
    val page = requireNotNull(getOrThrow()) { "Missing library page" }
    val items = page.items.toMutableList()
    val visited = mutableSetOf<String>()
    var token = page.continuation
    while (token != null) {
        require(token.isNotBlank() && visited.add(token)) {
            "Invalid library continuation sequence"
        }
        val next = requireNotNull(loadNext(token).getOrThrow()) { "Missing library continuation" }
        items += next.items
        token = next.continuation
    }
    LibraryPage(items = items, continuation = null)
}.onFailure { Timber.tag("ProviderPagination").w("Library pagination failed (%s)", it.javaClass.simpleName) }
