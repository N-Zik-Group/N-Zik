@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.animation.ExperimentalAnimationApi::class,
    androidx.compose.ui.text.ExperimentalTextApi::class)

package app.n_zik.android.feature.player.components.layout

import kotlin.math.abs
import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.overlay.glassPlayerSceneSource
import app.n_zik.android.design.glass.policy.GLASS_OPTICS_FADE_MILLIS
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassOpticsTransitionProgress
import app.n_zik.android.design.glass.policy.LocalGlassUnderlayCovered
import app.n_zik.android.design.glass.policy.glassOpticsProgress
import app.n_zik.android.feature.player.components.sheet.CustomBottomSheet
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.feature.player.components.sheet.collapsedAnchor
import app.n_zik.android.feature.player.components.sheet.rememberPlayerSheetState
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerSheetGlassIntegrationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `collapsed player records its content before the fade becomes visible`() {
        var contentDraws = 0
        compose.setContent {
            val shape = RoundedCornerShape(16.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(DefaultDarkColorPalette,
                Typography.fallback, shape, shape, shape)) {
                val sheet = rememberPlayerSheetState(0.dp, 200.dp, 60.dp, collapsedAnchor)
                Box(Modifier.size(200.dp).background(Color.Red).testTag("collapsed_scene")) {
                    CustomBottomSheet(sheet, collapsedContent = {}) {
                        Box(Modifier.size(200.dp).drawBehind {
                            contentDraws++
                            drawRect(Color.Blue)
                        })
                    }
                }
            }
        }
        val pixels = compose.onNodeWithTag("collapsed_scene").captureToImage().toPixelMap()
        assertTrue("The player display list must be prepared at the collapsed anchor", contentDraws > 0)
        assertTrue("Collapsed player content must remain transparent", pixels[pixels.width / 2, pixels.height * 85 / 100].red > .9f)
    }

    @Test fun `real sheet keeps source and pixels continuous across endpoint and interrupted handoffs`() {
        compose.mainClock.autoAdvance = false
        lateinit var sheet: PlayerSheetState
        var transitionValue = 0f
        var sourceSamples = 0
        val host = GlassMenuHostState()
        val scene = mutableStateOf(Color.Blue)
        val covered = mutableStateOf(false)
        compose.setContent {
            val shape = RoundedCornerShape(16.dp)
            val applicationBackdrop = rememberCanvasBackdrop { drawRect(Color.Red) }
            SideEffect { host.backdrop = applicationBackdrop }
            CompositionLocalProvider(LocalGlassMenuHost provides host,
                LocalAppearance provides Appearance(DefaultDarkColorPalette,
                Typography.fallback, shape, shape, shape)) {
                sheet = rememberPlayerSheetState(0.dp, 200.dp, 60.dp)
                Box(Modifier.size(200.dp).background(Color.Red).testTag("scene")) {
                    CustomBottomSheet(sheet, collapsedContent = {}) {
                        val transition = requireNotNull(LocalPlayerSheetGlassTransition.current)
                        transitionValue = transition.value
                        val recording: ContentDrawScope.() -> Unit = remember {
                            { sourceSamples++; drawContent() }
                        }
                        val livePlayer = rememberLayerBackdrop(onDraw = recording)
                        val completedPlayer = rememberLayerBackdrop()
                        val capture = playerGlassSourceCaptureActive(GlassSettings(), transition, true)
                        val source = rememberPlayerControlsGlassSource(livePlayer)
                        Box(Modifier.size(200.dp)
                            .glassPlayerSceneSource(completedPlayer, capture, sheet.isExpanded)
                            .background(Color.Black)) {
                            Box(Modifier.size(200.dp)
                                .then(if (capture) Modifier.layerBackdrop(livePlayer) else Modifier)
                                .background(scene.value))
                            // Native content remains live throughout the optical handoff.
                            Box(Modifier.offset(130.dp, 30.dp).size(20.dp).background(scene.value).testTag("native"))
                            Box(Modifier.offset(20.dp, 30.dp).size(80.dp).background(Color.Black))
                            CompositionLocalProvider(LocalGlassOpticsTransitionProgress provides transition,
                                LocalGlassUnderlayCovered provides covered.value) {
                                glassOpticsProgress() // Same shared optical clock consumed by production material.
                                Box(Modifier.offset(20.dp, 30.dp).size(80.dp).testTag("pane")
                                    .glassMaterial(GlassSettings(film = 0f, blur = 0f, rim = 0f,
                                        vibrancy = 0f), shape, ownBackdrop = source,
                                        drawFilm = false, drawShadow = false))
                            }
                        }
                    }
                }
            }
        }
        fun advance(ms: Long) { compose.mainClock.advanceTimeBy(ms); compose.waitForIdle() }
        fun position(p: Float) {
            compose.runOnIdle { sheet.snapTo(60.dp + 140.dp * p) }
            advance(16)
        }
        fun pixel(tag: String): Color = compose.onNodeWithTag(tag).captureToImage().toPixelMap().let {
            it[it.width / 2, it.height / 2]
        }
        position(.99f)
        val before = pixel("pane")
        position(1f)
        val bounds = compose.onNodeWithTag("pane").fetchSemanticsNode().boundsInRoot
        val endpoint = pixel("pane")
        assertTrue("Endpoint must not swap in the full blue reflection", abs(endpoint.blue - before.blue) < .2f)
        advance(16)
        val first = transitionValue
        repeat(3) {
            advance(16)
            assertTrue("Opening optics must never reflect the red application behind the player",
                pixel("pane").red < .05f)
        }
        assertTrue(transitionValue > first && transitionValue < 1f)
        compose.runOnIdle { scene.value = Color.Green }
        advance(16)
        assertTrue("Native player pixels remain live during restoration", pixel("native").green > .9f)
        advance(GLASS_OPTICS_FADE_MILLIS + 32L)
        assertEquals(1f, transitionValue, .001f)
        compose.runOnIdle { assertNotNull(host.foregroundBackdrop) }
        assertTrue("Restored optics sample the new live scene", pixel("pane").green > .9f)
        assertEquals(bounds, compose.onNodeWithTag("pane").fetchSemanticsNode().boundsInRoot)

        position(.99f)
        compose.runOnIdle {
            assertTrue("Control capture survives leaving the endpoint", transitionValue > 0f)
            assertNull("A translated sheet cannot replace the full scene", host.foregroundBackdrop)
        }
        repeat(3) {
            advance(16)
            assertTrue("Closing optics must never reflect the red application behind the player",
                pixel("pane").red < .05f)
        }
        val reversing = transitionValue
        assertTrue(reversing in 0f..1f && reversing < 1f)
        position(1f)
        advance(16)
        assertTrue("Rapid reversal resumes from the in-flight value", transitionValue > 0f)
        advance(GLASS_OPTICS_FADE_MILLIS + 32L)
        assertEquals(1f, transitionValue, .001f)
        compose.runOnIdle { assertNotNull("Reversal restores full coverage ownership", host.foregroundBackdrop) }
        position(.99f)
        advance(GLASS_OPTICS_FADE_MILLIS + 32L)
        assertEquals(0f, transitionValue, .001f)
        pixel("pane")
        compose.runOnIdle { sourceSamples = 0; scene.value = Color.Yellow }
        // With no running animation, first deliver the snapshot notification, then
        // let its recomposition/draw run on the following frame. A single batched
        // clock jump does not guarantee both phases once the sheet has settled.
        repeat(2) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        pixel("pane")
        assertEquals("Player reflection capture stops after the closing fade", 0, sourceSamples)
        val native = pixel("native")
        assertTrue("Native player remains live with sampling off: $native", native.red > .9f)
    }
}
