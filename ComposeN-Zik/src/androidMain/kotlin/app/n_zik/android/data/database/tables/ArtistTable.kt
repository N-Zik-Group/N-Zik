package app.n_zik.android.data.database.tables

import app.n_zik.android.data.database.queries.ALBUMS_BY_ARTIST
import app.n_zik.android.data.database.queries.ARTIST_BOOKMARK_STATES
import app.n_zik.android.data.database.queries.ARTIST_LIKE_STATE
import app.n_zik.android.data.database.queries.ArtistHistoryQueries
import app.n_zik.android.data.database.queries.ArtistOrderQueries
import app.n_zik.android.data.database.queries.BOOKMARKED_ALBUM_COUNT_BY_ARTIST
import app.n_zik.android.data.database.queries.ROTATE_ARTIST_LIKE_STATE
import app.n_zik.android.data.database.queries.SET_ARTIST_FOLLOW_STATE
import app.n_zik.android.data.database.queries.TOGGLE_ARTIST_BOOKMARK
import app.n_zik.android.data.database.queries.TOGGLE_ARTIST_FOLLOW
import app.n_zik.android.data.database.queries.TOP_ALBUMS_BY_ARTIST
import app.n_zik.android.data.database.queries.TOP_SONGS_BY_ARTIST
import app.n_zik.android.data.database.queries.dispatchFollowedArtists
import app.n_zik.android.data.database.queries.dispatchLibraryArtists

import android.database.SQLException
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song

data class ArtistBookmarkState(
    val artistId: String,
    val bookmarkState: Boolean?
)

@Dao
@RewriteQueriesToDropUnusedColumns
interface ArtistTable : ArtistHistoryQueries {

    /**
     * @return all artists from this table that are followed by user
     */
    @Query("""
        SELECT DISTINCT *
        FROM Artist
        WHERE bookmarkedAt IS NOT NULL
        ORDER BY ROWID
        LIMIT :limit
    """)
    fun allFollowing( limit: Int = Int.MAX_VALUE ): Flow<List<Artist>>

    /**
     * @return the total number of rows in this table
     */
    @Query("SELECT COUNT(*) FROM Artist")
    suspend fun countAll(): Int

    /**
     * @return artists that have their songs mapped to at least 1 playlist
     */
    @Query("""
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap sam ON sam.artistId = A.id
        JOIN Song S ON S.id = sam.songId
        WHERE S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL OR S.id LIKE 'local:%'
        ORDER BY A.ROWID
        LIMIT :limit
    """)
    fun allInLibrary( limit: Int = Int.MAX_VALUE ): Flow<List<Artist>>

    /**
     * @return all songs of artists in library (not just followed)
     */
    @Query("""
        SELECT DISTINCT S.*
        FROM SongArtistMap sam
        JOIN Artist A ON A.id = sam.artistId
        JOIN Song S ON S.id = sam.songId
        WHERE A.id IN (
            SELECT DISTINCT A2.id
            FROM Artist A2
            JOIN SongArtistMap sam2 ON sam2.artistId = A2.id
            JOIN Song S2 ON S2.id = sam2.songId
            WHERE S2.totalPlayTimeMs >= 1 OR S2.likedAt IS NOT NULL OR S2.id LIKE 'local:%'
        )
        ORDER BY S.ROWID
        LIMIT :limit
    """)
    fun allSongsInLibrary( limit: Int = Int.MAX_VALUE ): Flow<List<Song>>

    /**
     * @param artistId of artist to look for
     * @return [Artist] that has [Artist.id] matches [artistId]
     */
    @Query("SELECT DISTINCT * FROM Artist WHERE id = :artistId")
    fun findById( artistId: String ): Flow<Artist?>

    @Query("SELECT DISTINCT * FROM Artist WHERE id = :artistId")
    suspend fun findByIdDirect( artistId: String ): Artist?

    @Query("SELECT * FROM Artist WHERE substr(id, 1, 13) = 'LOCAL_ARTIST_' OR id LIKE 'local:%' ORDER BY id")
    suspend fun deviceArtistsDirect(): List<Artist>

    @Query("""
        SELECT DISTINCT Artist.*
        FROM SongArtistMap
        JOIN Artist ON id = artistId
        WHERE songId = :songId
    """)
    fun findBySongId( songId: String ): Flow<List<Artist>>

    @Query("SELECT DISTINCT Artist.* FROM SongArtistMap JOIN Artist ON id = artistId WHERE songId = :songId")
    suspend fun findBySongIdDirect( songId: String ): List<Artist>

    /** Returns the first case-insensitive match. */
    @Query("SELECT DISTINCT * FROM Artist WHERE name = :name COLLATE NOCASE LIMIT 1")
    fun findByName( name: String ): Flow<Artist?>

    @Query("SELECT DISTINCT * FROM Artist WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByNameDirect( name: String ): Artist?

    /** Returns all case-insensitive matches. */
    @Query("SELECT DISTINCT * FROM Artist WHERE name = :name COLLATE NOCASE")
    suspend fun allByNameIgnoreCase( name: String ): List<Artist>

    /** Returns a representative for each case-insensitive group of duplicate artist names. */
    @Query("""
        SELECT MAX( name )
        FROM Artist
        WHERE name IS NOT NULL AND name != ''
        GROUP BY name COLLATE NOCASE
        HAVING COUNT( * ) > 1
    """)
    suspend fun sameNameGroups(): List<String>

    /**
     * @param mbId of a MusicBrainz artist
     * @return [Artist] that has [Artist.mbId] matches [mbId]
     */
    @Query("SELECT DISTINCT * FROM Artist WHERE mbId = :mbId LIMIT 1")
    suspend fun getByMbId( mbId: String ): Artist?

    /**
     * @return followed or in-library artists that still have no MusicBrainz metadata
     */
    @Query("""
        SELECT DISTINCT *
        FROM Artist
        WHERE mbId IS NULL
        AND name IS NOT NULL
        AND (
            bookmarkedAt IS NOT NULL
            OR id IN (
                SELECT DISTINCT A2.id
                FROM Artist A2
                JOIN SongArtistMap sam2 ON sam2.artistId = A2.id
                JOIN Song S2 ON S2.id = sam2.songId
                WHERE S2.totalPlayTimeMs >= 1 OR S2.likedAt IS NOT NULL OR S2.id LIKE 'local:%'
            )
        )
        ORDER BY
            CASE WHEN bookmarkedAt IS NULL THEN 1 ELSE 0 END ASC,
            bookmarkedAt DESC
        LIMIT :limit
    """)
    suspend fun artistsWithoutMbData( limit: Int ): List<Artist>

    /**
     * @return all albums of the given artist
     */
    @Query(ALBUMS_BY_ARTIST)
    suspend fun getAlbumsByArtist( artistId: String ): List<Album>

    /** Lists played albums in descending order of total listening time. */
    @Query(TOP_ALBUMS_BY_ARTIST)
    suspend fun getTopAlbumsByArtist( artistId: String, limit: Int ): List<Album>

    /**
     * @return the number of bookmarked albums of the given artist.
     */
    @Query(BOOKMARKED_ALBUM_COUNT_BY_ARTIST)
    suspend fun getBookmarkedAlbumsCountByArtist( artistId: String ): Int

    /**
     * @return most listened songs of the given artist
     */
    @Query(TOP_SONGS_BY_ARTIST)
    suspend fun getTopSongsByArtist( artistId: String, limit: Int ): List<Song>

    /** Missing artists count as unfollowed. */
    @Query("""
        SELECT COALESCE(
            (
                SELECT 1
                FROM Artist
                WHERE id = :artistId
                AND bookmarkedAt IS NOT NULL
            ),
            0
        )
    """)
    fun isFollowing( artistId: String ): Flow<Boolean>

    /** Inserts [artist], silently skipping it when the row already exists (onConflict IGNORE). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore( artist: Artist )

    /** Inserts [artists], silently skipping each existing row (onConflict IGNORE). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore( artists: List<Artist> )

    /** Upserts the artist without changing the subscription-sync provenance column. */
    @Transaction
    suspend fun upsert(artist: Artist) {
        upsertArtistRow(artist.copy(isYoutubeArtist = readYouTubeArtistProvenance(artist.id) == true))
    }

    @Upsert
    suspend fun upsertArtistRow(artist: Artist)

    @Query("SELECT isYoutubeArtist FROM Artist WHERE id = :id")
    suspend fun readYouTubeArtistProvenance(id: String): Boolean?

    @Query("UPDATE Artist SET isYoutubeArtist = 0 WHERE isYoutubeArtist = 1")
    suspend fun clearYouTubeArtistProvenance(): Int

    @Query("""
        UPDATE Artist SET
            isYoutubeArtist = 1,
            bookmarkedAt = COALESCE(bookmarkedAt, :importedAt),
            thumbnailUrl = COALESCE(:thumbnailUrl, thumbnailUrl)
        WHERE id = :id
    """)
    suspend fun markYouTubeArtistImported(id: String, importedAt: Long, thumbnailUrl: String?)

    @Query("""
        UPDATE Artist SET
            name = :name,
            thumbnailUrl = :thumbnailUrl,
            position = :position
        WHERE id = :id
    """)
    suspend fun updateMetadata(
        id: String,
        name: String?,
        thumbnailUrl: String?,
        position: Int
    ): Int

    @Query("""
        INSERT OR IGNORE INTO Artist (id, name, thumbnailUrl, timestamp, position)
        VALUES (:id, :name, :thumbnailUrl, :timestamp, :position)
    """)
    suspend fun insertMetadata(
        id: String,
        name: String?,
        thumbnailUrl: String?,
        timestamp: Long,
        position: Int
    ): Long

    /** Inserts [artists], silently skipping each existing row (onConflict IGNORE). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun upsert( artists: List<Artist> )

    /** Rolls back the transaction on a conflicting artist update. */
    @Transaction
    @Throws(SQLException::class)
    suspend fun update(artist: Artist) {
        updateArtistRow(artist.copy(isYoutubeArtist = readYouTubeArtistProvenance(artist.id) == true))
    }

    @Update
    suspend fun updateArtistRow(artist: Artist)

    @Query("UPDATE Artist SET thumbnailUrl = :url WHERE id = :id")
    suspend fun updateCover(id: String, url: String)

    /** Fills an absent cover while preserving concurrent edits. */
    @Query("UPDATE Artist SET thumbnailUrl = :url WHERE id = :id AND thumbnailUrl IS NULL")
    suspend fun fillMissingCover(id: String, url: String)

    /** Toggles the follow timestamp and returns the affected row count. */
    @Query(TOGGLE_ARTIST_FOLLOW)
    suspend fun toggleFollow( artistId: String ): Int

    /** Sets follow state idempotently (Bridge 1.7). True follows, false dislikes, null clears both. */
    @Query(SET_ARTIST_FOLLOW_STATE)
    suspend fun followState( artistId: String, followState: Boolean? ): Int

    /** Cycles from neutral to followed to disliked and back to neutral. */
    @Query(ROTATE_ARTIST_LIKE_STATE)
    suspend fun rotateLikeState( artistId: String ): Int

    /** Invalidates the cached page after a song update so playback refreshes it. */
    @Query("UPDATE Artist SET lastFetch = NULL WHERE id = :artistId")
    suspend fun resetFetchTtl( artistId: String ): Int

    @Query(TOGGLE_ARTIST_BOOKMARK)
    suspend fun toggleBookmark( artistId: String ): Int

    /**
     * @return like state of artist: true = followed, false = disliked, null = neutral
     */
    @Query(ARTIST_LIKE_STATE)
    fun likeState( artistId: String ): Flow<Boolean?>

    @Query(ARTIST_BOOKMARK_STATES)
    fun getBookmarkStatesForArtists( artistIds: List<String> ): Flow<List<ArtistBookmarkState>>

    /** Toggles the dislike timestamp. */
    @Query("""
        UPDATE Artist
        SET dislikedAt =
            CASE
                WHEN dislikedAt IS NULL THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END
        WHERE id = :artistId
    """)
    suspend fun toggleDislike( artistId: String ): Int

    @Query("UPDATE Artist SET dislikedAt = NULL WHERE id = :id AND dislikedAt IS NOT NULL")
    suspend fun removeDislike(id: String): Int

    @Query("UPDATE Artist SET dislikedAt = NULL WHERE dislikedAt IS NOT NULL")
    suspend fun clearAllDisliked(): Int

    /**
     * @return whether [Artist] with id [artistId] is disliked
     */
    @Query("""
        SELECT COALESCE(
            (
                SELECT 1
                FROM Artist
                WHERE id = :artistId
                AND dislikedAt IS NOT NULL
            ),
            0
        )
    """)
    fun isDisliked( artistId: String ): Flow<Boolean>

    /**
     * @return all disliked artists
     */
    @Query("""
        SELECT DISTINCT *
        FROM Artist
        WHERE dislikedAt IS NOT NULL
        ORDER BY dislikedAt DESC
        LIMIT :limit
    """)
    fun allDisliked( limit: Int = Int.MAX_VALUE ): Flow<List<Artist>>

    @Query("""
        SELECT A.* FROM Artist A
        LEFT JOIN SongArtistMap M ON M.artistId = A.id
        LEFT JOIN Event E ON E.songId = M.songId
        WHERE A.dislikedAt IS NOT NULL
        GROUP BY A.id
        ORDER BY CASE WHEN :byPlayCount THEN COUNT(E.id) ELSE COALESCE(SUM(E.playtime), 0) END, A.id
    """)
    fun sortDislikedByPlayback(byPlayCount: Boolean): Flow<List<Artist>>

    @Query("UPDATE Artist SET position = :position WHERE id = :artistId")
    suspend fun updatePosition( artistId: String, position: Int ): Int

    /** Removes rows with no remaining song mappings. */
    @Query("""
        DELETE FROM Artist
        WHERE id NOT IN (
            SELECT DISTINCT artistId
            FROM SongArtistMap
        )
        AND bookmarkedAt IS NULL
    """)
    suspend fun deleteOrphaned(): Int

    @Query("DELETE FROM Artist WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query(ArtistOrderQueries.SORT_FOLLOWING_BY_POSITION)
    fun sortFollowingByPosition( limit: Int = Int.MAX_VALUE ): Flow<List<Artist>>
    fun sortFollowingByName( limit: Int = Int.MAX_VALUE ): Flow<List<Artist>> =
        allFollowing( limit ).map { list ->
            list.sortedBy( Artist::cleanName )
        }

    @Query(ArtistOrderQueries.SORT_FOLLOWING_BY_LISTENING_TIME)
    fun sortFollowingByListeningTime(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Artist>>

    @Query(ArtistOrderQueries.SORT_FOLLOWING_BY_PLAY_COUNT)
    fun sortFollowingByPlayCount(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Artist>>

    /** Fetch all following artists sorted per [sortBy]/[sortOrder]: [sortBy] picks the artist property ([ArtistSortBy.Name], [ArtistSortBy.DateAdded], etc.), [sortOrder] the A-to-Z / 0-to-9 direction. @param limit stop once results reach this count @return a continuously-updated **SORTED** [Flow] of [Artist]s */
    fun sortFollowing(
        sortBy: ArtistSortBy,
        sortOrder: SortOrder,
        limit: Int = Int.MAX_VALUE,
        includeDeviceGroups: Boolean = false,
    ): Flow<List<Artist>> = dispatchFollowedArtists(sortBy, sortOrder, limit, includeDeviceGroups)

    @Query(ArtistOrderQueries.SORT_IN_LIBRARY_BY_POSITION)
    fun sortInLibraryByPosition(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Artist>>

    fun sortInLibraryByName( limit: Int = Int.MAX_VALUE ): Flow<List<Artist>> =
        allInLibrary( limit ).map { list ->
            list.sortedBy( Artist::cleanName )
        }

    @Query(ArtistOrderQueries.SORT_IN_LIBRARY_BY_LISTENING_TIME)
    fun sortInLibraryByListeningTime(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Artist>>

    @Query(ArtistOrderQueries.SORT_IN_LIBRARY_BY_PLAY_COUNT)
    fun sortInLibraryByPlayCount(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Artist>>

    /** Sorts library entries before applying [limit]. */
    fun sortInLibrary(
        sortBy: ArtistSortBy,
        sortOrder: SortOrder,
        limit: Int = Int.MAX_VALUE,
        includeDeviceGroups: Boolean = false,
    ): Flow<List<Artist>> = dispatchLibraryArtists(sortBy, sortOrder, limit, includeDeviceGroups)

    /** Reads the requested artist snapshot. */
    @Query("SELECT * FROM Artist WHERE id IN (:ids)")
    suspend fun findByIdsDirect(ids: List<String>): List<Artist>

    /** Uses SQLite's ASCII case folding, retaining insertion order among matches. */
    @Query("SELECT * FROM Artist WHERE name COLLATE NOCASE IN (:names) ORDER BY rowid")
    suspend fun findByNamesDirect(names: List<String>): List<Artist>

    /** Keeps the first local match for each MusicBrainz identity. */
    @Query("SELECT * FROM Artist WHERE mbId IN (:ids) ORDER BY rowid")
    suspend fun findByMbIds(ids: List<String>): List<Artist>
}
