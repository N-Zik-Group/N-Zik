package app.n_zik.android.playback.services.automotive.browse.collections

import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.withContext

internal object AutoRewindDislikedBrowseTestFixtures {
    // Room uses the shared database without main-thread query support.
    suspend fun <T> onDatabase(block: suspend () -> T): T = withContext(NzikDispatchers.DATA) { block() }

    suspend fun seedRewindPlaylists() {
        onDatabase {
            Database.playlistTable.insertIgnore(Playlist(id = 1, name = "rewind-monthly:202609"))
            Database.playlistTable.insertIgnore(Playlist(id = 2, name = "rewind-yearly:2026"))
            Database.playlistTable.insertIgnore(Playlist(id = 3, name = "An ordinary playlist"))
        }
    }

    suspend fun seedSongs() {
        // totalPlayTimeMs > 0 so the songs pass the "not hidden" filter.
        onDatabase {
            Database.songTable.upsert(Song(id = "ok-1", title = "OK 1", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
            Database.songTable.upsert(Song(id = "ok-2", title = "OK 2", durationText = null, thumbnailUrl = null, likedAt = 5L, totalPlayTimeMs = 1000))
            Database.songTable.upsert(Song(id = "dis-1", title = "Dis 1", durationText = null, thumbnailUrl = null, likedAt = -1L, totalPlayTimeMs = 1000))
            Database.songTable.upsert(Song(id = "dis-2", title = "Dis 2", durationText = null, thumbnailUrl = null, likedAt = -1L, totalPlayTimeMs = 1000))
        }
    }

    // Include songs excluded by their own flag, artist or album.
    suspend fun seedDislikeContainers() {
        onDatabase {
            Database.songTable.upsert(Song(id = "s-ok", title = "S OK", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
            Database.songTable.upsert(Song(id = "s-dis", title = "S DIS", durationText = null, thumbnailUrl = null, likedAt = -1L, totalPlayTimeMs = 1000))
            Database.songTable.upsert(Song(id = "s-art", title = "S ART", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
            Database.songTable.upsert(Song(id = "s-alb", title = "S ALB", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
            Database.albumTable.insertIgnore(Album(id = "LOCAL_ALBUM_OK", title = "Album OK"))
            Database.albumTable.insertIgnore(Album(id = "LOCAL_ALBUM_DIS", title = "Album DIS", dislikedAt = 1L))
            Database.artistTable.insertIgnore(Artist(id = "LOCAL_ARTIST_OK", name = "Artist OK"))
            Database.artistTable.insertIgnore(Artist(id = "LOCAL_ARTIST_DIS", name = "Artist DIS", dislikedAt = 1L))
            Database.songAlbumMapTable.map("s-ok", "LOCAL_ALBUM_OK", 0)
            Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "s-ok", artistId = "LOCAL_ARTIST_OK"))
            Database.songAlbumMapTable.map("s-dis", "LOCAL_ALBUM_OK", 1)
            Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "s-dis", artistId = "LOCAL_ARTIST_OK"))
            Database.songAlbumMapTable.map("s-art", "LOCAL_ALBUM_OK", 2)
            Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "s-art", artistId = "LOCAL_ARTIST_DIS"))
            Database.songAlbumMapTable.map("s-alb", "LOCAL_ALBUM_OK", 3)
            Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "s-alb", artistId = "LOCAL_ARTIST_OK"))
            Database.songAlbumMapTable.map("s-alb", "LOCAL_ALBUM_DIS", 0)
        }
    }
}
