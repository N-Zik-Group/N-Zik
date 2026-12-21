package app.n_zik.android.feature.player.screen.components.clips

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.playback.services.video.PlayerVideoSource
import app.n_zik.android.playback.services.video.PlayerVideoStream
import app.n_zik.android.feature.player.screen.components.video.PlayerMusicVideo
import app.n_zik.android.feature.player.screen.components.video.awaitVideoAudioDuration

@RunWith(RobolectricTestRunner::class)
class ClipSessionPolicyTest {
    @Test
    fun `fixed quality timeout restores the old stream and direct expiry renews only once`() = runTest {
        val original = mockk<PlayerVideoStream> {
            coEvery { ownsSession() } returns true
            every { source } returns mockk<PlayerVideoSource.Direct>()
        }
        val renewed = mockk<PlayerVideoStream> { coEvery { ownsSession() } returns true }
        coEvery { original.renew(null, 720, any()) } returns renewed
        val clip = ClipSession("audio", original, 720)
        val target = ClipQuality(1080, 1080)
        assertTrue(clip.beginChange(target))
        clip.finishChange(mockk(), target)
        val now = SystemClock.elapsedRealtime()
        assertFalse(clip.firstFrameTimedOut(now, true))
        assertTrue(clip.firstFrameTimedOut(now + 15_000, true))
        clip.recoverVideo(null, { true }, { error("Unexpected stop") }) { assertEquals(original, it) }
        clip.confirmFrame()
        assertFalse(clip.changing)
        assertFalse(clip.firstFrameTimedOut(now + 15_000, true))
        clip.recoverVideo(null, { true }, { error("Unexpected stop") }, true) { assertEquals(renewed, it) }
        clip.confirmFrame()
        var stopped = false
        clip.recoverVideo(null, { true }, { stopped = true }, true) { error("Repeated renewal") }
        assertTrue(stopped)
    }

    @Test
    fun `video selection waits for a preparing timeline but never waits indefinitely`() = runTest {
        var reads = 0
        assertEquals(152_000L, awaitVideoAudioDuration { if (++reads == 3) 152_000L else -1L })
        assertEquals(3, reads)
        reads = 0
        assertEquals(-1L, awaitVideoAudioDuration { reads++; -1L })
        assertEquals(11, reads)
    }

    @Test
    fun `automatic video uses the network policy shown in settings even on metered WiFi`() {
        val context = mockk<Context>()
        val manager = mockk<ConnectivityManager>()
        val network = mockk<Network>()
        every { context.getSystemService(ConnectivityManager::class.java) } returns manager
        every { manager.activeNetwork } returns network
        every { manager.isActiveNetworkMetered } returns true
        mockkObject(NetworkQualityHelper)
        try {
            every { NetworkQualityHelper.isMetered(context) } returns false
            assertFalse(requireNotNull(context.clipMetered()))
            every { NetworkQualityHelper.isMetered(context) } returns true
            assertTrue(requireNotNull(context.clipMetered()))
            every { manager.activeNetwork } returns null
            assertNull(context.clipMetered())
        } finally {
            unmockkObject(NetworkQualityHelper)
        }
    }

    @Test
    fun `auto retries the only lower height after cooldown while playing and never overrides manual selection`() {
        val original = mockk<PlayerVideoStream> {
            every { selectedHeight } returns 720
            every { availableHeights } returns listOf(720, 480)
        }
        for (rollback in listOf(false, true)) {
            val clip = ClipSession("audio", original, 0)
            val lower = ClipQuality(0, 480)
            assertTrue(clip.beginChange(lower))
            if (rollback) {
                clip.finishChange(mockk(), lower)
                assertEquals(original, clip.rollback())
                clip.confirmFrame()
            } else {
                clip.finishChange(null, lower)
            }
            val now = SystemClock.elapsedRealtime()
            clip.adapt(now, true, true, false)
            clip.adapt(now + 4_000, true, true, false)
            assertFalse(clip.beginChange(lower))
            clip.adapt(now + 13_000, false, true, false)
            assertEquals(0, clip.autoRetry)
            clip.adapt(now + 14_000, true, true, false)
            clip.adapt(now + 18_000, true, true, false)
            assertEquals(1, clip.autoRetry)
            assertEquals(lower, clip.targetQuality(0))
            assertTrue(clip.beginChange(lower))
            clip.finishChange(null, lower)
            clip.requestQuality(720)
            clip.adapt(now + 35_000, true, true, false)
            assertEquals(720, clip.targetQuality(0).setting)
            assertEquals(1, clip.autoRetry)
        }
    }

    @Test
    fun `a denied quality request closes the old clip`() = runTest {
        val original = mockk<PlayerVideoStream> {
            coEvery { withQuality(any()) } returns null
            coEvery { ownsSession() } returns false
        }
        val clip = ClipSession("audio", original, 720)
        val session = PlayerMusicVideo()
        session.selectVideo(true)
        session.clip = clip
        clip.requestQuality(1080)
        clip.changeQuality(clip.targetQuality(720), { true }, session::unavailable) {
            error("Denied clip prepared")
        }
        assertFalse(session.selected)
        assertNull(session.clip)
        assertTrue(session.failed)
    }

    @Test
    fun `recovery never rolls back to a newly denied clip`() = runTest {
        val original = mockk<PlayerVideoStream> { coEvery { ownsSession() } returns false }
        val clip = ClipSession("audio", original, 720)
        val session = PlayerMusicVideo()
        session.selectVideo(true)
        session.clip = clip
        clip.requestQuality(1080)
        val target = clip.targetQuality(720)
        assertTrue(clip.beginChange(target))
        clip.finishChange(mockk(), target)
        clip.recoverVideo(null, { true }, session::unavailable) { error("Denied rollback") }
        assertFalse(session.selected)
        assertNull(session.clip)
        assertTrue(session.failed)
    }
}
