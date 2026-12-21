package app.n_zik.android.playback.services.automotive.browse.handlers

import java.io.IOException

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.Dependencies
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.menu.onlineAlbumMenuMediaItem
import app.n_zik.android.feature.library.albums.menu.storeOnlineAlbumMenuSongs
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistCheckpoint
import app.n_zik.android.feature.library.playlists.menu.online.OnlinePlaylistContent
import app.n_zik.android.feature.library.playlists.menu.online.loadOnlinePlaylistContent
import app.n_zik.android.feature.library.playlists.components.PodcastPageCheckpoint
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.database.queries.storeAlbumSourceTracks
import app.n_zik.android.data.database.mappings.trackBrowseIdOriginKey
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.selection.AutoSearchState
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.podcastBrowseId
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.youtube.actions.storeStatisticsAlbumPage
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.catalogue.AlbumPage
import app.n_zik.innertube.requests.artist.ArtistItemsContinuationPage
import app.n_zik.innertube.requests.artist.ArtistItemsPage
import app.n_zik.innertube.requests.artist.ArtistPage
import app.n_zik.innertube.requests.artist.ArtistSection
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.innertube.requests.playlist.PlaylistPage
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.TestApplication
import app.n_zik.android.playback.services.automotive.browse.pagination.verifyPagedArtistAlbumsAndEps
import app.n_zik.android.playback.services.automotive.browse.pagination.verifyPagedLegacyAlbum

/** Issue #777 requires emitted song and shuffle IDs to retain the selected container. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class AutoBrowseDetailHandlersMediaIdTest {

    internal lateinit var context: Context
        private set
    internal val downloadHelper: MyDownloadHelper = mockk(relaxed = true)

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<TestApplication>()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns app
        Dependencies.init(mainApplication)
        context = app
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        // The JUnit lifecycle callback must wait for Room cleanup.
        runBlocking { onDatabase { DatabaseInitializer.Instance.clearAllTables() } }
    }

    @After
    fun tearDown() {
        AutoSearchState.clear()
        unmockkObject(NetworkQualityHelper)
        // The JUnit lifecycle callback must wait for Room cleanup.
        runBlocking { onDatabase { DatabaseInitializer.Instance.clearAllTables() } }
    }

    /** Room rejects main-thread queries in this fixture. */
    internal suspend fun <T> onDatabase(block: suspend () -> T): T = withContext(NzikDispatchers.DATA) { block() }

    @Test
    // JUnit waits for Room setup and the suspend detail handler.
    fun `local album detail emits container-prefixed song mediaIds`() = runBlocking<Unit> {
        onDatabase {
            // The album row itself is required by the SongAlbumMap foreign key.
            Database.albumTable.insertIgnore(Album(id = "LOCAL_ALBUM_1"))
            Database.songTable.upsert(Song.makePlaceholder("alb-a"))
            Database.songTable.upsert(Song.makePlaceholder("alb-b"))
            Database.songAlbumMapTable.map("alb-a", "LOCAL_ALBUM_1", 0)
            Database.songAlbumMapTable.map("alb-b", "LOCAL_ALBUM_1", 1)
        }
        val items = onDatabase { AlbumDetailHandler().getChildren("album/LOCAL_ALBUM_1", context, Database, downloadHelper, null) }
        assertEquals(listOf("album/LOCAL_ALBUM_1/alb-a", "album/LOCAL_ALBUM_1/alb-b"), items.map { it.mediaId })
    }

    @Test
    // The synchronous JUnit entry waits for the handler and its queued Room writes.
    fun `online album detail refreshes source fields and preserves profile metadata`() = runBlocking<Unit> {
        val existing = Album(
            id = "existing-album", title = MODIFIED_PREFIX + "Personal title", authorsText = "Stored artist",
            thumbnailUrl = MODIFIED_PREFIX + "file:///cover.png", year = "2020", timestamp = 7,
            position = 3, bookmarkedAt = 11, lastFetch = 25, genres = listOf("Jazz"), originalYear = 1998,
            albumType = "album", rating = 4.5f, description = "Profile notes", mbId = "release-id", mbLastFetch = 40,
        )
        val onlineAlbum = Innertube.AlbumItem(
            info = Innertube.Info("Source title", NavigationEndpoint.Endpoint.Browse(browseId = "release")),
            authors = emptyList(), year = "2026", thumbnail = null,
        )
        val page = AlbumPage(onlineAlbum, listOf(onlineSong("track")), emptyList(), "https://example.com/release", null)
        mockkObject(YtMusic)
        try {
            coEvery { YtMusic.getAlbum(any(), true, null, any()) } returns Result.success(page)
            onDatabase {
                Database.albumTable.insertIgnore(existing)
                val handler = AlbumDetailHandler()
                for (id in listOf(existing.id, "new-album")) {
                    val items = handler.getChildren("album/$id", context, Database, downloadHelper, null)
                    assertEquals(listOf("album/$id/track"), items.map { it.mediaId })
                }
                Database.awaitWriteBatch {
                    assertEquals(existing.copy(year = "2026", shareUrl = page.url), albumTable.findByIdDirect(existing.id))
                    val created = requireNotNull(albumTable.findByIdDirect("new-album"))
                    assertNotNull(created.timestamp)
                    assertEquals(
                        Album("new-album", title = "Source title", year = "2026", shareUrl = page.url,
                            timestamp = created.timestamp),
                        created,
                    )
                    assertEquals(listOf("track"), songAlbumMapTable.allSongsOfDirect(created.id).map(Song::id))
                }
            }
        } finally {
            unmockkObject(YtMusic)
        }
    }

    @Test
    // JUnit waits for the same Room transaction used by both album details.
    fun `only complete remote albums replace track associations and order`() = runBlocking<Unit> {
        onDatabase {
            val remote = Album("remote-album", year = "2026")
            val edited = Album(MODIFIED_PREFIX + remote.id, year = "2026")
            val local = Album("LOCAL_ALBUM_fixture")
            val first = Song.makePlaceholder("first")
            val second = Song.makePlaceholder("second")
            val stale = Song.makePlaceholder("stale")
            val manual = Song.makePlaceholder("manual")
            Database.mapIgnore(remote, first, 0)
            Database.mapIgnore(remote, second, 1)
            Database.mapIgnore(remote, stale, 2)
            Database.mapIgnore(edited, manual, 0)
            Database.mapIgnore(edited, stale, 1)
            Database.mapIgnore(local, second, 0)

            val info = Innertube.Info("Remote album", NavigationEndpoint.Endpoint.Browse(browseId = remote.id))
            val source = Innertube.AlbumItem(info, emptyList(), "2026", thumbnail = null)
            val tracks = listOf("second", "first", "manual", "new").map { onlineSong(it).copy(album = info) }
            val partial = AlbumPage(source, tracks, emptyList(), null, null)
            suspend fun store(album: Album, snapshot: AlbumPage) = Database.transaction {
                storeAlbumSourceTracks(album.id, snapshot)
            }
            suspend fun ids(album: Album) = Database.songAlbumMapTable.allSongsOfDirect(album.id).map(Song::id)

            store(remote, partial)
            assertEquals(listOf("first", "second", "stale", "new"), ids(remote))
            assertEquals(listOf("manual", "stale"), ids(edited))
            val complete = partial.copy(songsComplete = true)
            store(remote, complete)
            assertEquals(listOf("second", "first", "new"), ids(remote))
            assertEquals(listOf("manual", "stale"), ids(edited))
            store(edited, complete)
            assertEquals(listOf("manual", "stale", "second", "first", "new"), ids(edited))
            store(local, complete)
            assertEquals(listOf("second"), ids(local))
            store(remote, complete.copy(songs = emptyList()))
            assertEquals(listOf("second", "first", "new"), ids(remote))
            assertEquals(listOf("manual", "stale", "second", "first", "new"), ids(edited))
        }
    }

    @Test
    // Wait for the actual browse tree to publish folder counts and playable rows.
    fun `offline songs folder advertises only the tracks its children expose`() = runBlocking<Unit> {
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns false
        val downloaded = Download(
            DownloadRequest.Builder("saved", Uri.parse("https://example.com/saved")).build(),
            Download.STATE_COMPLETED, 0, 0, 0, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
        )
        every { downloadHelper.boundDownloadCache() } returns null
        every { downloadHelper.downloads } returns MutableStateFlow(mapOf("saved" to downloaded))
        onDatabase {
            listOf("saved", "remote-a", "remote-b").forEach { id ->
                Database.songTable.upsert(Song.makePlaceholder(id).copy(title = id, totalPlayTimeMs = 100))
            }
            val tree = AutoBrowseTree(context, Database, downloadHelper)
            val root = tree.getChildren(PlayerServiceModern.SONG, -1, null)
            val all = root.single { it.mediaId == AutoSessionConstants.ID_SONGS_ALL }
            val tracks = tree.getChildren(all.mediaId, -1, null).filter {
                it.mediaMetadata.isPlayable == true && !AutoMediaIdContract.isQueueAction(it.mediaId)
            }
            assertEquals("3", all.mediaMetadata.subtitle.toString())
            assertEquals(listOf("remote-a", "remote-b", "saved"), tracks.map { it.localConfiguration?.customCacheKey })
        }
    }

    @Test
    // The JUnit callback waits for the actual browse handler and its continuation retry.
    fun `artist video section retains earlier rows and types both video and responsive continuations`() = runBlocking<Unit> {
        val endpoint = NavigationEndpoint.Endpoint.Browse(browseId = "video-release")
        val video = Innertube.VideoItem(
            info = Innertube.Info("First video", NavigationEndpoint.Endpoint.Watch(videoId = "video-one")),
            authors = emptyList(), viewsText = null, durationText = "2:10", thumbnail = null,
        )
        val page = ArtistPage(
            artist = mockk(), sections = listOf(ArtistSection("Clips", listOf(video), endpoint)),
            description = null, subscribers = null, listeners = null, shuffleEndpoint = null, radioEndpoint = null,
        )
        mockkObject(YtMusic)
        try {
            coEvery { YtMusic.getArtistPage("artist-id") } returns Result.success(page)
            coEvery { YtMusic.getArtistItemsPage(any()) } returns Result.success(ArtistItemsPage("Clips", listOf(video), "next"))
            coEvery { YtMusic.getArtistItemsContinuation("next") } returnsMany listOf(
                Result.failure(IOException("temporarily unavailable")),
                Result.success(ArtistItemsContinuationPage(listOf(onlineSong("video-two")), null)),
            )
            val rows = onDatabase {
                ArtistDetailHandler().getChildren("artist/artist-id/Clips", context, Database, downloadHelper, null)
            }
            assertEquals(listOf("artist/artist-id/Clips/video-one", "artist/artist-id/Clips/video-two"), rows.map { it.mediaId })
            rows.forEach {
                assertEquals(MediaMetadata.MEDIA_TYPE_VIDEO, it.mediaMetadata.mediaType)
                assertEquals(true, it.mediaMetadata.extras?.getBoolean("isVideo"))
            }
        } finally {
            unmockkObject(YtMusic)
        }
    }

    @Test
    fun `artist albums and EPs keep their own provider order and publish after the continuation`() =
        verifyPagedArtistAlbumsAndEps()

    @Test
    fun `legacy album fallback includes tracks after its first page`() = verifyPagedLegacyAlbum()

    @Test
    // JUnit waits for both legacy response writers to finish their Room transactions.
    fun `legacy album menu and statistics keep relinked tracks and enriched album data`() = runBlocking<Unit> {
        onDatabase {
            val stored = Album("source", title = MODIFIED_PREFIX + "Personal title", mbId = "release", genres = listOf("Jazz"))
            val edited = Album(MODIFIED_PREFIX + "replacement")
            val previous = Song.makePlaceholder("previous")
            val moved = Song.makePlaceholder("moved")
            Database.mapIgnore(stored, previous, 4)
            Database.mapIgnore(edited, moved, 2)
            val info = Innertube.Info("Source album", NavigationEndpoint.Endpoint.Browse(browseId = stored.id))
            val artistId = "UC0000000000000000000001"
            val artistName = "Shared name"
            Database.artistTable.insertIgnore(Artist("UC0000000000000000000002", artistName))
            val credit = Innertube.Info(artistName, NavigationEndpoint.Endpoint.Browse(browseId = artistId))
            val tracks = listOf("moved", "new").map { onlineSong(it).copy(album = info, authors = listOf(credit)) }
            val sparse = Innertube.PlaylistOrAlbumPage(
                "Source title", null, "2026", null, null, Innertube.ItemsPage(tracks, null), null, null, null,
            )

            val originKey = trackBrowseIdOriginKey(moved.id, edited.id)
            context.preferences.edit().putString(originKey, stored.id).commit()
            try {
                assertNull(Database.songTable.findByIdDirect("new"))
                val queued = onlineAlbumMenuMediaItem(tracks.last().asSong, tracks.last(), stored.id, stored.cleanTitle())
                assertEquals(listOf(artistId), queued.mediaMetadata.extras?.getStringArrayList("artistIds"))
                assertEquals(stored.id, queued.mediaMetadata.extras?.getString("albumId"))
                Database.transaction { storeOnlineAlbumMenuSongs(stored.copy(title = "Menu title"), tracks) }
                assertEquals(listOf(artistId), Database.artistTable.findBySongIdDirect("new").map(Artist::id))
                assertEquals(listOf("previous", "new"), Database.songAlbumMapTable.allSongsOfDirect(stored.id).map(Song::id))
                Database.transaction { storeStatisticsAlbumPage(stored.id, sparse) }
                val updated = requireNotNull(Database.albumTable.findByIdDirect(stored.id))
                assertEquals(stored.title, updated.title)
                assertEquals(stored.mbId, updated.mbId)
                assertEquals(stored.genres, updated.genres)
                assertEquals("2026", updated.year)
                assertEquals(listOf("previous", "new"), Database.songAlbumMapTable.allSongsOfDirect(stored.id).map(Song::id))
                assertEquals(4, Database.songAlbumMapTable.findPairPosition(previous.id, stored.id))
                assertEquals(2, Database.songAlbumMapTable.findPairPosition(moved.id, edited.id))
            } finally {
                context.preferences.edit().remove(originKey).commit()
            }
        }
    }

    @Test
    // JUnit waits for Room setup and the suspend detail handler.
    fun `local artist detail emits container-prefixed song mediaIds`() = runBlocking<Unit> {
        onDatabase {
            Database.songTable.upsert(Song.makePlaceholder("art-a"))
            Database.artistTable.insertIgnore(Artist(id = "local:5"))
            Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "art-a", artistId = "local:5"))
        }
        val items = onDatabase { ArtistDetailHandler().getChildren("artist/local:5", context, Database, downloadHelper, null) }
        assertEquals(listOf("artist/local:5/art-a"), items.map { it.mediaId })
    }

    @Test
    // JUnit waits for Room setup and the suspend detail handler.
    fun `local playlist detail emits the shuffle item with the playlist id`() = runBlocking<Unit> {
        onDatabase {
            Database.playlistTable.insertIgnore(Playlist(id = 777, name = "PL 777"))
            Database.songTable.upsert(Song.makePlaceholder("pl-a"))
            Database.songTable.upsert(Song.makePlaceholder("pl-b"))
            Database.songPlaylistMapTable.map("pl-a", 777)
            Database.songPlaylistMapTable.map("pl-b", 777)
        }
        val items = onDatabase { PlaylistDetailHandler().getChildren("playlist/777", context, Database, downloadHelper, null) }
        // The shuffle item carries the playlist id so the resolver can find the right list.
        assertEquals(AutoMediaIdContract.playlistShuffle("777"), items.first().mediaId)
        // The songs carry the full playlist context.
        assertEquals(setOf("playlist/777/pl-a", "playlist/777/pl-b"), items.drop(1).map { it.mediaId }.toSet())
    }

    @Test
    // JUnit waits for the failed load and the subsequent retry through the same handler.
    fun `online playlist detail publishes only the complete queue after retrying the failed continuation`() = runBlocking {
        var failLastPage = true
        val requests = mutableListOf<String>()
        val firstPage = PlaylistPage(
            playlist = Innertube.PlaylistItem(info = null, channel = null, songCount = null, isEditable = null, thumbnail = null),
            songs = listOf(onlineSong("first")),
            songsContinuation = "second",
            description = null,
            continuation = null,
        )
        mockkObject(YtMusic)
        try {
            coEvery { YtMusic.getPlaylist("VLonlinemix", false) } coAnswers {
                requests += "start"
                Result.success(firstPage)
            }
            coEvery { YtMusic.getPlaylistContinuation("second", null) } coAnswers {
                requests += "second"
                Result.success(PlaylistContinuationPage(listOf(onlineSong("second")), "third"))
            }
            coEvery { YtMusic.getPlaylistContinuation("third", null) } coAnswers {
                requests += "third"
                if (failLastPage) Result.failure(IOException("failed source page"))
                else Result.success(PlaylistContinuationPage(listOf(onlineSong("second"), onlineSong("third")), null))
            }
            val handler = PlaylistDetailHandler()
            val parent = "playlist/VLonlinemix"
            val retry = handler.getChildren(parent, context, Database, downloadHelper, null).single()
            assertEquals(true, retry.mediaMetadata.isBrowsable)
            assertEquals(false, retry.mediaMetadata.isPlayable)
            assertEquals(context.getString(R.string.playlist_source_incomplete), retry.mediaMetadata.subtitle)
            assertNull(AutoSearchState.playlistSongsById["VLonlinemix"])

            failLastPage = false
            val items = handler.getChildren(retry.mediaId, context, Database, downloadHelper, null)
            assertEquals(AutoMediaIdContract.playlistShuffle("VLonlinemix"), items.first().mediaId)
            assertEquals(listOf("$parent/first", "$parent/second", "$parent/third"), items.drop(1).map { it.mediaId })
            assertEquals(listOf("first", "second", "third"), AutoSearchState.playlistSongsById.getValue("VLonlinemix").map { it.id })
            assertEquals(listOf("start", "second", "third", "third"), requests)
        } finally {
            unmockkObject(YtMusic)
        }
    }

    @Test
    // JUnit waits for the suspend handler to resume the podcast checkpoint.
    fun `online podcast detail offers retry without a partial queue and resumes its exact checkpoint`() = runBlocking {
        val podcastId = "MPSPfeed"
        val decoratedId = "$MODIFIED_PREFIX$podcastId"
        val interrupted = OnlinePlaylistCheckpoint.Podcast(mockk<PodcastPageCheckpoint>())
        val handler = PlaylistDetailHandler { id, allowed, checkpoint ->
            loadOnlinePlaylistContent(
                id, fetchAllowed = allowed,
                playlistLoader = { error("Podcast endpoint sent to playlist API") },
                podcastLoader = { loadedId ->
                    assertEquals(podcastId, loadedId)
                    val episodes = listOf(Song.makePlaceholder("episode"))
                    if (checkpoint == null) {
                        OnlinePlaylistContent(
                            title = null, author = null, thumbnailUrl = null, songs = null,
                            availableSongs = episodes, checkpoint = interrupted,
                        )
                    } else {
                        assertEquals(interrupted, checkpoint)
                        OnlinePlaylistContent(title = null, author = null, thumbnailUrl = null, songs = episodes)
                    }
                },
            )
        }
        val parent = "playlist/$decoratedId"
        val retry = handler.getChildren(parent, context, Database, downloadHelper, null).single()
        assertEquals(true, retry.mediaMetadata.isBrowsable)
        assertEquals(false, retry.mediaMetadata.isPlayable)
        assertEquals(context.getString(R.string.podcast_episodes_incomplete), retry.mediaMetadata.subtitle)
        assertNull(AutoSearchState.playlistSongsById[decoratedId])

        val items = handler.getChildren(retry.mediaId, context, Database, downloadHelper, null)
        assertEquals(AutoMediaIdContract.playlistShuffle(decoratedId), items.first().mediaId)
        val episode = items[1]
        assertEquals("playlist/$decoratedId/episode", episode.mediaId)
        assertEquals(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE, episode.mediaMetadata.mediaType)
        assertEquals(podcastId, episode.podcastBrowseId)
    }

    @Test
    fun `cancelled online source cannot publish a result`() {
        val handler = PlaylistDetailHandler { _, _, _ -> throw CancellationException("Source was cancelled") }
        assertThrows(CancellationException::class.java) {
            // assertThrows requires a synchronous callback.
            runBlocking {
                handler.getChildren("playlist/VLcancelled", context, Database, downloadHelper, null)
            }
        }
        assertEquals(null, AutoSearchState.playlistSongsById["VLcancelled"])
    }

    internal fun onlineSong(id: String) = Innertube.SongItem(
        info = Innertube.Info(name = id, endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)),
        authors = null,
        album = null,
        durationText = null,
        thumbnail = null,
        explicit = false,
    )
}
