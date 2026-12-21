package app.n_zik.android.playback.services.streaming

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.innertube.Innertube

class StreamResolverSessionChangeTest {
    @Test
    fun `session change cancellation is detected`() {
        val exception = CancellationException("InnerTube session changed")

        assertTrue(isInnerTubeSessionChangeCancellation(exception))
    }

    @Test
    fun `session change detection is case insensitive`() {
        val exception = CancellationException("innertube Session CHANGED")

        assertTrue(isInnerTubeSessionChangeCancellation(exception))
    }

    @Test
    fun `other cancellations are not treated as session changes`() {
        assertFalse(isInnerTubeSessionChangeCancellation(CancellationException("Other cancellation")))
        assertFalse(isInnerTubeSessionChangeCancellation(CancellationException("")))
        assertFalse(isInnerTubeSessionChangeCancellation(CancellationException(null)))
    }

    @Test
    fun `new account invalidates a progressive URL before explicit cache clearing`() {
        val accountGeneration = MutableStateFlow(1L)
        val videoId = "abcdefghijk"
        val pinnedQuality = PlaybackAudioSource.Quality(AudioQualityFormat.High, metered = false)
        val quality = audioQualityToInnerTubeX(pinnedQuality.preference, pinnedQuality.metered)
        val stream = CachedStreamUrl("https://example.test/stream", emptyMap(), "client")
        val transport = mockk<Innertube.ExtractionTransport> {
            every { generation } returns 1L
        }
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        mockkObject(Innertube)
        try {
            every { appContext() } returns mockk<Context>(relaxed = true)
            every { Innertube.browseSessionGeneration } returns accountGeneration
            every { Innertube.extractionTransport() } returns transport
            assertFalse(isCurrentProgressivePlaybackStream(videoId, pinnedQuality, stream))
            val generation = streamUrlCache.generation(videoId)
            assertTrue(streamUrlCache.put(videoId, stream, quality, 60, generation))
            assertTrue(isCurrentProgressivePlaybackStream(videoId, pinnedQuality, stream))

            accountGeneration.value++

            assertFalse(isCurrentProgressivePlaybackStream(videoId, pinnedQuality, stream))
            assertNull(streamUrlCache[videoId, quality])
            assertFalse(streamUrlCache.put(videoId, stream, quality, 60, generation))
        } finally {
            streamUrlCache.invalidate(videoId)
            unmockkObject(Innertube)
            unmockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        }
    }
}
