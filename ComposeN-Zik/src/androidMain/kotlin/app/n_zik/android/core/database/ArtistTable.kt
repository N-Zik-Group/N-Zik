package app.n_zik.android.core.database

import android.database.SQLException
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import app.n_zik.android.core.ondevice.DEVICE_ARTIST_PREFIX
import app.n_zik.android.enums.ArtistSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take

data class ArtistBookmarkState(
    val artistId: String,
    val bookmarkState: Boolean?
)

@Dao
@RewriteQueriesToDropUnusedColumns
interface ArtistTable {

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
     * @return all songs of following artists
     */
    @Query("""
        SELECT DISTINCT S.*
        FROM SongArtistMap sam
        JOIN Artist A ON A.id = sam.artistId
        JOIN Song S ON S.id = sam.songId
        WHERE A.bookmarkedAt IS NOT NULL
        ORDER BY S.ROWID
        LIMIT :limit
    """)
    fun allSongsInFollowing( limit: Int = Int.MAX_VALUE ): Flow<List<Song>>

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

    /**
     * @param name artist name to search for (case-insensitive)
     * @return first [Artist] that matches the name
     */
    @Query("SELECT DISTINCT * FROM Artist WHERE name = :name COLLATE NOCASE LIMIT 1")
    fun findByName( name: String ): Flow<Artist?>

    @Query("SELECT DISTINCT * FROM Artist WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByNameDirect( name: String ): Artist?

    /**
     * @param name artist name to search for (case-insensitive)
     * @return all [Artist] rows that match the name
     */
    @Query("SELECT DISTINCT * FROM Artist WHERE name = :name COLLATE NOCASE")
    suspend fun allByNameIgnoreCase( name: String ): List<Artist>

    /**
     * @return one representative name per group of artists stored under the same
     * name (case-insensitive) with more than one row — the candidate groups of
     * the same-name artist dedup sweep
     */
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
     * @param channelId of a YouTube channel
     * @return [Artist] that has [Artist.youtubeChannelId] matches [channelId]
     */
    @Query("SELECT DISTINCT * FROM Artist WHERE youtubeChannelId = :channelId LIMIT 1")
    suspend fun getByYoutubeChannelId( channelId: String ): Artist?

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
    @Query("""
        SELECT DISTINCT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN Song S ON S.id = sam.songId
        JOIN SongArtistMap saa ON saa.songId = sam.songId
        WHERE saa.artistId = :artistId
          AND S.totalPlayTimeMs >= 1
        ORDER BY A.ROWID
    """)
    suspend fun getAlbumsByArtist( artistId: String ): List<Album>

    /**
     * @return the albums of the given artist ordered by total play time (desc),
     * keeping only albums that have been listened to.
     */
    @Query("""
        SELECT A.*
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN SongArtistMap saa ON saa.songId = sam.songId
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE saa.artistId = :artistId
        GROUP BY A.id
        HAVING IFNULL(SUM(E.playtime), 0) >= 1
        ORDER BY IFNULL(SUM(E.playtime), 0) DESC
        LIMIT :limit
    """)
    suspend fun getTopAlbumsByArtist( artistId: String, limit: Int ): List<Album>

    /**
     * @return the number of bookmarked albums of the given artist.
     */
    @Query("""
        SELECT COUNT(DISTINCT A.id)
        FROM Album A
        JOIN SongAlbumMap sam ON sam.albumId = A.id
        JOIN SongArtistMap saa ON saa.songId = sam.songId
        WHERE saa.artistId = :artistId
          AND A.bookmarkedAt IS NOT NULL
    """)
    suspend fun getBookmarkedAlbumsCountByArtist( artistId: String ): Int

    /**
     * @return most listened songs of the given artist
     */
    @Query("""
        SELECT DISTINCT S.*
        FROM SongArtistMap sam
        JOIN Song S ON S.id = sam.songId
        WHERE sam.artistId = :artistId
        ORDER BY S.totalPlayTimeMs DESC
        LIMIT :limit
    """)
    suspend fun getTopSongsByArtist( artistId: String, limit: Int ): List<Song>

    /**
     * @return whether [Artist] with id [artistId] is followed by user,
     * if artist doesn't exist, return default value - `false`
     */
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

    /**
     * Replaces the row with [artist]; a conflict throws [SQLException]
     * (inside a transaction, the entire transaction rolls back).
     *
     * @throws SQLException when there's a conflict
     */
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

    /**
     * Toggles [Artist.bookmarkedAt]: not followed → current time (millis),
     * followed → NULL. Returns the number of rows updated.
     */
    @Query("""
        UPDATE Artist
        SET bookmarkedAt = CASE
            WHEN bookmarkedAt IS NULL THEN strftime('%s', 'now') * 1000
            ELSE NULL
        END,
        lastFetch = CASE
            WHEN bookmarkedAt IS NULL THEN NULL
            ELSE lastFetch
        END
        WHERE id = :artistId
    """)
    suspend fun toggleFollow( artistId: String ): Int

    /**
     * Set the explicit follow state of an artist (PC bridge, contract §10.2, since 1.7):
     * `true` = followed now, `false` = disliked now, `null` = neutral. Unlike
     * [toggleFollow] / [rotateLikeState], the target state is given directly and the write
     * is idempotent (setting the current state changes nothing).
     *
     * @param artistId artist identifier to update
     * @param followState target state: true = followed, false = disliked, null = neutral
     */
    @Query("""
        UPDATE Artist
        SET bookmarkedAt = CASE
            WHEN :followState = 1 THEN strftime('%s', 'now') * 1000
            ELSE NULL
        END,
        dislikedAt = CASE
            WHEN :followState = 0 THEN strftime('%s', 'now') * 1000
            ELSE NULL
        END
        WHERE id = :artistId
    """)
    suspend fun followState( artistId: String, followState: Boolean? ): Int

    /**
     * Rotate like state for an artist: neutral → followed → disliked → neutral
     * - neutral (NULL) → followed (bookmarkedAt = timestamp) = "follow"
     * - followed (bookmarkedAt > 0) → disliked (dislikedAt = timestamp) = "dislike"
     * - disliked (dislikedAt > 0) → neutral (NULL) = "remove dislike"
     *
     * @param artistId of artist to be updated
     * @return number of rows affected
     */
    @Query("""
        UPDATE Artist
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
            END
        WHERE id = :artistId
    """)
    suspend fun rotateLikeState( artistId: String ): Int

    /**
     * Reset the artist-page fetch TTL ([Artist.lastFetch] → NULL) so the next
     * playback re-fetches the artist page (name + thumbnail). Called by the
     * song « Update » action: the song's metadata was just refreshed, so the
     * cached artist page is stale.
     *
     * @param artistId artist to have its fetch TTL reset
     *
     * @return number of artists affected by this operation
     */
    @Query("UPDATE Artist SET lastFetch = NULL WHERE id = :artistId")
    suspend fun resetFetchTtl( artistId: String ): Int

    @Query("""
        UPDATE Artist
        SET bookmarkedAt = CASE
                WHEN bookmarkedAt IS NULL THEN strftime('%s', 'now') * 1000
                ELSE NULL
            END,
            dislikedAt = NULL
        WHERE id = :artistId
    """)
    suspend fun toggleBookmark( artistId: String ): Int

    /**
     * @return like state of artist: true = followed, false = disliked, null = neutral
     */
    @Query("""
        SELECT CASE
            WHEN dislikedAt IS NOT NULL THEN 0
            WHEN bookmarkedAt IS NOT NULL THEN 1
            ELSE NULL
        END
        FROM Artist
        WHERE id = :artistId
    """)
    fun likeState( artistId: String ): Flow<Boolean?>

    @Query("""
        SELECT id as artistId,
            CASE
                WHEN dislikedAt IS NOT NULL THEN 0
                WHEN bookmarkedAt IS NOT NULL THEN 1
                ELSE NULL
            END as bookmarkState
        FROM Artist
        WHERE id IN (:artistIds)
    """)
    fun getBookmarkStatesForArtists( artistIds: List<String> ): Flow<List<ArtistBookmarkState>>

    /**
     * Toggle dislike state for an artist.
     *
     * - If neutral (null) -> set to disliked (current timestamp)
     * - If disliked -> set to neutral (null)
     *
     * @param artistId of artist to be updated
     * @return number of rows affected
     */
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

    /**
     * Delete all artists that have no songs mapped to them
     * (orphaned artists after songs were deleted)
     *
     * @return number of rows affected by this operation
     */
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

    //<editor-fold defaultstate="collapsed" desc="Sort all">
    @Query("""
        SELECT DISTINCT * 
        FROM Artist
        WHERE bookmarkedAt IS NOT NULL
        ORDER BY 
            CASE WHEN position = -1 THEN 1 ELSE 0 END ASC,
            CASE WHEN position = -1 THEN ROWID ELSE position END ASC
        LIMIT :limit
    """)
    fun sortFollowingByPosition( limit: Int = Int.MAX_VALUE ): Flow<List<Artist>>
    fun sortFollowingByName( limit: Int = Int.MAX_VALUE ): Flow<List<Artist>> =
        allFollowing( limit ).map { list ->
            list.sortedBy( Artist::cleanName )
        }

    @Query("""
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap SAM ON SAM.artistId = A.id
        LEFT JOIN Event E ON E.songId = SAM.songId
        WHERE A.bookmarkedAt IS NOT NULL
            AND (E.id IS NOT NULL OR (:includeDeviceGroups AND (A.id GLOB '$DEVICE_ARTIST_PREFIX*' OR A.id LIKE 'local:%')))
        GROUP BY A.id
        ORDER BY COALESCE(SUM(E.playtime), 0) ASC
        LIMIT :limit
    """)
    fun sortFollowingByListeningTime(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Artist>>

    @Query("""
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap SAM ON SAM.artistId = A.id
        LEFT JOIN Event E ON E.songId = SAM.songId
        WHERE A.bookmarkedAt IS NOT NULL
            AND (E.id IS NOT NULL OR (:includeDeviceGroups AND (A.id GLOB '$DEVICE_ARTIST_PREFIX*' OR A.id LIKE 'local:%')))
        GROUP BY A.id
        ORDER BY COUNT(E.id) ASC
        LIMIT :limit
    """)
    fun sortFollowingByPlayCount(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Artist>>

    /** Fetch all following artists sorted per [sortBy]/[sortOrder]: [sortBy] picks the artist property ([ArtistSortBy.Name], [ArtistSortBy.DateAdded], etc.), [sortOrder] the A-to-Z / 0-to-9 direction. @param limit stop once results reach this count @return a continuously-updated **SORTED** [Flow] of [Artist]s */
    fun sortFollowing(
        sortBy: ArtistSortBy,
        sortOrder: SortOrder,
        limit: Int = Int.MAX_VALUE,
        includeDeviceGroups: Boolean = false,
    ): Flow<List<Artist>> = when( sortBy ) {
        ArtistSortBy.OnDevice, ArtistSortBy.Name       -> sortFollowingByName()
        ArtistSortBy.DateAdded  -> allFollowing()
        ArtistSortBy.PlayCount -> sortFollowingByPlayCount(limit, includeDeviceGroups)
        ArtistSortBy.ListeningTime -> sortFollowingByListeningTime(limit, includeDeviceGroups)
        ArtistSortBy.Custom    -> sortFollowingByPosition( limit )
    }.map( sortOrder::applyTo ).take( limit )
    //</editor-fold>

    //<editor-fold defaultstate="collapsed" desc="Sort artists in library">
    @Query("""
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap sam ON sam.artistId = A.id
        JOIN Song S ON S.id = sam.songId
        WHERE S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL
            OR (:includeDeviceGroups AND (A.id GLOB '$DEVICE_ARTIST_PREFIX*' OR A.id LIKE 'local:%') AND S.id LIKE 'local:%')
        ORDER BY 
            CASE WHEN A.position = -1 THEN A.ROWID ELSE A.position END ASC
        LIMIT :limit
    """)
    fun sortInLibraryByPosition(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Artist>>

    fun sortInLibraryByName( limit: Int = Int.MAX_VALUE ): Flow<List<Artist>> =
        allInLibrary( limit ).map { list ->
            list.sortedBy( Artist::cleanName )
        }

    @Query("""
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap sam ON sam.artistId = A.id
        JOIN Song S ON S.id = sam.songId
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE ((S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL) AND E.id IS NOT NULL)
            OR (:includeDeviceGroups AND (A.id GLOB '$DEVICE_ARTIST_PREFIX*' OR A.id LIKE 'local:%') AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY COALESCE(SUM(E.playtime), 0) ASC
        LIMIT :limit
    """)
    fun sortInLibraryByListeningTime(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Artist>>

    @Query("""
        SELECT DISTINCT A.*
        FROM Artist A
        JOIN SongArtistMap sam ON sam.artistId = A.id
        JOIN Song S ON S.id = sam.songId
        LEFT JOIN Event E ON E.songId = sam.songId
        WHERE ((S.totalPlayTimeMs >= 1 OR S.likedAt IS NOT NULL) AND E.id IS NOT NULL)
            OR (:includeDeviceGroups AND (A.id GLOB '$DEVICE_ARTIST_PREFIX*' OR A.id LIKE 'local:%') AND S.id LIKE 'local:%')
        GROUP BY A.id
        ORDER BY COUNT(E.id) ASC
        LIMIT :limit
    """)
    fun sortInLibraryByPlayCount(limit: Int = Int.MAX_VALUE, includeDeviceGroups: Boolean = false): Flow<List<Artist>>

    /**
     * All library artists, sorted by [sortBy] (an [ArtistSortBy] property)
     * and [sortOrder] (alphabetical / numerical direction), trimmed to [limit].
     *
     * @param sortBy which artist property to sort by
     * @param sortOrder the sort direction
     * @param limit stop the query once the result count reaches this number
     */
    fun sortInLibrary(
        sortBy: ArtistSortBy,
        sortOrder: SortOrder,
        limit: Int = Int.MAX_VALUE,
        includeDeviceGroups: Boolean = false,
    ): Flow<List<Artist>> = when( sortBy ) {
        ArtistSortBy.OnDevice, ArtistSortBy.Name       -> sortInLibraryByName()
        ArtistSortBy.DateAdded  -> allInLibrary()     // Already sorted by ROWID
        ArtistSortBy.PlayCount -> sortInLibraryByPlayCount(limit, includeDeviceGroups)
        ArtistSortBy.ListeningTime -> sortInLibraryByListeningTime(limit, includeDeviceGroups)
        ArtistSortBy.Custom    -> sortInLibraryByPosition(limit, includeDeviceGroups)
    }.map( sortOrder::applyTo ).take( limit )
    //</editor-fold>
}

