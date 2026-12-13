package app.n_zik.android.ui.screens.player.components

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.OnBackPressedDispatcher
import androidx.annotation.OptIn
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
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.runner.RunWith
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner

import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassAreaMode
import app.n_zik.android.components.glass.GlassContextArea
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.mode
import app.n_zik.android.components.player.OverlayButtonVisibility
import app.n_zik.android.components.player.rememberOverlayButtons
import app.n_zik.android.components.ui.app.MenuStackContent
import app.n_zik.android.enums.FontType
import app.n_zik.android.enums.TransitionEffect
import app.n_zik.android.playback.services.PlayerVideoSource
import app.n_zik.android.playback.services.PlayerVideoStream
import app.n_zik.android.playback.services.SabrBootstrapExpiredException
import app.n_zik.android.R
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import app.n_zik.innertube.requests.CaptionSelectionUnavailable
import app.n_zik.innertube.requests.ClipCaptions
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

    @Test
    @OptIn(UnstableApi::class)
    fun `failed renewal restores the prior quality at the paused position once`() = runTest {
        val audio = mockk<Player>()
        val video = mockk<ExoPlayer>(relaxed = true)
        val media = mockk<MediaSource>()
        val original = mockk<PlayerVideoStream> {
            coEvery { ownsSession() } returns true
            every { positionForAudio(12_000) } returns 14_000L
        }
        val started = CompletableDeferred<Unit>()
        val resumed = CompletableDeferred<Unit>()
        val failed = mockk<PlayerVideoStream> {
            every { source } returns mockk<PlayerVideoSource.Sabr>()
            coEvery { renew(any(), 1080, any()) } coAnswers {
                started.complete(Unit)
                resumed.await()
                null
            }
        }
        val clip = ClipSession("abcdefghijk", original, 720)
        clip.requestQuality(1080)
        val target = clip.targetQuality(720)
        assertTrue(clip.beginChange(target))
        clip.finishChange(failed, target)
        var stopped = false
        val job = launch {
            clip.recoverVideo(SabrBootstrapExpiredException(), { true }, { stopped = true }) {
                video.prepareClip(media, it, audio)
            }
        }
        started.await()
        clip.confirmFrame()
        assertTrue(clip.awaitingFrame)
        assertNull(clip.overrideHeight)
        assertFalse(clip.beginChange(target))
        every { audio.currentPosition } returns 12_000L
        every { audio.isPlaying } returns false
        resumed.complete(Unit)
        job.join()
        assertFalse(stopped)
        verifyOrder {
            video.playWhenReady = false
            video.setMediaSource(media, 14_000L)
            video.prepare()
        }
        assertEquals(original, clip.stream)
        assertEquals(720, clip.applied)
        clip.confirmFrame()
        assertFalse(clip.changing)
        clip.recoverVideo(SabrBootstrapExpiredException(), { true }, { stopped = true }) { error("Repeated rollback") }
        assertTrue(stopped)
    }

    @Test
    fun `exhausted renewal still rolls back an unconfirmed quality once`() = runTest {
        val original = mockk<PlayerVideoStream> { coEvery { ownsSession() } returns true }
        val initial = mockk<PlayerVideoStream> {
            every { source } returns mockk<PlayerVideoSource.Sabr>()
            coEvery { renew(any(), 720, any()) } returns original
        }
        val clip = ClipSession("abcdefghijk", initial, 720)
        val error = SabrBootstrapExpiredException()
        val prepared = mutableListOf<PlayerVideoStream>()
        clip.recoverVideo(error, { true }, { error("Unexpected stop") }) { prepared.add(it) }
        clip.confirmFrame()
        clip.requestQuality(1080)
        val target = clip.targetQuality(720)
        assertTrue(clip.beginChange(target))
        clip.finishChange(mockk(), target)
        clip.recoverVideo(error, { true }, { error("Unexpected stop") }) { prepared.add(it) }
        assertEquals(listOf(original, original), prepared)
        assertEquals(720, clip.applied)
    }

    @Test
    fun `closing switching or losing ownership while suspended never publishes a replacement`() = runTest {
        for (change in listOf("close", "switch", "profile")) {
            val started = CompletableDeferred<Unit>()
            val resumed = CompletableDeferred<Unit>()
            var owned = true
            val replacement = mockk<PlayerVideoStream> { coEvery { ownsSession() } answers { owned } }
            val initial = mockk<PlayerVideoStream> {
                every { source } returns mockk<PlayerVideoSource.Sabr>()
                coEvery { renew(any(), 720, any()) } coAnswers {
                    started.complete(Unit)
                    resumed.await()
                    replacement
                }
            }
            val clip = ClipSession("abcdefghijk", initial, 720)
            val session = PlayerMusicVideo()
            session.selectVideo(true)
            session.clip = clip
            val job = launch {
                clip.recoverVideo(SabrBootstrapExpiredException(), { session.clip === clip }, session::unavailable) {
                    error("Stale video after $change")
                }
            }
            started.await()
            when (change) {
                "close" -> session.selectVideo(false)
                "switch" -> session.clip = ClipSession("abcdefghijl", mockk(), 720)
                "profile" -> owned = false
            }
            resumed.complete(Unit)
            job.join()
            assertEquals(initial, clip.stream)
            assertEquals(change == "profile", session.failed)
        }
    }

    @Test
    fun `only the first frame commits quality and a failed replacement keeps the old override`() {
        val original = mockk<PlayerVideoStream>()
        val replacement = mockk<PlayerVideoStream>()
        val clip = ClipSession("abcdefghijk", original, 720)
        clip.requestQuality(1080)
        val manual = clip.targetQuality(720)
        assertTrue(clip.beginChange(manual))
        clip.finishChange(replacement, manual)
        clip.requestQuality(360)
        assertNull(clip.requested)
        assertTrue(clip.changing)
        assertEquals(original, clip.rollback())
        assertNull(clip.overrideHeight)
        assertEquals(720, clip.applied)
        clip.confirmFrame()
        assertFalse(clip.changing)
        clip.requestQuality(0)
        val auto = clip.targetQuality(720)
        assertTrue(clip.beginChange(auto))
        clip.finishChange(replacement, auto)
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
        old.trackId = ".en"
        old.translation = "fr"
        old.overrideHeight = 144
        session.clip = old
        session.suspendClip()
        val initialQuality = session.initialQualityFor("audio", 0)
        assertEquals(144, initialQuality(stream.videoId))
        assertEquals(0, initialQuality("lmnopqrstuv"))
        assertEquals(720, session.initialQualityFor("next", 720)(stream.videoId))
        val resumed = ClipSession("audio", stream, initialQuality(stream.videoId))
        session.resumeClip(resumed)
        assertEquals(true, resumed.subtitles)
        assertEquals(".en", resumed.trackId)
        assertEquals("fr", resumed.translation)
        assertEquals(144, resumed.overrideHeight)
        assertNull(resumed.requested)
        assertFalse(resumed.beginChange(resumed.targetQuality(0)))
        session.suspendClip()
        val next = ClipSession("next", stream, 720)
        session.resumeClip(next)
        assertNull(next.subtitles)
        assertNull(next.trackId)
        assertNull(next.translation)
        assertNull(next.requested)
        session.suspendClip()
        session.clearClip()
        session.resumeClip(ClipSession("next", stream, 720))
        assertNull(session.clip?.overrideHeight)
    }

    @Test
    fun `a new counterpart for the same audio cannot inherit caption choices`() {
        val session = PlayerMusicVideo()
        val old = mockk<PlayerVideoStream> { every { videoId } returns "abcdefghijk" }
        val other = mockk<PlayerVideoStream> { every { videoId } returns "lmnopqrstuv" }
        session.clip = ClipSession("audio", old, 720).apply {
            trackId = ".en"
            translation = "fr"
        }
        session.suspendClip()
        val resumed = ClipSession("audio", other, 720)
        session.resumeClip(resumed)
        assertNull(resumed.trackId)
        assertNull(resumed.translation)
    }

    @Test
    fun `restored captions fall back one level at a time without overriding manual selections`() {
        val clip = ClipSession("audio", mockk(), 720)
        clip.trackId = ".en"
        clip.translation = "fr"
        assertFalse(clip.fallbackRestoredCaption(IllegalStateException("Transport failed")))
        assertEquals("fr", clip.translation)
        assertEquals(".en", clip.trackId)
        val missing = CaptionSelectionUnavailable()
        assertTrue(clip.fallbackRestoredCaption(missing))
        assertNull(clip.translation)
        assertEquals(".en", clip.trackId)
        assertTrue(clip.fallbackRestoredCaption(missing))
        assertNull(clip.trackId)
        assertFalse(clip.fallbackRestoredCaption(missing))
        clip.captions = ClipCaptions(emptyList())
        clip.trackId = ".de"
        assertFalse(clip.fallbackRestoredCaption(missing))
        assertEquals(".de", clip.trackId)
    }

    @Test
    fun `auto follows metering and retries a failed limit only after a network change`() {
        val original = mockk<PlayerVideoStream>()
        val clip = ClipSession("audio", original, 0)
        assertFalse(clip.beginChange(clip.targetQuality(0)))
        clip.metered = true
        val capped = clip.targetQuality(0)
        assertEquals(ClipQuality(0, 144), capped)
        assertTrue(clip.beginChange(capped))
        clip.finishChange(mockk<PlayerVideoStream>(), capped)
        assertEquals(original, clip.rollback())
        assertFalse(clip.beginChange(capped))
        clip.confirmFrame()
        assertTrue(clip.qualityError)
        assertFalse(clip.beginChange(capped))
        clip.metered = false
        assertFalse(clip.beginChange(clip.targetQuality(0)))
        clip.metered = true
        assertTrue(clip.beginChange(clip.targetQuality(0)))
        clip.finishChange(null, capped)
        assertEquals(original, clip.stream)
        assertFalse(clip.beginChange(capped))
        assertFalse(clip.changing)
    }

    @Test
    fun `a manual choice survives network changes and temporary auto keeps following the network`() {
        val stream = mockk<PlayerVideoStream>()
        val clip = ClipSession("audio", stream, 720)
        clip.metered = true
        assertFalse(clip.beginChange(clip.targetQuality(720)))
        clip.requestQuality(0)
        val capped = clip.targetQuality(720)
        assertTrue(clip.beginChange(capped))
        clip.finishChange(mockk<PlayerVideoStream>(), capped)
        clip.metered = false
        clip.confirmFrame()
        val uncapped = clip.targetQuality(720)
        assertEquals(ClipQuality(0, 0), uncapped)
        assertTrue(clip.beginChange(uncapped))
        clip.finishChange(stream, uncapped)
        clip.confirmFrame()
        assertEquals(0, clip.overrideHeight)
        assertFalse(clip.beginChange(clip.targetQuality(720)))
    }

    @Test
    @OptIn(UnstableApi::class)
    fun `preparing a clip uses the mapped position and respects paused audio`() {
        val audio = mockk<Player> {
            every { currentPosition } returns 12_345L
            every { isPlaying } returns false
        }
        val video = mockk<ExoPlayer>(relaxed = true)
        val stream = mockk<PlayerVideoStream> { every { positionForAudio(12_345L) } returns 23_456L }
        val source = mockk<MediaSource>()
        video.prepareClip(source, stream, audio)
        verifyOrder {
            video.playWhenReady = false
            video.setMediaSource(source, 23_456L)
            video.prepare()
        }
    }

    @Test
    @OptIn(UnstableApi::class)
    fun `preparing a clip in a gap holds the frame even with audio playing`() {
        val audio = mockk<Player> {
            every { currentPosition } returns 5_000L
            every { isPlaying } returns true
        }
        val video = mockk<ExoPlayer>(relaxed = true)
        val stream = mockk<PlayerVideoStream> {
            every { positionForAudio(5_000L) } returns 12_000L
            every { holdsFrameAt(5_000L) } returns true
        }
        val source = mockk<MediaSource>()
        video.prepareClip(source, stream, audio)
        every { stream.holdsFrameAt(5_000L) } returns false
        video.prepareClip(source, stream, audio)
        verifyOrder {
            video.playWhenReady = false
            video.setMediaSource(source, 12_000L)
            video.prepare()
            video.playWhenReady = true
            video.setMediaSource(source, 12_000L)
            video.prepare()
        }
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
