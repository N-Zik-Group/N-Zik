package app.n_zik.android.ui.screens.playlist

import androidx.compose.ui.util.fastDistinctBy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.PlaylistContinuationPage
import app.n_zik.innertube.requests.PlaylistPage

internal const val PLAYLIST_CONTINUATION_LIMIT = 50
internal const val MIX_CONTINUATION_BATCH_SIZE = 5

internal enum class PlaylistContinuationStop {
    RequestFailed, PageLimit, RepeatedToken,
}

internal fun isYouTubeMix(browseId: String): Boolean =
    browseId.removePrefix(MODIFIED_PREFIX).removePrefix("VL").startsWith("RD")

internal suspend fun loadPlaylistFirstPage(
    browseId: String,
    allowGuestMixFallback: Boolean = false,
): Result<PlaylistPage> =
    withContext(NzikDispatchers.DATA) {
        YtMusic.getPlaylist(browseId.removePrefix(MODIFIED_PREFIX), allowGuestMixFallback)
    }

internal suspend fun loadPlaylistContinuations(
    firstPage: PlaylistPage,
    requestNextPage: suspend (String) -> Result<PlaylistContinuationPage> = { token ->
        withContext(NzikDispatchers.DATA) { YtMusic.getPlaylistContinuation(token, firstPage.guestBrowseLocale) }
    },
    maxPages: Int = PLAYLIST_CONTINUATION_LIMIT,
    completedTokens: MutableSet<String> = mutableSetOf(),
    onIncomplete: (PlaylistContinuationStop) -> Unit = {},
    onSongsLoaded: (List<Innertube.SongItem>) -> Unit = {},
): PlaylistPage {
    val page = loadPlaylistTrackContinuations(
        Innertube.ItemsPage(firstPage.songs, firstPage.songsContinuation),
        requestNextPage,
        maxPages,
        completedTokens,
        onIncomplete,
        onSongsLoaded,
    )
    return firstPage.copy(songs = page.items.orEmpty(), songsContinuation = page.continuation)
}

internal suspend fun loadPlaylistTrackContinuations(
    firstPage: Innertube.ItemsPage<Innertube.SongItem>,
    requestNextPage: suspend (String) -> Result<PlaylistContinuationPage> = { token ->
        withContext(NzikDispatchers.DATA) { YtMusic.getPlaylistContinuation(token) }
    },
    maxPages: Int = PLAYLIST_CONTINUATION_LIMIT,
    completedTokens: MutableSet<String> = mutableSetOf(),
    onIncomplete: (PlaylistContinuationStop) -> Unit = {},
    onSongsLoaded: (List<Innertube.SongItem>) -> Unit = {},
): Innertube.ItemsPage<Innertube.SongItem> {
    val tracks = firstPage.items.orEmpty().toMutableList()
    var loadedPages = 0
    var continuation = firstPage.continuation
    while (continuation != null) {
        if (continuation in completedTokens) {
            onIncomplete(PlaylistContinuationStop.RepeatedToken)
            break
        }
        if (loadedPages >= maxPages) {
            onIncomplete(PlaylistContinuationStop.PageLimit)
            break
        }
        val result = requestNextPage(continuation)
        result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        val next = result.getOrNull()
        if (next == null) {
            onIncomplete(PlaylistContinuationStop.RequestFailed)
            break
        }
        completedTokens += continuation
        loadedPages++
        tracks += next.songs
        onSongsLoaded(next.songs)
        continuation = next.continuation
    }
    return firstPage.copy(items = tracks.fastDistinctBy { it.key to it.explicit }, continuation = continuation)
}
