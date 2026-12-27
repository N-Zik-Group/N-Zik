package app.n_zik.android.feature.rewind.data

import app.n_zik.android.models.Playlist
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.writes.insertRankedPlaylistSongs
import kotlinx.coroutines.flow.first
import timber.log.Timber

private const val TAG = "RewindPlaylistGeneration"

/** Write mode of [generateRewindPlaylist] (spec 2 — the single write path of every `rewind-*` playlist): */
internal enum class GenerateMode {

    /**
     * Worker path: create the playlist only if it does not exist yet. An existing
     * playlist is left intact (idempotent WorkManager re-run, and a user deletion is
     * never resurrected by the cycle — only the deck pill can bring it back).
     */
    CreateIfMissing,

    /**
     * Button path: create or replace a snapshot with verified generated provenance.
     */
    Regenerate,

    /** Post-import path: replace a verified snapshot that still exists when the write starts. */
    RefreshExisting,
}

/**
 * The shared generation function of every `rewind-*` playlist (spec 2): the monthly/yearly
 * workers ([GenerateMode.CreateIfMissing]), the deck's regenerate pills and the post-import
 * job ([GenerateMode.RefreshExisting]) all funnel through it — no other code writes `rewind-*`
 * names.
 *
 * Window (epoch millis) -> [Database.eventTable.findSongsMostPlayedBetween]
 * (`BETWEEN`-inclusive, results in `ORDER BY SUM(playtime) DESC`) -> (re)create the playlist
 * and map each song in top order, so `SongPlaylistMap.position` becomes 0,1,2… — the
 * "Rewind Top" snapshot read back by `sortSongsByPosition`. An empty window is a no-op:
 * nothing is created or modified, the existing playlist is left intact, and 0 is returned
 * so the caller shows no success feedback.
 *
 * @param name the language-neutral database name (`rewind-monthly:YYYYMM`, …)
 * @param mode see [GenerateMode]
 * @return the number of songs written into the playlist (0 = no-op / skipped)
 */
internal suspend fun generateRewindPlaylist(
    name: String,
    from: Long,
    to: Long,
    mode: GenerateMode,
    isStillOwner: () -> Boolean = { true },
): Int {
    if (!isStillOwner()) return 0
    val songs = Database.eventTable.findSongsMostPlayedBetween(from, to).first()
    if (songs.isEmpty()) {
        Timber.tag(TAG).i("Empty rewind window for \"$name\": nothing created or modified")
        return 0
    }
    if (mode == GenerateMode.CreateIfMissing &&
        Database.playlistTable.findByName(name).first() != null
    ) {
        Timber.tag(TAG).i("Rewind playlist \"$name\" already exists: skipping creation")
        return 0
    }
    var written = 0
    Database.transaction {
        if (!isStillOwner()) return@transaction
        val sourceId = RewindPlaylists.generatedSourceId(name)
        val rows = playlistTable.getAll()
        if (mode == GenerateMode.CreateIfMissing && rows.any { it.name.trim().equals(name, ignoreCase = true) }) {
            return@transaction
        }
        val existing = rows.firstOrNull { it.browseId == sourceId }
        if (mode == GenerateMode.RefreshExisting && existing?.name != name) return@transaction
        if (existing != null) {
            if (mode == GenerateMode.CreateIfMissing) return@transaction
            playlistTable.delete(existing)
        }
        val playlistId = playlistTable.insert(Playlist(name = name, browseId = sourceId))
        // The new playlist is empty and the ranking groups events by song ID.
        insertRankedPlaylistSongs(playlistId, songs, firstPosition = 0)
        written = songs.size
    }
    Timber.tag(TAG).i("Wrote $written songs into rewind playlist \"$name\" (mode=$mode)")
    return written
}
