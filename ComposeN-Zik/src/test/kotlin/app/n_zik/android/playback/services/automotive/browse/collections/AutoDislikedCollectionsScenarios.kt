package app.n_zik.android.playback.services.automotive.browse.collections

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.collections.AutoRewindDislikedBrowseTestFixtures.onDatabase
import app.n_zik.android.playback.services.automotive.browse.collections.AutoRewindDislikedBrowseTestFixtures.seedDislikeContainers
import app.n_zik.android.playback.services.automotive.browse.handlers.AlbumDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.AlbumsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.ArtistDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.ArtistsBrowseHandler
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.preferences

internal class AutoDislikedCollectionsScenarios(
    private val context: Context,
    private val downloadHelper: MyDownloadHelper,
    private val albumsHandler: AlbumsBrowseHandler,
    private val artistsHandler: ArtistsBrowseHandler,
    private val albumDetailHandler: AlbumDetailHandler,
    private val artistDetailHandler: ArtistDetailHandler,
) {
    // The synchronous scenario waits for Room writes and phone sort results.
    fun phoneSort() = runBlocking<Unit> {
        onDatabase {
            Database.albumTable.insertIgnore(Album(id = "za", title = "Z", year = "1989", dislikedAt = 3L))
            Database.albumTable.insertIgnore(Album(id = "aa", title = "A", year = "2005", dislikedAt = 5L))
            Database.artistTable.insertIgnore(Artist(id = "zt", name = "Z", timestamp = 10L, dislikedAt = 3L))
            Database.artistTable.insertIgnore(Artist(id = "at", name = "A", timestamp = 20L, dislikedAt = 5L))
        }
        val albumSort = Preference.HOME_ALBUMS_DISLIKED_SORT_BY.key
        val artistSort = Preference.HOME_ARTISTS_DISLIKED_SORT_BY.key
        val artistOrder = Preference.HOME_ARTISTS_DISLIKED_SORT_ORDER.key
        context.preferences.edit().putString(albumSort, AlbumSortBy.Year.name)
            .putString(artistSort, ArtistSortBy.DateAdded.name)
            .putString(artistOrder, SortOrder.Descending.name).commit()
        try {
            onDatabase {
                val albums = albumsHandler.getChildren(AutoSessionConstants.ID_ALBUMS_DISLIKED, context, Database, downloadHelper, null)
                val artists = artistsHandler.getChildren(AutoSessionConstants.ID_ARTISTS_DISLIKED, context, Database, downloadHelper, null)
                assertEquals(listOf("Z", "A"), albums.filter { it.mediaMetadata.isBrowsable == true }.map { it.mediaMetadata.title })
                assertEquals(listOf("A", "Z"), artists.filter { it.mediaMetadata.isBrowsable == true }.map { it.mediaMetadata.title })
            }
        } finally {
            context.preferences.edit().remove(albumSort).remove(artistSort).remove(artistOrder).commit()
        }
    }

    // ---------- Albums / Artists: container hiding + detail triple filter ----------

    // The synchronous scenario waits for the suspend album browse and Room calls.
    fun libraryAndFavoriteAlbums() = runBlocking<Unit> {
        // allInLibrary JOINs the songs: every album needs a mapped song to be
        // a candidate at all (the disliked one must too, to prove the hiding).
        // Seed the suspend Room fixture before opening the album browse tree.
        runBlocking {
            onDatabase {
                Database.songTable.upsert(Song(id = "a-1", title = "A1", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
                Database.songTable.upsert(Song(id = "a-2", title = "A2", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
                Database.songTable.upsert(Song(id = "a-3", title = "A3", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
                Database.songTable.upsert(Song(id = "a-4", title = "A4", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
                Database.albumTable.insertIgnore(Album(id = "ALB-OK", title = "OK"))
                Database.albumTable.insertIgnore(Album(id = "ALB-DIS", title = "DIS", dislikedAt = 1L))
                Database.albumTable.insertIgnore(Album(id = "ALB-FAV-OK", title = "FAV OK", bookmarkedAt = 1L))
                Database.albumTable.insertIgnore(Album(id = "ALB-FAV-DIS", title = "FAV DIS", bookmarkedAt = 1L, dislikedAt = 1L))
                Database.songAlbumMapTable.map("a-1", "ALB-OK", 0)
                Database.songAlbumMapTable.map("a-2", "ALB-DIS", 0)
                Database.songAlbumMapTable.map("a-3", "ALB-FAV-OK", 0)
                Database.songAlbumMapTable.map("a-4", "ALB-FAV-DIS", 0)
            }
        }
        // Read the suspend album root before inspecting its browse entries.
        val root = runBlocking { onDatabase { albumsHandler.getChildren(PlayerServiceModern.ALBUM, context, Database, downloadHelper, null) } }
        val library = root.first { it.mediaId == AutoSessionConstants.ID_ALBUMS_LIBRARY }
        val favorites = root.first { it.mediaId == AutoSessionConstants.ID_ALBUMS_FAVORITES }
        // The library holds every album with a playable song (bookmarked ones
        // included); only the disliked albums are hidden.
        assertEquals("2", library.mediaMetadata.subtitle)
        assertEquals("1", favorites.mediaMetadata.subtitle)

        // Wait for the suspend library album query before checking the visible rows.
        val libraryList = runBlocking { onDatabase { albumsHandler.getChildren(AutoSessionConstants.ID_ALBUMS_LIBRARY, context, Database, downloadHelper, null) } }
        assertEquals(setOf("album/ALB-OK", "album/ALB-FAV-OK"), libraryList.drop(1).map { it.mediaId }.toSet())
        // Wait for the suspend favorite album query before checking the visible rows.
        val favoritesList = runBlocking { onDatabase { albumsHandler.getChildren(AutoSessionConstants.ID_ALBUMS_FAVORITES, context, Database, downloadHelper, null) } }
        assertEquals(listOf("album/ALB-FAV-OK"), favoritesList.drop(1).map { it.mediaId })
    }

    // The synchronous scenario waits for the suspend artist browse and Room calls.
    fun libraryAndFavoriteArtists() = runBlocking<Unit> {
        // allInLibrary JOINs the songs: every artist needs a mapped song to be
        // a candidate at all (the disliked one must too, to prove the hiding).
        // Seed the suspend Room fixture before opening the artist browse tree.
        runBlocking {
            onDatabase {
                Database.songTable.upsert(Song(id = "x-1", title = "X1", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
                Database.songTable.upsert(Song(id = "x-2", title = "X2", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
                Database.songTable.upsert(Song(id = "x-3", title = "X3", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
                Database.songTable.upsert(Song(id = "x-4", title = "X4", durationText = null, thumbnailUrl = null, likedAt = null, totalPlayTimeMs = 1000))
                Database.artistTable.insertIgnore(Artist(id = "UC-OK", name = "OK"))
                Database.artistTable.insertIgnore(Artist(id = "UC-DIS", name = "DIS", dislikedAt = 1L))
                Database.artistTable.insertIgnore(Artist(id = "UC-FAV-OK", name = "FAV OK", bookmarkedAt = 1L))
                Database.artistTable.insertIgnore(Artist(id = "UC-FAV-DIS", name = "FAV DIS", bookmarkedAt = 1L, dislikedAt = 1L))
                Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "x-1", artistId = "UC-OK"))
                Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "x-2", artistId = "UC-DIS"))
                Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "x-3", artistId = "UC-FAV-OK"))
                Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "x-4", artistId = "UC-FAV-DIS"))
            }
        }
        // Read the suspend artist root before inspecting its browse entries.
        val root = runBlocking { onDatabase { artistsHandler.getChildren(PlayerServiceModern.ARTIST, context, Database, downloadHelper, null) } }
        val library = root.first { it.mediaId == AutoSessionConstants.ID_ARTISTS_LIBRARY }
        val favorites = root.first { it.mediaId == AutoSessionConstants.ID_ARTISTS_FAVORITES }
        // The library holds every artist with a playable song (followed ones
        // included); only the disliked artists are hidden.
        assertEquals("2", library.mediaMetadata.subtitle)
        assertEquals("1", favorites.mediaMetadata.subtitle)

        // Wait for the suspend library artist query before checking the visible rows.
        val libraryList = runBlocking { onDatabase { artistsHandler.getChildren(AutoSessionConstants.ID_ARTISTS_LIBRARY, context, Database, downloadHelper, null) } }
        assertEquals(setOf("artist/UC-OK", "artist/UC-FAV-OK"), libraryList.drop(1).map { it.mediaId }.toSet())
        // Wait for the suspend favorite artist query before checking the visible rows.
        val favoritesList = runBlocking { onDatabase { artistsHandler.getChildren(AutoSessionConstants.ID_ARTISTS_FAVORITES, context, Database, downloadHelper, null) } }
        assertEquals(listOf("artist/UC-FAV-OK"), favoritesList.drop(1).map { it.mediaId })
    }

    fun albumDetail() {
        // Finish the suspend Room fixture before requesting album details.
        runBlocking { seedDislikeContainers() }
        // The detail list mirrors the phone's album detail, which shows every track -
        // no triple dislike filter (the phone filters only the playback queue, never

        // the detail list). All four tracks of the (non-disliked) album are listed.
        // Read the suspend album detail query before comparing its tracks.
        val items = runBlocking { onDatabase { albumDetailHandler.getChildren("album/LOCAL_ALBUM_OK", context, Database, downloadHelper, null) } }
        assertEquals(
            setOf("album/LOCAL_ALBUM_OK/s-ok", "album/LOCAL_ALBUM_OK/s-dis", "album/LOCAL_ALBUM_OK/s-art", "album/LOCAL_ALBUM_OK/s-alb"),
            items.map { it.mediaId }.toSet()
        )
    }

    fun dislikedAlbumDetail() {
        // Finish the suspend Room fixture before requesting disliked album details.
        runBlocking { seedDislikeContainers() }
        // Even though LOCAL_ALBUM_DIS is disliked, its detail still lists its own track
        // (s-alb), the phone shows a disliked album's tracks; the triple filter only

        // hides it from the library lists and the playback queue, never its detail.
        // Read the suspend disliked album detail query before comparing its tracks.
        val items = runBlocking { onDatabase { albumDetailHandler.getChildren("album/LOCAL_ALBUM_DIS", context, Database, downloadHelper, null) } }
        assertEquals(listOf("album/LOCAL_ALBUM_DIS/s-alb"), items.map { it.mediaId })
    }

    fun artistDetail() {
        // Finish the suspend Room fixture before requesting artist details.
        runBlocking { seedDislikeContainers() }
        // The detail list mirrors the phone's artist detail, every track of the
        // (non-disliked) artist is listed (s-ok, s-dis, s-alb); s-art belongs to the

        // other artist and is not part of this list.
        // Read the suspend artist detail query before comparing its tracks.
        val items = runBlocking { onDatabase { artistDetailHandler.getChildren("artist/LOCAL_ARTIST_OK", context, Database, downloadHelper, null) } }
        assertEquals(
            setOf("artist/LOCAL_ARTIST_OK/s-ok", "artist/LOCAL_ARTIST_OK/s-dis", "artist/LOCAL_ARTIST_OK/s-alb"),
            items.map { it.mediaId }.toSet()
        )
    }

    fun dislikedArtistDetail() {
        // Finish the suspend Room fixture before requesting disliked artist details.
        runBlocking { seedDislikeContainers() }
        // LOCAL_ARTIST_DIS is disliked, but its detail still lists its own track
        // (s-art), same phone-parity reasoning as the disliked album case.
        // Read the suspend disliked artist detail query before comparing its tracks.
        val items = runBlocking { onDatabase { artistDetailHandler.getChildren("artist/LOCAL_ARTIST_DIS", context, Database, downloadHelper, null) } }
        assertEquals(listOf("artist/LOCAL_ARTIST_DIS/s-art"), items.map { it.mediaId })
    }

    // ---------- Playlists: YT gate + "All" folder inclusion ----------
}
