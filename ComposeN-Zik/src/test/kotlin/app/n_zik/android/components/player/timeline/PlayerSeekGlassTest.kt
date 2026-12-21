package app.n_zik.android.components.player.timeline

import android.app.Application
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.policy.GlassRenderer
import app.n_zik.android.enums.player.PlayerTimelineType
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.policy.GlassContextArea
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.extensions.audiobar.views.ProgressPercentage
import app.n_zik.android.extensions.audiobar.views.SeekBarVisualizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf
import androidx.test.core.app.ApplicationProvider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerSeekGlassTest {
    private val playerSeekOpticalScenarios by lazy { PlayerSeekOpticalScenarios(compose) }

    @get:Rule val compose = createComposeRule()

    @Test fun `mounted optical thumb applies live blur settings instead of a fixed press blur`() =
        playerSeekOpticalScenarios.`mounted optical thumb applies live blur settings instead of a fixed press blur`()

    @Test fun `dragging in either direction never paints a second colored track inside the lens`() =
        playerSeekOpticalScenarios.`dragging in either direction never paints a second colored track inside the lens`()

    @Test fun `release and cancellation visibly shrink the lens before clearing and can be interrupted by a new press`() =
        playerSeekOpticalScenarios.`release and cancellation visibly shrink the lens before clearing and can be interrupted by a new press`()

    @Test fun `Performance thumb preserves native seeking without sampling the source`() {
        compose.mainClock.autoAdvance = false
        var samples = 0
        var thumbState: PlayerSeekGlassThumb? = null
        var dragCalls = 0
        compose.setContent {
            AppearanceProvider {
                val source = rememberCanvasBackdrop { samples++; drawRect(Color.Red) }
                CompositionLocalProvider(LocalGlassContainerBackdrop provides source) {
                    PlayerSeekGlass(PlayerTimelineType.Default, true,
                        GlassSettings(quality = GlassQuality.Performance),
                        fraction = { .5f }) { thumb ->
                        thumbState = thumb
                        playerSeekOpticalScenarios.NativeBar(PlayerTimelineType.Default, { dragCalls++ }, {}, thumb)
                    }
                }
            }
        }
        compose.onNodeWithTag("native").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        compose.onNodeWithTag("native").performTouchInput { moveTo(center + Offset(8f, 0f)) }
        compose.mainClock.advanceTimeBy(32)
        compose.waitForIdle()
        compose.onNodeWithTag("player.seek.glassThumb").captureToImage()
        assertEquals(GlassRenderer.Tint, requireNotNull(thumbState).renderer)
        assertEquals("Performance must not sample/refraction-render the player", 0, samples)
        compose.onNodeWithTag("native").performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1000)
        assertTrue("The native timeline keeps its drag callback", dragCalls > 0)
    }

    @Test fun `Glass preserves native round cursor colors and Pin trait pixels and restores exact off rendering`() =
        playerSeekOpticalScenarios.`Glass preserves native round cursor colors and Pin trait pixels and restores exact off rendering`()

    @Test fun `inactive transparent ball never punches a hole in native played tracks`() {
        var type by mutableStateOf(PlayerTimelineType.Default)
        var glass by mutableStateOf(false)
        compose.setContent {
            AppearanceProvider {
                val player = rememberCanvasBackdrop { drawRect(Color.Red) }
                CompositionLocalProvider(LocalGlassContainerBackdrop provides player) {
                    Box(Modifier.requiredWidth(300.dp).height(80.dp).testTag("scene")) {
                        PlayerSeekGlass(type, true, GlassSettings(enabled = glass), fraction = { .5f }) { thumb ->
                            playerSeekOpticalScenarios.NativeBar(type, {}, {}, thumb)
                        }
                    }
                }
            }
        }
        for (variant in listOf(PlayerTimelineType.Default, PlayerTimelineType.BodiedBar, PlayerTimelineType.Wavy)) {
            compose.runOnIdle { type = variant; glass = false }
            val native = compose.onNodeWithTag("scene").captureToImage().toPixelMap()
            val bounds = compose.onNodeWithTag("native").fetchSemanticsNode().boundsInRoot
            val scene = compose.onNodeWithTag("scene").fetchSemanticsNode().boundsInRoot
            // Sample the played segment inside the resting 14dp circle, before its center.
            val x = (bounds.center.x - scene.left - with(compose.density) { 3.dp.toPx() }).toInt()
            val y = (bounds.center.y - scene.top).toInt()
            val expected = native[x, y]
            assertTrue("Native $variant track must be present at the sample", expected.green > .8f)
            compose.runOnIdle { glass = true }
            val resting = compose.onNodeWithTag("scene").captureToImage().toPixelMap()[x, y]
            assertEquals("Inactive $variant ball must preserve the played track", expected.green, resting.green, .03f)
        }
    }

    @Test fun `native timelines keep bounds and one gesture owner while lens releases on up and cancel`() {
        var type by mutableStateOf(PlayerTimelineType.Default)
        var glass by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        var starts = 0
        var finishes = 0
        compose.setContent {
            AppearanceProvider {
                key(type) {
                    Box(Modifier.requiredWidth(300.dp).padding(vertical = 24.dp)) {
                        PlayerSeekGlass(type, enabled,
                            GlassSettings(enabled = glass), fraction = { .5f }) { thumb ->
                            playerSeekOpticalScenarios.NativeBar(type, { starts++ }, { finishes++ }, thumb)
                        }
                    }
                }
            }
        }
        for (variant in listOf(PlayerTimelineType.Default, PlayerTimelineType.ThinBar,
            PlayerTimelineType.ColoredBar, PlayerTimelineType.PinBar,
            PlayerTimelineType.BodiedBar, PlayerTimelineType.Wavy)) {
            compose.runOnIdle { type = variant; glass = false }
            val nativeBounds = compose.onNodeWithTag("native").fetchSemanticsNode().boundsInRoot
            compose.onNodeWithTag("player.seek.glassThumb").assertDoesNotExist()
            compose.runOnIdle { glass = true }
            assertEquals(nativeBounds, compose.onNodeWithTag("native").fetchSemanticsNode().boundsInRoot)
            assertBall(14f)
            val beforeStarts = starts
            val beforeFinishes = finishes
            compose.onNodeWithTag("native").performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(600)
            assertBall(36f)
            compose.onNodeWithTag("native").performTouchInput { up() }
            compose.mainClock.advanceTimeBy(600)
            assertBall(14f)
            assertEquals(beforeStarts + 1, starts)
            assertEquals(beforeFinishes + 1, finishes)
            compose.onNodeWithTag("native").performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(100)
            compose.onNodeWithTag("native").performTouchInput { cancel() }
            compose.mainClock.advanceTimeBy(600)
            assertBall(14f)
        }
        compose.runOnIdle { enabled = false }
        compose.onNodeWithTag("native").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(120)
        assertBall(14f)
        compose.onNodeWithTag("native").performTouchInput { up() }
    }

    @Test fun `track fractions clamp invalid values without changing native padding`() {
        for (inset in listOf(0f, 2f, 6f)) {
            assertEquals(inset, playerSeekLensX(300f, inset, -1f), .001f)
            assertEquals(150f, playerSeekLensX(300f, inset, .5f), .001f)
            assertEquals(300f - inset, playerSeekLensX(300f, inset, 2f), .001f)
            assertTrue(playerSeekLensX(0f, inset, Float.NaN).isFinite())
        }
    }

    @Test fun `contextual contour only preserves native seek callbacks without an optical capture`() {
        val settings = GlassSettings(areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.Disabled),
            contextModes = mapOf(GlassContextArea(GlassScope.PlayerSeek, GlassArea.ActionButtons) to GlassAreaMode.ContourOnly))
        var starts = 0
        var finishes = 0
        var observed: PlayerSeekGlassThumb? = null
        compose.setContent {
            AppearanceProvider {
                PlayerSeekGlass(PlayerTimelineType.Default, true, settings, fraction = { .5f }) { thumb ->
                    observed = thumb
                    playerSeekOpticalScenarios.NativeBar(PlayerTimelineType.Default, { starts++ }, { finishes++ }, thumb)
                }
            }
        }
        compose.onNodeWithTag("native").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(120)
        compose.onNodeWithTag("player.seek.contourThumb").assertExists()
        compose.onNodeWithTag("player.seek.glassThumb").assertDoesNotExist()
        assertEquals(null, requireNotNull(observed).trackBackdrop)
        assertEquals(false, requireNotNull(observed).settings.usesGlassMaterial(GlassArea.ActionButtons))
        compose.onNodeWithTag("native").performTouchInput { up() }
        assertEquals(1, starts)
        assertEquals(1, finishes)
    }

    @Test fun `disabled area has no lens even on visualizer press and master off removes held lens`() {
        var settings by mutableStateOf(GlassSettings(areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.Disabled)))
        compose.setContent {
            AppearanceProvider {
                PlayerSeekGlass(PlayerTimelineType.VisualizerBar, true, settings, fraction = { .5f }) { thumb ->
                    playerSeekOpticalScenarios.NativeBar(PlayerTimelineType.Default, {}, {}, thumb)
                }
            }
        }
        compose.onNodeWithTag("native").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(120)
        compose.onNodeWithTag("player.seek.glassThumb").assertDoesNotExist()
        compose.onNodeWithTag("native").performTouchInput { up() }
        compose.runOnIdle { settings = GlassSettings() }
        compose.onNodeWithTag("native").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(120)
        compose.onNodeWithTag("player.seek.glassThumb").assertExists()
        compose.runOnIdle { settings = settings.copy(enabled = false) }
        compose.onNodeWithTag("player.seek.glassThumb").assertDoesNotExist()
        compose.onNodeWithTag("native").performTouchInput { up() }
    }

    @Test fun `real waveform renderers use same round Glass ball while playing and paused and restore native when off`() =
        playerSeekOpticalScenarios.`real waveform renderers use same round Glass ball while playing and paused and restore native when off`()

    @Test fun `wave bubbles stay centered on the progress baseline while playing and paused`() =
        playerSeekOpticalScenarios.`wave bubbles stay centered on the progress baseline while playing and paused`()

    @Test fun `vertical scrolling from visualizer does not seek while a completed tap still does`() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        var updates = 0
        var soughtFraction = Float.NaN
        var scrolled = 0f
        var parentClicks = 0
        compose.setContent { AppearanceProvider {
            Box(Modifier.requiredWidth(300.dp).height(200.dp)
                .combinedClickable(onClick = { parentClicks++ }, onLongClick = { parentClicks++ },
                    onDoubleClick = { parentClicks++ })
                .scrollable(rememberScrollableState { scrolled += it; it }, Orientation.Vertical)) {
                SeekBarVisualizer(isPlaying = false,
                    progressPercentage = { ProgressPercentage.safeValue(.25f) },
                    playedColor = Color.White, notPlayedColor = Color.Gray,
                    waveInteraction = { updates++; soughtFraction = it.value },
                    modifier = Modifier.padding(top = 60.dp).height(40.dp).testTag("visualizer.gesture"))
            }
        } }
        compose.onNodeWithTag("visualizer.gesture", useUnmergedTree = true).performTouchInput {
            down(Offset(width * .25f, height - 20f))
            moveTo(Offset(width * .26f, height - 70f), delayMillis = 40)
            moveTo(Offset(width * .27f, height - 100f), delayMillis = 40)
            up()
        }
        compose.runOnIdle {
            assertEquals("Vertical scrolling must never seek", 0, updates)
            assertTrue("The parent receives the vertical gesture", scrolled != 0f)
        }
        compose.onNodeWithTag("visualizer.gesture", useUnmergedTree = true).performTouchInput {
            down(Offset(width * .6f, height - 20f))
            up()
        }
        compose.runOnIdle {
            assertEquals("A completed tap seeks once", 1, updates)
            assertEquals("Tap seeks to its horizontal position", .6f, soughtFraction, .01f)
        }
        compose.onNodeWithTag("visualizer.gesture", useUnmergedTree = true).performTouchInput {
            down(Offset(width * .6f, height - 20f))
            advanceEventTime(700)
            up()
        }
        compose.runOnIdle { assertEquals("Seek gestures must not activate player background actions", 0, parentClicks) }
    }

    @Test fun `visualizer bubble follows listener playback state with unchanged and updated arguments`() =
        playerSeekOpticalScenarios.`visualizer bubble follows listener playback state with unchanged and updated arguments`()

    @Test fun `held seek lens samples preceding information content where its pane overlaps`() =
        playerSeekOpticalScenarios.`held seek lens samples preceding information content where its pane overlaps`()

    @Test fun `held native seek lens reflects its actual information plate and mounted film updates`() =
        playerSeekOpticalScenarios.`held native seek lens reflects its actual information plate and mounted film updates`()

    @Test fun `transparent optical thumb leaves rest clear and reveals live player scene while held without white fill`() =
        playerSeekOpticalScenarios.`transparent optical thumb leaves rest clear and reveals live player scene while held without white fill`()

    @Test fun `reference springs lag under the finger stretch by signed velocity and wait before returning`() =
        playerSeekOpticalScenarios.`reference springs lag under the finger stretch by signed velocity and wait before returning`()

    private fun assertBall(sideDp: Float) = assertBall(compose, sideDp)
}

internal fun assertBall(compose: ComposeContentTestRule, sideDp: Float) {
    val bounds = compose.onNodeWithTag("player.seek.glassThumb").fetchSemanticsNode().boundsInRoot
    val side = with(compose.density) { sideDp.dp.toPx() }
    assertEquals(side, bounds.width, 1.5f)
    assertEquals(side, bounds.height, 1.5f)
}
