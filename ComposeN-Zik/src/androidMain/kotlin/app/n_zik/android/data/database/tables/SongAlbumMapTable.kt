package app.n_zik.android.data.database.tables

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Upsert
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongAlbumMap
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import kotlinx.coroutines.flow.Flow

@Dao
@RewriteQueriesToDropUnusedColumns
interface SongAlbumMapTable {

    /** Upsert [songAlbumMap] rows (insert, or replace on primary key). */
    @Upsert
    suspend fun upsert( songAlbumMap: List<SongAlbumMap> )

    /** Remove all songs belonging to album [albumId]. @return number of rows affected. */
    @Query("DELETE FROM SongAlbumMap WHERE albumId = :albumId")
    suspend fun clear( albumId: String ): Int

    /** Delete all mappings whose song no longer exists in `Song`. @return rows affected. */
    @Query("""
        DELETE FROM SongAlbumMap 
        WHERE songId NOT IN (
            SELECT DISTINCT id
            FROM Song
        )
    """)
    suspend fun clearGhostMaps(): Int

    /** All [Song]s mapped to album [albumId], sorted by position in the album, up to [limit]. */
    @Query("""
        SELECT Song.*
        FROM SongAlbumMap
        JOIN Song ON id = songId
        WHERE albumId = :albumId
        ORDER BY SongAlbumMap.position
        LIMIT :limit
    """)
    fun allSongsOf( albumId: String, limit: Int = Int.MAX_VALUE ): Flow<List<Song>>

    @Query("SELECT DISTINCT Song.* FROM SongAlbumMap JOIN Song ON id = songId WHERE albumId = :albumId ORDER BY SongAlbumMap.position LIMIT :limit")
    suspend fun allSongsOfDirect( albumId: String, limit: Int = Int.MAX_VALUE ): List<Song>

    /** Reads album tracks in their existing position order. */
    @Query("""
        SELECT M.albumId AS parentId, S.*
        FROM SongAlbumMap M JOIN Song S ON S.id = M.songId
        WHERE M.albumId IN (:albumIds)
        ORDER BY M.albumId, M.position
    """)
    suspend fun songsForHomeAlbums(albumIds: List<String>): List<HomeParentSong>

    /** Finds a missing cover without hydrating each album's tracks. */
    @Query("""
        SELECT S.thumbnailUrl
        FROM SongAlbumMap M JOIN Song S ON S.id = M.songId
        WHERE M.albumId = :albumId
        GROUP BY S.thumbnailUrl
        ORDER BY COUNT(*) DESC, MIN(M.position)
        LIMIT 1
    """)
    suspend fun mostCommonCover(albumId: String): String?

    /**
     * @param artistId of artist to look for
     *
     * @return every [Album] that contains at least one song mapped to the
     * artist — the album-level copies that a rename of the artist row must
     * reach (synchronous, usable inside a transaction)
     */
    @Query("""
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap SAM ON SAM.albumId = A.id
        JOIN Song S ON S.id = SAM.songId
        JOIN SongArtistMap SA ON SA.songId = S.id
        WHERE SA.artistId = :artistId
    """)
    suspend fun albumsOfArtistDirect( artistId: String ): List<Album>

    /**
     * All songs of the album ranked by play time (desc), i.e. the album's
     * tracklist reordered by popularity instead of disc position.
     */
    @Query("""
        SELECT DISTINCT Song.*
        FROM SongAlbumMap
        JOIN Song ON id = songId
        WHERE albumId = :albumId
        ORDER BY Song.totalPlayTimeMs DESC
        LIMIT :limit
    """)
    suspend fun getTopSongsOfDirect( albumId: String, limit: Int = Int.MAX_VALUE ): List<Song>

    /**
     * @return [Album] that the song belongs to
     */
    @Query("""
        SELECT A.*
        FROM Album A
        JOIN SongAlbumMap SAM ON SAM.albumId = A.id
        WHERE SAM.songId = :songId
        ORDER BY substr(SAM.albumId, 1, 19) = 'LOCAL_ALBUM_DEVICE_', SAM.rowid
        LIMIT :limit
    """)
    fun findAlbumOf( songId: String, limit: Int = Int.MAX_VALUE ): Flow<Album?>

    /**
     * @return every [Album] that the song belongs to (synchronous, usable
     * inside a transaction) - a song mapped to several albums yields every
     * distinct album row, not one arbitrary mapping (the previous `LIMIT 1`
     * picked a nondeterministic album when a song was mapped twice)
     */
    @Query("""
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap SAM ON SAM.albumId = A.id
        WHERE SAM.songId = :songId
    """)
    suspend fun findAlbumsOfDirect( songId: String ): List<Album>

    @Query("""
        SELECT A.* FROM Album A JOIN SongAlbumMap M ON A.id = M.albumId
        WHERE M.songId = :songId ORDER BY M.rowid
    """)
    fun findAlbumsOf(songId: String): Flow<List<Album>>

    @Query("""
        SELECT position FROM SongAlbumMap
        WHERE songId = :songId
        ORDER BY substr(albumId, 1, 19) = 'LOCAL_ALBUM_DEVICE_', rowid
        LIMIT 1
    """)
    fun findPositionOf( songId: String ): Flow<Int?>

    @Query("""
        INSERT OR IGNORE INTO SongAlbumMap ( songId, albumId, position )
        VALUES( 
            :songId,
            :albumId,
            CASE
                WHEN :position < 0 THEN COALESCE(
                    (
                        SELECT MAX(position) + 1 
                        FROM SongAlbumMap 
                        WHERE albumId = :albumId
                    ), 
                    0
                )
                ELSE :position 
            END
        )
    """)
    suspend fun map( songId: String, albumId: String, position: Int = -1 )

    @Query("SELECT * FROM SongAlbumMap WHERE substr(albumId, 1, 12) = 'LOCAL_ALBUM_'")
    suspend fun deviceAlbumPairsDirect(): List<SongAlbumMap>

    /**
     * Delete the source song's links to every album that the target song already holds, so a
     * following [updateSongId] cannot violate the (songId, albumId) primary key.
     *
     * Must be called inside the same transaction as [updateSongId], before it, when merging
     * the source song into an existing target: the target's own rows are kept — including
     * their [SongAlbumMap.position], so the track position curated on the target wins over
     * the source's — and the merge yields the union of both songs' album mappings (no pair
     * lost, no duplicate created, no orphaned source row left behind).
     *
     * @param oldId the source song whose mappings are redirected
     * @param newId the target song that receives the redirection
     * @return number of rows affected by this operation
     */
    @Query("""
        DELETE FROM SongAlbumMap
        WHERE songId = :oldId
        AND albumId IN ( SELECT albumId FROM SongAlbumMap WHERE songId = :newId )
    """)
    suspend fun clearConflictingPairs(oldId: String, newId: String): Int

    @Query("UPDATE SongAlbumMap SET songId = :newId WHERE songId = :oldId")
    suspend fun updateSongId(oldId: String, newId: String)

    // The target's existing position wins when this song is already linked to both albums.
    @Query("UPDATE OR IGNORE SongAlbumMap SET albumId = :newId WHERE albumId = :oldId")
    suspend fun updateAlbumId(oldId: String, newId: String)

    /**
     * Delete all mappings for a specific song
     *
     * @param songId the song ID to delete mappings for
     * @return number of rows affected by this operation
     */
    @Query("DELETE FROM SongAlbumMap WHERE songId = :songId")
    suspend fun deleteBySongId(songId: String): Int

    @Query("SELECT position FROM SongAlbumMap WHERE songId = :songId AND albumId = :albumId")
    suspend fun findPairPosition(songId: String, albumId: String): Int?

    @Query("DELETE FROM SongAlbumMap WHERE songId = :songId AND albumId = :albumId")
    suspend fun deletePairDirect(songId: String, albumId: String): Int

    /**
     * Read-only, for the PC bridge (contract §1.1 `Album.trackCount`).
     *
     * @return the number of songs mapped to each album that has at least one
     */
    @Query("""
        SELECT sam.albumId AS id, COUNT(DISTINCT sam.songId) AS count
        FROM SongAlbumMap sam
        JOIN Song S ON S.id = sam.songId
        GROUP BY sam.albumId
    """)
    suspend fun songCountsDirect(): List<SongCount>

    @Query("""
        SELECT sam.albumId AS id, COUNT(DISTINCT sam.songId) AS count
        FROM SongAlbumMap sam
        JOIN Song S ON S.id = sam.songId
        WHERE instr(S.id, :localKeyPrefix) = 0
        GROUP BY sam.albumId
    """)
    fun observeNonDeviceSongCounts(localKeyPrefix: String = LOCAL_KEY_PREFIX): Flow<List<SongCount>>

    /** Removes dependent rows for the selected songs. */
    @Query("DELETE FROM SongAlbumMap WHERE songId IN (:ids)")
    suspend fun deleteBySongIds(ids: List<String>): Int

    /** Returns only links whose target album exists. */
    @Query("SELECT M.* FROM SongAlbumMap M JOIN Album A ON A.id = M.albumId WHERE M.songId IN (:ids)")
    suspend fun existingAlbumLinks(ids: List<String>): List<SongAlbumMap>

    /** Includes only mapped songs, in album order. */
    @Query(
        """
        SELECT M.* FROM SongAlbumMap M JOIN Song S ON S.id = M.songId
        WHERE M.albumId IN (:ids) ORDER BY M.albumId, M.position
        """,
    )
    suspend fun existingSongLinks(ids: List<String>): List<SongAlbumMap>
}

/** Number of songs mapped to the album or artist [id]; see [SongAlbumMapTable.songCountsDirect]. */
data class SongCount(
    val id: String,
    val count: Int
)

/** A parent ID alongside one song in the original order of its parent. */
data class HomeParentSong(val parentId: String, @Embedded val song: Song)
