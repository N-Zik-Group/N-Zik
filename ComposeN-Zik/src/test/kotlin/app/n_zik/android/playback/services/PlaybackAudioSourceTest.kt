package app.n_zik.android.playback.services

import java.io.Closeable
import java.io.IOException
import android.provider.MediaStore
import android.content.ContentUris
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.Cache
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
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
        var selectedPin: Any? = null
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
    fun `typed rejection of initial open closes the stream before choosing complete cached audio`() {
        val spec = DataSpec.Builder().setUri("https://media.example/audio").setKey("test-song").build()
        val cache = mockk<Cache>()
        val events = mutableListOf<String>()
        var openedAs: Any? = null
        val playerSource = PlaybackAudioSource { request, pin ->
            openedAs = pin?.identity
            val remote = mockk<DataSource> {
                every { open(any()) } throws httpResponse(404, request)
                every { close() } answers { events += "stream closed" }
            }
            val lease = StreamingCacheReaders.acquire(cache, "test-song")
            PlaybackAudioSource.Selection(
                remote, request, "test-song", "new", lease,
                onUrlRejected = { events += "URL invalidated" },
                completeCacheFallback = {
                    assertFalse(StreamingCacheReaders.isReading(cache, "test-song"))
                    events += "cached selected"
                    selectWithCacheReader(cache, "test-song") { reader ->
                        PlaybackAudioSource.Selection(
                            ByteArrayDataSource(byteArrayOf(7, 8)), request, "test-song", "cached", reader,
                        )
                    }
                },
            )
        }

        assertEquals(2L, playerSource.open(spec))
        val bytes = ByteArray(2)
        assertEquals(2, playerSource.read(bytes, 0, bytes.size))
        assertEquals(listOf<Byte>(7, 8), bytes.toList())
        assertEquals(listOf("stream closed", "URL invalidated", "cached selected"), events)
        playerSource.close()
        assertFalse(StreamingCacheReaders.isReading(cache, "test-song"))

        assertThrows(PlaybackRepresentationChangedException::class.java) { playerSource.open(spec.subrange(1)) }
        assertEquals("cached", openedAs)
        assertFalse(StreamingCacheReaders.isReading(cache, "test-song"))
    }

    @Test
    fun `nonzero unpinned offset and non-CDN failures cannot choose other cached bytes`() {
        val spec = DataSpec.Builder().setUri("https://media.example/audio").setKey("test-song").build()
        val failures = listOf(
            spec.subrange(1) to httpResponse(410, spec),
            spec to httpResponse(416, spec),
            spec to ExplicitContentException(),
            spec to IOException("Cancelled", InterruptedException()),
        )
        for ((request, failure) in failures) {
            val remote = mockk<DataSource>(relaxed = true) { every { open(any()) } throws failure }
            val source = PlaybackAudioSource { dataSpec, _ ->
                PlaybackAudioSource.Selection(
                    remote, dataSpec, "test-song", "unverified",
                    completeCacheFallback = { throw AssertionError("Unexpected fallback") },
                )
            }
            assertSame(failure, assertThrows(Exception::class.java) { source.open(request) })
        }
    }

    @Test
    fun `a failed fallback releases its lease and keeps the original CDN error`() {
        val spec = DataSpec.Builder().setUri("https://media.example/audio").setKey("test-song").build()
        val cache = mockk<Cache>()
        val rejected = httpResponse(403, spec)
        val unavailable = IOException("Cache file vanished")
        val primary = mockk<DataSource>(relaxed = true) { every { open(spec) } throws rejected }
        val fallback = mockk<DataSource>(relaxed = true) { every { open(spec) } throws unavailable }
        val source = PlaybackAudioSource { _, _ ->
            PlaybackAudioSource.Selection(
                primary, spec, "test-song", "remote",
                completeCacheFallback = {
                    selectWithCacheReader(cache, "test-song") { reader ->
                        PlaybackAudioSource.Selection(fallback, spec, "test-song", "cached", reader)
                    }
                },
            )
        }
        assertSame(rejected, assertThrows(IOException::class.java) { source.open(spec) })
        assertEquals(listOf(unavailable), rejected.suppressed.toList())
        assertFalse(StreamingCacheReaders.isReading(cache, "test-song"))
    }

    private fun httpResponse(code: Int, spec: DataSpec) = HttpDataSource.InvalidResponseCodeException(
        code, null, null, emptyMap(), spec, ByteArray(0),
    )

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
