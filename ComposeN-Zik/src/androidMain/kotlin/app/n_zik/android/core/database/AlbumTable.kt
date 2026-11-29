package app.n_zik.android.core.database

import android.database.SQLException
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Update
import androidx.room.Upsert
import app.n_zik.android.core.ondevice.DEVICE_ALBUM_PREFIX
import app.n_zik.android.enums.AlbumSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take

data class AlbumBookmarkState(
    val albumId: String,
    val bookmarkState: Boolean?
)

@Dao
@RewriteQueriesToDropUnusedColumns
interface AlbumTable {

    /**
     * @return all records from this table
     */
    @Query("SELECT DISTINCT * FROM Album LIMIT :limit")
    fun all( limit: Int = Int.MAX_VALUE ): Flow<List<Album>>

    /**
     * @return the total number of rows in this table
     */
    @Query("SELECT COUNT(*) FROM Album")
    suspend fun countAll(): Int

    /**
     * @return all albums from this table that are bookmarked by user
     */
    @Query("""
        SELECT DISTINCT *
        FROM Album
        WHERE bookmarkedAt IS NOT NULL
        ORDER BY ROWID
        LIMIT :limit
    """)
    fun allBookmarked( limit: Int = Int.MAX_VALUE ): Flow<List<Album>>

    /**
     * @return albums that have their songs mapped to at least 1 playlist
     */
    @Query("""
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        WHERE S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL OR S.id LIKE 'local:%'
        ORDER BY A.ROWID
        LIMIT :limit
    """)
    fun allInLibrary( limit: Int = Int.MAX_VALUE ): Flow<List<Album>>

    /**
     * @return all songs of bookmarked albums
     */
    @Query("""
        SELECT DISTINCT S.*
        FROM SongAlbumMap sam
        JOIN Album A ON A.id = sam.albumId
        JOIN Song S ON S.id = sam.songId
        WHERE A.bookmarkedAt IS NOT NULL
        ORDER BY S.ROWID
        LIMIT :limit
    """)
    fun allSongsInBookmarked( limit: Int = Int.MAX_VALUE ): Flow<List<Song>>

    /**
     * @return all songs of albums in library (not just bookmarked)
     */
    @Query("""
        SELECT DISTINCT S.*
        FROM SongAlbumMap sam
        JOIN Album A ON A.id = sam.albumId
        JOIN Song S ON S.id = sam.songId
        WHERE A.id IN (
            SELECT DISTINCT A2.id
            FROM Album A2
            JOIN SongAlbumMap sam2 ON sam2.albumId = A2.id
            JOIN Song S2 ON S2.id = sam2.songId
            WHERE S2.totalPlayTimeMs >= 1 OR S2.likedAt IS NOT NULL OR S2.id LIKE 'local:%'
        )
        ORDER BY S.ROWID
        LIMIT :limit
    """)
    fun allSongsInLibrary( limit: Int = Int.MAX_VALUE ): Flow<List<Song>>

    /**
     * @param albumId of album to look for
     * @return [Album] that has [Album.id] matches [albumId]
     */
    @Query("SELECT DISTINCT * FROM Album WHERE id = :albumId")
    fun findById( albumId: String ): Flow<Album?>

    @Query("SELECT DISTINCT * FROM Album WHERE id = :albumId")
    suspend fun findByIdDirect( albumId: String ): Album?

    @Query("SELECT * FROM Album WHERE substr(id, 1, 12) = 'LOCAL_ALBUM_' ORDER BY id")
    suspend fun deviceAlbumsDirect(): List<Album>

    /**
     * @return [Album] that has song with id [songId]
     */
    @Query("""
        SELECT Album.*
        FROM SongAlbumMap 
        JOIN Album ON id = albumId
        WHERE songId = :songId
        ORDER BY substr(albumId, 1, 19) = 'LOCAL_ALBUM_DEVICE_', SongAlbumMap.rowid
        LIMIT 1
    """)
    fun findBySongId( songId: String ): Flow<Album?>

    @Query("""
        SELECT A.* FROM Album A JOIN SongAlbumMap SAM ON SAM.albumId = A.id
        WHERE SAM.songId = :songId
        ORDER BY substr(SAM.albumId, 1, 19) = 'LOCAL_ALBUM_DEVICE_', SAM.rowid LIMIT 1
    """)
    suspend fun findBySongIdDirect( songId: String ): Album?

    /**
     * @param mbId of a MusicBrainz release group
     * @return [Album] that has [Album.mbId] matches [mbId]
     */
    @Query("SELECT DISTINCT * FROM Album WHERE mbId = :mbId LIMIT 1")
    suspend fun getByMbId( mbId: String ): Album?

    /**
     * @param albumId of a YouTube album
     * @return [Album] that has [Album.youtubeAlbumId] matches [albumId]
     */
    @Query("SELECT DISTINCT * FROM Album WHERE youtubeAlbumId = :albumId LIMIT 1")
    suspend fun getByYoutubeAlbumId( albumId: String ): Album?

    /**
     * @return bookmarked or in-library albums that still have no MusicBrainz metadata
     */
    @Query("""
        SELECT DISTINCT *
        FROM Album
        WHERE mbId IS NULL
        AND title IS NOT NULL
        AND authorsText IS NOT NULL
        AND (
            bookmarkedAt IS NOT NULL
            OR id IN (
                SELECT DISTINCT A2.id
                FROM Album A2
                JOIN SongAlbumMap sam2 ON sam2.albumId = A2.id
                JOIN Song S2 ON S2.id = sam2.songId
                WHERE S2.totalPlayTimeMs >= 1 OR S2.likedAt IS NOT NULL OR S2.id LIKE 'local:%'
            )
        )
        ORDER BY
            CASE WHEN bookmarkedAt IS NULL THEN 1 ELSE 0 END ASC,
            bookmarkedAt DESC
        LIMIT :limit
    """)
    suspend fun albumsWithoutMbData( limit: Int ): List<Album>

    /**
     * @return all other albums of the given artist name (excluding the given album)
     */
    @Query("""
        SELECT DISTINCT *
        FROM Album
        WHERE authorsText = :artistName COLLATE NOCASE
        AND id != :albumId
        AND title IS NOT NULL
        ORDER BY originalYear ASC NULLS LAST, title COLLATE NOCASE
        LIMIT :limit
    """)
    suspend fun getOtherAlbumsByArtistName( artistName: String, albumId: String, limit: Int ): List<Album>

    /** Inserts [album], silently skipping it when the row already exists (onConflict IGNORE). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore( album: Album )

    /** Replaces the row with [album] (onConflict REPLACE). */
    @Update(onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateReplace( album: Album )

    /** Replaces each existing row with its [albums] entry (onConflict REPLACE). */
    @Update(onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateReplace( albums: List<Album> )

    /** Inserts [album], replacing the existing row's columns when its primary key already exists. */
    @Upsert
    suspend fun upsert( album: Album )

    @Query("""
        UPDATE Album SET
            title = :title,
            thumbnailUrl = :thumbnailUrl,
            year = :year,
            authorsText = :authorsText,
            shareUrl = :shareUrl,
            isYoutubeAlbum = :isYoutubeAlbum,
            position = :position,
            lastFetch = :lastFetch
        WHERE id = :id
    """)
    suspend fun updateMetadata(
        id: String,
        title: String?,
        thumbnailUrl: String?,
        year: String?,
        authorsText: String?,
        shareUrl: String?,
        isYoutubeAlbum: Boolean,
        position: Int,
        lastFetch: Long?
    ): Int

    @Query("""
        INSERT OR IGNORE INTO Album (id, title, thumbnailUrl, year, authorsText, shareUrl, timestamp, isYoutubeAlbum, position, lastFetch)
        VALUES (:id, :title, :thumbnailUrl, :year, :authorsText, :shareUrl, :timestamp, :isYoutubeAlbum, :position, :lastFetch)
    """)
    suspend fun insertMetadata(
        id: String,
        title: String?,
        thumbnailUrl: String?,
        year: String?,
        authorsText: String?,
        shareUrl: String?,
        timestamp: Long,
        isYoutubeAlbum: Boolean,
        position: Int,
        lastFetch: Long?
    ): Long

    /**
     * Attempt to write the list of [Album] to database.
     *
     * If record exist (determined by its primary key),
     * existing record's columns will be replaced
     * by provided data.
     *
     * @param albums list of [Album] to insert to database
     */
    @Upsert
    suspend fun upsert( albums: List<Album> )

    /**
     * @return whether [Album] with id [albumId] is bookmarked,
     * if album doesn't exist, return default value - `false`
     */
    @Query("""
        SELECT 
            CASE
                WHEN bookmarkedAt IS NOT NULL THEN 1   
                ELSE 0
            END
        FROM Album
        WHERE id = :albumId 
    """)
    fun isBookmarked( albumId: String ): Flow<Boolean>

    /**
     * Toggles [Album.bookmarkedAt]: not bookmarked → current time (millis),
     * bookmarked → NULL. Returns the number of rows updated.
     */
    @Query("""
        UPDATE Album
        SET bookmarkedAt = 
            CASE 
                WHEN bookmarkedAt IS NULL THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END,
            lastFetch = 
            CASE 
                WHEN bookmarkedAt IS NULL THEN NULL
                ELSE lastFetch
            END
        WHERE id = :albumId
    """)
    suspend fun toggleBookmark( albumId: String ): Int

    /**
     * Set the explicit bookmark state of an album (PC bridge, contract §10.2, since 1.7):
     * `true` = bookmarked now, `false` = not bookmarked. Unlike [toggleBookmark], the target
     * state is given directly, a bookmark also removes any dislike, and the write is
     * idempotent (setting the current state changes nothing).
     *
     * @param albumId album identifier to update its [Album.bookmarkedAt]
     * @param bookmarked target bookmark state
     */
    @Query("""
        UPDATE Album
        SET bookmarkedAt = 
            CASE 
                WHEN :bookmarked = 1 THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END,
            dislikedAt = 
            CASE 
                WHEN :bookmarked = 1 THEN NULL
                ELSE dislikedAt
            END,
            lastFetch = 
            CASE 
                WHEN :bookmarked = 1 AND bookmarkedAt IS NULL THEN NULL
                ELSE lastFetch
            END
        WHERE id = :albumId
    """)
    suspend fun bookmarkState( albumId: String, bookmarked: Boolean ): Int

    /**
     * Set the explicit like state of an album (PC bridge, contract §10.2, since 1.7.2):
     * [bookmarked] and [disliked] are mutually exclusive target flags — both `false` is the
     * neutral state. Same result as the phone's own writes ([rotateLikeState],
     * [bookmarkState]); the write is idempotent.
     *
     * @param albumId album identifier to update its [Album.bookmarkedAt] / [Album.dislikedAt]
     * @param bookmarked target bookmark state
     * @param disliked target dislike state
     */
    @Query("""
        UPDATE Album
        SET bookmarkedAt =
            CASE
                WHEN :bookmarked = 1 THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END,
            dislikedAt =
            CASE
                WHEN :disliked = 1 THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END
        WHERE id = :albumId
    """)
    suspend fun likeState( albumId: String, bookmarked: Boolean, disliked: Boolean ): Int

    /**
     * Rotate like state for an album: neutral → bookmarked → disliked → neutral
     * - neutral (NULL) → bookmarked (bookmarkedAt = timestamp) = "bookmark"
     * - bookmarked (bookmarkedAt > 0) → disliked (dislikedAt = timestamp) = "dislike"
     * - disliked (dislikedAt > 0) → neutral (NULL) = "remove dislike"
     *
     * @param albumId of album to be updated
     * @return number of rows affected
     */
    @Query("""
        UPDATE Album
        SET
            bookmarkedAt = CASE
                WHEN dislikedAt IS NULL AND bookmarkedAt IS NULL THEN strftime('%s', 'now') * 1000
                WHEN dislikedAt IS NULL THEN NULL
                ELSE NULL
            END,
            dislikedAt = CASE
                WHEN dislikedAt IS NULL AND bookmarkedAt IS NOT NULL THEN strftime('%s', 'now') * 1000
                WHEN dislikedAt IS NOT NULL THEN NULL
                ELSE NULL
            END,
            lastFetch = CASE
                WHEN dislikedAt IS NULL AND bookmarkedAt IS NULL THEN NULL
                ELSE lastFetch
            END
        WHERE id = :albumId
    """)
    suspend fun rotateLikeState( albumId: String ): Int

    /**
     * Reset the album-page fetch TTL ([Album.lastFetch] → NULL) so the next
     * playback re-fetches the album page. Called by the song « Update »
     * action: the song's metadata was just refreshed, so the cached album
     * page is stale.
     *
     * @param albumId album to have its fetch TTL reset
     *
     * @return number of albums affected by this operation
     */
    @Query("UPDATE Album SET lastFetch = NULL WHERE id = :albumId")
    suspend fun resetFetchTtl( albumId: String ): Int

    /**
     * @return like state of album: true = bookmarked, false = disliked, null = neutral
     */
    @Query("""
        SELECT CASE
            WHEN dislikedAt IS NOT NULL THEN 0
            WHEN bookmarkedAt IS NOT NULL THEN 1
            ELSE NULL
        END
        FROM Album
        WHERE id = :albumId
    """)
    fun likeState( albumId: String ): Flow<Boolean?>

    @Query("""
        SELECT id as albumId,
            CASE
                WHEN dislikedAt IS NOT NULL THEN 0
                WHEN bookmarkedAt IS NOT NULL THEN 1
                ELSE NULL
            END as bookmarkState
        FROM Album
        WHERE id IN (:albumIds)
    """)
    fun getBookmarkStatesForAlbums( albumIds: List<String> ): Flow<List<AlbumBookmarkState>>

    /**
     * Toggle dislike state for an album.
     *
     * - If neutral (null) -> set to disliked (current timestamp)
     * - If disliked -> set to neutral (null)
     *
     * @param albumId of album to be updated
     * @return number of rows affected
     */
    @Query("""
        UPDATE Album
        SET dislikedAt =
            CASE
                WHEN dislikedAt IS NULL THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END
        WHERE id = :albumId
    """)
    suspend fun toggleDislike( albumId: String ): Int

    @Query("UPDATE Album SET dislikedAt = NULL WHERE id = :id AND dislikedAt IS NOT NULL")
    suspend fun removeDislike(id: String): Int

    @Query("UPDATE Album SET dislikedAt = NULL WHERE dislikedAt IS NOT NULL")
    suspend fun clearAllDisliked(): Int

    /**
     * @return whether [Album] with id [albumId] is disliked
     */
    @Query("""
        SELECT COALESCE(
            (
                SELECT 1
                FROM Album
                WHERE id = :albumId
                AND dislikedAt IS NOT NULL
            ),
            0
        )
    """)
    fun isDisliked( albumId: String ): Flow<Boolean>

    /**
     * @return all disliked albums
     */
    @Query("""
        SELECT DISTINCT *
        FROM Album
        WHERE dislikedAt IS NOT NULL
        ORDER BY dislikedAt DESC
        LIMIT :limit
    """)
    fun allDisliked( limit: Int = Int.MAX_VALUE ): Flow<List<Album>>

    @Query("""
        SELECT A.* FROM Album A
        LEFT JOIN SongAlbumMap M ON M.albumId = A.id
        WHERE A.dislikedAt IS NOT NULL
        GROUP BY A.id
        ORDER BY COUNT(M.songId), A.id
    """)
    fun sortDislikedBySongCount(): Flow<List<Album>>

    @Query("""
        SELECT A.* FROM Album A
        LEFT JOIN SongAlbumMap M ON M.albumId = A.id
        LEFT JOIN Event E ON E.songId = M.songId
        WHERE A.dislikedAt IS NOT NULL
        GROUP BY A.id
        ORDER BY CASE WHEN :byPlayCount THEN COUNT(E.id) ELSE COALESCE(SUM(E.playtime), 0) END, A.id
    """)
    fun sortDislikedByPlayback(byPlayCount: Boolean): Flow<List<Album>>

    @Query("""
        SELECT M.albumId, S.durationText FROM SongAlbumMap M
        JOIN Album A ON A.id = M.albumId
        JOIN Song S ON S.id = M.songId
        WHERE A.dislikedAt IS NOT NULL
    """)
    fun dislikedAlbumTrackDurations(): Flow<List<DislikedAlbumTrackDuration>>

    /**
     * @param albumId identifier of [Album]
     * @param thumbnailUrl new url to thumbnail
     *
     * @return number of albums affected by this operation
     */
    @Query("UPDATE Album SET thumbnailUrl = :thumbnailUrl WHERE id = :albumId")
    suspend fun updateCover( albumId: String, thumbnailUrl: String ): Int

    /** Fills an absent cover while preserving concurrent edits. */
    @Query("UPDATE Album SET thumbnailUrl = :url WHERE id = :id AND thumbnailUrl IS NULL")
    suspend fun fillMissingCover(id: String, url: String)

    /**
     * @param albumId identifier of [Album]
     * @param authors name(s) of people who made this song
     *
     * @return number of albums affected by this operation
     */
    @Query("UPDATE Album SET authorsText = :authors WHERE id = :albumId")
    suspend fun updateAuthors( albumId: String, authors: String ): Int

    /**
     * @param albumId identifier of [Album]
     * @param title new name of this album
     *
     * @return number of albums affected by this operation
     */
    @Query("UPDATE Album SET title = :title WHERE id = :albumId")
    suspend fun updateTitle( albumId: String, title: String ): Int

    @Query("UPDATE Album SET position = :position WHERE id = :albumId")
    suspend fun updatePosition( albumId: String, position: Int ): Int

    /**
     * Delete all albums that have no songs mapped to them
     * (orphaned albums after songs were deleted)
     *
     * @return number of rows affected by this operation
     */
    @Query("""
        DELETE FROM Album 
        WHERE id NOT IN (
            SELECT DISTINCT albumId
            FROM SongAlbumMap
        )
        AND bookmarkedAt IS NULL
    """)
    suspend fun deleteOrphaned(): Int

    @Query("DELETE FROM Album WHERE id = :id")
    suspend fun deleteById(id: String): Int

    //<editor-fold defaultstate="collapsed" desc="Sort bookmarked">
    @Query("""
        SELECT DISTINCT *
        FROM Album
        WHERE bookmarkedAt IS NOT NULL
        ORDER BY 
            CASE WHEN position = -1 THEN 1 ELSE 0 END ASC,
            CASE WHEN position = -1 THEN ROWID ELSE position END ASC
        LIMIT :limit
    """)
    fun sortBookmarkedByPosition( limit: Int = Int.MAX_VALUE ): Flow<List<Album>>
    fun sortBookmarkedByTitle( limit: Int = Int.MAX_VALUE ): Flow<List<Album>> =
        allBookmarked( limit ).map { list ->
            list.sortedBy( Album::cleanTitle )
        }

    fun sortBookmarkedByYear( limit: Int = Int.MAX_VALUE ): Flow<List<Album>> =
        allBookmarked( limit ).map { list ->
            list.sortedBy( Album::year )
        }

    fun sortBookmarkedByArtist( limit: Int = Int.MAX_VALUE ): Flow<List<Album>> =
        allBookmarked( limit ).map { list ->
            list.sortedBy( Album::cleanAuthorsText )
        }

    @Query("""
        SELECT DISTINCT A.* 
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id 
        WHERE A.bookmarkedAt IS NOT NULL
        GROUP BY A.id
        ORDER BY COUNT(sam.songId) ASC
        LIMIT :limit
    """)
    fun sortBookmarkedBySongsCount( limit: Int = Int.MAX_VALUE ): Flow<List<Album>>

    @Query("""
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE A.bookmarkedAt IS NOT NULL
            AND (E.id IS NOT NULL OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*'))
        GROUP BY A.id
        ORDER BY COALESCE(SUM(E.playtime), 0) ASC
        LIMIT :limit
    """)
    fun sortBookmarkedByListeningTime(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    @Query("""
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE A.bookmarkedAt IS NOT NULL
            AND (E.id IS NOT NULL OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*'))
        GROUP BY A.id
        ORDER BY COUNT(E.id) ASC
        LIMIT :limit
    """)
    fun sortBookmarkedByPlayCount(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    @Query("""
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        WHERE A.bookmarkedAt IS NOT NULL
        GROUP BY A.id
        ORDER BY SUM(
            CASE 
                WHEN S.durationText LIKE '%:%:%' THEN (
                    (SUBSTR(S.durationText, 1, INSTR(S.durationText, ':') - 1) * 3600) + 
                    (SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1, INSTR(SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1), ':') - 1) * 60) + 
                    SUBSTR(S.durationText, INSTR(S.durationText, ':') + INSTR(SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1), ':') + 1)
                )
                ELSE (
                    (SUBSTR(S.durationText, 1, INSTR(S.durationText, ':') - 1) * 60) + 
                    (SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1))
                )
            END 
        ) ASC
        LIMIT :limit
    """)
    // Duration conversion is baked into SQL syntax to reduce code complexity
    // at the cost of unfriendly syntax, potentially makes it harder to maintain or reuse.
    fun sortBookmarkedByDuration( limit: Int = Int.MAX_VALUE ): Flow<List<Album>>

    /**
     * All bookmarked albums, sorted by [sortBy] (an [AlbumSortBy] property)
     * and [sortOrder] (alphabetical / numerical direction), trimmed to [limit].
     *
     * @param sortBy which album property to sort by
     * @param sortOrder the sort direction
     * @param limit stop the query once the result count reaches this number
     */
    fun sortBookmarked(
        sortBy: AlbumSortBy,
        sortOrder: SortOrder,
        limit: Int = Int.MAX_VALUE,
        includeDeviceGroups: Boolean = false,
    ): Flow<List<Album>> = when( sortBy ) {
        AlbumSortBy.OnDevice, AlbumSortBy.Title       -> sortBookmarkedByTitle()
        AlbumSortBy.Year        -> sortBookmarkedByYear()
        AlbumSortBy.DateAdded   -> allBookmarked()       // Already sorted by ROWID
        AlbumSortBy.Artist      -> sortBookmarkedByArtist()
        AlbumSortBy.Songs       -> sortBookmarkedBySongsCount()
        AlbumSortBy.Duration    -> sortBookmarkedByDuration()
        AlbumSortBy.PlayCount   -> sortBookmarkedByPlayCount(limit, includeDeviceGroups)
        AlbumSortBy.ListeningTime -> sortBookmarkedByListeningTime(limit, includeDeviceGroups)
        AlbumSortBy.Custom      -> sortBookmarkedByPosition( limit )
    }.map( sortOrder::applyTo ).take( limit )
    //</editor-fold>

    //<editor-fold defaultstate="collapsed" desc="Sort albums in library">
    @Query("""
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        WHERE S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL
            OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*' AND S.id LIKE 'local:%')
        ORDER BY 
            CASE WHEN A.position = -1 THEN A.ROWID ELSE A.position END ASC
        LIMIT :limit
    """)
    fun sortInLibraryByPosition(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    fun sortInLibraryByTitle( limit: Int = Int.MAX_VALUE ): Flow<List<Album>> =
        allInLibrary( limit ).map { list ->
            list.sortedBy( Album::cleanTitle )
        }

    fun sortInLibraryByYear( limit: Int = Int.MAX_VALUE ): Flow<List<Album>> =
        allInLibrary( limit ).map { list ->
            list.sortedBy( Album::year )
        }

    fun sortInLibraryByArtist( limit: Int = Int.MAX_VALUE ): Flow<List<Album>> =
        allInLibrary( limit ).map { list ->
            list.sortedBy( Album::cleanAuthorsText )
        }

    @Query("""
        SELECT DISTINCT A.*
        FROM Song S
        JOIN SongAlbumMap sam ON sam.songId = S.id
        JOIN Album A ON A.id = sam.albumId
        WHERE S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL
            OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*' AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY COUNT(sam.songId) ASC
        LIMIT :limit
    """)
    fun sortInLibraryBySongsCount(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    @Query("""
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE ((S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL) AND E.id IS NOT NULL)
            OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*' AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY COALESCE(SUM(E.playtime), 0) ASC
        LIMIT :limit
    """)
    fun sortInLibraryByListeningTime(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    @Query("""
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE ((S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL) AND E.id IS NOT NULL)
            OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*' AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY COUNT(E.id) ASC
        LIMIT :limit
    """)
    fun sortInLibraryByPlayCount(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    @Query("""
        SELECT DISTINCT A.*
        FROM Song S
        JOIN SongAlbumMap sam ON sam.songId = S.id
        JOIN Album A ON A.id = sam.albumId
        WHERE S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL
            OR (:includeDeviceGroups AND A.id GLOB '$DEVICE_ALBUM_PREFIX*' AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY SUM(
            CASE 
                WHEN S.durationText LIKE '%:%:%' THEN (
                    (SUBSTR(S.durationText, 1, INSTR(S.durationText, ':') - 1) * 3600) + 
                    (SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1, INSTR(SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1), ':') - 1) * 60) + 
                    SUBSTR(S.durationText, INSTR(S.durationText, ':') + INSTR(SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1), ':') + 1)
                )
                ELSE (
                    (SUBSTR(S.durationText, 1, INSTR(S.durationText, ':') - 1) * 60) + 
                    (SUBSTR(S.durationText, INSTR(S.durationText, ':') + 1))
                )
            END 
        ) ASC
        LIMIT :limit
    """)
    fun sortInLibraryByDuration(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    /**
     * All albums whose songs are mapped to at least one library playlist, sorted
     * by [sortBy] (an [AlbumSortBy] property) and [sortOrder] (alphabetical /
     * numerical direction), trimmed to [limit].
     *
     * @param sortBy which album property to sort by
     * @param sortOrder the sort direction
     * @param limit stop the query once the result count reaches this number
     */
    fun sortInLibrary(
        sortBy: AlbumSortBy,
        sortOrder: SortOrder,
        limit: Int = Int.MAX_VALUE,
        includeDeviceGroups: Boolean = false,
    ): Flow<List<Album>> = when( sortBy ) {
        AlbumSortBy.OnDevice, AlbumSortBy.Title       -> sortInLibraryByTitle()
        AlbumSortBy.Year        -> sortInLibraryByYear()
        AlbumSortBy.DateAdded   -> allInLibrary()        // Already sorted by ROWID
        AlbumSortBy.Artist      -> sortInLibraryByArtist()
        AlbumSortBy.Songs       -> sortInLibraryBySongsCount(includeDeviceGroups = includeDeviceGroups)
        AlbumSortBy.Duration    -> sortInLibraryByDuration(includeDeviceGroups = includeDeviceGroups)
        AlbumSortBy.PlayCount   -> sortInLibraryByPlayCount(limit, includeDeviceGroups)
        AlbumSortBy.ListeningTime -> sortInLibraryByListeningTime(limit, includeDeviceGroups)
        AlbumSortBy.Custom      -> sortInLibraryByPosition(limit, includeDeviceGroups)
    }.map( sortOrder::applyTo ).take( limit )
    //</editor-fold>
}

