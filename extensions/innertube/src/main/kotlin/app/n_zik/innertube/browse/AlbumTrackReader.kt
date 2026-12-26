package app.n_zik.innertube.browse

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.requests.catalogue.AlbumPage
import app.n_zik.innertube.requests.catalogue.AlbumTrackCheckpoint
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage

// Album headers can omit the views field. Only a labelled track count is safe to use as a lower bound.
private val albumTrackCount = Regex(
    """^([\p{Nd}]+(?:[\p{Zs},.][\p{Nd}]{3})*)\p{Zs}+(?:songs?|tracks?|titres?|morceaux?|chansons?|canciones|canción|brani|brano|lieder|lied|titel|músicas?|faixas?|nummers?)$""",
    RegexOption.IGNORE_CASE,
)

internal fun declaredAlbumTracks(subtitle: Runs?): Int? {
    val fields = subtitle?.text?.split('·', '•') ?: return null
    if (fields.size !in 2..3) return null
    val count = albumTrackCount.matchEntire(fields[fields.lastIndex - 1].trim())?.groupValues?.get(1) ?: return null
    return count.filter(Char::isDigit).map { it.digitToInt() }.joinToString("").toIntOrNull()
}

internal suspend fun fetchAlbumTracks(
    playlistId: String,
    generation: Long,
    expectedTracks: Int?,
    canContinue: () -> Boolean,
    onProgress: ((Int) -> Unit)?,
): YtMusic.AlbumTracks {
    val response = Innertube.browse(browseId = "VL$playlistId").innertubeBody<BrowseResponse>()
    return readAlbumTrackPages(playlistId, response, onProgress, generation, canContinue, expectedTracks) {
        requestAlbumTrackPage(it, playlistId)
    }
}

internal suspend fun requestAlbumTrackPage(token: String, playlistId: String?): Result<PlaylistContinuationPage> = runCatching {
    PlaylistBrowseParsing.parsePlaylistContinuation(Innertube.browse(continuation = token).innertubeBody(), playlistId)
}

internal suspend fun readAlbumTrackPages(
    playlistId: String,
    response: BrowseResponse,
    onProgress: ((Int) -> Unit)? = null,
    generation: Long? = null,
    canContinue: () -> Boolean = { true },
    primaryCount: Int? = null,
    nextPage: suspend (String) -> Result<PlaylistContinuationPage>,
): YtMusic.AlbumTracks {
    val header = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
        ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicResponsiveHeaderRenderer
    val subtitle = header?.secondSubtitle ?: response.header?.musicDetailHeaderRenderer?.secondSubtitle
    val expected = listOfNotNull(primaryCount, declaredAlbumTracks(subtitle)).maxOrNull()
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
    val songs = contents.orEmpty().mapNotNullTo(mutableListOf()) { item ->
        item.musicResponsiveListItemRenderer?.let { AlbumPage.getSong(it) }?.takeIf { it.key.isNotBlank() }
    }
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
        return YtMusic.AlbumTracks(songs, sourceRecognized && token.isSuccess && songs.size >= (expected ?: 1).coerceAtLeast(1))
    }
    return continueAlbumTrackPages(
        songs,
        AlbumTrackCheckpoint(continuation, emptySet(), sourceRecognized, generation, expected),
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
            songs, false, AlbumTrackCheckpoint(current, seen, checkpoint.sourceRecognized, checkpoint.generation, checkpoint.expectedTracks),
        )
        seen += current
        songs += page.songs
        token = page.continuation
        onProgress?.invoke(songs.size)
    }
    val complete = checkpoint.sourceRecognized && songs.size >= (checkpoint.expectedTracks ?: 1).coerceAtLeast(1)
    return YtMusic.AlbumTracks(songs, complete)
}
