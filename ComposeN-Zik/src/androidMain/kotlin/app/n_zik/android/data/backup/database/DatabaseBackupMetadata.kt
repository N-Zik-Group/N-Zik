package app.n_zik.android.data.backup.database

import android.database.sqlite.SQLiteDatabase
import app.n_zik.android.data.profiles.storage.playlistThumbnailName
import app.n_zik.android.data.backup.restore.PlaylistRestoreIdentity

internal fun playlistNames(db: SQLiteDatabase): Set<String> {
    if ("id" !in backupTableColumns(db, "Playlist")) return emptySet()
    return db.rawQuery("SELECT id FROM Playlist", null).use { rows ->
        buildSet {
            while (rows.moveToNext()) {
                val name = "playlist_${rows.getString(0)}"
                if (playlistThumbnailName.matches(name)) add(name)
            }
        }
    }
}

internal fun playlistRestoreIdentities(db: SQLiteDatabase): Map<Long, PlaylistRestoreIdentity> {
    val fields = backupTableColumns(db, "Playlist")
    if ("id" !in fields || "name" !in fields) return emptyMap()
    val browseId = if ("browseId" in fields) "browseId" else "NULL"
    val mirrorFields = backupTableColumns(db, "PlaylistSourceState")
    val mirrors = if ("mirrorAccountKey" in mirrorFields && "mirrorPlaylistId" in mirrorFields) {
        db.rawQuery("SELECT playlistId, mirrorAccountKey, mirrorPlaylistId FROM PlaylistSourceState", null).use { rows ->
            buildMap {
                while (rows.moveToNext()) {
                    if (!rows.isNull(1) && !rows.isNull(2)) put(rows.getLong(0), rows.getString(1) to rows.getString(2))
                }
            }
        }
    } else emptyMap()
    val tracks = mutableMapOf<Long, MutableList<String>>()
    val mappingFields = backupTableColumns(db, "SongPlaylistMap")
    if (mappingFields.containsAll(listOf("playlistId", "songId", "position"))) {
        db.rawQuery("SELECT playlistId, songId FROM SongPlaylistMap ORDER BY playlistId, position, songId", null).use { rows ->
            while (rows.moveToNext()) tracks.getOrPut(rows.getLong(0)) { mutableListOf() }.add(rows.getString(1))
        }
    }
    return db.rawQuery("SELECT id, name, $browseId FROM Playlist", null).use { rows ->
        buildMap {
            while (rows.moveToNext()) {
                val id = rows.getLong(0)
                put(id, PlaylistRestoreIdentity(rows.getString(1), rows.getString(2), tracks[id].orEmpty(), mirrors[id]))
            }
        }
    }
}

internal fun backupTableColumns(db: SQLiteDatabase, table: String): Set<String> =
    db.rawQuery("PRAGMA table_info(`$table`)", null).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) }
    }
