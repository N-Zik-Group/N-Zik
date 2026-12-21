package app.n_zik.android.playback.utils

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Timeline
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubRadioFetch
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.nextPage

class RadioPlaybackStartTest {
    private val harness = NZikRadioTest()
    private val queue = mutableListOf<MediaItem>()
    private var window: Any = Any()

    @BeforeEach
    fun setup() = with(harness) {
        harness.setup()
        setupState(autoFillEnabled = true, discoverEnabled = false)
        setupFetchHarness()
        queue += mediaItem("first")
        stubQueue(queue)
        every { mockPlayer.currentMediaItemIndex } returns 0
        every { mockPlayer.currentMediaItem } answers { queue.first() }
        every { mockPlayer.playWhenReady } returns true
        val timeline = mockk<Timeline>(relaxed = true)
        every { mockPlayer.currentTimeline } returns timeline
        every { timeline.windowCount } answers { queue.size }
        every { timeline.getWindow(0, any()) } answers {
            secondArg<Timeline.Window>().apply { uid = window }
        }
        Unit
    }

    @AfterEach
    fun cleanup() = harness.teardown()

    @Test
    fun `metadata refresh during automatic loading preserves the playing window and its recommendations`() = with(harness) {
        val gate = CompletableDeferred<Unit>()
        stubRadioFetch("first", "RDfirst", listOf("next"), gate)
        nZikRadio.onPlaybackStarted()
        queue[0] = queue.first().buildUpon()
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Updated").build())
            .build()
        nZikRadio.onPlaybackStarted()
        gate.complete(Unit)

        assertEquals(listOf("first", "next"), queue.map { it.mediaId })
        assertEquals("Updated", queue.first().mediaMetadata.title)
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "first") }
    }

    @Test
    fun `another seed taking over during a request gets its own queue immediately`() = with(harness) {
        val gate = CompletableDeferred<Unit>()
        stubRadioFetch("first", "RDfirst", listOf("obsolete"), gate)
        stubRadioFetch("second", "RDsecond", listOf("next"))
        nZikRadio.onPlaybackStarted()
        queue[0] = mediaItem("second")
        window = Any()
        nZikRadio.onPlaybackStarted()
        assertEquals(listOf("second", "next"), queue.map { it.mediaId })
        gate.complete(Unit)
        assertEquals(listOf("second", "next"), queue.map { it.mediaId })
        assertFalse(nZikRadio.isLoading)
    }

    @Test
    fun `reselecting the same song cannot claim an old request after auto fill is disabled`() = with(harness) {
        val gate = CompletableDeferred<Unit>()
        stubRadioFetch("first", "RDfirst", listOf("obsolete"), gate)
        nZikRadio.onPlaybackStarted()
        window = Any()
        setupState(autoFillEnabled = false, discoverEnabled = false)
        nZikRadio.onPlaybackStarted()
        gate.complete(Unit)
        assertEquals(listOf("first"), queue.map { it.mediaId })
        coVerify(exactly = 1) { Innertube.nextPage(videoId = "first") }
    }
}
