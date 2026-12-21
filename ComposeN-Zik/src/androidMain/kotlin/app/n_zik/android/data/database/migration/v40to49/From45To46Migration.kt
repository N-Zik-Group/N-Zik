package app.n_zik.android.data.database.migration.v40to49

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Adds per-playlist provenance without assigning account ownership to existing bookmarks. */
val From45To46Migration = object : Migration(45, 46) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS PlaylistSourceState (
                playlistId INTEGER NOT NULL,
                sourceBrowseId TEXT,
                provenance TEXT,
                mirrorAccountKey TEXT,
                mirrorPlaylistId TEXT,
                PRIMARY KEY(playlistId),
                FOREIGN KEY(playlistId) REFERENCES Playlist(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("""
            CREATE UNIQUE INDEX IF NOT EXISTS index_PlaylistSourceState_mirrorAccountKey_mirrorPlaylistId
            ON PlaylistSourceState (mirrorAccountKey, mirrorPlaylistId)
        """.trimIndent())
    }
}
