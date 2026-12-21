package app.n_zik.android.data.backup.database

import app.n_zik.android.data.backup.archive.BackupImageReferences

import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseLockedException
import android.net.Uri
import timber.log.Timber

import app.n_zik.android.design.image.validateOwnedArtwork
import app.n_zik.android.data.backup.archive.BackupImageReferences.COVERS
import app.n_zik.android.data.backup.archive.BackupImageReferences.THUMBNAILS
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.LEGACY_PLAYLIST_THUMBNAIL_DIR
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.coversDir
import app.n_zik.android.data.profiles.preferences.isLegacyStorageShared
import app.n_zik.android.data.profiles.storage.ownedPlaylistThumbnail
import app.n_zik.android.data.profiles.storage.playlistThumbnailDir
import app.n_zik.android.data.profiles.storage.playlistThumbnailName
import app.n_zik.android.data.profiles.storage.profileStorageGeneration
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions
import app.n_zik.android.requireLibraryAccess
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.backup.restore.PlaylistRestoreIdentity
import app.n_zik.android.data.backup.restore.PlaylistRestoreState
import app.n_zik.android.data.backup.restore.displacedPlaylistIds

/** Prepares and installs portable library backups without opening Room. Call off the main thread. */
internal object DatabaseBackup {
    const val SQLITE_MIME = "application/vnd.sqlite3"
    const val ZIP_MIME = "application/zip"

    val importMimes: Array<String>
        get() = arrayOf(SQLITE_MIME, "application/x-sqlite3", ZIP_MIME, "application/x-zip-compressed", "application/octet-stream")

    private const val DATABASE_ENTRY = "database.db"
    private const val MAX_DATABASE = 2L * 1024 * 1024 * 1024
    private const val MAX_IMAGE = 64L * 1024 * 1024
    private const val MAX_TOTAL = 4L * 1024 * 1024 * 1024
    internal const val MAX_ENTRIES = 50_000
    private val sidecars = listOf("-wal", "-shm", "-journal")

    internal enum class Format(val extension: String, val mime: String) {
        SQLITE("sqlite", SQLITE_MIME),
        ZIP("zip", ZIP_MIME),
    }

    /** An immutable payload. Closing it removes the staged export. */
    internal class Export internal constructor(
        val file: File,
        val format: Format,
        private val lease: DatabaseExportStaging.Lease? = null,
    ) : Closeable {
        fun handOffToPicker() {
            lease?.handOffToPicker()
        }

        fun writeTo(context: Context, uri: Uri) {
            file.inputStream().use { input ->
                val output = checkNotNull(context.contentResolver.openOutputStream(uri, "wt")) {
                    "Could not open the backup destination"
                }
                output.use { input.copyTo(it) }
            }
        }

        override fun close() {
            if (lease == null) file.parentFile?.deleteRecursively() else lease.close()
        }
    }

    @Synchronized
    fun prepareRescueExport(context: Context, profile: String, expectedGeneration: String? = null): Export =
        DatabaseRestoreJournal.withRescueSnapshot(context) {
            check(expectedGeneration == null || profileStorageIdentity(context, profile)?.generation == expectedGeneration) {
                "Export profile changed"
            }
            prepareExport(context, profile)
        }

    /** Captures the database and only the covers associated with that snapshot. */
    @Synchronized
    fun prepareExport(context: Context, profile: String): Export {
        context.requireLibraryAccess()
        val source = context.getDatabasePath(Database.fileNameForProfile(profile))
        val lease = DatabaseExportStaging.create(context)
        val stage = lease.directory
        try {
            val snapshot = stage.resolve(DATABASE_ENTRY)
            snapshotDatabase(source, snapshot)
            val images = BackupImageReferences.collect(context, profile, snapshot)
            if (images.isEmpty()) return Export(snapshot, Format.SQLITE, lease)

            val archive = stage.resolve("backup.zip")
            val stagedImage = stage.resolve("image")
            check(images.size + 1 <= MAX_ENTRIES) { "Too many files in the backup" }
            var remaining = MAX_TOTAL
            ZipOutputStream(archive.outputStream().buffered()).use { zip ->
                for ((name, file) in mapOf(DATABASE_ENTRY to snapshot) + images) {
                    val entry = if (name == DATABASE_ENTRY) {
                        snapshot
                    } else {
                        // Decode the same bytes that will enter the archive, even if the source
                        // is being edited. One scratch file bounds additional staging space.
                        file.inputStream().use { source ->
                            stagedImage.outputStream().use { source.copyBounded(it, minOf(remaining, MAX_IMAGE)) }
                        }
                        validateOwnedArtwork(stagedImage)
                        stagedImage
                    }
                    zip.putNextEntry(ZipEntry(name))
                    val limit = if (name == DATABASE_ENTRY) MAX_DATABASE else MAX_IMAGE
                    remaining -= entry.inputStream().use { it.copyBounded(zip, minOf(remaining, limit)) }
                    zip.closeEntry()
                }
            }
            stagedImage.delete()
            check(archive.length() <= MAX_TOTAL) { "Backup exceeds its size limit" }
            return Export(archive, Format.ZIP, lease)
        } catch (error: Throwable) {
            lease.close()
            throw error
        }
    }

    @Synchronized
    fun restoreFromRescue(context: Context, uri: Uri, profile: String) {
        DatabaseRestoreJournal.withRescueMutation(context) { restore(context, uri, profile) }
    }

    /**
     * Validates the entire input and rewrites staged cover references before [beforeReplace]
     * closes a live database. Installation preserves the old database, sidecars, and replaced
     * images if any write fails.
     */
    fun restore(context: Context, uri: Uri, profile: String, beforeReplace: () -> Unit = {}) {
        restore(context, profile, beforeReplace) {
            checkNotNull(context.contentResolver.openInputStream(uri)) { "Could not open the backup" }
        }
    }

    @Synchronized
    internal fun restore(
        context: Context,
        profile: String,
        beforeReplace: () -> Unit = {},
        openInput: () -> InputStream,
    ) {
        prepareRestore(context, profile, openInput).use { it.install(beforeReplace = beforeReplace) }
    }

    internal fun prepareRestore(context: Context, uri: Uri, profile: String): Restore =
        prepareRestore(context, profile) {
            checkNotNull(context.contentResolver.openInputStream(uri)) { "Could not open the backup" }
        }

    private fun prepareRestore(context: Context, profile: String, openInput: () -> InputStream): Restore {
        context.requireLibraryAccess()
        val generation = profileStorageGeneration(context, profile)
        val staging = DatabaseRestoreJournal.createImportStage(context)
        val stage = staging.directory
        try {
            val payload = stage.resolve("input")
            val sqlite = openInput().buffered().use { input ->
                input.mark(16)
                val header = ByteArray(16)
                var length = 0
                while (length < header.size) {
                    val read = input.read(header, length, header.size - length)
                    if (read < 0) break
                    length += read
                }
                input.reset()

                val sqliteInput = RescueFiles.isValidSqliteHeader(header) && length == header.size
                val zipInput = header.take(4) == listOf<Byte>(0x50, 0x4b, 0x03, 0x04)
                require(sqliteInput || zipInput) { "Unrecognized database backup" }
                payload.outputStream().use { input.copyBounded(it, if (sqliteInput) MAX_DATABASE else MAX_TOTAL) }
                sqliteInput
            }

            val extracted = if (sqlite) mapOf(DATABASE_ENTRY to payload) else extractZip(payload, stage)
            val database = checkNotNull(extracted[DATABASE_ENTRY]) { "Database entry is missing" }
            val images = extracted - DATABASE_ENTRY
            val targets = BackupImageReferences.validateAndMapImages(context, database, images, profile)
            val playlistIdentities = openBackupDatabase(database, SQLiteDatabase.OPEN_READONLY).use(::playlistRestoreIdentities)
            return Restore(context, profile, generation, staging, database, targets, playlistIdentities)
        } catch (error: Throwable) {
            runCatching { staging.close() }.onFailure(error::addSuppressed)
            throw error
        }
    }

    internal class Restore(
        private val context: Context,
        private val profile: String,
        private val generation: String,
        private val staging: DatabaseRestoreJournal.ImportStage,
        private val database: File,
        private val targets: Map<File, File>,
        private val playlistIdentities: Map<Long, PlaylistRestoreIdentity>,
    ) : Closeable {
        fun install(onCommitted: () -> Unit = {}, beforeReplace: () -> Unit) {
            val dbFile = context.getDatabasePath(Database.fileNameForProfile(profile))
            var detachedFiles = emptySet<File>()
            DatabaseRestoreJournal.install(
                filesDir = context.filesDir,
                database = dbFile,
                files = targets + sidecars.associate { File(dbFile.path + it) to null } + (dbFile to database),
                additionalFiles = {
                    check(profileStorageGeneration(context, profile) == generation) { "The restore profile changed" }
                    PlaylistRestoreState.finishPending(context, profile)
                    val previous = if (dbFile.isFile) {
                        runCatching {
                            openBackupDatabase(dbFile, SQLiteDatabase.OPEN_READONLY).use(::playlistRestoreIdentities)
                        }.onFailure { Timber.tag("DatabaseBackup").w(it, "Could not verify previous playlist identities") }
                            .getOrDefault(emptyMap())
                    } else emptyMap()
                    val legacy = context.filesDir.canonicalFile.resolve(LEGACY_PLAYLIST_THUMBNAIL_DIR)
                    val owned = playlistThumbnailDir(context, profile)
                    val thumbnailIds = (legacy.list().orEmpty().asList() + owned.list().orEmpty().asList())
                        .filter(playlistThumbnailName::matches).mapNotNull { it.substringAfter('_').toLongOrNull() }.toSet()
                    val displaced = displacedPlaylistIds(previous, playlistIdentities)
                    val thumbnailsToDetach = displaced.intersect(thumbnailIds).mapNotNull { id ->
                        val target = ownedPlaylistThumbnail(context, profile, "playlist_$id")
                        target.takeUnless { it in targets || (it.isFile && it.length() == 0L) }
                    }
                    check(thumbnailsToDetach.size <= DatabaseRestoreJournal.PLAYLIST_THUMBNAIL_MASK_LIMIT) {
                        "Too many previous playlist thumbnails to detach"
                    }
                    val masks = thumbnailsToDetach.associateWith { target ->
                        staging.directory.resolve("empty-${target.name}").apply {
                            FileOutputStream(this).use { it.fd.sync() }
                        }
                    }
                    detachedFiles = masks.keys
                    masks + PlaylistRestoreState.stage(context, profile, generation, displaced, staging.directory)
                },
                afterReplace = {
                    onCommitted()
                    PlaylistRestoreState.finishPending(context, profile)
                },
                beforeReplace = {
                    check(profileStorageGeneration(context, profile) == generation) { "The restore profile changed" }
                    val relocatedCovers = targets.keys.filter { it.name.startsWith("cover_") }
                    if (relocatedCovers.isNotEmpty()) {
                        val directory = coversDir(context, profile).canonicalFile
                        check(!isLegacyStorageShared(context, profile, ProfileDataItem.IMAGES) &&
                            relocatedCovers.all { it.parentFile == directory }) { "The restore cover destination changed" }
                    }
                    for (target in targets.keys.filter { playlistThumbnailName.matches(it.name) }) {
                        check(target == ownedPlaylistThumbnail(context, profile, target.name)) {
                            "The restore playlist thumbnail destination changed"
                        }
                    }
                    beforeReplace()
                },
            )
            ArtworkRevisions.invalidateFiles(targets.keys + detachedFiles)
        }

        override fun close() = staging.close()
    }

    /** Reopens the prepared file after activity recreation while the document picker is open. */
    fun resumeExport(context: Context, path: String): Export {
        val file = File(path)
        val format = when (file.name) {
            DATABASE_ENTRY -> Format.SQLITE
            "backup.zip" -> Format.ZIP
            else -> error("Invalid staged database filename")
        }
        return Export(file, format, DatabaseExportStaging.resume(context, file))
    }

    /** Removes abandoned exports while retaining recent picker handoffs. */
    fun cleanAbandonedExports(context: Context) = DatabaseExportStaging.cleanAbandoned(context)

    private fun snapshotDatabase(source: File, snapshot: File) {
        check(source.isFile) { "Database file does not exist" }
        openBackupDatabase(source, SQLiteDatabase.OPEN_READWRITE).use { db ->
            repeat(3) {
                try {
                    RescueFiles.checkpointWal(source)
                    // A nonempty WAL detects writes between checkpoint and lock acquisition.
                    db.beginTransactionNonExclusive()
                } catch (_: RescueFiles.DatabaseBusyException) {
                    return@repeat
                } catch (_: SQLiteDatabaseLockedException) {
                    return@repeat
                }
                try {
                    if (File(source.path + "-wal").length() == 0L) {
                        snapshot.outputStream().use { sink ->
                            source.inputStream().use { it.copyBounded(sink, MAX_DATABASE) }
                        }
                        return
                    }
                } finally {
                    db.endTransaction()
                }
            }
        }
        Timber.tag("DatabaseBackup").w("Database changed while taking a snapshot")
        throw RescueFiles.DatabaseBusyException()
    }

    private fun extractZip(payload: File, stage: File): Map<String, File> {
        val files = linkedMapOf<String, File>()
        val seen = mutableSetOf<String>()
        var remaining = MAX_TOTAL
        // ZipFile requires a central directory, unlike ZipInputStream, which can silently accept
        // a ZIP truncated just after the last complete entry. Verify each entry's CRC explicitly.
        ZipFile(payload).use { zip ->
            require(zip.size() in 1..MAX_ENTRIES) { "Invalid archive entry count" }
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name
                require(seen.add(name)) { "Duplicate archive entry" }
                val limit = when {
                    name == DATABASE_ENTRY -> MAX_DATABASE
                    name == "$COVERS/" || name == "$THUMBNAILS/" -> 0L
                    name.startsWith("$COVERS/") && BackupImageReferences.isCoverName(name.substringAfter('/')) -> MAX_IMAGE
                    name.startsWith("$THUMBNAILS/") && playlistThumbnailName.matches(name.substringAfter('/')) -> MAX_IMAGE
                    else -> error("Invalid archive entry name")
                }
                val minimum = if (limit == 0L) 0L else 1L
                require(entry.size in minimum..minOf(limit, remaining)) { "Invalid archive entry size" }
                val target = stage.resolve("entry-${seen.size}")
                val crc = CRC32()
                val actual = CheckedInputStream(zip.getInputStream(entry), crc).use { source ->
                    target.outputStream().use { source.copyBounded(it, entry.size) }
                }
                require(actual == entry.size && crc.value == entry.crc) { "Corrupt archive entry" }
                remaining -= actual
                if (limit == MAX_IMAGE) validateOwnedArtwork(target)
                if (limit != 0L) files[name] = target
            }
        }
        return files
    }

    /** Copies the consumer database and rewrites verified references to the old cover root. */
    fun relocateSharedCovers(
        sourceDatabase: File,
        stagedDatabase: File,
        oldRoot: File,
        newRoot: File,
        verifyCover: (String) -> Unit,
    ): Boolean = BackupImageReferences.relocateSharedCovers(
        sourceDatabase, stagedDatabase, oldRoot, newRoot, verifyCover,
    )

    private fun InputStream.copyBounded(output: OutputStream, limit: Long): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = read(buffer)
            if (count < 0) return total
            total += count
            require(total <= limit) { "Backup exceeds its size limit" }
            output.write(buffer, 0, count)
        }
    }
}

private val keepCorruptDatabase = DatabaseErrorHandler { }

internal fun openBackupDatabase(file: File, flags: Int): SQLiteDatabase =
    SQLiteDatabase.openDatabase(file.absolutePath, null, flags, keepCorruptDatabase)
