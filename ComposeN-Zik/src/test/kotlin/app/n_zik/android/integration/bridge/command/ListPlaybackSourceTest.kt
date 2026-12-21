package app.n_zik.android.integration.bridge.command

import androidx.media3.common.MediaItem
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.bridge.library.ListKind
import app.n_zik.android.bridge.library.ListRef
import app.n_zik.android.data.database.tables.AlbumTable
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.PlaylistTable
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Playlist
import app.n_zik.android.core.media.historyEvent
import app.n_zik.android.bridge.command.playbackSource

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ListPlaybackSourceTest {
    @Test
    fun `the phone tags the same song by resolved list without copying search text`() = runTest {
        val albums = mockk<AlbumTable>()
        val artists = mockk<ArtistTable>()
        val playlists = mockk<PlaylistTable>()
        mockkObject(Database)
        try {
            every { Database.albumTable } returns albums
            every { Database.artistTable } returns artists
            every { Database.playlistTable } returns playlists
            coEvery { albums.findByIdDirect("a") } returns Album("a", "Record")
            coEvery { artists.findByIdDirect("b") } returns Artist("b", "Name")
            every { playlists.findById(7L) } returns flowOf(Playlist(7L, "Mix"))
            val song = MediaItem.Builder().setMediaId("one").build()
            suspend fun event(ref: ListRef) = ref.playbackSource()(song).historyEvent("one", 1, 2000, false)
            val events = listOf(
                event(ListRef(ListKind.ALBUM, "a")),
                event(ListRef(ListKind.ARTIST, "b")),
                event(ListRef(ListKind.PLAYLIST, "7", text = "private query")),
                event(ListRef(ListKind.SONGS, filter = "liked")),
            )
            assertEquals(listOf("album", "artist", "playlist", "favorites"), events.map { it.sourceType })
            assertEquals(listOf("a", "b", "7", null), events.map { it.sourceId })
            assertEquals(listOf("Record", "Name", "Mix", null), events.map { it.sourceTitle })
            val all = event(ListRef(ListKind.SONGS, text = "private query"))
            assertEquals("Songs", all.sourcePage)
            assertNull(all.sourceSection)
            assertNull(all.sourceTitle)
        } finally {
            unmockkObject(Database)
        }
    }
}
