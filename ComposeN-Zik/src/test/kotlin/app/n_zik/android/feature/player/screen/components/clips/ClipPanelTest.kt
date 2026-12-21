package app.n_zik.android.feature.player.screen.components.clips

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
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
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassContextArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.mode
import app.n_zik.android.feature.player.components.actions.OverlayButtonVisibility
import app.n_zik.android.feature.player.components.actions.rememberOverlayButtons
import app.n_zik.android.app.shell.MenuStackContent
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.playback.services.video.PlayerVideoStream
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.innertube.requests.clips.ClipCue
import app.n_zik.android.feature.player.screen.components.video.FullscreenControlsTimer
import app.n_zik.android.feature.player.screen.components.video.PlayerMusicVideo
import app.n_zik.android.feature.player.screen.components.video.audioVideoTabs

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
    fun `audio video switch follows player actions while only the scrolling toolbar suppresses motion`() {
        val actions = GlassContextArea(GlassScope.PlayerActions, GlassArea.ActionButtons)
        for (mode in GlassAreaMode.entries) {
            val glass = GlassSettings(
                scope = GlassScope.PlayerActions,
                contextModes = mapOf(actions to mode),
                areaModes = mapOf(GlassArea.Nav to GlassAreaMode.Disabled),
            )
            val top = glass.audioVideoTabs(bottomToolbar = false, scrollingToolbar = true)
            assertEquals(mode, top.mode(GlassArea.Nav))
            assertEquals(if (mode.hasContour) glass.rim else 0f, top.rim, 0f)
            assertTrue(top.jellyEnabled)
            val toolbar = glass.audioVideoTabs(bottomToolbar = true, scrollingToolbar = true)
            assertEquals(mode, toolbar.mode(GlassArea.Nav))
            assertFalse(toolbar.jellyEnabled)
        }
    }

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
        lateinit var timed: OverlayButtonVisibility
        lateinit var pinned: OverlayButtonVisibility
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
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertTrue(timed.visible) }
        compose.mainClock.advanceTimeBy(2_200)
        compose.runOnIdle { assertFalse(timed.visible) }
    }

    @Test
    fun `fullscreen cancels pending hide on preference change and restarts after resume`() {
        compose.mainClock.autoAdvance = false
        val autoHide = mutableStateOf(true)
        val active = mutableStateOf(true)
        var hidden = false
        compose.setContent {
            FullscreenControlsTimer(autoHide.value, active.value) { hidden = true }
        }
        fun advance(millis: Long) {
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeBy(millis)
        }
        advance(3_000)
        autoHide.value = false
        advance(6_000)
        compose.runOnIdle { assertFalse(hidden) }
        autoHide.value = true
        advance(4_500)
        compose.runOnIdle { assertFalse(hidden) }
        advance(700)
        compose.runOnIdle { assertTrue(hidden) }
        hidden = false
        active.value = false
        advance(6_000)
        compose.runOnIdle { assertFalse(hidden) }
        active.value = true
        advance(5_200)
        compose.runOnIdle { assertTrue(hidden) }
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

}
