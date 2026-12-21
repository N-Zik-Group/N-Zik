package app.n_zik.android.core.database.migration.v40to49

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Stores an episode's source independently of the playlists that contain it. */
val From44To45Migration = object : Migration(44, 45) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `Song` ADD COLUMN `podcastBrowseId` TEXT")
        db.execSQL("""
            UPDATE Song
            SET podcastBrowseId = (
                SELECT CASE WHEN COUNT(DISTINCT P.browseId) = 1 THEN MIN(P.browseId) END
                FROM SongPlaylistMap M JOIN Playlist P ON P.id = M.playlistId
                WHERE M.songId = Song.id AND P.isEditable = 0 AND substr(P.browseId, 1, 4) = 'MPSP'
            )
            WHERE id IN (
                SELECT M.songId FROM SongPlaylistMap M JOIN Playlist P ON P.id = M.playlistId
                WHERE P.isEditable = 0 AND substr(P.browseId, 1, 4) = 'MPSP'
            )
        """.trimIndent())
    }
}
