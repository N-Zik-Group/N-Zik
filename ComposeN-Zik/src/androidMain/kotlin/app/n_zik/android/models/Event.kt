package app.n_zik.android.models

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Immutable
@Entity(
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class Event(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(index = true) val songId: String,
    var timestamp: Long,
    val playTime: Long,
    val sourceType: String? = null,
    val sourceId: String? = null,
    val sourceTitle: String? = null,
    val sourceThumbnail: String? = null,
    val sourcePage: String? = null,
    val sourceSection: String? = null,
)
