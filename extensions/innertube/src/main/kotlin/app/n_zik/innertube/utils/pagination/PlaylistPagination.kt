package app.n_zik.innertube.utils.pagination

import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.innertube.requests.playlist.PlaylistPage
import app.n_zik.innertube.utils.hasCompleteMembership

internal fun PlaylistPage.firstSongContinuation(): String? {
    val tokens = listOfNotNull(songsContinuation, continuation).distinct()
    require(tokens.size <= 1) { "Conflicting first playlist continuation tokens" }
    return tokens.singleOrNull()
}

internal suspend fun PlaylistPage.collectPlaylistSnapshot(
    maxPages: Int,
    loadNext: suspend (String) -> PlaylistContinuationPage,
): PlaylistPage {
    require(guestBrowseLocale == null) { "Guest mix tracks cannot be used as a complete playlist snapshot" }
    require(loadedEntries >= songs.size) { "Invalid playlist entry count" }
    var entries = loadedEntries
    val result = songs.toMutableList()
    val seen = mutableSetOf<String>()
    var token = firstSongContinuation()
    while (token != null) {
        require(token.isNotBlank() && seen.size < maxPages && seen.add(token)) { "Invalid playlist pagination" }
        val next = loadNext(token)
        require(next.loadedEntries in next.songs.size..(Int.MAX_VALUE - entries)) { "Invalid playlist entry count" }
        entries += next.loadedEntries
        result.addAll(next.songs)
        token = next.continuation
    }
    val snapshot = copy(songs = result, loadedEntries = entries, songsContinuation = null, continuation = null)
    require(snapshot.hasCompleteMembership()) { "Incomplete playlist membership" }
    return snapshot
}
