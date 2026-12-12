package app.n_zik.android.ui.screens.player.components

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.R
import app.n_zik.android.enums.FontType
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performClick
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.components.player.rememberOverlayButtons
import app.n_zik.android.components.ui.app.MenuStackContent
import app.n_zik.android.enums.TransitionEffect
import app.n_zik.android.playback.services.PlayerVideoStream
import app.n_zik.innertube.requests.ClipCue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ClipPanelTest {
    @get:Rule val compose = createComposeRule()

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape, uiRoundnessShape = CircleShape, artistThumbnailShape = CircleShape,
    )

    @Test
    fun onlyLongCommentsExpandIndependently() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val more = app.getString(R.string.common_action_show_more)
        val less = app.getString(R.string.common_action_show_less)
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column {
                    ClipCommentBody("Short")
                    ClipCommentBody("One\nTwo\nThree\nFour")
                    ClipCommentBody("A\nB\nC\nD")
                }
            }
        }
        compose.onAllNodesWithText(more).assertCountEquals(2)
        compose.onAllNodesWithText(more)[0].performClick()
        compose.onAllNodesWithText(more).assertCountEquals(1)
        compose.onNodeWithText(less).performClick()
        compose.onAllNodesWithText(more).assertCountEquals(2)
    }

    @Test
    fun `auto hide is optional and its timer restarts after reveal`() {
        compose.mainClock.autoAdvance = false
        lateinit var timed: app.n_zik.android.components.player.OverlayButtonVisibility
        lateinit var pinned: app.n_zik.android.components.player.OverlayButtonVisibility
        compose.setContent {
            timed = rememberOverlayButtons(autoHide = true, keepVisible = false)
            pinned = rememberOverlayButtons(autoHide = false, keepVisible = false)
        }
        compose.mainClock.advanceTimeBy(3_200)
        compose.runOnIdle {
            assertFalse(timed.visible)
            assertTrue(pinned.visible)
            timed.reveal()
        }
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertTrue(timed.visible) }
        compose.mainClock.advanceTimeBy(2_200)
        compose.runOnIdle { assertFalse(timed.visible) }
    }

    @Test
    fun `back returns to clip options then dismisses them before leaving fullscreen`() {
        val clip = ClipSession("abcdefghijk", mockk<PlayerVideoStream>(), 720)
        clip.menu.display {}
        clip.menu.display {}
        lateinit var dispatcher: OnBackPressedDispatcher
        var fullscreen = true
        compose.setContent {
            dispatcher = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            BackHandler { fullscreen = false }
            BackHandler(enabled = clip.menu.isDisplayed) { clip.menu.hide() }
            MenuStackContent(clip.menu, TransitionEffect.Fade)
        }
        compose.runOnIdle {
            dispatcher.onBackPressed()
            assertTrue(clip.menu.isDisplayed)
            assertFalse(clip.menu.hasPrevious)
            assertTrue(fullscreen)
        }
        compose.runOnIdle {
            dispatcher.onBackPressed()
            assertFalse(clip.menu.isDisplayed)
            assertTrue(fullscreen)
        }
        compose.runOnIdle {
            dispatcher.onBackPressed()
            assertFalse(fullscreen)
        }
    }

    @Test
    fun `switching to audio discards the old panel and temporary override`() {
        val session = PlayerMusicVideo()
        session.selectVideo(true)
        val old = ClipSession("abcdefghijk", mockk(), 720)
        session.clip = old
        old.menu.display {}
        old.overrideHeight = 1080
        session.selectVideo(false)
        old.cues = listOf(ClipCue(0, 1000, "late response"))
        session.selectVideo(true)
        assertNull(session.clip)
    }

    @Test
    fun `only the first frame commits quality and a failed replacement keeps the old override`() {
        val original = mockk<PlayerVideoStream>()
        val replacement = mockk<PlayerVideoStream>()
        val clip = ClipSession("abcdefghijk", original, 720)
        clip.prepareReplacement(replacement, 1080, 1080)
        clip.requestQuality(360)
        assertNull(clip.requested)
        assertTrue(clip.changing)
        assertEquals(original, clip.rollback())
        assertNull(clip.overrideHeight)
        assertEquals(720, clip.applied)
        clip.confirmFrame()
        assertFalse(clip.changing)
        clip.prepareReplacement(replacement, 0, 0)
        clip.confirmFrame()
        assertEquals(0, clip.overrideHeight)
        assertFalse(clip.changing)
    }

    @Test
    fun `resume restores only choices for the same clip and track`() {
        val session = PlayerMusicVideo()
        val stream = mockk<PlayerVideoStream> { every { videoId } returns "abcdefghijk" }
        val old = ClipSession("audio", stream, 720)
        old.subtitles = true
        old.overrideHeight = 1080
        session.clip = old
        session.suspendClip()
        val resumed = ClipSession("audio", stream, 720)
        session.resumeClip(resumed)
        assertEquals(true, resumed.subtitles)
        assertEquals(1080, resumed.requested)
        session.suspendClip()
        val next = ClipSession("next", stream, 720)
        session.resumeClip(next)
        assertNull(next.subtitles)
        assertNull(next.requested)
        session.suspendClip()
        session.clearClip()
        session.resumeClip(ClipSession("next", stream, 720))
        assertNull(session.clip?.overrideHeight)
    }

    @Test
    fun `subtitle clock clears in gaps and follows backward seeks`() {
        val cues = listOf(ClipCue(100, 100, "one"), ClipCue(300, 200, "two"))
        assertEquals(-1, cues.atPosition(99))
        assertEquals(1, cues.atPosition(300))
        assertEquals(-1, cues.atPosition(500))
        assertEquals(-1, cues.atPosition(200))
        assertEquals(0, cues.atPosition(100))
    }
}
