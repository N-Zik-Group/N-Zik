package app.n_zik.android.feature.player.components.artwork

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassBlock
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassRegion
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.backdrop.drawing.drawPlainBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerArtworkShadowOverflowTest {
    private val playerArtworkOverflowScenarios by lazy {
        PlayerArtworkOverflowScenarios(
            spacedCarouselColors,
            compose,
        )
    }

    private val spacedCarouselColors = listOf(Color.Yellow, Color.Red, Color.Blue, Color.Green, Color.Cyan)
    @get:Rule val compose = createComposeRule()

    @Test fun `information Glass samples rear artwork replay with live color alpha and fade but excludes foreground`() {
        var image by mutableStateOf(Color.Red)
        var opacity by mutableStateOf(1f)
        var fade by mutableStateOf(false)
        var showProbe by mutableStateOf(false)
        compose.setContent {
            val shape = RoundedCornerShape(16.dp)
            val overflow = rememberPlayerArtworkShadowOverflow()
            val background = rememberCanvasBackdrop { drawRect(Color.Blue) }
            val source = rememberPlayerArtworkControlsBackdrop(background, overflow, enabled = true)
            val settings = GlassSettings(enabled = true, blur = 0f, film = 0f, rim = 0f,
                depth = 0f, amount = 0f, vibrancy = 0f)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape),
                LocalGlassPreviewSettings provides settings,
                LocalGlassContainerBackdrop provides source,
                LocalGlassBackdrop provides source,
            ) {
                Box(Modifier.size(240.dp, 280.dp).background(Color.Blue).testTag("glass.rear.scene")) {
                    Box(Modifier.size(240.dp).playerArtworkShadowOverflow(overflow)) {
                        Box(Modifier.align(Alignment.Center).size(100.dp)
                            .playerArtworkOverflowViewport(overflow).clipToBounds()
                            .playerArtworkOverflowFade(overflow, fade, .25f)) {
                            Box(Modifier.align(Alignment.Center).requiredSize(200.dp)
                                .graphicsLayer { alpha = opacity }
                                .registerPlayerArtworkShadow(overflow, RoundedCornerShape(0.dp),
                                    alpha = { opacity }, zIndex = { 0f }, shadow = false)
                                .drawBehind { drawRect(image) })
                        }
                        PlayerInformationGlassBlock(
                            modifier = Modifier.align(Alignment.BottomCenter).offset(y = (-40).dp),
                            settings = settings, landscape = false,
                        ) {
                            PlayerInformationGlassRegion("info") {
                                Box(Modifier.size(120.dp, 20.dp), contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(4.dp).background(Color.Magenta))
                                }
                            }
                        }
                    }
                    if (showProbe) Box(Modifier.size(240.dp).testTag("glass.rear.source")
                        .drawPlainBackdrop(source, { RectangleShape }, effects = {}))
                }
            }
        }
        fun assertColor(message: String, expected: Color, actual: Color) {
            assertEquals("$message red", expected.red, actual.red, .03f)
            assertEquals("$message green", expected.green, actual.green, .03f)
            assertEquals("$message blue", expected.blue, actual.blue, .03f)
        }
        for ((color, alpha, faded) in listOf(Triple(Color.Red, 1f, false),
            Triple(Color.Green, .5f, false), Triple(Color.Green, .5f, true))) {
            compose.runOnIdle { image = color; opacity = alpha; fade = faded; showProbe = false }
            val scene = compose.onNodeWithTag("glass.rear.scene").captureToImage().toPixelMap()
            val behind = scene[35, 185]
            assertTrue("The real rear card must paint below the pager", behind.red > .05f || behind.green > .05f)
            assertColor("Information material must sample the same rear pixels", behind, scene[120, 185])
            assertColor("Foreground information stays above its material", Color.Magenta, scene[120, 190])
            assertColor("Replay remains outside navigation", Color.Blue, scene[120, 260])
            compose.runOnIdle { showProbe = true }
            val source = compose.onNodeWithTag("glass.rear.source").captureToImage().toPixelMap()
            assertColor("The source excludes foreground information", scene[35, 190], source[120, 190])
            assertColor("The source excludes the selected image inside the pager", Color.Blue, source[120, 120])
        }
    }

    @Test fun `rear image pixels overflow both pager edges behind foreground and above navigation`() =
        playerArtworkOverflowScenarios.exerciseOverflow(offscreen = false)

    @Test fun `offscreen pager fading cannot crop rear image overflow`() =
        playerArtworkOverflowScenarios.exerciseOverflow(offscreen = true)

    @Test fun `a scrolling carousel replays colored images with their current scale and alpha`() =
        playerArtworkOverflowScenarios.exerciseOverflow(offscreen = true, initialOffset = .25f)

    @Test fun `cached foreground preserves initial live replacement and alpha of overflow images`() {
        var image by mutableStateOf(Color.Red)
        var opacity by mutableStateOf(1f)
        compose.setContent {
            val overflow = rememberPlayerArtworkShadowOverflow()
            Box(Modifier.size(200.dp).background(Color.White).testTag("cached.scene")) {
                Box(Modifier.fillMaxSize().playerArtworkShadowOverflow(overflow)) {
                    Box(Modifier.align(Alignment.Center).size(100.dp)
                        .playerArtworkOverflowViewport(overflow).clipToBounds()) {
                        Box(Modifier.align(Alignment.Center).requiredSize(160.dp)
                            .graphicsLayer { alpha = opacity }
                            .registerPlayerArtworkShadow(
                                overflow = overflow,
                                shape = RoundedCornerShape(0.dp),
                                alpha = { opacity },
                                zIndex = { 0f },
                                shadow = false,
                            ).drawBehind { drawRect(image) })
                    }
                }
            }
        }
        compose.waitForIdle()
        fun pixels() = compose.onNodeWithTag("cached.scene").captureToImage().toPixelMap()
        assertEquals("Initial overflow must already contain the loaded image", Color.Red, pixels()[100, 30])
        compose.runOnIdle { opacity = .5f }
        compose.waitForIdle()
        val faded = pixels()[100, 30]
        assertEquals(1f, faded.red, .02f)
        assertEquals(.5f, faded.green, .02f)
        compose.runOnIdle { image = Color.Green }
        compose.waitForIdle()
        val updated = pixels()
        assertEquals("A loaded replacement must update overflow without a pager movement", 1f, updated[100, 30].green, .02f)
        assertEquals(.5f, updated[100, 30].red, .02f)
        val visible = updated[100, 100]
        val overflowPixel = updated[100, 30]
        // Separate alpha compositing paths may round an 8-bit channel differently.
        val channelTolerance = 1f / 255f + 1e-6f
        assertEquals("The visible card and overflow use the same current red", visible.red, overflowPixel.red, channelTolerance)
        assertEquals("The visible card and overflow use the same current green", visible.green, overflowPixel.green, channelTolerance)
        assertEquals("The visible card and overflow use the same current blue", visible.blue, overflowPixel.blue, channelTolerance)
        assertEquals("The visible card and overflow use the same current alpha", visible.alpha, overflowPixel.alpha, channelTolerance)
    }

    @Test fun `fade stays continuous through both pager boundaries after movement and responds to zero and disabled`() =
        playerArtworkOverflowScenarios.`fade stays continuous through both pager boundaries after movement and responds to zero and disabled`()

    @Test fun `spaced carousel extends crossing covers only inside the shadow band during scroll`() =
        playerArtworkOverflowScenarios.`spaced carousel extends crossing covers only inside the shadow band during scroll`()

    @Test fun `centered spaced neighbors taper artwork and shadow together at both protected edges`() =
        playerArtworkOverflowScenarios.`centered spaced neighbors taper artwork and shadow together at both protected edges`()

    @Test fun `hosted lyrics stay inside the moving pager until their exit finishes`() =
        playerArtworkOverflowScenarios.exerciseHostedOverlay(PlayerCoverOverlayVisibility(lyrics = true, visualizer = false))

    @Test fun `hosted visualizer stays inside the moving pager until its exit finishes`() =
        playerArtworkOverflowScenarios.exerciseHostedOverlay(PlayerCoverOverlayVisibility(lyrics = false, visualizer = true))

    @Test fun `hosted lyrics stay inside the moving stack until their exit finishes`() =
        playerArtworkOverflowScenarios.exerciseHostedOverlay(PlayerCoverOverlayVisibility(lyrics = true, visualizer = false), overlapping = true)

    @Test fun `hosted visualizer stays inside the moving stack until its exit finishes`() =
        playerArtworkOverflowScenarios.exerciseHostedOverlay(PlayerCoverOverlayVisibility(lyrics = false, visualizer = true), overlapping = true)

    @Test fun `noncarousel resize retains visible shadows without empty card outlines behind controls`() =
        playerArtworkOverflowScenarios.`noncarousel resize retains visible shadows without empty card outlines behind controls`()

    @Test fun `invalid empty and fully scrolled page geometry cannot paint overflow`() =
        playerArtworkOverflowScenarios.`invalid empty and fully scrolled page geometry cannot paint overflow`()

}
