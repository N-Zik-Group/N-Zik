package app.n_zik.innertube

import io.ktor.client.call.body

import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.getContinuation
import app.n_zik.innertube.requests.AlbumPage
import app.n_zik.innertube.requests.PlaylistContinuationPage
import app.n_zik.innertube.utils.InnertubeLogger

internal suspend fun fetchAlbumTracks(playlistId: String, onProgress: ((Int) -> Unit)?): YtMusic.AlbumTracks {
    val response = Innertube.browse(browseId = "VL$playlistId").body<BrowseResponse>()
    return readAlbumTrackPages(playlistId, response, onProgress) { YtMusic.getPlaylistContinuation(it) }
}

internal suspend fun readAlbumTrackPages(
    playlistId: String,
    response: BrowseResponse,
    onProgress: ((Int) -> Unit)? = null,
    nextPage: suspend (String) -> Result<PlaylistContinuationPage>,
): YtMusic.AlbumTracks {
    val singleColumn = response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
        ?.tabRenderer?.content?.sectionListRenderer
    val section = singleColumn?.takeIf { !it.contents.isNullOrEmpty() }
        ?: response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer
    val shelf = section?.contents?.firstOrNull()

    val contents = shelf?.musicPlaylistShelfRenderer?.contents
        ?: shelf?.musicShelfRenderer?.contents

    val songs = contents?.mapNotNull {
        it.musicResponsiveListItemRenderer?.let { it1 -> AlbumPage.getSong(it1) }
    }?.toMutableList() ?: mutableListOf()

    onProgress?.invoke(songs.size)

    var continuation = shelf?.musicPlaylistShelfRenderer?.continuations?.getContinuation()
        ?: shelf?.musicShelfRenderer?.continuations?.getContinuation()
        ?: contents?.getContinuation()

    val playlistShelf = shelf?.musicPlaylistShelfRenderer
    val shelfTokens = playlistShelf?.continuations ?: shelf?.musicShelfRenderer?.continuations
    val singleTrackShelf = section?.contents.orEmpty().sumOf {
        listOfNotNull(it.musicPlaylistShelfRenderer, it.musicShelfRenderer).size
    } == 1
    val sourceMatches = playlistShelf?.playlistId?.removePrefix("VL")?.let { it == playlistId.removePrefix("VL") } ?: true
    var complete = singleTrackShelf && sourceMatches && contents != null && contents.all {
        it.musicResponsiveListItemRenderer != null || it.continuationItemRenderer != null
    } && songs.none { it.key.isBlank() } && runCatching {
        val outer = PlaylistBrowseParsing.playlistSectionContinuation("VL$playlistId", section, playlistShelf)
        PlaylistBrowseParsing.playlistContinuationToken(shelfTokens, contents) == continuation && (outer == null || outer == continuation)
    }.getOrDefault(false)
    val seenTokens = mutableSetOf<String>()
    // Cap requests in case the server repeats a continuation token.
    var maxPages = 50
    while (continuation != null && maxPages-- > 0) {
        if (!seenTokens.add(continuation)) complete = false
        val page = nextPage(continuation).getOrNull()
        if (page != null) {
            songs += page.songs
            onProgress?.invoke(songs.size)
            continuation = page.continuation
        } else {
            complete = false
            break
        }
    }

    InnertubeLogger.d("YtMusic", "getAlbumSongs: Loaded ${songs.size} songs for playlist $playlistId")
    return YtMusic.AlbumTracks(songs, complete && continuation == null)
}
