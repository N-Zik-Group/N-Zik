package app.n_zik.android.feature.settings.components.data.space

import java.io.File
import java.io.IOException
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.runBlocking
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.cleanup.CleanupResult
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.profiles.storage.isProcessStorageProfile
import app.n_zik.android.data.profiles.storage.profileStorageIdentity

internal fun measureLyricsTextBytes(file: File): Long =
    try {
        openLyricsDatabase(file, SQLiteDatabase.OPEN_READONLY).use { database ->
            if (!database.supportsFetchedLyricsCleanup()) return@use 0L
            database.rawQuery(
                "SELECT TOTAL(length(CAST(data AS BLOB))) FROM Lyrics WHERE $fetchedLyricsSelection",
                arrayOf(System.currentTimeMillis().toString()),
            ).use { rows ->
                if (rows.moveToFirst()) rows.getLong(0) else 0L
            }
        }
    } catch (error: SQLiteException) {
        throw IOException("Lyrics size is unavailable", error)
    }

internal data class FetchedLyricsCleanup(
    val owner: ProfileStorageIdentity,
    val cutoff: Long,
    val device: Long,
    val inode: Long,
)

private fun lyricsDatabaseFile(context: Context, owner: String): File {
    val path = context.getDatabasePath(Database.fileNameForProfile(owner))
    return checkNotNull(path.parentFile).canonicalFile.resolve(path.name)
}

private fun openLyricsDatabase(file: File, flags: Int): SQLiteDatabase =
    SQLiteDatabase.openDatabase(file.path, null, flags) {
        // A storage operation must not remove a damaged library database.
    }

private const val fetchedLyricsSelection = "isEdited = 0 AND (lastFetchedAt IS NULL OR lastFetchedAt <= ?)"

private fun SQLiteDatabase.supportsFetchedLyricsCleanup(): Boolean =
    rawQuery("PRAGMA table_info(Lyrics)", null).use { columns ->
        val name = columns.getColumnIndexOrThrow("name")
        val fields = buildSet { while (columns.moveToNext()) add(columns.getString(name)) }
        fields.containsAll(listOf("data", "isEdited", "lastFetchedAt"))
    }

internal fun captureFetchedLyrics(context: Context, owner: ProfileStorageIdentity): FetchedLyricsCleanup? =
    DatabaseRestoreJournal.withProfileStorageMutation(context) {
        if (profileStorageIdentity(context, owner.id) != owner) return@withProfileStorageMutation null
        val file = lyricsDatabaseFile(context, owner.id)
        if (!file.isFile || file.canonicalFile != file) return@withProfileStorageMutation null
        val stat = Os.lstat(file.path)
        if (!OsConstants.S_ISREG(stat.st_mode)) return@withProfileStorageMutation null
        val cutoff = System.currentTimeMillis()
        openLyricsDatabase(file, SQLiteDatabase.OPEN_READONLY).use { database ->
            if (!database.supportsFetchedLyricsCleanup()) return@use null
            database.rawQuery(
                "SELECT 1 FROM Lyrics WHERE $fetchedLyricsSelection LIMIT 1",
                arrayOf(cutoff.toString()),
            ).use { rows ->
                if (rows.moveToFirst()) FetchedLyricsCleanup(owner, cutoff, stat.st_dev, stat.st_ino) else null
            }
        }
    }

internal fun clearFetchedLyrics(context: Context, target: FetchedLyricsCleanup): CleanupResult =
    DatabaseRestoreJournal.withProfileStorageMutation(context) {
        val owner = target.owner
        if (profileStorageIdentity(context, owner.id) != owner) return@withProfileStorageMutation CleanupResult.SKIPPED
        val file = lyricsDatabaseFile(context, owner.id)
        if (!file.isFile || file.canonicalFile != file) return@withProfileStorageMutation CleanupResult.SKIPPED
        val stat = Os.lstat(file.path)
        if (!OsConstants.S_ISREG(stat.st_mode) || stat.st_dev != target.device || stat.st_ino != target.inode) {
            return@withProfileStorageMutation CleanupResult.SKIPPED
        }
        if (isProcessStorageProfile(context, owner.id)) {
            if (!isCurrentProcessStorageProfile(context, owner)) return@withProfileStorageMutation CleanupResult.SKIPPED
            val lyricsTable = Database.lyricsTable
            // The synchronous journal lock must cover the inode check and SQL write.
            // Wait for Room directly here, since FIFO database work may need this lock.
            runBlocking(NzikDispatchers.DATA) { lyricsTable.deleteFetchedLyrics(target.cutoff) }
        } else {
            openLyricsDatabase(file, SQLiteDatabase.OPEN_READWRITE).use { database ->
                database.delete("Lyrics", fetchedLyricsSelection, arrayOf(target.cutoff.toString()))
            }
        }
        CleanupResult.COMPLETED
    }
