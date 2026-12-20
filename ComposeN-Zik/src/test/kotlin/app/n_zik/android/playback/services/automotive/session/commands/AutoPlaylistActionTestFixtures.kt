package app.n_zik.android.playback.services.automotive.session.commands

import android.net.Uri
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.core.database.Database
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

internal object AutoPlaylistActionTestFixtures {
    fun seed(playlist: Playlist, vararg ids: String) = onDatabase {
        Database.playlistTable.insertIgnore(playlist)
        ids.forEach { id ->
            Database.songTable.upsert(song(id))
            Database.songPlaylistMapTable.map(id, playlist.id)
        }
    }

    fun song(id: String) = Song(id = id, title = id, durationText = null, thumbnailUrl = null)

    fun download(id: String, state: Int = Download.STATE_COMPLETED) = Download(
        DownloadRequest.Builder(id, Uri.parse("https://example.test/$id")).build(),
        state, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
    )

    // JUnit setup and assertions are synchronous; Room must execute on the data dispatcher.
    fun <T> onDatabase(block: suspend () -> T): T = runBlocking {
        withContext(NzikDispatchers.DATA) { block() }
    }
}
