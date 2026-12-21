package app.n_zik.android.data.database.tables

import android.database.SQLException
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Transaction
import app.n_zik.android.models.QueuedMediaItem
import kotlinx.coroutines.flow.Flow

@Dao
@RewriteQueriesToDropUnusedColumns
interface QueuedMediaItemTable {

    /**
     * @return all records from this table
     */
    @Query("""
        SELECT *
        FROM QueuedMediaItem
        ORDER BY id
        LIMIT :limit
    """)
    fun all( limit: Int = Int.MAX_VALUE ): Flow<List<QueuedMediaItem>>

    @Query("SELECT * FROM QueuedMediaItem ORDER BY id LIMIT :limit")
    suspend fun allDirect( limit: Int = Int.MAX_VALUE ): List<QueuedMediaItem>

    /** Inserts [queuedMediaItems]; when even one element fails the whole insert (or the surrounding transaction) rolls back and the exception propagates. */
    @Insert
    @Throws(SQLException::class)
    suspend fun insert( queuedMediaItems: List<QueuedMediaItem> )

    @Query("DELETE FROM QueuedMediaItem")
    suspend fun deleteAll(): Int

    @Transaction
    suspend fun replaceAll(queuedMediaItems: List<QueuedMediaItem>) {
        deleteAll()
        insert(queuedMediaItems)
    }
}
