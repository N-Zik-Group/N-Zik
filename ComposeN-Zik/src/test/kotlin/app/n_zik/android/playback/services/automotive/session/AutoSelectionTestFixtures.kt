package app.n_zik.android.playback.services.automotive.session

import android.net.Uri
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.room.Room
import app.n_zik.android.models.Album
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.core.database.Database
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

internal object AutoSelectionTestFixtures {
    // Room uses the shared database without main-thread query support.
    suspend fun <T> onDatabase(block: suspend () -> T): T = withContext(NzikDispatchers.DATA) { block() }

    suspend fun upsertSong(id: String, liked: Boolean = false) {
        onDatabase {
            // totalPlayTimeMs > 0: `sortAll(excludeHidden = true)` (the lucky-shuffle
            // fallback) only sees songs that have been played at least once.
            Database.songTable.upsert(
                Song(id = id, title = "t-$id", durationText = null, thumbnailUrl = null, likedAt = if (liked) 1L else null, totalPlayTimeMs = 1000)
            )
        }
    }

    suspend fun upsertSongWithLikedAt(id: String, likedAt: Long?) {
        onDatabase {
            Database.songTable.upsert(
                Song(id = id, title = "t-$id", durationText = null, thumbnailUrl = null, likedAt = likedAt, totalPlayTimeMs = 1000)
            )
        }
    }

    private suspend fun mapSongToPlaylist(songId: String, playlistId: Long) {
        onDatabase { Database.songPlaylistMapTable.map(songId, playlistId) }
    }

    suspend fun seedRewindPlaylists() {
        runBlocking {
            onDatabase {
                Database.playlistTable.insertIgnore(Playlist(id = 101, name = "rewind-monthly:202609"))
                Database.playlistTable.insertIgnore(Playlist(id = 102, name = "rewind-yearly:2026"))
                Database.playlistTable.insertIgnore(Playlist(id = 103, name = "rewind-alltime"))
                upsertSongWithLikedAt("rw-m-1", null)
                upsertSongWithLikedAt("rw-m-2", null)
                upsertSongWithLikedAt("rw-y-1", null)
                upsertSongWithLikedAt("rw-a-1", null)
            }
            mapSongToPlaylist("rw-m-1", 101)
            mapSongToPlaylist("rw-m-2", 101)
            mapSongToPlaylist("rw-y-1", 102)
            // rw-m-1 also belongs to the alltime playlist: the union must deduplicate.
            mapSongToPlaylist("rw-a-1", 103)
            mapSongToPlaylist("rw-m-1", 103)
        }
    }

    /** Real [Download] with a given state (same pattern as `MyDownloadHelperPreInitTest`). */
    fun fakeDownload(id: String, state: Int): Download {
        val request = DownloadRequest.Builder(id, Uri.parse("https://music.example.com/stream/$id")).build()
        return Download(request, state, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
    }

    suspend fun seedDislikedAlbumFixture() {
        onDatabase {
            upsertSong("alb-ok-1")
            upsertSong("alb-dis-1")
            Database.albumTable.insertIgnore(Album(id = "ALB-OK"))
            Database.albumTable.insertIgnore(Album(id = "ALB-DIS", dislikedAt = 1L))
            Database.songAlbumMapTable.map("alb-ok-1", "ALB-OK", 0)
            Database.songAlbumMapTable.map("alb-dis-1", "ALB-DIS", 0)
        }
    }
}
