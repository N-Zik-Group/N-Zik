package app.n_zik.android.data.database.tables

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Upsert
import app.n_zik.android.models.Format
import kotlinx.coroutines.flow.Flow

@Dao
@RewriteQueriesToDropUnusedColumns
interface FormatTable {
    /**
     * Song with [songId] will have its [Format] removed
     *
     * @return number of rows affected by this operation
     */
    @Query("DELETE FROM Format WHERE songId = :songId")
    suspend fun deleteBySongId( songId: String ): Int

    /**
     * @param songId of song to look for
     * @return [Format] that has [Format.songId] matches [songId]
     */
    @Query("SELECT DISTINCT * FROM Format WHERE songId = :songId")
    fun findBySongId( songId: String ): Flow<Format?>

    @Query("SELECT DISTINCT * FROM Format WHERE songId = :songId")
    suspend fun findBySongIdDirect( songId: String ): Format?

    /** Inserts [format], silently skipping it when the row already exists (onConflict IGNORE). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore( format: Format )

    /** Inserts [format], replacing the existing row's columns when its primary key already exists. */
    @Upsert
    suspend fun upsert( format: Format )

    /**
     * @return stored [Format.contentLength] of song with id [songId], `0` otherwise
     */
    @Query("""
        SELECT COALESCE(
            (
                SELECT contentLength
                FROM Format
                WHERE songId = :songId
            ),
            0
        )
    """)
    fun findContentLengthOf( songId: String ): Flow<Long>

    /**
     * Set [Format.contentLength] of song with id [songId] to [contentLength]
     *
     * @return number of rows affected by this operation
     */
    @Query("UPDATE Format SET contentLength = :contentLength WHERE songId = :songId")
    suspend fun updateContentLengthOf( songId: String, contentLength: Long = 0L ): Int

    /** Returns the IDs whose stored download quality is known and matches. */
    @Query("""
        SELECT songId
        FROM Format
        WHERE songId IN (:songIds)
          AND downloadQuality = :downloadQuality
    """)
    suspend fun findSongIdsWithDownloadQuality(songIds: List<String>, downloadQuality: String): List<String>

    /**
     * Set [Format.downloadQuality] of song with id [songId] to [downloadQuality]
     *
     * @return number of rows affected by this operation
     */
    @Query("UPDATE Format SET downloadQuality = :downloadQuality WHERE songId = :songId")
    suspend fun updateDownloadQuality( songId: String, downloadQuality: String ): Int

    /** Removes dependent rows for the selected songs. */
    @Query("DELETE FROM Format WHERE songId IN (:ids)")
    suspend fun deleteBySongIds(ids: List<String>): Int

    /** Reads the formats of a device scan batch. */
    @Query("SELECT * FROM Format WHERE songId IN (:ids)")
    suspend fun findBySongIdsDirect(ids: List<String>): List<Format>
}
