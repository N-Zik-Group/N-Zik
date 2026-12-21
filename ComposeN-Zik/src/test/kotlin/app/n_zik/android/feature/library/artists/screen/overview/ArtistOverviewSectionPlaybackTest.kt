package app.n_zik.android.feature.library.artists.screen.overview

import java.io.IOException
import androidx.media3.common.util.UnstableApi
import io.mockk.coEvery
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import app.n_zik.android.data.metadata.renamedSongTitle
import app.n_zik.android.core.media.options.ContentType
import app.n_zik.android.models.Song
import app.n_zik.android.feature.search.components.paging.OnlineSearchTrackRows
import app.n_zik.android.feature.search.components.paging.onlineSearchTrackIds
import app.n_zik.android.feature.search.components.paging.projectItemsPage
import app.n_zik.android.core.media.asSong
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.catalogue.AlbumPage
import app.n_zik.innertube.requests.artist.ArtistSection
import app.n_zik.innertube.requests.playlist.PlaylistPage

@UnstableApi
@RunWith(RobolectricTestRunner::class)
class ArtistOverviewSectionPlaybackTest {
    private val album = Innertube.AlbumItem(
        info = Innertube.Info("Album", NavigationEndpoint.Endpoint.Browse(browseId = "MPREbAlbum")),
        authors = emptyList(), year = null, thumbnail = null,
    )
    private val first = Innertube.SongItem(
        info = Innertube.Info("First", NavigationEndpoint.Endpoint.Watch(videoId = "abcdefghijk")),
        authors = emptyList(), album = album.info, durationText = "1:23", thumbnail = null,
    )
    private val second = first.copy(
        info = Innertube.Info("Second", NavigationEndpoint.Endpoint.Watch(videoId = "lmnopqrstuv")),
        explicit = true,
    )
    private val partial = AlbumPage(album, listOf(first), emptyList(), null, null, songsComplete = false)

    private suspend fun play(item: Innertube.Item) = loadArtistSectionPlaybackItems(
        section = ArtistSection("Collection", listOf(item), null),
        matchingSongs = null,
        playableItems = listOf(item),
        parentalControlEnabled = { true },
        ownsBrowse = { true },
    )

    @Test
    fun `artist play and shuffle use only visible videos after local edits`() = runTest {
        fun video(id: String, explicit: Boolean) = Innertube.VideoItem(
            info = Innertube.Info(id, NavigationEndpoint.Endpoint.Watch(videoId = id)),
            authors = emptyList(), viewsText = null, durationText = null, thumbnail = null, explicit = explicit,
        )
        fun stored(id: String, explicit: Boolean) = Song(
            id = id, title = renamedSongTitle(id, id, explicit), durationText = null, thumbnailUrl = null,
        )
        val videos = listOf(video("remote", true), video("local", false), video("cleared", true))
        val section = ArtistSection("Videos", videos, null)
        suspend fun queue(rows: OnlineSearchTrackRows): List<String> {
            val projection = projectItemsPage(videos, ContentType.All, true, rows)
            val playable = section.playableOverviewItems(projection.visibleItems)
            return loadArtistSectionPlaybackItems(section, null, playable, { true }, { true }).map { it.mediaId }
        }

        assertTrue(queue(OnlineSearchTrackRows(emptySet(), emptyMap())).isEmpty())
        val edits = listOf(stored("local", true), stored("cleared", false)).associateBy(Song::id)
        assertEquals(listOf("cleared"), queue(OnlineSearchTrackRows(videos.onlineSearchTrackIds(), edits)))
    }

    @Test
    fun `partial album is skipped and its complete retry still applies parental filtering`() = runTest {
        mockkObject(YtMusic)
        try {
            var page = partial
            coEvery { YtMusic.getAlbum(album.key, true, null, any()) } coAnswers { Result.success(page) }
            assertTrue(play(album).isEmpty())
            page = partial.copy(songs = listOf(first, second), songsComplete = true)
            assertEquals(listOf(first.key), play(album).map { it.mediaId })
        } finally {
            unmockkObject(YtMusic)
        }
    }

    @Test
    fun `a failed second page does not play the first page of a finite playlist`() = runTest {
        val playlist = Innertube.PlaylistItem(
            info = Innertube.Info("Playlist", NavigationEndpoint.Endpoint.Browse(browseId = "VLPLartist")),
            channel = null, songCount = 2, isEditable = false, thumbnail = null,
        )
        val page = PlaylistPage(playlist, null, listOf(first), "next", null)
        mockkObject(YtMusic)
        try {
            coEvery { YtMusic.getPlaylist(playlist.key, false) } returns Result.success(page)
            coEvery { YtMusic.getPlaylistContinuation("next") } returns Result.failure(IOException("offline"))
            assertTrue(play(playlist).isEmpty())
            val section = ArtistSection("Songs", listOf(first), playlist.info?.endpoint)
            val full = loadArtistSectionPlaybackItems(section, null, listOf(first), { false }, { true })
            assertTrue(full.isEmpty())
            val song = first.asSong.copy(thumbnailUrl = "https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg")
            val selected = loadArtistSectionPlaybackItems(section, listOf(song), emptyList(), { false }, { true })
            assertEquals(listOf(first.key), selected.map { it.mediaId })
        } finally {
            unmockkObject(YtMusic)
        }
    }
}
