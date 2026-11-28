package app.n_zik.android.core.database

import androidx.compose.runtime.snapshotFlow
import app.n_zik.android.components.playlist.verifiedPlaylistMirrorAccountKey
import app.n_zik.android.utils.encryptedPreferencesUpdateTrigger
import app.n_zik.android.utils.playlistYouTubeAccount
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/**
 * Centralized reactive manager for artist/album/playlist bookmark states.
 *
 * Instead of each Item composable querying the database individually (N queries for N items),
 * this manager provides batch loading: query once for a list of IDs.
 *
 * Usage in Composable:
 *   val bookmarkStatesMap by remember(ids) {
 *       BookmarkStateManager.getArtistBookmarkStates(ids)
 *   }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
 *   val bookmarkState = bookmarkStatesMap[id]  // true=bookmarked, false=disliked, null=neutral
 */
object BookmarkStateManager {

    /**
     * Maximum number of IDs per SQL `IN` clause. SQLite versions below
     * 3.32 (most legacy devices, e.g. Android 10) cap
     * SQLITE_MAX_VARIABLE_NUMBER at 999; 500 keeps a safe margin below it.
     *
     * Trade-off: each invalidation of the tracked table re-runs one query per
     * chunk (ceil(N/500) queries for N ids, all small and index-friendly),
     * instead of a single oversized query.
     */
    private const val CHUNK_SIZE = 500

    private fun <T> chunkedFlows(
        ids: List<String>,
        query: (chunk: List<String>) -> Flow<List<T>>
    ): List<Flow<List<T>>> = ids.chunked(CHUNK_SIZE).map { chunk -> query(chunk) }

    fun getArtistBookmarkStates(artistIds: List<String>): Flow<Map<String, Boolean?>> {
        if (artistIds.isEmpty()) return flowOf(emptyMap())
        return combine(chunkedFlows(artistIds) { Database.artistTable.getBookmarkStatesForArtists(it) }) { chunks ->
            chunks.flatMap { it }.associate { it.artistId to it.bookmarkState }
        }
            .distinctUntilChanged()
    }

    fun getAlbumBookmarkStates(albumIds: List<String>): Flow<Map<String, Boolean?>> {
        if (albumIds.isEmpty()) return flowOf(emptyMap())
        return combine(chunkedFlows(albumIds) { Database.albumTable.getBookmarkStatesForAlbums(it) }) { chunks ->
            chunks.flatMap { it }.associate { it.albumId to it.bookmarkState }
        }
            .distinctUntilChanged()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun getPlaylistBookmarkStates(browseIds: List<String>): Flow<Map<String, Boolean>> {
        if (browseIds.isEmpty()) return flowOf(emptyMap())
        val aliases = browseIds.associateWith(::playlistBookmarkAliases)
        val queryIds = aliases.values.flatten().distinct()
        return snapshotFlow { encryptedPreferencesUpdateTrigger }.flatMapLatest {
            val session = playlistYouTubeAccount()
            val accountKey = verifiedPlaylistMirrorAccountKey(session)
            if (session != playlistYouTubeAccount()) return@flatMapLatest flowOf(emptyMap())
            combine(chunkedFlows(queryIds) { Database.playlistTable.getBookmarkStatesForPlaylists(it, accountKey) }) { chunks ->
                resolvePlaylistBookmarkBadges(aliases, chunks.flatMap { it })
            }
        }.distinctUntilChanged()
    }
}

internal fun resolvePlaylistBookmarkBadges(
    aliases: Map<String, List<String>>,
    rows: List<PlaylistBookmarkState>,
): Map<String, Boolean> {
    val byId = rows.groupBy(PlaylistBookmarkState::browseId)
    return buildMap {
        aliases.forEach { (browseId, ids) ->
            val matching = ids.flatMap { byId[it].orEmpty() }
            if (matching.isNotEmpty()) {
                val mirror = matching.firstOrNull(PlaylistBookmarkState::isAccountMirror)
                put(browseId, mirror?.isBookmarked() ?: matching.any { it.isBookmarked() })
            }
        }
    }
}
