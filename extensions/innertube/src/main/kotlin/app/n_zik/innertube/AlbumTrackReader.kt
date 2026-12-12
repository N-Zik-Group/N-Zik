package app.n_zik.innertube

import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.requests.AlbumPage
import app.n_zik.innertube.requests.AlbumTrackCheckpoint
import app.n_zik.innertube.requests.PlaylistContinuationPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

internal suspend fun fetchAlbumTracks(
    playlistId: String,
    generation: Long,
    canContinue: () -> Boolean,
    onProgress: ((Int) -> Unit)?,
): YtMusic.AlbumTracks {
    val response = Innertube.browse(browseId = "VL$playlistId").innertubeBody<BrowseResponse>()
    return readAlbumTrackPages(playlistId, response, onProgress, generation, canContinue, ::requestAlbumTrackPage)
}

internal suspend fun requestAlbumTrackPage(token: String): Result<PlaylistContinuationPage> = runCatching {
    PlaylistBrowseParsing.parsePlaylistContinuation(Innertube.browse(continuation = token).innertubeBody())
}

internal suspend fun readAlbumTrackPages(
    playlistId: String,
    response: BrowseResponse,
    onProgress: ((Int) -> Unit)? = null,
    generation: Long? = null,
    canContinue: () -> Boolean = { true },
    nextPage: suspend (String) -> Result<PlaylistContinuationPage>,
): YtMusic.AlbumTracks {
    val sections = listOfNotNull(
        response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer,
        response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer,
        response.contents?.sectionListRenderer,
    )
    val section = sections.firstOrNull { candidate ->
        candidate.contents.orEmpty().any { it.musicPlaylistShelfRenderer != null || it.musicShelfRenderer != null }
    }
    val shelves = section?.contents.orEmpty()
        .filter { it.musicPlaylistShelfRenderer != null || it.musicShelfRenderer != null }
    val sourceId = playlistId.removePrefix("VL")
    val shelf = shelves.firstOrNull { it.musicPlaylistShelfRenderer?.playlistId?.removePrefix("VL") == sourceId }
        ?: shelves.firstOrNull { it.musicPlaylistShelfRenderer != null }
        ?: shelves.firstOrNull()
    val playlistShelf = shelf?.musicPlaylistShelfRenderer
    val sourceMatches = playlistShelf?.playlistId?.removePrefix("VL")?.let { it == sourceId } ?: true
    if (!sourceMatches) return YtMusic.AlbumTracks(emptyList(), false)
    val contents = playlistShelf?.contents ?: shelf?.musicShelfRenderer?.contents
    val songs = contents.orEmpty().mapNotNull { item ->
        item.musicResponsiveListItemRenderer?.let { AlbumPage.getSong(it) }
    }.filter { it.key.isNotBlank() }.toMutableList()
    val sourceRecognized = (shelves.size == 1 || playlistShelf?.playlistId?.removePrefix("VL") == sourceId) &&
        contents != null && contents.all {
            val renderer = it.musicResponsiveListItemRenderer
            if (renderer != null) !renderer.playlistItemData?.videoId.isNullOrBlank()
            else it.continuationItemRenderer != null
        }
    val token = runCatching {
        val shelfToken = PlaylistBrowseParsing.playlistContinuationToken(
            playlistShelf?.continuations ?: shelf?.musicShelfRenderer?.continuations,
            contents,
        )
        val sectionToken = PlaylistBrowseParsing.playlistSectionContinuation("VL$playlistId", section, playlistShelf)
        require(shelfToken == null || sectionToken == null || shelfToken == sectionToken) {
            "Conflicting album continuation tokens"
        }
        shelfToken ?: sectionToken
    }
    val continuation = token.getOrNull()
    if (continuation == null) {
        onProgress?.invoke(songs.size)
        return YtMusic.AlbumTracks(songs, sourceRecognized && token.isSuccess)
    }
    return continueAlbumTrackPages(
        songs,
        AlbumTrackCheckpoint(continuation, emptySet(), sourceRecognized, generation),
        onProgress,
        canContinue,
        nextPage,
    )
}

internal suspend fun continueAlbumTrackPages(
    acquired: List<Innertube.SongItem>,
    checkpoint: AlbumTrackCheckpoint,
    onProgress: ((Int) -> Unit)?,
    canContinue: () -> Boolean,
    nextPage: suspend (String) -> Result<PlaylistContinuationPage>,
): YtMusic.AlbumTracks {
    fun checkAccess() {
        if (!canContinue()) throw CancellationException("Album browse access changed")
    }

    val songs = acquired.toMutableList()
    val seen = checkpoint.completedTokens.toMutableSet()
    var token: String? = checkpoint.token
    onProgress?.invoke(songs.size)
    while (token != null) {
        currentCoroutineContext().ensureActive()
        checkAccess()
        val current = token
        if (current.isBlank() || current in seen) return YtMusic.AlbumTracks(songs, false)
        var response = nextPage(current)
        response.exceptionOrNull()?.let { error ->
            if (error is CancellationException) throw error
            delay(1_000)
            checkAccess()
            response = nextPage(current)
        }
        if (response.exceptionOrNull() is CancellationException) response.getOrThrow()
        checkAccess()
        val page = response.getOrNull() ?: return YtMusic.AlbumTracks(
            songs, false, AlbumTrackCheckpoint(current, seen, checkpoint.sourceRecognized, checkpoint.generation),
        )
        seen += current
        songs += page.songs
        token = page.continuation
        onProgress?.invoke(songs.size)
    }
    return YtMusic.AlbumTracks(songs, checkpoint.sourceRecognized)
}
