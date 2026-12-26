package app.n_zik.android.feature.library.playlists.actions

import android.content.SharedPreferences
import kotlinx.coroutines.flow.first
import app.n_zik.android.data.database.readInBatches
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.ImportSong
import app.n_zik.android.data.database.mappings.PlaylistAddResult
import app.n_zik.android.data.database.mappings.canAddTracksToPlaylist
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal

/** Imports into the same editable playlist confirmed by the caller. */
internal suspend fun importSongsToPlaylist(
    playlist: Playlist,
    songs: List<Song>,
    owner: ProfileStorageIdentity? = ProfileWorkOwner.capture(appContext()),
    likeImported: Boolean = false,
    requestAllowed: () -> Boolean = { true },
): Boolean {
    val result = addSongsToPlaylist(playlist, songs, owner, mergeExistingMetadata = true, requestAllowed = requestAllowed) { confirmed ->
        mergeCsvImportSongs(confirmed, replaceDislikesWithFavorites = likeImported)
    }
    check(result != PlaylistAddResult.Unavailable) { "Playlist destination cannot accept the imported tracks" }
    return result == PlaylistAddResult.Added || result == PlaylistAddResult.AlreadyPresent
}

/** Imports a CSV batch after validating every destination against the songs it would receive. */
internal suspend fun Database.importCsvSongs(
    straySongs: List<Song>,
    playlists: Map<Playlist, List<Song>>,
    likeImported: Boolean = false,
): List<Long> {
    val createdPlaylists = mutableListOf<Long>()
    transaction {
        check(playlists.all { (playlist, songs) -> canAddTracksToPlaylist(playlist, songs.any(Song::isLocal)) }) {
            "Playlist destination cannot accept the CSV tracks"
        }
        mergeCsvImportSongs(straySongs, replaceDislikesWithFavorites = likeImported)
        playlists.forEach { (playlist, songs) ->
            mergeCsvImportSongs(songs, replaceDislikesWithFavorites = likeImported)
            val id = playlistTable.insert(playlist)
            createdPlaylists.add(id)
            mapIgnore(playlist.copy(id = id), *songs.toTypedArray())
        }
    }
    return createdPlaylists
}

/** Stores the source order as the initial track sort for a newly imported playlist. */
internal fun SharedPreferences.saveImportedPlaylistSort(playlistIds: List<Long>) {
    val unsetKeys = playlistIds.map { "PlaylistSongsSortBy_$it" }.filterNot(::contains)
    if (unsetKeys.isEmpty()) return
    val editor = edit()
    unsetKeys.forEach { editor.putString(it, PlaylistSongSortBy.Custom.name) }
    editor.apply()
}

/** Sparse imports fill missing metadata and preserve existing library state. */
internal suspend fun Database.mergeCsvImportSongs(songs: List<Song>, replaceDislikesWithFavorites: Boolean = false) {
    songs.distinctBy(Song::id).chunked(500).forEach { batch ->
        val existing = songTable.findByIdsDirect(batch.map(Song::id)).associateBy(Song::id)
        songTable.upsert(batch.map { imported ->
            existing[imported.id]?.let { stored ->
                stored.copy(
                    title = stored.title.ifBlank { imported.title },
                    artistsText = stored.artistsText.takeUnless { it.isNullOrBlank() } ?: imported.artistsText,
                    durationText = stored.durationText.takeUnless { it.isNullOrBlank() } ?: imported.durationText,
                    thumbnailUrl = stored.thumbnailUrl.takeUnless { it.isNullOrBlank() } ?: imported.thumbnailUrl,
                    podcastBrowseId = stored.podcastBrowseId ?: imported.podcastBrowseId,
                    likedAt = stored.likedAt?.takeUnless {
                        replaceDislikesWithFavorites && it < 0 && (imported.likedAt ?: 0L) > 0L
                    } ?: imported.likedAt,
                    totalPlayTimeMs = maxOf(stored.totalPlayTimeMs, imported.totalPlayTimeMs),
                ).apply { playCount = stored.playCount }
            } ?: imported
        })
    }
}

/** Maps a service import without replacing existing metadata and records actual positions for matching. */
internal suspend fun importServiceSongsToPlaylist(
    playlistId: Long?,
    songs: List<Song>,
    likeImported: Boolean = false,
    onImported: (index: Int, position: Int) -> Unit = { _, _ -> },
) {
    Database.transaction {
        val destination = playlistId?.let { id ->
            checkNotNull(playlistTable.findById(id).first()) { "Import target playlist no longer exists" }
        }
        check(destination == null || canAddTracksToPlaylist(destination, songs.any(Song::isLocal))) {
            "Playlist destination cannot accept the CSV tracks"
        }
        if (likeImported) mergeCsvImportSongs(songs, replaceDislikesWithFavorites = true)
        if (destination != null) mapIgnore(destination, *songs.toTypedArray())
        else songs.forEach { songTable.insertIgnore(it) }
        recordServiceImportPositions(destination?.id, songs, onImported)
    }
}

internal suspend fun Database.recordServiceImportPositions(
    playlistId: Long?,
    songs: List<Song>,
    onImported: (index: Int, position: Int) -> Unit,
) {
    val positions =
        playlistId?.let { id ->
            songs
                .map(Song::id)
                .readInBatches { songPlaylistMapTable.mappingsForSongs(id, it) }
                .associate { it.songId to it.position }
        }
    songs.forEachIndexed { index, song ->
        val position = if (positions == null) index else positions[song.id] ?: -1
        if (position >= 0) {
            importSongTable.insert(ImportSong(originalId = song.id, position = position, playlistId = playlistId))
            onImported(index, position)
        }
    }
}
