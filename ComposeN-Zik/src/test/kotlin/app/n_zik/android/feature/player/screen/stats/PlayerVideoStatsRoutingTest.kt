package app.n_zik.android.feature.player.screen.stats

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.feature.player.components.artwork.PlayerCoverOverlayPolicy
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkRouting
import app.n_zik.android.feature.player.screen.components.video.InlineMusicVideo
import app.n_zik.android.feature.player.screen.components.video.PlayerMusicVideo
import app.n_zik.android.feature.player.screen.components.video.videoNerdsLongPress
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayRendering
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState
import app.n_zik.android.feature.player.screen.overlay.rememberPlayerOverlayRendering
import app.n_zik.android.feature.player.screen.scene.PlayerArtworkPreferences
import app.n_zik.android.feature.player.screen.scene.PlayerVideoState

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PlayerVideoStatsRoutingTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `Nerds moves from cover to the inline video overlay and yields to fullscreen`() {
        val binder = mockk<PlayerServiceModern.Binder>()
        val routing = mockk<PlayerArtworkRouting> {
            every { showLandscapeArtworkColumn } returns true
            every { coverOverlayPolicy } returns PlayerCoverOverlayPolicy(lyricsOnCover = true, visualizerOnCover = true)
            every { coverArtworkVisible } returns true
        }
        val artwork = mockk<PlayerArtworkPreferences> {
            every { showthumbnailState } returns mutableStateOf(true)
            every { playerTypeState } returns mutableStateOf(PlayerType.Modern)
        }
        val overlays = PlayerOverlayState(
            showLyrics = mutableStateOf(false),
            showVisualizer = mutableStateOf(false),
            showQueue = mutableStateOf(false),
            showSleepTimer = mutableStateOf(false),
        )
        val videoSession = PlayerMusicVideo()
        val showInlineVideo = mutableStateOf(false)
        val showStats = mutableStateOf(false)
        lateinit var rendering: PlayerOverlayRendering

        compose.setContent {
            rendering = rememberPlayerOverlayRendering(
                binder, false, routing, artwork, overlays,
                PlayerVideoState(videoSession, videoSession, true, showInlineVideo.value, {}),
                playerError = null,
                showStats = showStats,
            )
        }

        compose.runOnIdle {
            assertTrue(rendering.hasStatsCoverSlot)
            assertFalse(rendering.hasCenteredStatsSlot)
            assertFalse(rendering.hasInlineVideoStatsSlot)
            showInlineVideo.value = true
        }
        compose.runOnIdle {
            assertFalse(rendering.hasStatsCoverSlot)
            assertFalse(rendering.hasCenteredStatsSlot)
            assertTrue(rendering.hasInlineVideoStatsSlot)
            assertNotNull(rendering.statsMenuControl.value)
            requireNotNull(rendering.statsMenuControl.value).onToggle()
            assertTrue(showStats.value)
            videoSession.fullscreen = true
        }
        compose.runOnIdle {
            assertFalse(rendering.hasStatsCoverSlot)
            assertFalse(rendering.hasCenteredStatsSlot)
            assertFalse(rendering.hasInlineVideoStatsSlot)
            assertNull(rendering.statsMenuControl.value)
            assertFalse(showStats.value)
            videoSession.fullscreen = false
        }
        compose.runOnIdle {
            assertTrue(rendering.hasInlineVideoStatsSlot)
            assertNotNull(rendering.statsMenuControl.value)
        }
    }

    @Test
    fun `a hold on the viewport opens Nerds while tap and swipe do not`() {
        var opened = 0
        compose.setContent {
            Box(
                Modifier.size(160.dp, 90.dp).testTag("video-frame")
                    .videoNerdsLongPress("Show Stats for Nerds") { opened++ },
            )
        }
        val frame = compose.onNodeWithTag("video-frame")
        frame.performTouchInput { click(center) }
        frame.performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(0, opened) }
        frame.performTouchInput { longClick(center) }
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test
    fun `inline Nerds overlay is measured inside the crop and leaves with the video viewport`() {
        val videoSession = PlayerMusicVideo()
        val squareViewport = mutableStateOf(false)
        compose.setContent {
            InlineMusicVideo(
                session = videoSession,
                modifier = Modifier.size(160.dp, 220.dp),
                artworkPadding = if (squareViewport.value) 0.dp else null,
                viewportShape = RoundedCornerShape(8.dp),
                viewportOverlay = { Box(Modifier.matchParentSize().testTag("video-overlay")) },
                artwork = {},
            )
        }
        val overlay = compose.onNodeWithTag("video-overlay")
        overlay.assertWidthIsEqualTo(160.dp).assertHeightIsEqualTo(90.dp)
        compose.runOnIdle { squareViewport.value = true }
        overlay.assertWidthIsEqualTo(160.dp).assertHeightIsEqualTo(160.dp)
        compose.runOnIdle { videoSession.fullscreen = true }
        overlay.assertDoesNotExist()
    }
}
