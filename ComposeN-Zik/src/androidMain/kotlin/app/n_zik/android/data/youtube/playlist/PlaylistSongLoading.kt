package app.n_zik.android.data.youtube.playlist

import androidx.compose.ui.util.fastDistinctBy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.innertube.requests.playlist.PlaylistPage

internal const val MIX_CONTINUATION_BATCH_SIZE = 5

internal enum class PlaylistContinuationStop {
    RequestFailed, PageLimit, RepeatedToken, DeclaredShortfall,
}

internal data class PlaylistBrowseScope(
    val profile: ProfileStorageIdentity,
    val generation: Long,
)

internal data class PlaylistBrowseCache(
    val scope: PlaylistBrowseScope?,
    val page: PlaylistPage,
    val completedTokens: Set<String> = emptySet(),
    val webProgress: PublicPlaylistProgress? = null,
    val stop: PlaylistContinuationStop? = null,
    val finalized: Boolean = false,
    val mixBatchVisible: Boolean = true,
) {
    fun forScope(current: PlaylistBrowseScope?): PlaylistBrowseCache? = takeIf { scope == current }

    fun shouldResumeOnEntry(isMix: Boolean): Boolean =
        !finalized && (isMix || stop != PlaylistContinuationStop.RequestFailed)

    val loadedEntries: Int get() = maxOf(page.loadedEntries, webProgress?.loadedEntries ?: 0)
}

internal fun PlaylistPage.completeImportTracks(): List<Innertube.SongItem>? =
    songs.takeIf { hasCompleteTracks && guestBrowseLocale == null && songsRatingUnknownIds.isEmpty() }

internal suspend fun <T> withCurrentPlaylistBrowse(isCurrent: () -> Boolean, load: suspend () -> T): T {
    fun checkScope() {
        if (!isCurrent()) throw CancellationException("The playlist browse scope changed")
    }

    checkScope()
    return load().also { checkScope() }
}

internal fun isYouTubeMix(browseId: String): Boolean =
    browseId.removePrefix(MODIFIED_PREFIX).removePrefix("VL").startsWith("RD")

internal suspend fun loadPlaylistFirstPage(
    browseId: String,
    allowGuestMixFallback: Boolean = false,
    browseParams: String? = null,
): Result<PlaylistPage> =
    withContext(NzikDispatchers.DATA) {
        YtMusic.getPlaylist(browseId.removePrefix(MODIFIED_PREFIX), allowGuestMixFallback, browseParams = browseParams)
    }

internal suspend fun loadPlaylistContinuations(
    firstPage: PlaylistPage,
    requestNextPage: (suspend (String) -> Result<PlaylistContinuationPage>)? = null,
    maxPages: Int? = null,
    completedTokens: MutableSet<String> = mutableSetOf(),
    onIncomplete: (PlaylistContinuationStop) -> Unit = {},
    onCheckpoint: ((PlaylistPage) -> Unit)? = null,
    requestAllowed: () -> Boolean = { true },
): PlaylistPage {
    var loadedEntries = firstPage.loadedEntries
    val page = loadPlaylistTrackContinuations(
        Innertube.ItemsPage(firstPage.songs, firstPage.songsContinuation),
        { token ->
            withCurrentPlaylistBrowse(requestAllowed) {
                if (requestNextPage != null) requestNextPage(token)
                else withContext(NzikDispatchers.DATA) {
                    YtMusic.getPlaylistContinuation(token, firstPage.guestBrowseLocale, firstPage.browseRequest)
                }
            }.onSuccess { loadedEntries += it.loadedEntries }
        },
        maxPages = maxPages,
        keepOccurrences = maxPages == null,
        completedTokens = completedTokens,
        onIncomplete = onIncomplete,
        onCheckpoint = onCheckpoint?.let { save ->
            { tracks: List<Innertube.SongItem>, continuation: String? ->
                save(firstPage.copy(songs = tracks, songsContinuation = continuation, loadedEntries = loadedEntries))
            }
        },
    )
    return firstPage.copy(songs = page.items.orEmpty(), songsContinuation = page.continuation, loadedEntries = loadedEntries)
}

internal suspend fun loadPlaylistTrackContinuations(
    firstPage: Innertube.ItemsPage<Innertube.SongItem>,
    requestNextPage: (suspend (String) -> Result<PlaylistContinuationPage>)? = null,
    maxPages: Int? = null,
    completedTokens: MutableSet<String> = mutableSetOf(),
    onIncomplete: (PlaylistContinuationStop) -> Unit = {},
    onCheckpoint: ((List<Innertube.SongItem>, String?) -> Unit)? = null,
    keepOccurrences: Boolean = false,
): Innertube.ItemsPage<Innertube.SongItem> {
    val tracks = firstPage.items.orEmpty().toMutableList()
    var loadedPages = 0
    var continuation = firstPage.continuation
    while (continuation != null) {
        if (continuation in completedTokens) {
            onIncomplete(PlaylistContinuationStop.RepeatedToken)
            break
        }
        if (maxPages != null && loadedPages >= maxPages) {
            onIncomplete(PlaylistContinuationStop.PageLimit)
            break
        }
        val result = if (requestNextPage != null) requestNextPage(continuation)
        else withContext(NzikDispatchers.DATA) { YtMusic.getPlaylistContinuation(continuation) }
        result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        val next = result.getOrNull()
        if (next == null) {
            onIncomplete(PlaylistContinuationStop.RequestFailed)
            break
        }
        completedTokens += continuation
        loadedPages++
        tracks += next.songs
        continuation = next.continuation
        onCheckpoint?.invoke(tracks.toList(), continuation)
    }
    return firstPage.copy(items = if (keepOccurrences) tracks else tracks.fastDistinctBy { it.key to it.explicit }, continuation = continuation)
}
