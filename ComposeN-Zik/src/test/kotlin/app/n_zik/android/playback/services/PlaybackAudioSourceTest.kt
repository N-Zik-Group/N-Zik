package app.n_zik.android.playback.services

import java.io.Closeable
import java.io.IOException
import android.provider.MediaStore
import android.content.ContentUris
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.SongTable
import app.n_zik.android.models.Song
import app.n_zik.android.playback.exceptions.ExplicitContentException

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackAudioSourceTest {
    @Test
    fun `a failed cache selection releases the reader for cleanup`() {
        val cache = mockk<Cache>()
        val key = "test-song"
        assertThrows(IOException::class.java) {
            selectWithCacheReader<Closeable>(cache, key) { throw IOException("Metadata is unavailable") }
        }
        assertFalse(StreamingCacheReaders.isReading(cache, key))
        checkNotNull(StreamingCacheReaders.reserveIdle(cache, setOf(key))).close()
    }

    @Test
    fun `a seek cannot replace a pinned representation with another format`() {
        val spec = DataSpec.Builder().setUri("https://media.example/audio").setKey("test-song").build()
        var representation = "Opus"
        var selectedPin: String? = null
        val playerSource = PlaybackAudioSource { request, pinned ->
            selectedPin = pinned?.identity
            PlaybackAudioSource.Selection(ByteArrayDataSource(byteArrayOf(1, 2)), request, "test-song", representation)
        }
        try {
            assertEquals(2L, playerSource.open(spec))
            playerSource.close()
            representation = "AAC"
            assertThrows(IOException::class.java) { playerSource.open(spec.subrange(1)) }
            assertEquals("Opus", selectedPin)
        } finally {
            playerSource.close()
        }
    }

    @Test
    fun `only an exact local song key can gate opening local audio with parental control enabled`() {
        val titles = mockk<SongTable> {
            coEvery { findByIdDirect("local:7") } returns Song.makePlaceholder("local:7").copy(title = "modified:e:Marked")
            coEvery { findByIdDirect("local:8") } returns Song.makePlaceholder("local:8").copy(title = "e:Marked")
            coEvery { findByIdDirect("local:9") } returns Song.makePlaceholder("local:9").copy(title = "Ordinary")
            coEvery { findByIdDirect("local:10") } returns null
        }
        mockkObject(Database)
        try {
            every { Database.songTable } returns titles
            var parentalControlEnabled = true
            var sourcesCreated = 0
            val factory = DataSource.Factory {
                sourcesCreated++
                ByteArrayDataSource(byteArrayOf(1, 2))
            }
            val playerSource = PlaybackAudioSource { request, _ ->
                requireNotNull(selectLocalPlaybackAudio(request, factory) { parentalControlEnabled })
            }
            fun request(mediaStoreId: Long, key: String?) = DataSpec.Builder()
                .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaStoreId))
                .setKey(key)
                .build()

            assertThrows(ExplicitContentException::class.java) { playerSource.open(request(7, "local:7")) }
            assertThrows(ExplicitContentException::class.java) { playerSource.open(request(8, "local:8")) }
            assertEquals(0, sourcesCreated)

            val allowed = listOf(
                request(9, "local:9"),
                request(10, "local:10"),
                request(7, null),
                request(7, "local:07"),
                request(7, "remote-id"),
                DataSpec.Builder().setUri("file:///music/local:7").build(),
            )
            for (spec in allowed) {
                try {
                    assertEquals(2L, playerSource.open(spec))
                } finally {
                    playerSource.close()
                }
            }

            parentalControlEnabled = false
            try {
                assertEquals(2L, playerSource.open(request(7, "local:7")))
            } finally {
                playerSource.close()
            }
            coVerify(exactly = 4) { titles.findByIdDirect(any()) }
        } finally {
            unmockkObject(Database)
        }
    }

    @Test
    fun `the physical representation supplies the actual sample format and size`() {
        val format = requireNotNull(formatFromRepresentation("test-song", "251|audio/webm; codecs=\"opus\"|5000|42"))
        assertEquals(251, format.itag)
        assertEquals("opus", format.codecs)
        assertEquals(5000L, format.contentLength)
    }
}
