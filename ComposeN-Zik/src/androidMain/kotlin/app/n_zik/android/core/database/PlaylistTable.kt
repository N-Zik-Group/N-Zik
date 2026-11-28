package app.n_zik.android.core.database

import android.database.SQLException
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Update
import androidx.room.Upsert
import app.n_zik.android.PINNED_PREFIX

import app.n_zik.android.enums.PlaylistSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.models.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take

data class PlaylistBookmarkState(
    val browseId: String,
    val isYoutubePlaylist: Boolean,
    val isAccountMirror: Boolean = false,
)

/** A bookmark candidate and whether its ownership was verified for the active account. */
data class MusicPlaylistBookmarkRow(
    @Embedded val playlist: Playlist,
    val isAccountMirror: Boolean,
)

@Dao
@RewriteQueriesToDropUnusedColumns
interface PlaylistTable {

    /**
     * @return list of songs that were mapped to at least 1 playlist
     */
    @Query("""
        SELECT DISTINCT S.*
        FROM SongPlaylistMap spm
        JOIN Song S ON S.id = spm.songId
        ORDER BY S.ROWID
        LIMIT :limit
    """)
    fun allSongs( limit: Int = Int.MAX_VALUE ): Flow<List<Song>>

    /**
     * @return list of songs that were mapped to at least 1 **pinned** playlist
     */
    @Query("""
        SELECT DISTINCT S.*
        FROM SongPlaylistMap spm
        JOIN Song S ON S.id = spm.songId
        JOIN Playlist P ON P.id = spm.playlistId
        WHERE P.name LIKE '$PINNED_PREFIX%' COLLATE NOCASE
        ORDER BY S.ROWID
        LIMIT :limit
    """)
    fun allPinnedSongs( limit: Int = Int.MAX_VALUE ): Flow<List<Song>>

    /**
     * @return list of songs that belong YouTube private playlist
     */
    @Query("""
        SELECT DISTINCT S.*
        FROM SongPlaylistMap spm
        JOIN Song S ON S.id = spm.songId
        JOIN Playlist P ON P.id = spm.playlistId
        WHERE P.isYoutubePlaylist
        ORDER BY S.ROWID
        LIMIT :limit
    """)
    fun allYTPlaylistSongs( limit: Int = Int.MAX_VALUE ): Flow<List<Song>>

    /**
     * @return all playlists from this table with number of songs they carry
     */
    @Query("""
        SELECT DISTINCT 
            *,
            (
                SELECT COUNT(songId)
                FROM SongPlaylistMap
                WHERE playlistId = id
            ) as songCount
        FROM Playlist
        ORDER BY ROWID
        LIMIT :limit
    """)
    fun allAsPreview( limit: Int = Int.MAX_VALUE ): Flow<List<PlaylistPreview>>

    /**
     * @return the total number of rows in this table
     */
    @Query("SELECT COUNT(*) FROM Playlist")
    suspend fun countAll(): Int

    /**
     * @param browseId of playlist to look for
     * @return [Playlist] that has [Playlist.browseId] matches [browseId]
     */
    @Query("SELECT DISTINCT * FROM Playlist WHERE browseId = :browseId")
    fun findByBrowseId( browseId: String ): Flow<Playlist?>

    @Query("SELECT * FROM Playlist WHERE browseId = :browseId")
    suspend fun findAllByBrowseId(browseId: String): List<Playlist>

    @Query("""
        SELECT Playlist.*, PlaylistSourceState.mirrorAccountKey IS NOT NULL AS isAccountMirror
        FROM Playlist LEFT JOIN PlaylistSourceState ON PlaylistSourceState.playlistId = Playlist.id
        WHERE Playlist.browseId IN (:browseIds) AND (
            PlaylistSourceState.mirrorAccountKey IS NULL OR (
                PlaylistSourceState.mirrorAccountKey = :accountKey AND PlaylistSourceState.mirrorPlaylistId = :remoteId
            )
        )
        ORDER BY isAccountMirror DESC, Playlist.isYoutubePlaylist DESC, Playlist.isEditable ASC, Playlist.id
    """)
    fun observeMusicBookmarkRows(browseIds: List<String>, accountKey: String?, remoteId: String): Flow<List<MusicPlaylistBookmarkRow>>

    @Query("""
        SELECT Playlist.browseId, Playlist.isYoutubePlaylist,
            PlaylistSourceState.mirrorAccountKey IS NOT NULL AS isAccountMirror
        FROM Playlist LEFT JOIN PlaylistSourceState ON PlaylistSourceState.playlistId = Playlist.id
        WHERE Playlist.browseId IN (:browseIds) AND (
            PlaylistSourceState.mirrorAccountKey IS NULL OR (
                PlaylistSourceState.mirrorAccountKey = :accountKey AND PlaylistSourceState.mirrorPlaylistId =
                    CASE WHEN substr(Playlist.browseId, 1, 2) = 'VL' THEN substr(Playlist.browseId, 3)
                         ELSE Playlist.browseId END
            )
        )
    """)
    fun getBookmarkStatesForPlaylists(browseIds: List<String>, accountKey: String? = null): Flow<List<PlaylistBookmarkState>>

    /**
     * @return [Playlist] that has [Playlist.name] equals to [playlistName], case-insensitive
     */
    @Query("""
        SELECT DISTINCT * 
        FROM Playlist 
        WHERE trim(name) COLLATE NOCASE = trim(:playlistName) COLLATE NOCASE
        LIMIT 1
    """)
    fun findByName( playlistName: String ): Flow<Playlist?>

    /**
     * @return playlist with id [playlistId]
     */
    @Query("SELECT * FROM Playlist WHERE id = :playlistId")
    fun findById( playlistId: Long ): Flow<Playlist?>

    /**
     * Inserts [playlist]; a conflict throws [SQLException] (inside a
     * transaction, the entire transaction rolls back). Use when the insert
     * must succeed for the transaction to continue.
     *
     * @return ROWID of the new record
     * @throws SQLException when there's a conflict
     */
    @Insert
    @Throws(SQLException::class)
    suspend fun insert( playlist: Playlist ): Long

    /** Inserts [playlist], silently skipping it when the row already exists (onConflict IGNORE). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore( playlist: Playlist )

    /** Inserts [playlist], replacing the existing row's columns when its primary key already exists. */
    @Upsert
    suspend fun upsert( playlist: Playlist )

    /**
     * Replaces the row with [playlist]; a conflict throws [SQLException]
     * (inside a transaction, the entire transaction rolls back).
     *
     * @throws SQLException when there's a conflict
     */
    @Update
    @Throws(SQLException::class)
    suspend fun update( playlist: Playlist ): Int

    /** Deletes [playlist]; returns the number of rows affected. */
    @Delete
    suspend fun delete( playlist: Playlist ): Int

    @Query("SELECT * FROM Playlist")
    suspend fun getAll(): List<Playlist>

    /**
     * @return whether a playlist with name [playlistName] exists in the database
     */
    @Query("""
        SELECT COUNT(*) > 0
        FROM Playlist
        WHERE name = :playlistName
    """)
    fun exists( playlistName: String ): Flow<Boolean>

    @Query("SELECT COUNT(*) > 0 FROM Playlist WHERE name = :playlistName")
    suspend fun existsDirect( playlistName: String ): Boolean

    /**
     * Toggles the [PINNED_PREFIX] on [Playlist.name]: unpinned → prefixed,
     * pinned → prefix removed. Returns the number of rows affected.
     */
    @Query("""
        UPDATE Playlist
        SET name = 
            CASE
                WHEN name LIKE '$PINNED_PREFIX%' THEN SUBSTR(name, LENGTH('$PINNED_PREFIX') + 1)
                ELSE '$PINNED_PREFIX' || name
            END
        WHERE id = :playlistId
    """)
    suspend fun togglePin( playlistId: Long ): Int

    /**
     * Set the explicit pin state of a playlist (PC bridge, contract §10.2, since 1.7):
     * `true` = pinned now, `false` = not pinned. Unlike [togglePin], the target state is
     * given directly and the write is idempotent (setting the current state changes
     * nothing).
     *
     * @param playlistId playlist identifier to update
     * @param pinned target pin state
     *
     * @return number of playlists updated by this operation
     */
    @Query("""
        UPDATE Playlist
        SET name = 
            CASE
                WHEN :pinned = 1 AND name NOT LIKE '$PINNED_PREFIX%' THEN '$PINNED_PREFIX' || name
                WHEN :pinned = 0 AND name LIKE '$PINNED_PREFIX%' THEN SUBSTR(name, LENGTH('$PINNED_PREFIX') + 1)
                ELSE name
            END
        WHERE id = :playlistId
    """)
    suspend fun pinState( playlistId: Long, pinned: Boolean ): Int

    @Query("UPDATE Playlist SET isAutoSync = NOT isAutoSync WHERE id = :playlistId")
    suspend fun toggleAutoSync( playlistId: Long ): Int

    @Query("SELECT isAutoSync FROM Playlist WHERE id = :playlistId")
    fun isAutoSync( playlistId: Long ): Flow<Boolean>

    @Query("UPDATE Playlist SET position = :position WHERE id = :playlistId")
    suspend fun updatePosition( playlistId: Long, position: Int ): Int

    @Query("""
        UPDATE Playlist
        SET browseId = :browseId,
            authorBrowseId = CASE WHEN browseId IS :browseId THEN authorBrowseId ELSE NULL END,
            authorName = CASE WHEN browseId IS :browseId THEN authorName ELSE NULL END
        WHERE id = :playlistId
    """)
    suspend fun updateBrowseId( playlistId: Long, browseId: String? ): Int

    @Query("""
        UPDATE Playlist
        SET authorBrowseId = COALESCE(:authorBrowseId, authorBrowseId), authorName = :authorName
        WHERE id = :playlistId AND browseId = :expectedBrowseId
    """)
    suspend fun updateSourceAuthor(
        playlistId: Long,
        expectedBrowseId: String,
        authorBrowseId: String?,
        authorName: String,
    ): Int

    @Query("UPDATE Playlist SET authorNameOverride = :authorName WHERE id = :playlistId")
    suspend fun updateAuthorNameOverride(playlistId: Long, authorName: String?): Int

    @Query("UPDATE Playlist SET name = :name WHERE id = :playlistId")
    suspend fun rename(playlistId: Long, name: String): Int

    //<editor-fold defaultstate="collapsed" desc="Sort as preview">
    @Query("""
        SELECT DISTINCT P.*, COUNT(spm.songId) as songCount
        FROM Playlist P
        LEFT JOIN SongPlaylistMap spm ON P.id = spm.playlistId
        LEFT JOIN (
            SELECT songId, SUM(playtime) AS listeningTime
            FROM Event GROUP BY songId
        ) E ON E.songId = spm.songId
        GROUP BY P.id
        ORDER BY COALESCE(SUM(E.listeningTime), 0) ASC, P.id ASC
        LIMIT :limit
    """)
    fun sortPreviewsByListeningTime( limit: Int = Int.MAX_VALUE ): Flow<List<PlaylistPreview>>

    @Query("""
        SELECT DISTINCT P.*, COUNT(spm.songId) as songCount
        FROM Playlist P
        LEFT JOIN SongPlaylistMap spm ON P.id = spm.playlistId
        LEFT JOIN (
            SELECT songId, COUNT(id) AS playCount
            FROM Event GROUP BY songId
        ) E ON E.songId = spm.songId
        GROUP BY P.id
        ORDER BY COALESCE(SUM(E.playCount), 0) ASC, P.id ASC
        LIMIT :limit
    """)
    fun sortPreviewsByPlayCount( limit: Int = Int.MAX_VALUE ): Flow<List<PlaylistPreview>>

    @Query("""
        SELECT DISTINCT 
            *,
            (
                SELECT COUNT(songId)
                FROM SongPlaylistMap
                WHERE playlistId = id
            ) as songCount
        FROM Playlist
        ORDER BY 
            CASE WHEN position = -1 THEN 1 ELSE 0 END ASC,
            CASE WHEN position = -1 THEN ROWID ELSE position END ASC
        LIMIT :limit
    """)
    fun sortPreviewsByPosition( limit: Int = Int.MAX_VALUE ): Flow<List<PlaylistPreview>>

    fun sortPreviewsByName( limit: Int = Int.MAX_VALUE ): Flow<List<PlaylistPreview>> =
        allAsPreview( limit ).map { list ->
            list.sortedBy { it.playlist.cleanName() }
        }

    fun sortPreviewsBySongCount( limit: Int = Int.MAX_VALUE ): Flow<List<PlaylistPreview>> =
        allAsPreview( limit ).map { list ->
            list.sortedBy( PlaylistPreview::songCount )
        }

    /**
     * All playlists as [PlaylistPreview], sorted by [sortBy] (a
     * [PlaylistSortBy] property) and [sortOrder] (alphabetical / numerical
     * direction), trimmed to [limit].
     *
     * @param sortBy which playlist property to sort by
     * @param sortOrder the sort direction
     * @param limit stop the query once the result count reaches this number
     */
    fun sortPreviews(
        sortBy: PlaylistSortBy,
        sortOrder: SortOrder,
        limit: Int = Int.MAX_VALUE
    ): Flow<List<PlaylistPreview>> = when( sortBy ) {
        PlaylistSortBy.ListeningTime -> sortPreviewsByListeningTime( limit )
        PlaylistSortBy.PlayCount              -> sortPreviewsByPlayCount()
        PlaylistSortBy.OnDevice, PlaylistSortBy.Name         -> sortPreviewsByName()
        PlaylistSortBy.DateAdded    -> allAsPreview()       // Already sorted by ROWID
        PlaylistSortBy.SongCount    -> sortPreviewsBySongCount()
        PlaylistSortBy.Custom       -> sortPreviewsByPosition( limit )
    }.map( sortOrder::applyTo ).take( limit )
    //</editor-fold>

    @Query("SELECT id FROM Playlist WHERE browseId = 'SPOTIFY_IMPORT' OR browseId = 'RIPLAY_IMPORT' OR browseId LIKE '%_HOMESONGS'")
    fun importPlaylistIds(): Flow<List<Long>>
}

