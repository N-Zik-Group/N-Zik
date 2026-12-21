package app.n_zik.android.data.database.migration.v20to29

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import timber.log.Timber

class From26To27Migration : Migration(26, 27) {

    override fun migrate(db: SupportSQLiteDatabase) {
        try {
            db.execSQL("ALTER TABLE Album ADD COLUMN isYoutubeAlbum INTEGER NOT NULL DEFAULT 0;")
        } catch (e: Exception) {
            Timber.tag("From26To27Migration").e("Database error ${e.stackTraceToString()}")
        }
        try {
            db.execSQL("ALTER TABLE Artist ADD COLUMN isYoutubeArtist INTEGER NOT NULL DEFAULT 0;")
        } catch (e: Exception) {
            Timber.tag("From26To27Migration").e("Database error ${e.stackTraceToString()}")
        }
        try {
            db.execSQL("ALTER TABLE SongPlaylistMap ADD COLUMN dateAdded INTEGER NULL;")
        } catch (e: Exception) {
            Timber.tag("From26To27Migration").e("Database error ${e.stackTraceToString()}")
        }

    }
}
