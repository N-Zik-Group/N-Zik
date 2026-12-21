package app.n_zik.android.data.database.migration.v20to29

import androidx.room.DeleteColumn
import androidx.room.migration.AutoMigrationSpec

@DeleteColumn.Entries(
    DeleteColumn("Artist", "shuffleVideoId"),
    DeleteColumn("Artist", "shufflePlaylistId"),
    DeleteColumn("Artist", "radioVideoId"),
    DeleteColumn("Artist", "radioPlaylistId"),
)
class From20To21Migration : AutoMigrationSpec
