package app.n_zik.android.data.database.state

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import app.n_zik.android.data.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.feature.library.playlists.actions.playlistYouTubeAccount
import app.n_zik.android.feature.library.playlists.actions.verifiedPlaylistMirrorAccountKey
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.isBookmarked
import app.n_zik.android.data.database.mappings.playlistBookmarkAliases
import app.n_zik.android.data.database.tables.PlaylistBookmarkState

/** Observes bookmark states in batches to avoid a query per item. */
object BookmarkStateManager {

    // Stay below the 999 bind parameters supported by older SQLite versions.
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
    return aliases.mapValues { (_, ids) ->
        val matching = ids.flatMap { byId[it].orEmpty() }
        val mirror = matching.firstOrNull(PlaylistBookmarkState::isAccountMirror)
        mirror?.isBookmarked() ?: matching.any { it.isBookmarked() }
    }
}
