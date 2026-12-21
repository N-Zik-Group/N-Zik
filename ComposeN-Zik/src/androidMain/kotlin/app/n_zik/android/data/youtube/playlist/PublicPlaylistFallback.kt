package app.n_zik.android.data.youtube.playlist

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.browse.PublicPlaylistPage
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.browse.getPublicPlaylistPage
import app.n_zik.innertube.requests.playlist.PlaylistPage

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
    if (web.loadedEntries <= loadedEntries || songs.isEmpty()) return this
    data class Anchor(val id: String, val occurrence: Int)

    fun anchors(rows: List<Innertube.SongItem>): List<Anchor> {
        val counts = mutableMapOf<String, Int>()
        return rows.map { Anchor(it.key, counts.merge(it.key, 1, Int::plus) ?: 1) }
    }

    val music = anchors(songs)
    val candidate = anchors(web.songs)
    val shared = music.intersect(candidate.toSet())
    if (shared.isEmpty() || music.filter(shared::contains) != candidate.filter(shared::contains)) return this

    val known = songs.associateBy(Innertube.SongItem::key)
    val explicit = (songs + web.songs).filter { it.explicit }.mapTo(hashSetOf()) { it.key }
    var index = 0
    val ordered = buildList {
        candidate.forEachIndexed { webIndex, anchor ->
            if (anchor in shared) {
                while (music[index] != anchor) add(songs[index++])
                add(songs[index++])
            } else {
                add(known[anchor.id] ?: web.songs[webIndex])
            }
        }
        addAll(songs.drop(index))
    }.map { if (!it.explicit && it.key in explicit) it.copy(explicit = true) else it }
    // A provider-only track can occupy a missing/unavailable row on the other feed.
    val entries = maxOf(ordered.size, web.loadedEntries, loadedEntries)
    if (declaredSongCount?.let { entries > it } == true) return this
    if (web.continuation != null && entries >= (declaredSongCount ?: 0)) return this
    return copy(
        songs = ordered,
        loadedEntries = entries,
        songsRatingUnknownIds = songsRatingUnknownIds + web.songs.map { it.key }.filterNot(known::containsKey),
    )
}
