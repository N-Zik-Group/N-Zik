@file:UnstableApi

package app.n_zik.android.data.profiles.legacy

import java.io.File
import android.database.sqlite.SQLiteDatabase
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.database.VersionTable
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.data.profiles.storage.ReadOnlyProfileCache
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot
import app.n_zik.android.data.settings.options.ExoPlayerDiskDownloadCacheMaxSize

internal val legacyMediaDatabaseSideFiles = listOf("", "-wal", "-journal")

internal data class DownloadRow(val id: String, val cacheKey: String, val length: Long)

internal fun completedRows(index: File, work: File? = null): List<DownloadRow> {
    if (!index.exists()) return emptyList()
    val copy = work?.resolve("validate.db")
    if (copy != null) copyDatabase(index, copy)
    val snapshot = copy ?: index
    return SQLiteDatabase.openDatabase(snapshot.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
        db.rawQuery("PRAGMA quick_check", null).use {
            check(it.moveToFirst() && it.getString(0) == "ok" && !it.moveToNext()) { "Invalid Media3 index" }
        }
        val present = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='ExoPlayerDownloads'", null)
            .use { it.moveToFirst() }
        val rows = if (!present) emptyList() else {
            check(VersionTable.getVersion(db, VersionTable.FEATURE_OFFLINE, "") == 3) {
                "The legacy download index version has not been verified"
            }
            val provider = object : DatabaseProvider {
                override fun getReadableDatabase(): SQLiteDatabase = db
                override fun getWritableDatabase(): SQLiteDatabase = db
            }
            DefaultDownloadIndex(provider).getDownloads().use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val download = cursor.download
                        check(download.state == Download.STATE_COMPLETED) { "A legacy download request has unverified ownership" }
                        val id = download.request.id
                        add(DownloadRow(id, download.request.customCacheKey ?: id, download.contentLength))
                    }
                }
            }
        }
        db.rawQuery("PRAGMA journal_mode=DELETE", null).use {
            check(it.moveToFirst() && it.getString(0).equals("delete", ignoreCase = true))
        }
        rows
    }
}

internal fun verifyQuota(limit: ExoPlayerDiskDownloadCacheMaxSize, used: Long) {
    val maximum = if (limit == ExoPlayerDiskDownloadCacheMaxSize.Disabled) 0L else limit.bytes
    if (limit != ExoPlayerDiskDownloadCacheMaxSize.Unlimited && used > maximum) {
        throw LegacySeparationStatus.Quota("The profile quota cannot keep all verified downloads")
    }
}

internal fun verifyIndexVersions(index: File, caches: List<ReadOnlyProfileCache>) {
    val used = caches.filter { it.cacheSpace > 0 && it.uid >= 0 }
    if (used.isEmpty()) return
    check(index.isFile) { "The legacy cache index is missing" }
    SQLiteDatabase.openDatabase(index.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
        used.forEach { cache ->
            check(VersionTable.getVersion(db, VersionTable.FEATURE_CACHE_CONTENT_METADATA, cache.uid.toString(16)) == 1) {
                "The legacy cache content index version has not been verified"
            }
        }
    }
}

internal fun verifyDownloadOwnership(records: List<DownloadRow>, cache: ReadOnlyProfileCache, library: File, work: File) {
    if (records.isEmpty()) return
    check(library.isFile) { "The consumer has no library to verify ownership" }
    val snapshot = work.resolve("library.db")
    copyDatabase(library, snapshot)
    SQLiteDatabase.openDatabase(snapshot.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
        records.forEach { entry ->
            check(entry.length > 0 && cache.isCached(entry.cacheKey, 0, entry.length)) {
                "A completed legacy download is not fully readable"
            }
            db.rawQuery(
                "SELECT 1 FROM Song JOIN Format ON Format.songId = Song.id WHERE Song.id = ? AND Format.contentLength = ? LIMIT 1",
                arrayOf(entry.id, entry.length.toString()),
            ).use { check(it.moveToFirst()) { "A legacy download is not verified for this profile" } }
        }
    }
}

internal fun verifySpanInventory(directory: File, cache: ReadOnlyProfileCache) {
    if (!directory.exists()) return
    val bytes = directory.walkTopDown().filter { it.isFile && it.extension == "exo" }.sumOf { it.length() }
    check(cache.cacheSpace == bytes) { "Some legacy spans are absent from the Media3 index" }
}

internal fun verifyCache(before: ReadOnlyProfileCache, after: ReadOnlyProfileCache) {
    check(before.uid == after.uid && before.keys == after.keys)
    before.keys.forEach { key ->
        fun spans(cache: ReadOnlyProfileCache) = cache.getCachedSpans(key).map { it.position to it.length }
        check(spans(before) == spans(after) && before.getContentMetadata(key) == after.getContentMetadata(key)) {
            "A published Media3 cache differs from the verified source"
        }
    }
}

internal fun copyDatabase(source: File, destination: File) {
    legacyMediaDatabaseSideFiles.forEach { suffix ->
        val from = checkNotNull(source.parentFile).resolve(source.name + suffix)
        val to = checkNotNull(destination.parentFile).resolve(destination.name + suffix)
        ProfileResetSnapshot.copyTree(from, to)
    }
}
