package app.n_zik.android.data.backup.archive

import java.io.File
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import app.n_zik.android.design.image.OWNED_COVER_EXTENSION_PATTERN
import app.n_zik.android.design.image.validateOwnedArtwork
import app.n_zik.android.data.backup.database.backupTableColumns
import app.n_zik.android.data.backup.database.openBackupDatabase
import app.n_zik.android.data.backup.database.playlistNames
import app.n_zik.android.data.database.writes.LibraryBackupSchema
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.storage.LEGACY_PLAYLIST_THUMBNAIL_DIR
import app.n_zik.android.data.profiles.storage.ProfileDataDirNames
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.coversDir
import app.n_zik.android.data.profiles.preferences.isLegacyStorageShared
import app.n_zik.android.data.profiles.storage.ownedPlaylistThumbnail
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot

internal object BackupImageReferences {
    const val COVERS = "covers"
    const val THUMBNAILS = LEGACY_PLAYLIST_THUMBNAIL_DIR
    private val coverTables = listOf("Song", "Album", "Artist")
    private val coverName = Regex("cover_[^/\\\\\\p{Cntrl}]+\\.(?:$OWNED_COVER_EXTENSION_PATTERN)")

    fun isCoverName(name: String): Boolean = coverName.matches(name)

    fun collect(context: Context, profile: String, snapshot: File): Map<String, File> {
        val images = linkedMapOf<String, File>()
        val baseCoverDir = ProfileDataDirNames.COVERS_DIR
        val allowedCoverDirs = setOf(
            coversDir(context, profile).canonicalFile,
            context.filesDir.resolve(baseCoverDir).canonicalFile,
            if (profile == DEFAULT_PROFILE_ID) context.filesDir.resolve(baseCoverDir).canonicalFile
            else context.filesDir.resolve("${baseCoverDir}_$profile").canonicalFile,
        )
        openBackupDatabase(snapshot, SQLiteDatabase.OPEN_READONLY).use { db ->
            val origins = mutableMapOf<String, String>()
            val ambiguous = mutableSetOf<String>()
            for (cover in coverReferences(db)) {
                // A cover may still point at the previously configured sharing directory.
                val file = cover.path
                val name = "$COVERS/${file.name}"
                val origin = coverOrigin(file)
                val previous = origins.putIfAbsent(name, origin)
                if (previous != null && previous != origin) ambiguous += name
                val directory = file.parentFile ?: continue
                if (directory.canonicalFile !in allowedCoverDirs) continue
                val owned = childFile(directory, file.name)
                if (owned.isFile && owned.length() > 0L) images[name] = owned
            }
            require(ambiguous.none(images::containsKey)) { "Ambiguous cover filename" }
            for (name in playlistNames(db)) {
                val owned = ownedPlaylistThumbnail(context, profile, name)
                if (owned.isFile && owned.length() > 0L) images["$THUMBNAILS/$name"] = owned
            }
        }
        return images
    }

    private fun coverOrigin(file: File): String {
        val path = (if (file.isAbsolute) file.canonicalPath else file.path).replace(File.separatorChar, '/')
        // A backup from another device may refer to either Android user-0 path alias.
        return if (path.startsWith("/data/data/")) "/data/user/0/" + path.removePrefix("/data/data/") else path
    }

    private data class CoverReference(
        val table: String,
        val id: String,
        val path: File,
        val prefix: String,
        val usesFileUri: Boolean,
    )

    private fun coverReferences(db: SQLiteDatabase): Sequence<CoverReference> = sequence {
        for (table in coverTables) {
            val columns = backupTableColumns(db, table)
            if ("id" !in columns || "thumbnailUrl" !in columns) continue
            db.rawQuery("SELECT id, thumbnailUrl FROM `$table` WHERE thumbnailUrl IS NOT NULL", null).use { rows ->
                while (rows.moveToNext()) {
                    val id = rows.getString(0) ?: continue
                    val url = rows.getString(1)
                    val local = cleanPrefix(url)
                    val uri = Uri.parse(local)
                    val isRawPath = File(local).isAbsolute
                    val path = when {
                        isRawPath -> local
                        uri.scheme == "file" && uri.authority.isNullOrEmpty() -> uri.path?.let { decoded ->
                            // Android's file URI rendering inserts a slash before a Windows test drive.
                            if (File.separatorChar == '\\' && Regex("^/[A-Za-z]:[/\\\\]").containsMatchIn(decoded)) {
                                decoded.drop(1)
                            } else decoded
                        }
                        else -> null
                    } ?: continue
                    val file = File(path)
                    val coverDir = file.parentFile?.name
                    val appCoverDir = ProfileDataDirNames.COVERS_DIR
                    if ((file.isAbsolute || path.startsWith('/')) && coverName.matches(file.name) &&
                        (coverDir == appCoverDir || coverDir?.startsWith("${appCoverDir}_") == true)
                    ) {
                        yield(CoverReference(table, id, file, url.removeSuffix(local), usesFileUri = !isRawPath))
                    }
                }
            }
        }
    }

    /** Copies the consumer database and changes only verified references to the old shared cover root. */
    fun relocateSharedCovers(
        sourceDatabase: File,
        stagedDatabase: File,
        oldRoot: File,
        newRoot: File,
        verifyCover: (String) -> Unit,
    ): Boolean {
        if (!sourceDatabase.isFile) {
            check(listOf("-wal", "-journal", "-shm").none { File(sourceDatabase.path + it).exists() })
            return false
        }
        listOf("", "-wal", "-journal").forEach { suffix ->
            ProfileResetSnapshot.copyTree(File(sourceDatabase.path + suffix), File(stagedDatabase.path + suffix))
        }
        return openBackupDatabase(stagedDatabase, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.rawQuery("PRAGMA quick_check", null).use {
                check(it.moveToFirst() && it.getString(0) == "ok" && !it.moveToNext()) { "Invalid profile library" }
            }
            val references = coverReferences(db).filter {
                it.path.parentFile?.canonicalFile == oldRoot.canonicalFile
            }.toList()
            if (references.isEmpty()) return@use false
            references.map { it.path.name }.distinct().forEach { name ->
                verifyCover(name)
                validateOwnedArtwork(childFile(newRoot, name))
            }
            db.rawQuery("PRAGMA journal_mode=DELETE", null).use {
                check(it.moveToFirst() && it.getString(0).equals("delete", ignoreCase = true))
            }
            db.beginTransaction()
            try {
                for (reference in references) {
                    val file = childFile(newRoot, reference.path.name)
                    val path = if (reference.usesFileUri) Uri.fromFile(file).toString() else file.absolutePath
                    db.execSQL(
                        "UPDATE `${reference.table}` SET thumbnailUrl = ? WHERE id = ?",
                        arrayOf(reference.prefix + path, reference.id),
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            val oldReferences = coverReferences(db).any { it.path.parentFile?.canonicalFile == oldRoot.canonicalFile }
            check(!oldReferences) { "Shared cover references remain in the prepared library" }
            true
        }
    }

    fun validateAndMapImages(
        context: Context,
        database: File,
        images: Map<String, File>,
        profile: String,
    ): Map<File, File> {
        val targets = linkedMapOf<File, File>()
        val flags = if (images.isEmpty()) SQLiteDatabase.OPEN_READONLY else SQLiteDatabase.OPEN_READWRITE
        openBackupDatabase(database, flags).use { db ->
            db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                check(cursor.moveToFirst() && cursor.getString(0) == "ok" && !cursor.moveToNext()) {
                    "Database integrity check failed"
                }
            }
            LibraryBackupSchema.validate(context, db)
            if (images.isEmpty()) return targets

            // Use a rollback journal for staged edits so the installed file is self-contained.
            db.rawQuery("PRAGMA journal_mode=DELETE", null).use { cursor ->
                check(cursor.moveToFirst() && cursor.getString(0).equals("delete", ignoreCase = true))
            }
            val matched = mutableSetOf<String>()
            val coverDir = coversDir(context, profile)
            // Close query cursors before updating their tables.
            val references = coverReferences(db).filter { "$COVERS/${it.path.name}" in images }.toList()
            check(references.isEmpty() || !isLegacyStorageShared(context, profile, ProfileDataItem.IMAGES)) {
                "The historical shared cover directory is still protected"
            }
            val origins = mutableMapOf<String, String>()
            db.beginTransaction()
            try {
                for (cover in references) {
                    val name = "$COVERS/${cover.path.name}"
                    val origin = coverOrigin(cover.path)
                    val previous = origins.putIfAbsent(name, origin)
                    require(previous == null || previous == origin) { "Ambiguous cover filename" }
                    val target = childFile(coverDir, cover.path.name)
                    targets[target] = images.getValue(name)
                    matched += name
                    val replacement = if (cover.usesFileUri) Uri.fromFile(target).toString() else target.absolutePath
                    db.execSQL(
                        "UPDATE `${cover.table}` SET thumbnailUrl = ? WHERE id = ?",
                        arrayOf(cover.prefix + replacement, cover.id),
                    )
                }
                for (playlist in playlistNames(db)) {
                    val name = "$THUMBNAILS/$playlist"
                    val image = images[name] ?: continue
                    targets[ownedPlaylistThumbnail(context, profile, playlist)] = image
                    matched += name
                }
                require(matched == images.keys) { "Archive contains an image unrelated to the database" }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        return targets
    }

    private fun childFile(directory: File, name: String): File {
        val target = File(directory, name)
        require(directory.canonicalFile == File(directory.parentFile?.canonicalFile, directory.name) &&
            target.canonicalFile == File(directory.canonicalFile, name)
        ) {
            "Invalid backup image path"
        }
        return target
    }
}
