package app.n_zik.android.components.playlist

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import android.util.AtomicFile
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber

internal class PlaylistSourceSnapshot private constructor(
    private val file: AtomicFile,
    private val identity: String,
    private val browseId: String?,
) {
    @Serializable
    private data class Snapshot(val identity: String, val browseId: String? = null, val songIds: Set<String> = emptySet())

    fun previousIds(): Set<String> =
        read()?.takeIf { it.identity == identity && browseId != null && it.browseId == browseId }?.songIds.orEmpty()

    fun discard(): Boolean = write(Snapshot(identity))

    fun seed(ids: Set<String>) {
        // An explicit relink or a refresh may have already claimed this new row.
        if (read()?.identity != identity) remember(ids)
    }

    fun remember(ids: Set<String>) {
        if (previousIds() != ids) write(Snapshot(identity, browseId, ids))
    }

    private fun read(): Snapshot? = try {
        Json.decodeFromString<Snapshot>(file.readFully().decodeToString())
    } catch (_: FileNotFoundException) {
        null
    } catch (error: Exception) {
        Timber.tag("PlaylistRefresh").w(error, "Unable to read the source snapshot")
        null
    }

    private fun write(snapshot: Snapshot): Boolean {
        val bytes = Json.encodeToString(snapshot).encodeToByteArray()
        return try {
            val output = file.startWrite()
            try {
                output.write(bytes)
                file.finishWrite(output)
            } catch (error: IOException) {
                file.failWrite(output)
                throw error
            }
            file.readFully().contentEquals(bytes).also { saved ->
                if (!saved) Timber.tag("PlaylistRefresh").w("Unable to verify the new source snapshot")
            }
        } catch (error: IOException) {
            Timber.tag("PlaylistRefresh").w(error, "Unable to save the source snapshot")
            false
        }
    }

    companion object {
        fun open(context: Context, owner: ProfileStorageIdentity, playlistId: Long, browseId: String?): PlaylistSourceSnapshot? {
            val databaseName = DatabaseInitializer.Instance.openHelper.databaseName
            val databaseIdentity = if (databaseName == null) "memory" else try {
                val stat = Os.stat(context.getDatabasePath(databaseName).path)
                "${stat.st_dev}:${stat.st_ino}"
            } catch (error: ErrnoException) {
                Timber.tag("PlaylistRefresh").w(error, "Unable to identify the playlist database")
                return null
            }
            // A database-only restore can replace the file independently of the profile directory.
            val identity = "${owner.generation}:$databaseIdentity"
            val path = context.filesDir.resolve("profiles/${owner.id}/playlist-source-snapshots/$playlistId.json")
            return PlaylistSourceSnapshot(AtomicFile(path), identity, browseId)
        }
    }
}
