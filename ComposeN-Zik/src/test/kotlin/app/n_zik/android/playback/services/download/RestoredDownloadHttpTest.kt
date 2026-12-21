package app.n_zik.android.playback.services.download

import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.TimeUnit

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.ByteArrayDataSource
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
import com.metrolist.innertubex.extraction.AudioQuality
import com.sun.net.httpserver.HttpServer
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.playback.services.streaming.BoundedStreamRange
import app.n_zik.android.playback.services.streaming.CachedStreamUrl
import app.n_zik.android.playback.services.streaming.PlaybackTransportSession
import app.n_zik.android.playback.services.streaming.StreamNetworkScope
import app.n_zik.android.playback.services.streaming.captureStreamNetworkScope
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.submission.RestoredDownloader
import app.n_zik.android.models.Song
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.data.settings.allowMobileDownloadsKey
import app.n_zik.android.core.network.datasource.okHttpUpstreamDataSourceFactory
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.session.YouTubeSession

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
    fun `first HTTP open is blocked when offline after source creation`() = checkOfflineOpen(0)

    @Test
    fun `fourth HTTP open is blocked offline after three successes on the same source`() = checkOfflineOpen(3)

    private fun checkOfflineOpen(priorOpens: Int) {
        val prefs = ApplicationProvider.getApplicationContext<Context>().preferences
        val audio = "abcde".encodeToByteArray()
        val requests = AtomicInteger()
        withFreshDownload(200, audio, range = null, total = 5L, onRequest = { requests.incrementAndGet() }) {
                source, spec, _, formats ->
            try {
                repeat(priorOpens) {
                    try {
                        assertArrayEquals(audio, readOpenedResponse(source, spec))
                    } finally {
                        source.close()
                    }
                }
                assertEquals(priorOpens, requests.get())
                assertEquals(priorOpens, formats.size)
                prefs.edit().putBoolean(fullOfflineModeKey, true).commit()
                assertThrows(IOException::class.java) { source.open(spec) }
                source.close()
                assertEquals(priorOpens, requests.get())
                assertEquals(priorOpens, formats.size)

                prefs.edit().putBoolean(fullOfflineModeKey, false).commit()
                assertArrayEquals(audio, readOpenedResponse(source, spec))
                assertEquals(priorOpens + 1, requests.get())
                assertEquals(priorOpens + 1, formats.size)
            } finally {
                prefs.edit().remove(fullOfflineModeKey).commit()
            }
        }
    }

    @Test
    fun `fresh HTTP rejects an invalid partial response before publishing its format`() {
        val audio = "abcde".encodeToByteArray()
        val invalidResponses = listOf(
            "bytes 1-5/12" to audio,
            "bytes 0-4/*" to audio,
            "bytes 0-4/12" to audio.copyOf(4),
            null to audio,
        )
        for ((range, bytes) in invalidResponses) {
            withFreshDownload(206, bytes, range, total = 12L) { source, spec, cache, formats ->
                assertThrows(DownloadRepresentationMismatch::class.java) { source.open(spec) }
                assertEquals(emptyList<DownloadStreamFormat>(), formats)
                val metadata = cache.getContentMetadata(checkNotNull(spec.key))
                assertNull(metadata.get(DOWNLOAD_REPRESENTATION_KEY, null as String?))
            }
        }
    }

    @Test
    fun `fresh HTTP accepts a valid bounded partial response and a full response`() {
        val audio = "abcdefghijkl".encodeToByteArray()
        withFreshDownload(206, audio.copyOf(5), "bytes 0-4/12", total = 12L) { source, spec, _, formats ->
            assertArrayEquals(audio.copyOf(5), readOpenedResponse(source, spec))
            assertEquals(1, formats.size)
        }
        withFreshDownload(200, audio, range = null, total = 12L) { source, spec, _, formats ->
            assertArrayEquals(audio.copyOf(5), readOpenedResponse(source, spec))
            assertEquals(1, formats.size)
        }
    }

    @Test
    fun `verified SABR bypasses HTTP range validation`() {
        val audio = "abcdefghijkl".encodeToByteArray()
        val upstream = mockk<HttpDataSource>()
        val source = DownloadHttpRangeDataSource(
            ByteArrayDataSource(audio), upstream, isVerifiedSabr = { true },
        ) { audio.size.toLong() }
        val spec = DataSpec.Builder().setUri("https://example.invalid/audio").build()
        try {
            assertArrayEquals(audio, readOpenedResponse(source, spec))
            verify(exactly = 0) { upstream.responseCode }
        } finally {
            source.close()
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
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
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
            unmockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
            cache.release()
            provider.close()
        }
    }

    private fun withFreshDownload(
        status: Int,
        bytes: ByteArray,
        range: String?,
        total: Long,
        onRequest: () -> Unit = {},
        check: (DataSource, DataSpec, SimpleCache, List<DownloadStreamFormat>) -> Unit,
    ) = withHttpResponse(status, bytes, range, chunked = false, onRequest = onRequest) { url ->
        val context = ApplicationProvider.getApplicationContext<Context>()
        val videoId = "ABXtWqmArUY"
        val key = "fresh-download"
        val quality = AudioQuality.HIGH
        val formats = mutableListOf<DownloadStreamFormat>()
        val network = StreamNetworkScope(mockk(), null, 1L, 1L)
        val session = PlaybackTransportSession(1L, 1L, YouTubeSession(null, null, null, null))
        val provider = StandaloneDatabaseProvider(context)
        val cache = SimpleCache(temp.newFolder(), NoOpCacheEvictor(), provider)
        val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt", "app.n_zik.android.core.network.datasource.DataSourceKt")
        try {
            every { appContext() } returns context
            context.preferences.edit().putBoolean(allowMobileDownloadsKey, true).commit()
            every { okHttpUpstreamDataSourceFactory() } returns OkHttpDataSource.Factory(client)
            mockkStatic(::captureStreamNetworkScope)
            every { captureStreamNetworkScope(any()) } returns network
            MyDownloadHelper.songUrlCache.put(
                mediaId = videoId,
                stream = CachedStreamUrl(
                    url = url,
                    requestHeaders = emptyMap(),
                    clientName = "fixture",
                    contentLength = total,
                    downloadFormat = DownloadStreamFormat(mockk(), "251|audio/webm|$total|123", null, url, null),
                    downloadScope = network,
                ),
                expiresInSeconds = 60,
                quality = quality,
                expectedGeneration = MyDownloadHelper.songUrlCache.generation(videoId),
            )
            val source = MyDownloadHelper.createDownloadDataSourceFactory(
                videoId, quality, cache, key, DownloadCdnRetry(captureSession = { session }),
                onFormat = { formats.add(it) },
            ).createDataSource()
            try {
                check(source, DataSpec.Builder().setUri(url).setKey(key).setLength(5L).build(), cache, formats)
            } finally {
                source.close()
            }
        } finally {
            context.preferences.edit().remove(allowMobileDownloadsKey).commit()
            unmockkStatic(::captureStreamNetworkScope)
            MyDownloadHelper.songUrlCache.invalidate(videoId)
            unmockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt", "app.n_zik.android.core.network.datasource.DataSourceKt")
            client.connectionPool.evictAll()
            cache.release()
            provider.close()
        }
    }

    @Test
    fun `bounded downloads require partial content even on a fresh transfer`() {
        val audio = "abcde".encodeToByteArray()
        assertThrows(DownloadRepresentationMismatch::class.java) {
            readResponse(200, audio, position = 0L, length = 5L, total = 5L, bounded = true)
        }
        assertArrayEquals(audio, readResponse(206, audio, "bytes 0-4/10", 0L, 5L, 10L, bounded = true))
    }

    private fun readResponse(
        status: Int,
        bytes: ByteArray,
        range: String? = null,
        position: Long,
        length: Long = C.LENGTH_UNSET.toLong(),
        total: Long? = null,
        chunked: Boolean = false,
        bounded: Boolean = false,
    ): ByteArray = withHttpResponse(status, bytes, range, chunked) { url ->
        val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
        val upstream = OkHttpDataSource.Factory(client).createDataSource()
        val resolving = ResolvingDataSource(upstream) { it }
        val source = DownloadHttpRangeDataSource(resolving, upstream, verifyResumedRanges = !bounded) { total }
        try {
            val spec = DataSpec.Builder().setUri(url).setPosition(position).setLength(length)
                .setCustomData(if (bounded) BoundedStreamRange(length, total) else null).build()
            readOpenedResponse(source, spec)
        } finally {
            source.close()
            client.connectionPool.evictAll()
        }
    }

    private fun readOpenedResponse(source: DataSource, spec: DataSpec): ByteArray {
        val opened = source.open(spec)
        val result = ByteArray(opened.toInt())
        var read = 0
        while (read < result.size) {
            val count = source.read(result, read, result.size - read)
            check(count != C.RESULT_END_OF_INPUT)
            read += count
        }
        return result
    }

    private fun <T> withHttpResponse(
        status: Int,
        bytes: ByteArray,
        range: String?,
        chunked: Boolean,
        onRequest: () -> Unit = {},
        check: (String) -> T,
    ): T {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/audio") { exchange ->
            onRequest()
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
        try {
            return check("http://127.0.0.1:${server.address.port}/audio")
        } finally {
            server.stop(0)
        }
    }
}
