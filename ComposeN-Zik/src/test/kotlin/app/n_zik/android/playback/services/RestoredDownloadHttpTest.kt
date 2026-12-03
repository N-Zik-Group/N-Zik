package app.n_zik.android.playback.services

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.ProgressiveDownloader
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.EXPLICIT_PREFIX
import app.n_zik.android.appContext
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.SongTable
import app.n_zik.android.download.utils.RestoredDownloader
import app.n_zik.android.models.Song
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.preferences
import com.sun.net.httpserver.HttpServer
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RestoredDownloadHttpTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `a full HTTP response skips the saved prefix only when the full length matches`() {
        val audio = "abcdefghijkl".encodeToByteArray()

        val tail = "hijkl".encodeToByteArray()
        assertArrayEquals(tail, readResponse(200, audio, position = 7L, length = 5L, total = 12L))
        assertArrayEquals(tail, readResponse(200, audio, position = 7L, length = 5L, total = 12L, chunked = true))

        assertThrows(DownloadRepresentationMismatch::class.java) {
            readResponse(200, audio + byteArrayOf(0), position = 7L, length = 5L, total = 12L)
        }
    }

    @Test
    fun `a partial HTTP response must cover the entire bounded or open ended request`() {
        val tail = "hijkl".encodeToByteArray()

        assertArrayEquals(tail, readResponse(206, tail, "bytes 7-11/12", position = 7L, length = 5L, total = 12L))
        assertArrayEquals(tail, readResponse(206, tail, "bytes 7-11/12", position = 7L, length = 8L))
        assertArrayEquals(tail, readResponse(206, tail, "bytes 7-11/12", position = 7L, chunked = true))
        assertThrows(DownloadRepresentationMismatch::class.java) {
            readResponse(206, "hijk".encodeToByteArray(), "bytes 7-11/12", position = 7L, chunked = true)
        }
        assertThrows(DownloadRepresentationMismatch::class.java) {
            readResponse(206, "hijk".encodeToByteArray(), "bytes 7-10/12", position = 7L, length = 5L, total = 12L)
        }
        assertThrows(DownloadRepresentationMismatch::class.java) {
            readResponse(206, "abcde".encodeToByteArray(), "bytes 0-4/12", position = 0L)
        }
        assertThrows(DownloadRepresentationMismatch::class.java) {
            readResponse(206, tail, "bytes 7-11/*", position = 7L)
        }
    }

    @Test
    fun `an unsatisfiable request at a saved offset is classified as a representation mismatch`() {
        val error = assertThrows(DownloadRepresentationMismatch::class.java) {
            readResponse(416, byteArrayOf(), "bytes */6", position = 7L, total = 12L)
        }
        assertEquals(416, (error.cause as HttpDataSource.InvalidResponseCodeException).responseCode)

        // OkHttp treats this special 416 response as a successful open at EOF.
        assertThrows(DownloadRepresentationMismatch::class.java) {
            readResponse(416, byteArrayOf(), "bytes */7", position = 7L, total = 12L)
        }
    }

    @Test
    fun `parental controls block a restored explicit download even when every audio byte is cached`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val videoId = "ABXtWqmArUU"
        val key = "test-download"
        val audio = "abcdefghijkl".encodeToByteArray()
        val length = audio.size.toLong()
        val provider = StandaloneDatabaseProvider(context)
        val cache = SimpleCache(temp.newFolder("downloads"), NoOpCacheEvictor(), provider)
        val songs = mockk<SongTable>()
        mockkStatic("app.n_zik.android.GlobalVarsKt")
        mockkObject(Database)
        try {
            every { appContext() } returns context
            every { Database.songTable } returns songs
            coEvery { songs.findByIdDirect(videoId) } returns
                Song.makePlaceholder(videoId).copy(title = "$EXPLICIT_PREFIX explicit")
            val hole = cache.startReadWrite(key, 0L, length)
            try {
                val file = cache.startFile(key, 0L, length)
                file.writeBytes(audio)
                cache.commitFile(file, length)
            } finally {
                cache.releaseHoleSpan(hole)
            }
            val metadata = ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, "251|audio/webm|$length|123")
            ContentMetadataMutations.setContentLength(metadata, length)
            cache.applyContentMetadataMutations(key, metadata)
            val mediaItem = MediaItem.Builder().setUri("https://example.invalid/audio").setCustomCacheKey(key).build()
            val upstream = mockk<DataSource>()
            val source = CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory { upstream }
            val download = RestoredDownloader(
                createDownloader = { ProgressiveDownloader(mediaItem, source) },
                verifyPartial = { verifyRestoredDownload(videoId, cache, key) },
                verifyComplete = { verifyCompletedRestoredDownload(videoId, cache, key) },
                discardPartial = { error("Discarded a valid cached download") },
            )

            context.preferences.edit().putBoolean(parentalControlEnabledKey, false).commit()
            download.download(null)

            context.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
            assertThrows(ExplicitContentException::class.java) { download.download(null) }
            assertEquals(length, cache.getCachedBytes(key, 0L, length))
            verify(exactly = 0) { upstream.open(any()) }
        } finally {
            context.preferences.edit().remove(parentalControlEnabledKey).commit()
            unmockkObject(Database)
            unmockkStatic("app.n_zik.android.GlobalVarsKt")
            cache.release()
            provider.close()
        }
    }

    private fun readResponse(
        status: Int,
        bytes: ByteArray,
        range: String? = null,
        position: Long,
        length: Long = C.LENGTH_UNSET.toLong(),
        total: Long? = null,
        chunked: Boolean = false,
    ): ByteArray {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/audio") { exchange ->
            range?.let { exchange.responseHeaders.add("Content-Range", it) }
            val responseLength = when {
                bytes.isEmpty() -> -1L
                chunked -> 0L
                else -> bytes.size.toLong()
            }
            exchange.sendResponseHeaders(status, responseLength)
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
        val upstream = OkHttpDataSource.Factory(client).createDataSource()
        val resolving = ResolvingDataSource(upstream) { it }
        val source = RestoredDownloadRangeDataSource(resolving, upstream) { total }
        try {
            val spec = DataSpec.Builder()
                .setUri("http://127.0.0.1:${server.address.port}/audio")
                .setPosition(position)
                .setLength(length)
                .build()
            val opened = source.open(spec)
            val result = ByteArray(opened.toInt())
            var read = 0
            while (read < result.size) {
                val count = source.read(result, read, result.size - read)
                check(count != C.RESULT_END_OF_INPUT)
                read += count
            }
            return result
        } finally {
            source.close()
            client.connectionPool.evictAll()
            server.stop(0)
        }
    }
}
