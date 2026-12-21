package app.n_zik.android.data.database.migration.v10to19

import androidx.room.RenameTable
import androidx.room.migration.AutoMigrationSpec

@RenameTable("SongInPlaylist", "SongPlaylistMap")
@RenameTable("SortedSongInPlaylist", "SortedSongPlaylistMap")
class From11To12Migration : AutoMigrationSpec
