package app.n_zik.android.ui.screens.player.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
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

import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.playback.services.PlayerVideoStream

@RunWith(RobolectricTestRunner::class)
class ClipSessionPolicyTest {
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
