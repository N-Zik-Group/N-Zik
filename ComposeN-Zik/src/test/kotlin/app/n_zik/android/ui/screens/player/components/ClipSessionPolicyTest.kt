package app.n_zik.android.ui.screens.player.components

import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

import app.n_zik.android.playback.services.PlayerVideoStream

@RunWith(RobolectricTestRunner::class)
class ClipSessionPolicyTest {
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
