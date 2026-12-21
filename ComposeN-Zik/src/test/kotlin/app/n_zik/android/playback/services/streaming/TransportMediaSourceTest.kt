package app.n_zik.android.playback.services.streaming

import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.BandwidthMeter
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.LooperMode

import app.n_zik.android.playback.services.sabr.SabrAttestationRejectedException
import app.n_zik.android.playback.services.sabr.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.sabr.SabrSeekHints
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.innertube.session.YouTubeSession

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
class TransportMediaSourceTest {
    private val item = MediaItem.Builder()
        .setMediaId("queue/abcdefghijk")
        .setUri("abcdefghijk")
        .setCustomCacheKey("abcdefghijk")
        .build()

    @Test
    fun `direct video requests an HTTPS tunnel from the profile proxy`() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 5_000
            val client = OkHttpClient.Builder()
                .proxy(Proxy(Proxy.Type.HTTP, server.localSocketAddress))
                .callTimeout(5, TimeUnit.SECONDS)
                .build()
            val request = AtomicReference<String>()
            mockkObject(NetworkClientFactory)
            try {
                every { NetworkClientFactory.getCachelessClient() } returns client
                val url = "https://video.invalid/stream"
                val source = remoteMediaDataSourceFactory(url, emptyMap()).createDataSource()
                val proxy = thread(name = "test-video-proxy") {
                    server.accept().use { socket ->
                        socket.soTimeout = 5_000
                        request.set(socket.getInputStream().bufferedReader().readLine())
                        socket.getOutputStream().write(
                            "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".encodeToByteArray(),
                        )
                    }
                }
                try {
                    val error = runCatching { source.open(DataSpec(Uri.parse(url))) }.exceptionOrNull()
                    assertTrue(error is IOException)
                } finally {
                    source.close()
                    proxy.join()
                }
                assertEquals("CONNECT video.invalid:443 HTTP/1.1", request.get())
            } finally {
                unmockkObject(NetworkClientFactory)
            }
        }
    }

    @Test
    fun `extensionless manifest opens with HLS and the timeline retains the original item`() {
        val manifest = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:5.0,
            first.aac
            #EXTINF:6.0,
            second.aac
            #EXT-X-ENDLIST
        """.trimIndent().encodeToByteArray()
        val url = "https://example.test/manifest"
        val opened = AtomicReference<DataSpec>()
        val dataSources = DataSource.Factory {
            val source = ByteArrayDataSource(manifest)
            object : DataSource by source {
                override fun open(dataSpec: DataSpec): Long {
                    opened.set(dataSpec)
                    return source.open(dataSpec)
                }
            }
        }
        val timeline = AtomicReference<Timeline>()
        val caller = MediaSource.MediaSourceCaller { _, value -> timeline.set(value) }
        val mediaSource = TransportMediaSource(
            PlaybackTransportOccurrence(item),
            resolve = { null },
            createChild = { logical, _ ->
                TransportChild(createHlsAudioSource(logical, url, DefaultMediaSourceFactory(dataSources)))
            },
            publishInfo = {},
        )
        try {
            assertNull(opened.get())
            mediaSource.prepareSource(caller, PlayerId.UNSET, BandwidthMeter.NO_OP)
            awaitTimeline(timeline, mediaSource)
            val window = timeline.get().getWindow(0, Timeline.Window())
            assertSame(item, window.mediaItem)
            assertEquals(11_000L, window.durationMs)
            assertEquals(Uri.parse(url), opened.get().uri)
            assertNull(opened.get().key)
        } finally {
            mediaSource.releaseSource(caller)
        }
    }

    @Test
    fun `release cancels unfinished resolution before a child can be attached`() {
        val started = CountDownLatch(1)
        val canceled = CountDownLatch(1)
        val caller = MediaSource.MediaSourceCaller { _, _ -> error("Released source published a timeline") }
        val source = TransportMediaSource(
            PlaybackTransportOccurrence(item),
            resolve = {
                try {
                    started.countDown()
                    awaitCancellation()
                } finally {
                    canceled.countDown()
                }
            },
            createChild = { _, _ -> error("Released source created a child") },
            publishInfo = {},
        )
        source.prepareSource(caller, PlayerId.UNSET, BandwidthMeter.NO_OP)
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
        } finally {
            source.releaseSource(caller)
        }
        assertTrue(canceled.await(5, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `fallback is available once for the failing source occurrence`() {
        val first = PlaybackTransportOccurrence(item)
        val secondItem = item.buildUpon().build()
        val second = PlaybackTransportOccurrence(secondItem)
        val failure = PlaybackTransportLoadFailure(PlaybackTransportKind.Hls, first, IOException())

        assertFalse(first.progressiveOnly)
        assertTrue(failure.owns(item))
        assertFalse(failure.owns(secondItem))
        first.item = item.buildUpon().setMediaId("updated").build()
        assertTrue(failure.owns(first.item))
        assertTrue(failure.shouldRetry())
        assertTrue(first.progressiveOnly)
        assertFalse(failure.shouldRetry())
        assertFalse(second.progressiveOnly)
    }

    @Test
    fun `proactive SABR renewal leaves one expiry renewal before falling back`() {
        val fallback = PlaybackTransportOccurrence(item)
        val failure = PlaybackTransportLoadFailure(
            PlaybackTransportKind.Sabr, fallback, SabrBootstrapExpiredException(),
        )

        repeat(3) { assertTrue(fallback.tryProactiveSabrRenewal()) }
        assertFalse(fallback.tryProactiveSabrRenewal())
        assertTrue(failure.shouldRetry())
        assertFalse(fallback.progressiveOnly)
        assertTrue(failure.shouldRetry())
        assertTrue(fallback.progressiveOnly)
        assertFalse(failure.shouldRetry())
    }

    @Test
    fun `SABR records only exact seekable container offsets for its source`() {
        val hints = SabrSeekHints()
        val extractor = mockk<Extractor>()
        val factory = mockk<ExtractorsFactory>()
        val extractorOutput = slot<ExtractorOutput>()
        val media3SeekMap = slot<SeekMap>()
        val output = mockk<ExtractorOutput>()
        val uri = Uri.parse("nzik-audio:track")
        val headers = mapOf("Content-Type" to listOf("audio/webm"))
        every { extractor.init(capture(extractorOutput)) } just Runs
        every { factory.createExtractors(uri, headers) } returns arrayOf(extractor)
        every { output.seekMap(capture(media3SeekMap)) } just Runs

        hints.wrap(factory).createExtractors(uri, headers).single().init(output)
        val index = mockk<SeekMap>()
        val points = SeekMap.SeekPoints(SeekPoint(42_000_000L, 400_000L), SeekPoint(45_000_000L, 440_000L))
        every { index.isSeekable } returns true
        every { index.isEstimated } returns false
        every { index.getSeekPoints(43_000_000L) } returns points
        extractorOutput.captured.seekMap(index)

        assertSame(points, media3SeekMap.captured.getSeekPoints(43_000_000L))
        assertEquals(42_000L, hints.timeMs(400_000L))
        assertEquals(45_000L, hints.timeMs(440_000L))
        assertNull(hints.timeMs(400_001L))
        assertNull(SabrSeekHints().timeMs(400_000L))

        val estimated = SeekMap.SeekPoints(SeekPoint(90_000_000L, 900_000L))
        every { index.isEstimated } returns true
        every { index.getSeekPoints(90_000_000L) } returns estimated
        assertSame(estimated, media3SeekMap.captured.getSeekPoints(90_000_000L))
        assertNull(hints.timeMs(900_000L))
    }

    @Test
    fun `an attestation rejection invalidates the token before renewal or fallback`() = runBlocking {
        // Bridge this suspend operation to the synchronous Robolectric test runner.
        val occurrence = PlaybackTransportOccurrence(item)
        val trace = mutableListOf<String>()
        val reload = PlaybackTransportLoadFailure(PlaybackTransportKind.Sabr, occurrence, SabrBootstrapExpiredException())
        val rejected = PlaybackTransportLoadFailure(
            PlaybackTransportKind.Sabr, occurrence, SabrAttestationRejectedException { trace += "attestation" },
        )

        assertTrue(reload.shouldRetry())
        occurrence.refreshRejectedAttestation()
        assertTrue(rejected.shouldRetry())
        occurrence.refreshRejectedAttestation()
        assertTrue(occurrence.progressiveOnly)
        assertEquals(listOf("attestation"), trace)
        trace.clear()

        val next = PlaybackTransportOccurrence(item)
        val nextRejection = PlaybackTransportLoadFailure(
            PlaybackTransportKind.Sabr, next, SabrAttestationRejectedException { trace += "attestation" },
        )
        assertTrue(nextRejection.shouldRetry())
        next.refreshRejectedAttestation()
        trace += "bootstrap"
        next.refreshRejectedAttestation()
        assertEquals(listOf("attestation", "bootstrap"), trace)
    }

    @Test
    fun `expired HLS media URL is re-resolved once before falling back`() {
        for (code in listOf(401, 403, 404, 410)) {
            val occurrence = PlaybackTransportOccurrence(item)
            val dataSpec = DataSpec(Uri.parse("https://example.test/manifest"))
            val response = HttpDataSource.InvalidResponseCodeException(
                code, "Unavailable", null, emptyMap(), dataSpec, ByteArray(0),
            )
            val failure = PlaybackTransportLoadFailure(PlaybackTransportKind.Hls, occurrence, response)

            assertTrue(failure.shouldRetry())
            assertFalse(occurrence.progressiveOnly)
            assertTrue(failure.shouldRetry())
            assertTrue(occurrence.progressiveOnly)
            assertFalse(failure.shouldRetry())
        }
    }

    @Test
    fun `parental refusal and eligible offline sources take precedence over extraction`() = runBlocking {
        // Bridge this suspend operation to the synchronous Robolectric test runner.
        val routes = mutableListOf<String>()
        val remote = CachedStreamUrl("https://example.test/manifest", emptyMap(), "client", playbackTransport = PlaybackTransport.Hls)

        suspend fun choose(online: Boolean, download: Boolean, cached: Boolean, allowed: Boolean = true): CachedStreamUrl? =
            resolveWhenPlaybackNeedsRemote(
                checkAllowed = {
                    routes += "guard"
                    if (!allowed) throw ExplicitContentException()
                },
                online = { online },
                hasDownload = { routes += "download"; download },
                hasStream = { routes += "cache"; cached },
                resolve = { routes += "remote"; remote },
            )

        assertTrue(runCatching { choose(true, true, true, allowed = false) }.exceptionOrNull() is ExplicitContentException)
        assertEquals(listOf("guard"), routes)
        routes.clear()
        assertNull(choose(online = false, download = false, cached = true))
        assertEquals(listOf("guard"), routes)
        routes.clear()
        assertNull(choose(online = true, download = true, cached = true))
        assertEquals(listOf("guard", "download"), routes)
        routes.clear()
        assertNull(choose(online = true, download = false, cached = true))
        assertEquals(listOf("guard", "download", "cache"), routes)
        routes.clear()
        assertSame(remote, choose(online = true, download = false, cached = false))
        assertEquals(listOf("guard", "download", "cache", "remote"), routes)
    }

    @Test
    fun `account or transport changes during extraction block publication`() = runBlocking {
        // Bridge this suspend operation to the synchronous Robolectric test runner.
        val owner = PlaybackTransportSession(1, 1, YouTubeSession(null, null, null, "0"))
        val quality = PlaybackAudioSource.Quality(AudioQualityFormat.High, metered = false)
        val remote = CachedStreamUrl("https://example.test/manifest", emptyMap(), "client", playbackTransport = PlaybackTransport.Hls)
        val replacements = listOf(
            owner.copy(account = owner.account.copy(authUser = "1")),
            owner.copy(transportGeneration = 2),
            owner.copy(accountGeneration = 2),
        )

        for (replacement in replacements) {
            var current = owner
            val result = runCatching {
                resolveWithPlaybackTransportSession(quality, captureSession = { current }) {
                    current = replacement
                    remote
                }
            }
            assertTrue(result.exceptionOrNull() is PlaybackTransportSessionChangedException)
        }
    }

    @Test
    fun `stable extraction publishes the stream and validates the same owner at open`() = runBlocking {
        // Bridge this suspend operation to the synchronous Robolectric test runner.
        var current = PlaybackTransportSession(1, 1, YouTubeSession(null, null, null, "0"))
        val quality = PlaybackAudioSource.Quality(AudioQualityFormat.High, metered = false)
        val remote = CachedStreamUrl("https://example.test/manifest", emptyMap(), "client", playbackTransport = PlaybackTransport.Hls)

        val resolution = resolveWithPlaybackTransportSession(quality, captureSession = { current }) { remote }
        assertSame(remote, resolution.result.getOrThrow())
        resolution.validateSession()

        current = current.copy(accountGeneration = 2)
        assertTrue(runCatching { resolution.validateSession() }.exceptionOrNull() is PlaybackTransportSessionChangedException)
    }

    private fun awaitTimeline(timeline: AtomicReference<Timeline>, source: MediaSource) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (timeline.get() == null && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            source.maybeThrowSourceInfoRefreshError()
            Thread.sleep(5)
        }
        assertTrue("HLS did not publish a timeline", timeline.get() != null)
    }
}
