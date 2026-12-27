package app.n_zik.android.playback.radio

import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.options.DislikeMode

class RadioCandidateFilterTest {
    private val songs = mockk<SongTable>()
    private val prefs = mockk<SharedPreferences>()

    @BeforeEach
    fun setup() {
        mockkObject(Database)
        every { Database.songTable } returns songs
        every { prefs.getString(any(), any()) } returns "invalid"
        coEvery { songs.dislikedSongIdsAmong(any()) } returns listOf("song", "song")
        coEvery { songs.songIdsByDislikedArtistsAmong(any()) } returns listOf("artist", "song")
        coEvery { songs.songIdsByDislikedAlbumsAmong(any()) } returns listOf("album")
    }

    @AfterEach
    fun teardown() = unmockkAll()

    private suspend fun filter(vararg names: String): List<String> = filterRadioCandidates(
        names.map { MediaItem.Builder().setMediaId(it).build() },
        setOf("queued"), { false }, { prefs }, shuffle = false,
    ).map { it.mediaId }

    @Test
    fun `invalid preferences default to enabled without sorting or merging survivors`() = runTest {
        assertEquals(emptyList<String>(), filter())
        assertEquals(listOf("z", "a", "z"), filter("z", "song", "a", "artist", "album", "queued", "z"))
    }

    @Test
    fun `disabled artist exclusion never reads that table projection`() = runTest {
        every { prefs.getString(excludeDislikedArtistsKey, any()) } returns DislikeMode.Disabled.name
        assertEquals(listOf("artist", "artist"), filter("artist", "song", "album", "artist"))
        coVerify(exactly = 0) { songs.songIdsByDislikedArtistsAmong(any()) }
    }

    @Test
    fun `cancellation aborts filtering before album lookup`() = runTest {
        val cancellation = CancellationException("cancelled")
        coEvery { songs.songIdsByDislikedArtistsAmong(any()) } throws cancellation
        assertSame(cancellation, runCatching { filter("z") }.exceptionOrNull())
        coVerify(exactly = 0) { songs.songIdsByDislikedAlbumsAmong(any()) }
    }
}
