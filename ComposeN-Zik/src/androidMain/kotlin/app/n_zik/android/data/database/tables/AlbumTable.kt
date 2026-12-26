package app.n_zik.android.data.database.tables

import app.n_zik.android.data.database.queries.ALBUMS_WITHOUT_MUSICBRAINZ_DATA
import app.n_zik.android.data.database.queries.ALBUM_BOOKMARK_STATES
import app.n_zik.android.data.database.queries.ALBUM_LIKE_STATE
import app.n_zik.android.data.database.queries.ALL_BOOKMARKED_ALBUMS
import app.n_zik.android.data.database.queries.ALL_LIBRARY_ALBUMS
import app.n_zik.android.data.database.queries.ALL_TRACKS_IN_LIBRARY_ALBUMS
import app.n_zik.android.data.database.queries.AlbumHistoryQueries
import app.n_zik.android.data.database.queries.AlbumOrderQueries
import app.n_zik.android.data.database.queries.DislikedAlbumTrackDuration
import app.n_zik.android.data.database.queries.IS_ALBUM_BOOKMARKED
import app.n_zik.android.data.database.queries.ROTATE_ALBUM_LIKE_STATE
import app.n_zik.android.data.database.queries.SET_ALBUM_BOOKMARK_STATE
import app.n_zik.android.data.database.queries.SET_ALBUM_LIKE_STATE
import app.n_zik.android.data.database.queries.TOGGLE_ALBUM_BOOKMARK
import app.n_zik.android.data.database.queries.dispatchBookmarkedAlbums
import app.n_zik.android.data.database.queries.dispatchLibraryAlbums

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song

data class AlbumBookmarkState(
    val albumId: String,
    val bookmarkState: Boolean?
)

@Dao
@RewriteQueriesToDropUnusedColumns
interface AlbumTable : AlbumHistoryQueries {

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
    @Query(ALL_BOOKMARKED_ALBUMS)
    fun allBookmarked( limit: Int = Int.MAX_VALUE ): Flow<List<Album>>

    /**
     * @return albums that have their songs mapped to at least 1 playlist
     */
    @Query(ALL_LIBRARY_ALBUMS)
    fun allInLibrary( limit: Int = Int.MAX_VALUE ): Flow<List<Album>>

    /**
     * @return all songs of albums in library (not just bookmarked)
     */
    @Query(ALL_TRACKS_IN_LIBRARY_ALBUMS)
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
     * @return bookmarked or in-library albums that still have no MusicBrainz metadata
     */
    @Query(ALBUMS_WITHOUT_MUSICBRAINZ_DATA)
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

    /** Replaces existing rows on primary key conflicts. */
    @Upsert
    suspend fun upsert( albums: List<Album> )

    /** Missing albums count as unbookmarked. */
    @Query(IS_ALBUM_BOOKMARKED)
    fun isBookmarked( albumId: String ): Flow<Boolean>

    /** Toggles the bookmark timestamp and returns the affected row count. */
    @Query(TOGGLE_ALBUM_BOOKMARK)
    suspend fun toggleBookmark( albumId: String ): Int

    /** Sets the bookmark idempotently and clears any dislike when bookmarking (Bridge 1.7). */
    @Query(SET_ALBUM_BOOKMARK_STATE)
    suspend fun bookmarkState( albumId: String, bookmarked: Boolean ): Int

    /** Sets mutually exclusive bookmark and dislike flags, both false for neutral (Bridge 1.7.2). */
    @Query(SET_ALBUM_LIKE_STATE)
    suspend fun likeState( albumId: String, bookmarked: Boolean, disliked: Boolean ): Int

    /** Cycles from neutral to bookmarked to disliked and back to neutral. */
    @Query(ROTATE_ALBUM_LIKE_STATE)
    suspend fun rotateLikeState( albumId: String ): Int

    /** Invalidates the cached page after a song update so playback refreshes it. */
    @Query("UPDATE Album SET lastFetch = NULL WHERE id = :albumId")
    suspend fun resetFetchTtl( albumId: String ): Int

    /**
     * @return like state of album: true = bookmarked, false = disliked, null = neutral
     */
    @Query(ALBUM_LIKE_STATE)
    fun likeState( albumId: String ): Flow<Boolean?>

    @Query(ALBUM_BOOKMARK_STATES)
    fun getBookmarkStatesForAlbums( albumIds: List<String> ): Flow<List<AlbumBookmarkState>>

    /** Toggles the dislike timestamp. */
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

    /** Replaces the cover and returns the affected row count. */
    @Query("UPDATE Album SET thumbnailUrl = :thumbnailUrl WHERE id = :albumId")
    suspend fun updateCover( albumId: String, thumbnailUrl: String ): Int

    /** Fills an absent cover while preserving concurrent edits. */
    @Query("UPDATE Album SET thumbnailUrl = :url WHERE id = :id AND thumbnailUrl IS NULL")
    suspend fun fillMissingCover(id: String, url: String)

    /** Replaces the authors and returns the affected row count. */
    @Query("UPDATE Album SET authorsText = :authors WHERE id = :albumId")
    suspend fun updateAuthors( albumId: String, authors: String ): Int

    /** Replaces the title and returns the affected row count. */
    @Query("UPDATE Album SET title = :title WHERE id = :albumId")
    suspend fun updateTitle( albumId: String, title: String ): Int

    @Query("UPDATE Album SET position = :position WHERE id = :albumId")
    suspend fun updatePosition( albumId: String, position: Int ): Int

    /** Removes rows with no remaining song mappings. */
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

    @Query(AlbumOrderQueries.SORT_BOOKMARKED_BY_POSITION)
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

    @Query(AlbumOrderQueries.SORT_BOOKMARKED_BY_SONGS_COUNT)
    fun sortBookmarkedBySongsCount( limit: Int = Int.MAX_VALUE ): Flow<List<Album>>

    @Query(AlbumOrderQueries.SORT_BOOKMARKED_BY_LISTENING_TIME)
    fun sortBookmarkedByListeningTime(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    @Query(AlbumOrderQueries.SORT_BOOKMARKED_BY_PLAY_COUNT)
    fun sortBookmarkedByPlayCount(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    @Query(AlbumOrderQueries.SORT_BOOKMARKED_BY_DURATION)
    // Duration conversion is baked into SQL syntax to reduce code complexity
    // at the cost of unfriendly syntax, potentially makes it harder to maintain or reuse.
    fun sortBookmarkedByDuration( limit: Int = Int.MAX_VALUE ): Flow<List<Album>>

    /** Sorts bookmarked albums before applying [limit]. */
    fun sortBookmarked(
        sortBy: AlbumSortBy,
        sortOrder: SortOrder,
        limit: Int = Int.MAX_VALUE,
        includeDeviceGroups: Boolean = false,
    ): Flow<List<Album>> = dispatchBookmarkedAlbums(sortBy, sortOrder, limit, includeDeviceGroups)

    @Query(AlbumOrderQueries.SORT_IN_LIBRARY_BY_POSITION)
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

    @Query(AlbumOrderQueries.SORT_IN_LIBRARY_BY_SONGS_COUNT)
    fun sortInLibraryBySongsCount(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    @Query(AlbumOrderQueries.SORT_IN_LIBRARY_BY_LISTENING_TIME)
    fun sortInLibraryByListeningTime(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    @Query(AlbumOrderQueries.SORT_IN_LIBRARY_BY_PLAY_COUNT)
    fun sortInLibraryByPlayCount(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    @Query(AlbumOrderQueries.SORT_IN_LIBRARY_BY_DURATION)
    fun sortInLibraryByDuration(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Album>>

    /** Sorts library entries before applying [limit]. */
    fun sortInLibrary(
        sortBy: AlbumSortBy,
        sortOrder: SortOrder,
        limit: Int = Int.MAX_VALUE,
        includeDeviceGroups: Boolean = false,
    ): Flow<List<Album>> = dispatchLibraryAlbums(sortBy, sortOrder, limit, includeDeviceGroups)

    /** Reads the requested album snapshot. */
    @Query("SELECT * FROM Album WHERE id IN (:ids)")
    suspend fun findByIdsDirect(ids: List<String>): List<Album>
}
