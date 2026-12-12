package app.n_zik.android.ui.screens.playlist

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.PublicPlaylistPage
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.getPublicPlaylistPage
import app.n_zik.innertube.requests.PlaylistPage

internal data class PublicPlaylistProgress(
    val songs: List<Innertube.SongItem>,
    val loadedEntries: Int,
    val continuation: String?,
    val visitorData: String?,
    val completedTokens: Set<String>,
)

internal val PlaylistPage.hasDeclaredShortfall: Boolean
    get() = declaredSongCount?.let { loadedEntries < it } == true

internal val PlaylistPage.shouldTryPublicFallback: Boolean
    get() = publicFallbackEligible && songsContinuation == null && hasDeclaredShortfall

internal val PlaylistPage.hasCompleteTracks: Boolean
    get() = songsContinuation == null && !hasDeclaredShortfall

/** Continues the separate WEB feed using only tokens and visitor data from that feed. */
internal suspend fun loadPublicPlaylistFallback(
    browseId: String,
    primary: PlaylistPage,
    saved: PublicPlaylistProgress? = null,
    requestAllowed: () -> Boolean,
    onProgress: (PublicPlaylistProgress) -> Unit = {},
    onIncomplete: (PlaylistContinuationStop) -> Unit = {},
    requestPage: suspend (String?, String?) -> Result<PublicPlaylistPage> = { token, visitor ->
        withContext(NzikDispatchers.DATA) {
            YtMusic.getPublicPlaylistPage(browseId.removePrefix(MODIFIED_PREFIX), token, visitor)
        }
    },
): PlaylistPage {
    var progress = saved
    val songs = saved?.songs.orEmpty().toMutableList()
    val completedTokens = saved?.completedTokens.orEmpty().toMutableSet()
    while (progress == null || progress.continuation != null) {
        val token = progress?.continuation
        if (token != null && token in completedTokens) {
            onIncomplete(PlaylistContinuationStop.RepeatedToken)
            break
        }
        val result = withCurrentPlaylistBrowse(requestAllowed) { requestPage(token, progress?.visitorData) }
        val next = result.getOrElse {
            if (it is CancellationException) throw it
            Timber.tag("PlaylistSongList").w("Public playlist continuation failed (%s)", it.javaClass.simpleName)
            onIncomplete(PlaylistContinuationStop.RequestFailed)
            break
        }
        if (token != null) completedTokens.add(token)
        songs.addAll(next.songs)
        progress = PublicPlaylistProgress(
            songs.toList(),
            (progress?.loadedEntries ?: 0) + next.loadedEntries,
            next.continuation,
            next.visitorData ?: progress?.visitorData,
            completedTokens.toSet(),
        )
        onProgress(progress)
    }
    return progress?.let { primary.useCompatiblePublicTracks(it) } ?: primary
}

internal fun PlaylistPage.useCompatiblePublicTracks(web: PublicPlaylistProgress): PlaylistPage {
    if (web.loadedEntries <= loadedEntries) return this
    val primaryIds = songs.map(Innertube.SongItem::key).distinct()
    if (primaryIds.isEmpty()) return this
    val candidate = web.songs.distinctBy(Innertube.SongItem::key)
    val primarySet = primaryIds.toHashSet()
    val webIds = candidate.mapTo(HashSet(), Innertube.SongItem::key)
    val sharedInPrimary = primaryIds.filter { it in webIds }
    if (sharedInPrimary.isEmpty() || candidate.map(Innertube.SongItem::key).filter { it in primarySet } != sharedInPrimary) {
        return this
    }

    // Shared anchors preserve both provider orders. Keep the explicit badge from Music.
    val musicSongs = songs.groupBy(Innertube.SongItem::key).mapValues { (_, rows) ->
        rows.firstOrNull { it.explicit } ?: rows.first()
    }
    var primaryIndex = 0
    val ordered = buildList {
        for (song in candidate) {
            if (song.key in primarySet) {
                while (primaryIds[primaryIndex] != song.key) {
                    add(musicSongs.getValue(primaryIds[primaryIndex++]))
                }
                primaryIndex++
            }
            add(musicSongs[song.key] ?: song)
        }
        while (primaryIndex < primaryIds.size) add(musicSongs.getValue(primaryIds[primaryIndex++]))
    }
    return copy(
        songs = ordered,
        loadedEntries = web.loadedEntries + primaryIds.count { it !in webIds },
        songsRatingUnknownIds = candidate.mapNotNull { it.key.takeUnless(primarySet::contains) }.toSet(),
    )
}
