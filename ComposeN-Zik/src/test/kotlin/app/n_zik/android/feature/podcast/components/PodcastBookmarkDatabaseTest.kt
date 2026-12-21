package app.n_zik.android.feature.podcast.components

import android.app.Application
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.feature.library.playlists.components.loadCompletePodcastEpisodes
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.database.mappings.PlaylistAddResult
import app.n_zik.android.data.database.mappings.addTracksToStoredPlaylist
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.feature.library.playlists.actions.isSmartShuffleSeed
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asPodcastMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.feature.library.playlists.actions.refreshPlaylistSource
import app.n_zik.android.core.media.podcastBrowseId
import app.n_zik.android.core.media.withPodcastSource
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.podcasts.BrowsePodcastsResponse

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
// runBlocking bridges synchronous JUnit entrypoints to Room's suspend transaction APIs.
class PodcastBookmarkDatabaseTest {
    private lateinit var db: DatabaseInitializer
    private val podcastId = "MPSPPLXK2KwV2tv0jwie5sRfW9Mrdz3gyZp9Vr"

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Dependencies.init(mockk<MainApplication> { every { applicationContext } returns context })
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries().build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns db
    }

    @After fun cleanup() {
        unmockkObject(DatabaseInitializer.Companion)
        db.close()
    }

    @Test fun `search and podcast page share create state and removal`() = runBlocking {
        val owner = Innertube.Info("Podcast host", NavigationEndpoint.Endpoint.Browse(browseId = "UCpodcast"))
        val explicit = episode("explicit-episode").asSong.copy(title = "e:Explicit episode").asMediaItem
        val episodes = listOf(episode("normal-episode"), explicit)
        assertEquals(PodcastBookmarkOperation.Create, togglePodcastBookmark(podcastId, "Podcast", episodes, owner))
        val saved = Database.playlistTable.findByBrowseId(podcastId).first()
        assertEquals(podcastId, saved?.browseId)
        assertEquals("Podcast", saved?.name)
        assertEquals("Podcast host", saved?.authorName)
        assertEquals("UCpodcast", saved?.authorBrowseId)
        assertEquals(false, saved?.isYoutubePlaylist)
        assertEquals(false, saved?.isEditable)
        assertEquals(episodes.map { it.mediaId }.toSet(),
            Database.songPlaylistMapTable.songIdsInPlaylist(requireNotNull(saved).id).toSet())
        assertEquals(true, BookmarkStateManager.getPlaylistBookmarkStates(listOf(podcastId)).first()[podcastId])
        assertEquals(PodcastBookmarkOperation.Remove, togglePodcastBookmark(podcastId, "Podcast", emptyList()))
        assertNull(Database.playlistTable.findByBrowseId(podcastId).first())
        assertEquals(false, BookmarkStateManager.getPlaylistBookmarkStates(listOf(podcastId)).first()[podcastId])
    }

    @Test fun `old search remote bit is removed locally and editable import is preserved`() = runBlocking {
        Database.playlistTable.insert(Playlist(name = "Old search bookmark", browseId = podcastId,
            isEditable = false, isYoutubePlaylist = true))
        assertEquals(PodcastBookmarkOperation.Remove, togglePodcastBookmark(podcastId, "Podcast", emptyList()))
        assertNull(Database.playlistTable.findByBrowseId(podcastId).first())
        Database.playlistTable.insert(Playlist(name = "Edited import", browseId = podcastId,
            isEditable = true, isYoutubePlaylist = false))
        val imported = Database.playlistTable.findByBrowseId(podcastId).first()
        assertEquals(PodcastBookmarkOperation.ExistingImport, togglePodcastBookmark(podcastId, "New title", emptyList()))
        assertEquals(imported, Database.playlistTable.findByBrowseId(podcastId).first())
    }

    @Test fun `ordinary local playlist remains unbookmarked in batch state`() = runBlocking {
        Database.playlistTable.insert(Playlist(name = "Local import", browseId = "PL123", isYoutubePlaylist = false))
        val states = BookmarkStateManager.getPlaylistBookmarkStates(listOf("PL123", podcastId)).first()
        assertFalse(states.getValue("PL123"))
        assertFalse(states.getValue(podcastId))
    }

    @Test fun `ordinary playlist rehydrates origin for both new and existing episodes`() = runBlocking {
        val playlistId = Database.playlistTable.insert(Playlist(name = "Ordinary playlist"))
        val existingEpisode = Song(
            id = "existing-episode",
            title = "My episode title",
            durationText = "12:30",
            thumbnailUrl = "https://example.org/episode.jpg",
            likedAt = 42L,
        )
        val ordinarySong = existingEpisode.copy(id = "track", title = "Track")
        db.songTable.insertIgnore(existingEpisode)
        assertEquals(
            PlaylistAddResult.Added,
            Database.addTracksToStoredPlaylist(playlistId, listOf(existingEpisode, ordinarySong)),
        )
        val existingMediaItem = episode(existingEpisode.id).withPodcastSource(podcastId)
        val newMediaItem = episode("new-episode").withPodcastSource(podcastId)
        assertEquals(
            PlaylistAddResult.Added,
            Database.addTracksToStoredPlaylist(playlistId, listOf(existingMediaItem.asSong, newMediaItem.asSong)),
        )
        assertEquals(
            PlaylistAddResult.AlreadyPresent,
            Database.addTracksToStoredPlaylist(
                playlistId,
                listOf(existingMediaItem.withPodcastSource("MPSPincorrect").asSong),
            ),
        )

        val songs = db.songPlaylistMapTable.songsByPositionDirect(playlistId).associateBy(Song::id)
        val recovered = songs.getValue(existingEpisode.id)
        assertEquals(existingEpisode.copy(podcastBrowseId = podcastId), recovered)
        assertEquals(podcastId, songs.getValue(newMediaItem.mediaId).podcastBrowseId)
        val playbackItem = recovered.asMediaItem
        assertEquals(recovered.id, playbackItem.mediaId)
        assertEquals(podcastId, playbackItem.podcastBrowseId)
        assertEquals(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE, playbackItem.mediaMetadata.mediaType)
        assertEquals(listOf(ordinarySong.id), songs.values.filter(Song::isSmartShuffleSeed).map(Song::id))
    }

    @Test fun `bookmark stores loaded episodes and removes only its own mappings`() = runBlocking {
        val episode = MediaItem.Builder().setMediaId("podcast-episode-1")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Episode 1").setArtist("Host").build())
            .build()
        assertEquals(PodcastBookmarkOperation.Create, togglePodcastBookmark(podcastId, "Podcast", listOf(episode)))
        val saved = requireNotNull(Database.playlistTable.findByBrowseId(podcastId).first())
        val songs = db.songPlaylistMapTable.songsByPositionDirect(saved.id)
        assertEquals(listOf("podcast-episode-1"), songs.map { it.id })
        assertEquals("Episode 1", songs.single().title)
        val otherId = Database.playlistTable.insert(Playlist(name = "Other playlist"))
        Database.songPlaylistMapTable.map(songId = episode.mediaId, playlistId = otherId)
        assertEquals(PodcastBookmarkOperation.Remove, togglePodcastBookmark(podcastId, "Podcast", listOf(episode)))
        assertTrue(db.songPlaylistMapTable.songsByPositionDirect(saved.id).isEmpty())
        assertEquals(listOf(episode.mediaId), db.songPlaylistMapTable.songsByPositionDirect(otherId).map { it.id })
    }

    private fun episode(id: String): MediaItem = MediaItem.Builder().setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(id).setArtist("Host").build()).build()

    @Test fun `refresh exact podcast identity replaces target mappings and preserves row and other playlists`() = runBlocking {
        togglePodcastBookmark(podcastId, "Saved title", listOf(episode("old-episode")))
        val saved = requireNotNull(Database.playlistTable.findByBrowseId(podcastId).first())
            .copy(isYoutubePlaylist = true, isAutoSync = true)
        Database.playlistTable.update(saved)
        val otherId = Database.playlistTable.insert(Playlist(name = "Unrelated"))
        Database.songPlaylistMapTable.map(songId = "old-episode", playlistId = otherId)
        assertTrue(refreshPodcastPlaylist(saved.id, podcastId) { id ->
            assertEquals(podcastId, id)
            listOf(episode("new-episode-1"), episode("new-episode-2"))
        })
        assertEquals(saved, Database.playlistTable.findById(saved.id).first())
        assertEquals(listOf("new-episode-1", "new-episode-2"),
            db.songPlaylistMapTable.songsByPositionDirect(saved.id).map { it.id })
        assertEquals(listOf("old-episode"), db.songPlaylistMapTable.songsByPositionDirect(otherId).map { it.id })
    }

    @Test fun `failed podcast refresh preserves existing episodes`() = runBlocking {
        togglePodcastBookmark(podcastId, "Podcast", listOf(episode("old-episode")))
        val saved = requireNotNull(Database.playlistTable.findByBrowseId(podcastId).first())
        assertFalse(refreshPodcastPlaylist(saved.id, podcastId) { null })
        assertEquals(saved, Database.playlistTable.findById(saved.id).first())
        assertEquals(listOf("old-episode"), db.songPlaylistMapTable.songsByPositionDirect(saved.id).map { it.id })
    }

    @Test fun `malformed feed and cancellation never replace a saved podcast snapshot`() = runBlocking {
        togglePodcastBookmark(podcastId, "Podcast", listOf(episode("old-episode")))
        val saved = requireNotNull(Database.playlistTable.findByBrowseId(podcastId).first())
        val malformed = runCatching {
            refreshPodcastPlaylist(saved.id, podcastId) { id ->
                loadCompletePodcastEpisodes(id) { _, _ -> BrowsePodcastsResponse() }
                    .map { it.asPodcastMediaItem(id) }
            }
        }
        assertTrue(malformed.isFailure)
        val cancelled = runCatching {
            refreshPodcastPlaylist(saved.id, podcastId) { throw CancellationException("Cancelled feed") }
        }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
        assertEquals(saved, Database.playlistTable.findById(saved.id).first())
        assertEquals(listOf("old-episode"), db.songPlaylistMapTable.songsByPositionDirect(saved.id).map { it.id })
    }

    @Test fun `refresh preserves editable podcast imports and rejects changed identities`() = runBlocking {
        togglePodcastBookmark(podcastId, "Podcast", listOf(episode("old-episode")))
        val saved = requireNotNull(Database.playlistTable.findByBrowseId(podcastId).first())
        Database.playlistTable.update(saved.copy(isEditable = true))
        assertFalse(refreshPodcastPlaylist(saved.id, podcastId) { listOf(episode("new-episode")) })
        assertEquals(listOf("old-episode"), db.songPlaylistMapTable.songsByPositionDirect(saved.id).map { it.id })
        assertEquals(PodcastBookmarkOperation.ExistingImport, removeSavedPodcastBookmark(saved.id))
        Database.playlistTable.update(saved.copy(browseId = "PLother"))
        assertFalse(refreshPodcastPlaylist(saved.id, podcastId) { listOf(episode("new-episode")) })
        assertEquals(listOf("old-episode"), db.songPlaylistMapTable.songsByPositionDirect(saved.id).map { it.id })
    }

    @Test fun `opening an editable podcast copy repairs only confirmed episode origins`() = runBlocking {
        val editable = Playlist(name = "Edited copy", browseId = podcastId, isEditable = true)
        val saved = editable.copy(id = db.playlistTable.insert(editable))
        Database.mapIgnore(
            saved,
            Song.makePlaceholder("music"),
            Song.makePlaceholder("episode"),
            Song.makePlaceholder("other-episode").copy(podcastBrowseId = "MPSPother"),
        )

        repairEditablePodcastOrigins(saved) { source ->
            assertEquals(podcastId, source)
            listOf("episode", "other-episode", "missing")
        }

        val songs = db.songPlaylistMapTable.songsByPositionDirect(saved.id)
        assertEquals(listOf("music", "episode", "other-episode"), songs.map { it.id })
        assertEquals(listOf(null, podcastId, "MPSPother"), songs.map { it.podcastBrowseId })
        assertNull(db.songTable.findByIdDirect("missing"))
    }

    @Test fun `relinking during podcast verification discards the completed lookup`() = runBlocking {
        val editable = Playlist(name = "Edited copy", browseId = podcastId, isEditable = true)
        val saved = editable.copy(id = db.playlistTable.insert(editable))
        Database.mapIgnore(saved, Song.makePlaceholder("episode"))

        repairEditablePodcastOrigins(saved) {
            db.playlistTable.update(saved.copy(browseId = "MPSPnew"))
            listOf("episode")
        }

        assertNull(db.songTable.findByIdDirect("episode")?.podcastBrowseId)
    }

    @Test fun `empty podcast feed preserves snapshot and missing bookmark is not recreated`() = runBlocking {
        togglePodcastBookmark(podcastId, "Podcast", listOf(episode("old-episode")))
        val saved = requireNotNull(Database.playlistTable.findByBrowseId(podcastId).first())
        assertFalse(refreshPodcastPlaylist(saved.id, podcastId) { emptyList() })
        assertEquals(listOf("old-episode"), db.songPlaylistMapTable.songsByPositionDirect(saved.id).map { it.id })
        Database.playlistTable.delete(saved)
        assertFalse(refreshPodcastPlaylist(saved.id, podcastId) { listOf(episode("new-episode")) })
        assertNull(removeSavedPodcastBookmark(saved.id))
        assertNull(Database.playlistTable.findByBrowseId(podcastId).first())
    }
}

/** Replaces only this snapshot's mappings after a successful exact-ID podcast fetch. */
private suspend fun refreshPodcastPlaylist(
    playlistId: Long,
    browseId: String,
    loadEpisodes: suspend (String) -> List<MediaItem>?,
): Boolean = withContext(NzikDispatchers.DATA) {
    if (!isPodcastBrowseId(browseId)) return@withContext false
    val latest = Database.playlistTable.findById(playlistId).first()
        ?.takeIf { it.browseId == browseId && !it.isEditable } ?: return@withContext false
    refreshPlaylistSource(latest, load = loadEpisodes)
}
