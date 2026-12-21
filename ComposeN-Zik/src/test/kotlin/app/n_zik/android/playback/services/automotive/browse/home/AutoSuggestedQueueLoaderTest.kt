package app.n_zik.android.playback.services.automotive.browse.home

import java.io.File

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.core.media.podcastBrowseId
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.database.tables.AlbumTable
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.PlaylistTable
import app.n_zik.android.data.database.tables.SongAlbumMapTable
import app.n_zik.android.data.database.tables.SongArtistMapTable
import app.n_zik.android.data.database.tables.SongPlaylistMapTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.automotive.browse.handlers.loadAutoHomeSongs
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.integration.widgets.playlist.PlaylistQuickPickSource
import app.n_zik.android.integration.widgets.playlist.PlaylistWidgetManager
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.feature.home.screen.shortcuts.widgetShortcuts
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.intents.widgets.homeWidgetShortcut
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AutoSuggestedQueueLoaderTest {
    private lateinit var context: Context
    private lateinit var source: PlaylistQuickPickSource
    private val songs = mockk<SongTable>()
    private val playlists = mockk<PlaylistTable>()
    private val artists = mockk<ArtistTable>()
    private val albums = mockk<AlbumTable>()
    private val playlistSongs = mockk<SongPlaylistMapTable>()
    private val artistSongs = mockk<SongArtistMapTable>()
    private val albumSongs = mockk<SongAlbumMapTable>()
    private val originalDownloads = MyDownloadHelper.downloads

    @Before fun setup() {
        context = RuntimeEnvironment.getApplication()
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context
        context.preferences.edit().clear().commit()
        context.profilePreferences.edit().remove(activeProfileKey).commit()
        source = PlaylistQuickPickSource()
        mockkObject(Database, NetworkQualityHelper, PlaylistQuickPickSource.Companion)
        every { PlaylistQuickPickSource.shared } answers { source }
        every { Database.songTable } returns songs
        every { Database.playlistTable } returns playlists
        every { Database.artistTable } returns artists
        every { Database.albumTable } returns albums
        every { Database.songPlaylistMapTable } returns playlistSongs
        every { playlistSongs.coverThumbnailSongs(any()) } returns flowOf(emptyList())
        every { Database.songArtistMapTable } returns artistSongs
        every { Database.songAlbumMapTable } returns albumSongs
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        every { songs.allFavorites(any()) } returns flowOf(emptyList())
        every { songs.all(any(), any()) } returns flowOf(emptyList())
        coEvery { songs.getAllDislikedIds() } returns emptyList()
        coEvery { songs.getSongsByDislikedArtists() } returns emptyList()
        coEvery { songs.getSongsByDislikedAlbums() } returns emptyList()
        every { playlists.sortPreviewsByPlayCount(8) } returns flowOf(emptyList())
        every { playlists.findById(any()) } answers {
            val id = firstArg<Long>()
            playlists.sortPreviewsByPlayCount(8).map { entries -> entries.find { it.playlist.id == id }?.playlist }
        }
        every { artists.sortFollowingByPlayCount(8) } returns flowOf(emptyList())
        every { artists.sortInLibraryByPlayCount(8) } returns flowOf(emptyList())
        every { albums.sortBookmarkedByPlayCount(8) } returns flowOf(emptyList())
        every { albums.sortInLibraryByPlayCount(8) } returns flowOf(emptyList())
        MyDownloadHelper.downloads = MutableStateFlow(emptyMap())
    }

    @After fun cleanup() {
        MyDownloadHelper.downloads = originalDownloads
        context.preferences.edit().clear().commit()
        context.profilePreferences.edit().remove(activeProfileKey).commit()
        unmockkAll()
    }

    // JUnit is synchronous; exercise the suspend database-to-dashboard loader.
    @Test fun `suggestions use widget sources with favorites first and named separate queues`() = runBlocking {
        every { songs.allFavorites(any()) } returns flowOf(listOf(song("favorite")))
        every { playlists.sortPreviewsByPlayCount(8) } returns flowOf(listOf(PlaylistPreview(Playlist(7, "Road trip"), 2)))
        every { playlistSongs.sortSongsByPosition(7, any()) } returns flowOf(listOf(song("playlist-first"), song("playlist-second")))
        val artist = Artist("artist", name = "Favorite artist", thumbnailUrl = "https://example.invalid/artist.jpg")
        every { artists.sortFollowingByPlayCount(8) } returns flowOf(listOf(artist))
        every { artists.sortInLibraryByPlayCount(8) } returns flowOf(listOf(artist))
        every { artistSongs.allSongsBy("artist") } returns flowOf(listOf(song("artist-song")))
        val album = Album("album", title = "Saved album", thumbnailUrl = "https://example.invalid/album.jpg")
        every { albums.sortBookmarkedByPlayCount(8) } returns flowOf(listOf(album))
        every { albums.sortInLibraryByPlayCount(8) } returns flowOf(listOf(album))
        every { albumSongs.allSongsOf("album") } returns flowOf(listOf(song("album-song")))
        every { songs.all(any(), any()) } returns flowOf(listOf(song("random-song")))

        val result = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        assertEquals(5, result.size)
        assertEquals(context.getString(R.string.library_favorites_title), result.first().title)
        assertEquals(listOf("favorite"), result.first().items.map { it.mediaId })
        assertEquals(listOf("playlist-first", "playlist-second"), result.single { it.title == "Road trip" }.items.map { it.mediaId })
        assertEquals("https://example.invalid/artist.jpg", result.single { it.title == "Favorite artist" }.artworkUri?.getQueryParameter("u"))
        assertEquals(setOf("Road trip", "Favorite artist", "Saved album", "random-song"), result.drop(1).map { it.title }.toSet())
    }

    // JUnit is synchronous; run the actual offline and dislike policy before queue publication.
    @Test fun `unplayable and explicit recommendations are omitted before choosing their first song`() = runBlocking {
        context.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns false
        coEvery { songs.getAllDislikedIds() } returns listOf("disliked")
        val complete = Download(
            DownloadRequest.Builder("downloaded", Uri.parse("https://example.invalid/downloaded")).build(),
            Download.STATE_COMPLETED, 0, 0, 0, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
        )
        MyDownloadHelper.downloads.value = mapOf("downloaded" to complete)
        every { songs.allFavorites(any()) } returns flowOf(listOf(
            song("unavailable"), song("disliked"), song("explicit").copy(title = "$EXPLICIT_PREFIX explicit"), song("downloaded"),
            song("local:updated"),
        ))
        coEvery { songs.findByIdsDirect(any()) } answers {
            firstArg<List<String>>().map { id ->
                if (id == "local:updated") song(id).copy(title = "$EXPLICIT_PREFIX updated") else song(id)
            }
        }
        every { playlists.sortPreviewsByPlayCount(8) } returns flowOf(listOf(PlaylistPreview(Playlist(7, "Unavailable playlist"), 1)))
        every { playlistSongs.sortSongsByPosition(7, any()) } returns flowOf(listOf(song("unavailable")))
        val result = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        assertEquals(AutoSessionConstants.ID_SONGS_FAVORITES, result.first().parentId)
        assertEquals(listOf("downloaded"), result.first().items.map { it.mediaId })
        assertTrue(result.last().items.isEmpty())
        assertEquals("playlist/7", result.last().browseId)
    }

    // JUnit waits for consecutive reads of a cached selection.
    @Test fun `cached targets resolve current labels and disappear after a merge`() = runBlocking {
        source = PlaylistQuickPickSource { 0L }
        every { artists.sortFollowingByPlayCount(8) } returns flowOf(listOf(Artist("a", name = "Old")))
        every { albums.sortBookmarkedByPlayCount(8) } returns flowOf(listOf(Album("b", title = "Old")))
        every { songs.all(any(), any()) } returns flowOf(listOf(song("track")))
        source.load(context)
        coEvery { artists.findByIdDirect("a") } returns Artist("a", name = "New artist")
        coEvery { albums.findByIdDirect("b") } returns Album("b", title = "New album")
        coEvery { songs.findByIdDirect("track") } returns null
        every { artistSongs.allSongsBy("a") } returns flowOf(emptyList())
        every { albumSongs.allSongsOf("b") } returns flowOf(emptyList())
        val renamed = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        assertEquals(setOf("New artist", "New album"), renamed.drop(1).map { it.title }.toSet())
        coEvery { artists.findByIdDirect("a") } returns null
        coEvery { albums.findByIdDirect("b") } returns null
        val remaining = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        assertEquals(AutoSessionConstants.ID_SONGS_FAVORITES, remaining.single().browseId)
    }

    // JUnit waits for consecutive reads of the same cached suggestion set.
    @Test fun `cached suggestions follow renames and drop deleted playlists but keep favorites`() = runBlocking {
        source = PlaylistQuickPickSource { 0L }
        every { playlists.sortPreviewsByPlayCount(8) } returns flowOf(listOf(PlaylistPreview(Playlist(7, "Old"), 0)))
        every { playlistSongs.sortSongsByPosition(7, any()) } returns flowOf(emptyList())
        source.load(context)
        every { playlists.findById(7) } returns flowOf(Playlist(7, PINNED_PREFIX + "New"))
        val renamed = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        assertEquals("New", renamed.single { it.browseId == "playlist/7" }.title)
        context.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
        every { playlists.findById(7) } returns flowOf(Playlist(7, "$EXPLICIT_PREFIX New"))
        val filtered = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        assertEquals(AutoSessionConstants.ID_SONGS_FAVORITES, filtered.single().browseId)
        every { playlists.findById(7) } returns flowOf(null)
        val remaining = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        assertEquals(AutoSessionConstants.ID_SONGS_FAVORITES, remaining.single().browseId)
        assertEquals(PlaylistQuickPickSource.Target.Favorites, source.load(context).single().target)
    }

    // JUnit is synchronous; the Android Auto dashboard accepts a small recommendation set.
    @Test fun `dashboard shares the widget limit of eight without displacing favorites`() = runBlocking {
        every { songs.allFavorites(any()) } returns flowOf(listOf(song("favorite")))
        every { playlists.sortPreviewsByPlayCount(8) } returns flowOf((1L..8L).map {
            PlaylistPreview(Playlist(it, "Playlist $it"), 1)
        })
        every { playlistSongs.sortSongsByPosition(any(), any()) } answers { flowOf(listOf(song("playlist-${firstArg<Long>()}"))) }
        every { songs.all(any(), any()) } returns flowOf((1..8).map { song("song-$it") })
        val result = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        assertEquals(8, result.size)
        assertEquals(AutoSessionConstants.ID_SONGS_FAVORITES, result.first().parentId)
        assertTrue(result.all { it.items.isNotEmpty() && it.title.isNotBlank() })
    }

    // JUnit waits for consecutive dashboard loads against the same snapshot.
    @Test fun `empty playlists discard the previous artwork`() = runBlocking {
        every { playlists.sortPreviewsByPlayCount(8) } returns flowOf(listOf(PlaylistPreview(Playlist(7, "List"), 1)))
        val tracks = MutableStateFlow(listOf(song("old")))
        every { playlistSongs.sortSongsByPosition(7, any()) } returns tracks
        every { playlistSongs.coverThumbnailSongs(7) } returns tracks
        suspend fun cover() = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null).last().artworkUri
        val fallback = drawableUri(context, R.drawable.playlist)
        assertTrue(cover() != fallback)
        tracks.value = emptyList()
        assertEquals(fallback, cover())
    }

    // JUnit waits for selection and a cache hit with the same deterministic rejection policy.
    @Test fun `rejected initial tracks use the remaining shuffle only until the dashboard fills`() = runBlocking {
        source = PlaylistQuickPickSource { 0L }
        val library = (1..30).map { song("song-$it") }
        every { songs.all(any(), any()) } returns flowOf(library)
        coEvery { songs.findByIdDirect(any()) } answers { library.first { it.id == firstArg<String>() } }
        val attempted = mutableListOf<String>()
        val filled = source.select(context, Database) { entry ->
            val track = entry.target as? PlaylistQuickPickSource.Target.Track
            if (track != null) attempted += track.song.id
            entry.takeIf { track == null || attempted.size > 8 }
        }
        assertEquals(PlaylistQuickPickSource.Target.Favorites, filled.first().target)
        assertEquals(15, attempted.distinct().size)
        assertEquals(attempted.drop(8), filled.drop(1).map { it.title })
        assertEquals(filled, source.load(context))
        verify(exactly = 1) { songs.all(any(), any()) }
    }

    // JUnit drives the production loader with a deterministic clock.
    @Test fun `merged tracks refill once in survivor order without extending expiry`() = runBlocking {
        var clock = 0L
        source = PlaylistQuickPickSource { clock }
        val tracks = MutableStateFlow((1..7).map { song("song-$it") })
        every { songs.all(any(), any()) } returns tracks
        coEvery { songs.findByIdDirect(any()) } answers { tracks.value.find { it.id == firstArg<String>() } }
        suspend fun ids() = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null).map { it.parentId }
        val initial = ids()
        clock = 59_999L
        tracks.value = tracks.value.filterNot { initial[2].endsWith("/${it.id}") } + listOf(song("new"), song("new"))
        val filled = ids()
        assertEquals(initial - initial[2], filled.dropLast(1))
        assertTrue(filled.last().endsWith("/new"))
        assertEquals(filled, ids())
        verify(exactly = 2) { songs.all(any(), any()) }
        clock++
        ids()
        verify(exactly = 3) { songs.all(any(), any()) }
    }

    private fun song(id: String) = Song(id, id, durationText = "3:00", thumbnailUrl = "https://example.invalid/$id.jpg")

    // JUnit waits for both the dashboard selection and its playable queues.
    @Test fun `dashboard cleans pinned playlist titles and skips unresolved imports before playback`() = runBlocking {
        val unresolved = song("spotify:track:unmatched").copy(totalPlayTimeMs = 1L)
        val playable = song("dQw4w9WgXcQ")
        every { songs.all(any(), any()) } returns flowOf(listOf(unresolved))
        every { playlists.sortPreviewsByPlayCount(8) } returns flowOf(listOf(
            PlaylistPreview(Playlist(7, "${PINNED_PREFIX}Road trip"), 2),
        ))
        every { playlistSongs.sortSongsByPosition(7, any()) } returns flowOf(listOf(unresolved, playable))

        val dashboard = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        assertEquals(listOf(playable.id), dashboard.single { it.title == "Road trip" }.items.map { it.mediaId })
        assertEquals(2, dashboard.size)
    }

    // JUnit is synchronous; verify the same source used by car browsing and shuffle.
    @Test fun `car library favorites omit unresolved service imports`() = runBlocking {
        val resolved = song("dQw4w9WgXcQ").copy(likedAt = 1L)
        val unresolved = song("spotify:track:unmatched").copy(likedAt = 1L, totalPlayTimeMs = 1L)
        every { songs.sortFavorites(any(), any(), any()) } returns flowOf(listOf(unresolved, resolved))

        assertEquals(listOf(resolved), loadAutoHomeSongs(
            context, Database, MyDownloadHelper, null, AutoSessionConstants.ID_SONGS_FAVORITES, emptySet(),
        ))
    }

    // JUnit waits for the dashboard loader to fetch the saved collection and its episodes.
    @Test fun `suggested podcast keeps its source and episode type`() = runBlocking {
        val podcast = Playlist(7, "Saved podcast", browseId = "MPSPtest", isEditable = false)
        every { playlists.sortPreviewsByPlayCount(8) } returns flowOf(listOf(PlaylistPreview(podcast, 2)))
        every { playlists.findById(7) } returns flowOf(podcast)
        every { playlistSongs.sortSongsByPosition(7, any()) } returns flowOf(listOf(
            song("legacy-episode"), song("known-episode").copy(podcastBrowseId = "MPSPknown"),
        ))

        val result = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        val suggestion = result.single { it.title == "Saved podcast" }
        assertEquals(MediaMetadata.MEDIA_TYPE_PODCAST, suggestion.mediaType)
        assertEquals(listOf("MPSPtest", "MPSPknown"), suggestion.items.map { it.podcastBrowseId })
        assertTrue(suggestion.items.all { it.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE })
    }

    @Test fun `editable podcast suggestion preserves the origin of each track`() = runBlocking {
        val podcast = Playlist(7, "Edited podcast", browseId = "MPSPtest", isEditable = true)
        every { playlists.sortPreviewsByPlayCount(8) } returns flowOf(listOf(PlaylistPreview(podcast, 2)))
        every { playlists.findById(7) } returns flowOf(podcast)
        every { playlistSongs.sortSongsByPosition(7, any()) } returns flowOf(listOf(
            song("ordinary-track"), song("other-episode").copy(podcastBrowseId = "MPSPother"),
        ))

        val result = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        val items = result.single { it.title == "Edited podcast" }.items.associateBy { it.mediaId }
        val ordinaryTrack = items.getValue("ordinary-track")
        assertNull(ordinaryTrack.podcastBrowseId)
        assertEquals(MediaMetadata.MEDIA_TYPE_MUSIC, ordinaryTrack.mediaMetadata.mediaType)
        assertEquals("MPSPother", items.getValue("other-episode").podcastBrowseId)
    }

    // JUnit is synchronous; the actual mapper registers private files for external car renderers.
    @Test fun `dashboard artwork uses accessible provider identities for private covers and local audio`() = runBlocking {
        val playlistCover = File.createTempFile("playlist-cover", ".jpg", context.cacheDir)
        val artistCover = File.createTempFile("artist-cover", ".jpg", context.cacheDir)
        try {
            every { songs.all(any(), any()) } returns flowOf(listOf(
                song("local:42").copy(title = "${MODIFIED_PREFIX}Local recording", thumbnailUrl = null),
                song("local:43").copy(title = "Missing recording", thumbnailUrl = null),
            ))
            every { playlists.sortPreviewsByPlayCount(8) } returns flowOf(listOf(PlaylistPreview(Playlist(7, "Private cover"), 1)))
            every { playlistSongs.sortSongsByPosition(7, any()) } returns flowOf(listOf(
                song("playlist-song").copy(thumbnailUrl = playlistCover.toURI().toString()),
            ))
            every { playlistSongs.coverThumbnailSongs(7) } returns flowOf(listOf(
                song("playlist-song").copy(thumbnailUrl = playlistCover.toURI().toString()),
            ))
            every { artists.sortFollowingByPlayCount(8) } returns flowOf(listOf(
                Artist("artist", name = "Custom artist", thumbnailUrl = artistCover.toURI().toString()),
            ))
            every { artistSongs.allSongsBy("artist") } returns flowOf(listOf(song("artist-song")))

            val resolver = mockk<ContentResolver>(relaxed = true)
            every { resolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, any(), any(), any(), null) } answers {
                MatrixCursor(arrayOf(MediaStore.Audio.Media._ID)).apply { addRow(arrayOf(42L)) }
            }
            val deviceContext = object : ContextWrapper(context) {
                override fun getContentResolver(): ContentResolver = resolver
            }
            val result = AutoSuggestedQueueLoader.load(deviceContext, Database, MyDownloadHelper, null)
            val localTrack = result.single { entry -> entry.items.any { it.mediaId == "local:42" } }
            assertTrue(result.none { entry -> entry.items.any { it.mediaId == "local:43" } })
            assertEquals("Local recording", localTrack.title)
            assertEquals(ArtworkContentProvider.scopedUriFor(context, "default", "local:42"), localTrack.artworkUri)
            assertEquals(ArtworkContentProvider.uriForSource(context, "playlist-song", playlistCover),
                result.single { it.title == "Private cover" }.artworkUri)
            assertEquals(ArtworkContentProvider.uriForSource(context, "artist-song", artistCover),
                result.single { it.title == "Custom artist" }.artworkUri)
            assertTrue(result.drop(1).all { it.artworkUri?.scheme == "content" && it.artworkUri?.authority == ArtworkContentProvider.AUTHORITY })
        } finally {
            playlistCover.delete()
            artistCover.delete()
        }
    }

    private val owner = ProfileStorageIdentity("default", "test-generation")

    private fun recommended(vararg shortcuts: HomeShortcut) {
        mockkObject(ProfileWorkOwner)
        every { ProfileWorkOwner.capture(any()) } returns owner
        mockkStatic(::widgetShortcuts)
        coEvery { widgetShortcuts(any(), true) } returns shortcuts.toList()
    }

    // JUnit is synchronous; compare both consumers with a genuinely empty library.
    @Test fun `empty database keeps the same Favorites fallback in widget and Android Auto`() = runBlocking {
        val automotive = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        recommended(HomeShortcut("favorites", "", automotive.first().title.toString()))
        val widget = PlaylistWidgetManager.getQuickPicks(context, 0xff112233.toInt())
        assertEquals(widget.map { it.title }, automotive.map { it.title })
        val destination = requireNotNull(shadowOf(widget.single().targetIntent).savedIntent.data)
        assertEquals("favorites", destination.homeWidgetShortcut(owner)?.type)
        assertTrue(destination.homeWidgetShortcut(owner.copy(generation = "other")) == null)
        assertEquals(AutoSessionConstants.ID_SONGS_FAVORITES, automotive.single().browseId)
        assertTrue(automotive.single().items.isEmpty())
        val tree = AutoBrowseTree(context, Database, MyDownloadHelper)
        val row = tree.getChildren(AutoSuggestedQueueLoader.ROOT_ID, -1, null).single()
        assertEquals(AutoSessionConstants.ID_SONGS_FAVORITES, row.mediaId)
        assertEquals(true, row.mediaMetadata.isBrowsable)
        assertEquals(false, row.mediaMetadata.isPlayable)
    }

    @Test fun `automatic widget and dashboard preserve empty container destinations independently`() = runBlocking {
        every { playlists.sortPreviewsByPlayCount(8) } returns flowOf(listOf(PlaylistPreview(Playlist(7, "Empty playlist"), 0)))
        every { playlistSongs.sortSongsByPosition(7, any()) } returns flowOf(emptyList())
        every { artists.sortFollowingByPlayCount(8) } returns flowOf(listOf(Artist("artist", name = "Saved artist")))
        every { artistSongs.allSongsBy("artist") } returns flowOf(emptyList())
        every { albums.sortBookmarkedByPlayCount(8) } returns flowOf(listOf(Album("album", title = "Saved album")))
        every { albumSongs.allSongsOf("album") } returns flowOf(emptyList())
        val automotive = AutoSuggestedQueueLoader.load(context, Database, MyDownloadHelper, null)
        recommended(
            HomeShortcut("favorites", "", "Favorites"), HomeShortcut("playlist", "7", "Empty playlist"),
            HomeShortcut("artist", "artist", "Saved artist"), HomeShortcut("album", "album", "Saved album"),
        )
        val widget = PlaylistWidgetManager.getQuickPicks(context, 0xff112233.toInt())
        assertEquals(listOf("favorites:", "playlist:7", "artist:artist", "album:album"),
            widget.map { shadowOf(it.targetIntent).savedIntent.data?.homeWidgetShortcut(owner)?.key })
        assertEquals(setOf(AutoSessionConstants.ID_SONGS_FAVORITES, "playlist/7", "artist/artist", "album/album"), automotive.map { it.browseId }.toSet())
    }

    // JUnit is synchronous; a deterministic clock verifies the original sixty-second cache policy.
    @Test fun `shared selection expires after sixty seconds and never crosses profiles`() = runBlocking {
        var time = 0L
        source = PlaylistQuickPickSource { time }
        val initial = source.load(context)
        time = 59_999L
        assertEquals(initial, source.load(context))
        verify(exactly = 1) { songs.all(any(), any()) }
        time = 60_000L
        source.load(context)
        verify(exactly = 2) { songs.all(any(), any()) }
        context.profilePreferences.edit().putString(activeProfileKey, "other-profile").commit()
        source.load(context)
        verify(exactly = 3) { songs.all(any(), any()) }
    }
}
