package app.n_zik.android.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.n_zik.android.models.Playlist

/** Stores source provenance and verified account ownership with the playlist in Room. */
@Entity(
    foreignKeys = [ForeignKey(
        entity = Playlist::class,
        parentColumns = ["id"],
        childColumns = ["playlistId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["mirrorAccountKey", "mirrorPlaylistId"], unique = true)],
)
data class PlaylistSourceState(
    @PrimaryKey val playlistId: Long,
    val sourceBrowseId: String?,
    val provenance: String?,
    val mirrorAccountKey: String? = null,
    val mirrorPlaylistId: String? = null,
)

/** Reads and updates source state inside the same transaction as playlist membership. */
@Dao
interface PlaylistSourceStateTable {
    @Query("SELECT * FROM PlaylistSourceState WHERE playlistId = :playlistId")
    suspend fun find(playlistId: Long): PlaylistSourceState?

    @Query("""
        SELECT Playlist.* FROM Playlist
        INNER JOIN PlaylistSourceState ON PlaylistSourceState.playlistId = Playlist.id
        WHERE mirrorAccountKey = :accountKey AND mirrorPlaylistId = :remoteId
    """)
    suspend fun findMirror(accountKey: String, remoteId: String): Playlist?

    @Upsert
    suspend fun upsert(state: PlaylistSourceState)
}
