package app.n_zik.android.data.downloads.utils.submission

import androidx.media3.common.util.UnstableApi
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongAlbumMapTable
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.catalogue.AlbumPage
import app.n_zik.android.data.downloads.utils.metadata.selectBookmarkedAlbumTracks

@UnstableApi
@RunWith(RobolectricTestRunner::class)
class FavoriteAlbumDownloadTest {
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

    @Test
    fun `a bookmarked album queues nothing until a complete retry`() = runTest {
        val mappings = mockk<SongAlbumMapTable>()
        mockkObject(Database, YtMusic)
        try {
            every { Database.songAlbumMapTable } returns mappings
            coEvery { mappings.allSongsOfDirect(album.key) } returns emptyList()
            var page = partial
            coEvery { YtMusic.getAlbum(album.key, true, null, any()) } coAnswers { Result.success(page) }

            assertTrue(selectBookmarkedAlbumTracks(album.key, null).isEmpty())
            page = partial.copy(songs = listOf(first, second), songsComplete = true)
            assertEquals(
                listOf(first.key, second.key),
                selectBookmarkedAlbumTracks(album.key, null).map { it.mediaId },
            )
        } finally {
            unmockkObject(Database, YtMusic)
        }
    }
}
