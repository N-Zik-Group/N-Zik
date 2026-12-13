package app.n_zik.android.core.database.ext

import androidx.room.Embedded
import androidx.room.Relation
import app.n_zik.android.models.HistoryAddition
import app.n_zik.android.models.Song

data class HistoryAdditionWithSong(
    @Embedded val addition: HistoryAddition,
    @Relation(
        entity = Song::class,
        parentColumn = "songId",
        entityColumn = "id"
    )
    val song: Song
)
