package app.n_zik.android.data.database.migration.v40to49

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Removes the unused shared history; per-page histories remain in profile preferences. */
val From42To43Migration = object : Migration(42, 43) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `SearchQuery`")
    }
}
