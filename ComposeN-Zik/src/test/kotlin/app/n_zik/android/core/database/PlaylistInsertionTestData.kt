package app.n_zik.android.core.database

import androidx.room.Room
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import kotlinx.coroutines.runBlocking
import org.junit.Test

internal object PlaylistInsertionTestData {
    // Test callers are synchronous; wait for Room's write before inspecting positions.
    fun add(playlist: Playlist, vararg ids: String) = runBlocking<Unit> {
        Database.mapIgnore(playlist, *ids.map { Song.makePlaceholder(it) }.toTypedArray())
    }

    // Query the committed rows from synchronous JUnit assertions.
    fun ids(db: DatabaseInitializer, playlist: Playlist) = runBlocking { db.songPlaylistMapTable.songsByPositionDirect(playlist.id).map { it.id } }
    // Query persisted positions through Room before returning to JUnit.
    fun positions(db: DatabaseInitializer, playlist: Playlist) = runBlocking { ids(db, playlist).map { db.songPlaylistMapTable.findPositionOf(it, playlist.id) } }
}
