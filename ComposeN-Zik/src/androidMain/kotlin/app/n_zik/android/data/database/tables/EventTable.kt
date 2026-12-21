package app.n_zik.android.data.database.tables

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

import app.n_zik.android.data.database.ext.AlbumListeningStat
import app.n_zik.android.data.database.ext.ArtistListeningStat
import app.n_zik.android.data.database.ext.EventWithSong
import app.n_zik.android.data.database.ext.HistoryAdditionWithSong
import app.n_zik.android.data.database.ext.PlaylistListeningStat
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Event
import app.n_zik.android.models.HistoryAddition
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.data.database.history.RewindEventSource

@Dao
@RewriteQueriesToDropUnusedColumns
interface EventTable : RewindEventSource {

    @Transaction
    @Query("""
        SELECT * FROM Event
        WHERE timestamp >= (
            SELECT MIN(firstTime) FROM (
                SELECT MIN(timestamp) AS firstTime FROM Event
                GROUP BY date(timestamp / 1000, 'unixepoch', 'localtime'), sourceType,
                    CASE WHEN sourceType = 'favorites' THEN '' ELSE COALESCE(sourceId, songId) END
                ORDER BY MAX(timestamp) DESC LIMIT :limit
            )
        )
        ORDER BY timestamp DESC, id DESC
    """)
    fun recentWithSong(limit: Int): Flow<List<EventWithSong>>

    @Query("SELECT (SELECT COUNT(*) FROM Event) + (SELECT COUNT(*) FROM HistoryAddition)")
    fun countHistoryEntries(): Flow<Long>

    /** Keeps older snapshots when a later listen has no title or artwork. */
    @Query("""
        SELECT sourceType, sourceId, sourceTitle, sourceThumbnail, MAX(timestamp) AS lastPlayed
        FROM Event
        WHERE sourceType IN ('playlist', 'rewindPlaylist', 'youtubePlaylist') AND TRIM(sourceId) != ''
        GROUP BY sourceType, sourceId, sourceTitle, sourceThumbnail
        ORDER BY lastPlayed DESC, MAX(id) DESC
    """)
    fun historyPlaylistSources(): Flow<List<PlaylistHistorySource>>

    @Query("SELECT COUNT(*) FROM Event")
    fun countAll(): Flow<Long>

    @Transaction
    @Query("SELECT DISTINCT * FROM Event LIMIT :limit")
    fun allWithSong( limit: Int = Int.MAX_VALUE ): Flow<List<EventWithSong>>

    @Query("""
        SELECT S.* FROM Song S
        JOIN Event E ON E.songId = S.id
        WHERE S.likedAt IS NULL OR S.likedAt >= 0
        GROUP BY S.id
        ORDER BY MAX(E.timestamp) DESC, S.id ASC
    """)
    fun songsByLastPlayed(): Flow<List<Song>>

    /** Leave the ranking uncapped when device availability must be checked before taking the Top list. */
    @Query("""
        SELECT DISTINCT S.*
        FROM Song S
        JOIN Event E ON E.songId = S.id
        WHERE E."timestamp" BETWEEN :from AND :to
        AND (S.likedAt IS NULL OR S.likedAt >= 0)
        GROUP BY E.songId
        ORDER BY SUM(E.playtime) DESC
        LIMIT :limit
    """)
    fun findSongsMostPlayedBetween(
        from: Long,
        to: Long = System.currentTimeMillis(),
        limit: Int = Int.MAX_VALUE
    ): Flow<List<Song>>

    /** Returns artists ranked by listening time in the selected window. */
    @Query("""
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap SAM ON SAM.artistId = A.id
        JOIN Event E ON E.songId = SAM.songId
        WHERE E."timestamp" BETWEEN :from AND :to
        AND (A.dislikedAt IS NULL)
        GROUP BY A.id
        ORDER BY SUM(E.playtime) DESC
        LIMIT :limit
    """)
    fun findArtistsMostPlayedBetween(
        from: Long,
        to: Long = System.currentTimeMillis(),
        limit: Int = Int.MAX_VALUE
    ): Flow<List<Artist>>

    /** Returns listening time and distinct songs for each eligible artist. */
    @Query("""
        SELECT A.*, SUM(E.playtime) AS playTimeMs, COUNT(DISTINCT E.songId) AS songCount
        FROM Artist A
        JOIN SongArtistMap SAM ON SAM.artistId = A.id
        JOIN (
            SELECT songId, timestamp, playtime
            FROM Event
            WHERE "timestamp" BETWEEN :from AND :to
            GROUP BY songId, timestamp, playtime
        ) E ON E.songId = SAM.songId
        WHERE (A.dislikedAt IS NULL)
        GROUP BY A.id
        ORDER BY playTimeMs DESC, songCount DESC, A.id ASC
        LIMIT :limit
    """)
    fun findArtistListeningStatsBetween(
        from: Long,
        to: Long = System.currentTimeMillis(),
        limit: Int = Int.MAX_VALUE
    ): Flow<List<ArtistListeningStat>>

    /** Returns albums ranked by listening time in the selected window. */
    @Query("""
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap SAM ON SAM.albumId = A.id
        JOIN Event E ON E.songId = SAM.songId
        WHERE E."timestamp" BETWEEN :from AND :to
        AND (A.dislikedAt IS NULL)
        GROUP BY A.id
        ORDER BY SUM(E.playtime) DESC
        LIMIT :limit
    """)
    fun findAlbumsMostPlayedBetween(
        from: Long,
        to: Long = System.currentTimeMillis(),
        limit: Int = Int.MAX_VALUE
    ): Flow<List<Album>>

    /** Returns listening time and distinct songs for each eligible album. */
    @Query("""
        SELECT A.*, SUM(E.playtime) AS playTimeMs, COUNT(DISTINCT E.songId) AS songCount
        FROM Album A
        JOIN SongAlbumMap SAM ON SAM.albumId = A.id
        JOIN (
            SELECT songId, timestamp, playtime
            FROM Event
            WHERE "timestamp" BETWEEN :from AND :to
            GROUP BY songId, timestamp, playtime
        ) E ON E.songId = SAM.songId
        WHERE (A.dislikedAt IS NULL)
        GROUP BY A.id
        ORDER BY playTimeMs DESC, songCount DESC, A.id ASC
        LIMIT :limit
    """)
    fun findAlbumListeningStatsBetween(
        from: Long,
        to: Long = System.currentTimeMillis(),
        limit: Int = Int.MAX_VALUE
    ): Flow<List<AlbumListeningStat>>

    /** Excludes generated rewind playlists to avoid ranking past recommendations. */
    @Query("""
        SELECT DISTINCT P.*, COUNT(SPM.songId) AS songCount
        FROM Playlist P
        JOIN SongPlaylistMap SPM ON SPM.playlistId = P.id
        JOIN Event E ON E.songId = SPM.songId
        WHERE E."timestamp" BETWEEN :from AND :to
        AND P.name NOT LIKE 'rewind-%'
        GROUP BY P.id
        ORDER BY SUM(E.playtime) DESC
        LIMIT :limit
    """)
    fun findPlaylistMostPlayedBetweenAsPreview(
        from: Long,
        to: Long = System.currentTimeMillis(),
        limit: Int = Int.MAX_VALUE
    ): Flow<List<PlaylistPreview>>

    /** Returns listening totals for eligible playlists in the selected window. */
    @Query("""
        SELECT P.*, SUM(E.playtime) AS playTimeMs, COUNT(DISTINCT SPM.songId) AS songCount
        FROM Playlist P
        JOIN SongPlaylistMap SPM ON SPM.playlistId = P.id
        JOIN Event E ON E.songId = SPM.songId
        WHERE E."timestamp" BETWEEN :from AND :to
        AND P.name NOT LIKE 'rewind-%'
        GROUP BY P.id
        ORDER BY playTimeMs DESC, songCount DESC, P.id ASC
        LIMIT :limit
    """)
    fun findPlaylistListeningStatsBetween(
        from: Long,
        to: Long = System.currentTimeMillis(),
        limit: Int = Int.MAX_VALUE
    ): Flow<List<PlaylistListeningStat>>

    /** Returns songs in descending order of last playback. */
    @Query("""
        SELECT S.*
        FROM Song S
        JOIN Event E ON E.songId = S.id
        GROUP BY S.id
        ORDER BY MAX(E.timestamp) DESC
        LIMIT :limit
    """)
    fun findSongsLastPlayed(
        limit: Int = Int.MAX_VALUE
    ): Flow<List<Song>>

    /** Inserts [event], silently skipping it when the row already exists (onConflict IGNORE). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore( event: Event )

    @Transaction
    @Query("""
        SELECT * FROM HistoryAddition
        WHERE timestamp >= (
            SELECT MIN(firstTime) FROM (
                SELECT MIN(timestamp) AS firstTime FROM HistoryAddition
                GROUP BY date(timestamp / 1000, 'unixepoch', 'localtime'), sourceType,
                    CASE WHEN sourceType = 'favorites' THEN '' ELSE COALESCE(sourceId, songId) END
                ORDER BY MAX(timestamp) DESC LIMIT :limit
            )
        )
        ORDER BY timestamp DESC, id DESC
    """)
    fun historyAdditions(limit: Int): Flow<List<HistoryAdditionWithSong>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAdditions(rows: List<HistoryAddition>)

    @Query("DELETE FROM HistoryAddition WHERE id = :id")
    suspend fun deleteHistoryAddition(id: Long)

    @Query("DELETE FROM HistoryAddition")
    suspend fun clearAdditions()

    @Query("DELETE FROM Event")
    suspend fun clearPlays(): Int

    @Transaction
    suspend fun deleteAll(): Int {
        clearAdditions()
        return clearPlays()
    }

    /** Sums playback duration in milliseconds over the selected window. */
    @Query("SELECT IFNULL(SUM(E.playtime), 0) FROM Event E WHERE E.timestamp BETWEEN :from AND :to")
    fun getTotalPlayTimeBetween(from: Long, to: Long = System.currentTimeMillis()): Flow<Long>

    /** Counts distinct songs heard in the selected window. */
    @Query("SELECT COUNT(DISTINCT E.songId) FROM Event E WHERE E.timestamp BETWEEN :from AND :to")
    fun countDistinctSongsPlayedBetween(from: Long, to: Long = System.currentTimeMillis()): Flow<Int>

    /** Return the number of library songs listened to at least once: the distinct songs of the Song table owning at least one playback event (orphan events for songs removed from the library do not count). */
    @Query("SELECT COUNT(DISTINCT E.songId) FROM Event E JOIN Song S ON S.id = E.songId")
    suspend fun countListenedSongs(): Int

    @Query("SELECT COUNT(*) FROM Event E WHERE E.songId = :songId")
    fun getPlayCount(songId: String): Flow<Int>

    @Query("SELECT E.songId, COUNT(*) as playCount FROM Event E GROUP BY E.songId")
    fun getAllPlayCounts(): Flow<List<PlayCountTuple>>

    @Query("""
        SELECT IFNULL(SUM(E.playtime), 0)
        FROM Event E
        JOIN SongArtistMap SAM ON SAM.songId = E.songId
        WHERE SAM.artistId = :artistId
    """)
    fun getArtistTotalPlayTime(artistId: String): Flow<Long>

    @Query("""
        SELECT COUNT(E.id)
        FROM Event E
        JOIN SongArtistMap SAM ON SAM.songId = E.songId
        WHERE SAM.artistId = :artistId
    """)
    fun getArtistPlayCount(artistId: String): Flow<Int>

    @Query("""
        SELECT IFNULL(SUM(E.playtime), 0)
        FROM Event E
        JOIN SongAlbumMap SAM ON SAM.songId = E.songId
        WHERE SAM.albumId = :albumId
    """)
    fun getAlbumTotalPlayTime(albumId: String): Flow<Long>

    @Query("""
        SELECT COUNT(E.id)
        FROM Event E
        JOIN SongAlbumMap SAM ON SAM.songId = E.songId
        WHERE SAM.albumId = :albumId
    """)
    fun getAlbumPlayCount(albumId: String): Flow<Int>

    /** Returns the play count and duration for each album with listening events. */
    @Query("""
        SELECT SAM.albumId AS albumId, COUNT(E.id) AS playCount, IFNULL(SUM(E.playtime), 0) AS totalPlayTimeMs
        FROM Event E
        JOIN SongAlbumMap SAM ON SAM.songId = E.songId
        GROUP BY SAM.albumId
    """)
    fun getAlbumListeningTotals(): Flow<List<AlbumListening>>

    /** Returns the play count and duration for each artist with listening events. */
    @Query("""
        SELECT SAM.artistId AS artistId, COUNT(E.id) AS playCount, IFNULL(SUM(E.playtime), 0) AS totalPlayTimeMs
        FROM Event E
        JOIN SongArtistMap SAM ON SAM.songId = E.songId
        GROUP BY SAM.artistId
    """)
    fun getArtistListeningTotals(): Flow<List<ArtistListening>>

    /** Returns the play count and duration for each playlist with listening events. */
    @Query("""
        SELECT SPM.playlistId AS playlistId, COUNT(E.id) AS playCount, IFNULL(SUM(E.playtime), 0) AS totalPlayTimeMs
        FROM Event E
        JOIN SongPlaylistMap SPM ON SPM.songId = E.songId
        GROUP BY SPM.playlistId
    """)
    fun getPlaylistListeningTotals(): Flow<List<PlaylistListening>>

    @Query("UPDATE Event SET songId = :newId WHERE songId = :oldId")
    suspend fun updatePlaySongId(oldId: String, newId: String)

    @Query("UPDATE HistoryAddition SET songId = :newId WHERE songId = :oldId")
    suspend fun updateAdditionSongId(oldId: String, newId: String)

    @Transaction
    suspend fun updateSongId(oldId: String, newId: String) {
        updatePlaySongId(oldId, newId)
        updateAdditionSongId(oldId, newId)
    }

    @Query("DELETE FROM Event WHERE songId IN (:songIds)")
    suspend fun deleteBySongIds(songIds: List<String>): Int

    @Query("DELETE FROM Event WHERE songId = :songId")
    suspend fun deleteBySongId(songId: String): Int
}

data class PlayCountTuple(
    val songId: String,
    val playCount: Int
)

/** One row of [EventTable.getAlbumListeningTotals]. */
data class AlbumListening(
    val albumId: String,
    val playCount: Int,
    val totalPlayTimeMs: Long
)

/** One row of [EventTable.getArtistListeningTotals]. */
data class ArtistListening(
    val artistId: String,
    val playCount: Int,
    val totalPlayTimeMs: Long
)

/** One row of [EventTable.getPlaylistListeningTotals]. */
data class PlaylistListening(
    val playlistId: Long,
    val playCount: Int,
    val totalPlayTimeMs: Long
)

/** A recorded playlist identity, independent of the current library. */
data class PlaylistHistorySource(
    val sourceType: String,
    val sourceId: String,
    val sourceTitle: String?,
    val sourceThumbnail: String?,
    val lastPlayed: Long,
)
