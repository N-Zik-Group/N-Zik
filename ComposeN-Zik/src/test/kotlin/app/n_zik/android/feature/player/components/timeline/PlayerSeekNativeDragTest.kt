package app.n_zik.android.feature.player.components.timeline

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.sliders.SeekBar
import app.n_zik.android.design.sliders.SeekBarColored
import app.n_zik.android.design.sliders.SeekBarCustom
import app.n_zik.android.design.sliders.SeekBarThin
import app.n_zik.android.design.sliders.SeekBarWaved
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.integration.audiobar.views.ProgressPercentage
import app.n_zik.android.integration.audiobar.views.SeekBarStaticAudioWaves
import app.n_zik.android.integration.audiobar.views.SeekBarVisualizer
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerSeekNativeDragTest {
    @get:Rule val compose = createComposeRule()

    private fun assertBall(sideDp: Float) = assertBall(compose, sideDp)

    @Test fun `real native drag updates seek once per event and glass follows displayed position`() {
        compose.mainClock.autoAdvance = false
        var value by mutableStateOf(25L)
        var starts = 0
        var moves = 0
        var finishes = 0
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.requiredWidth(300.dp).padding(vertical = 24.dp)) {
                    PlayerSeekGlass(PlayerTimelineType.Default, true,
                        GlassSettings(), fraction = { value / 100f },
                        timeMillis = { compose.mainClock.currentTime }) { thumb ->
                        SeekBar(value, 0, 100,
                            { value = it; starts++ },
                            { value = (value + it).coerceIn(0, 100); moves++ },
                            { finishes++ }, Color.White, Color.Gray,
                            Modifier.testTag("native"), glassThumb = thumb)
                    }
                }
            }
        }
        compose.onNodeWithTag("native").performTouchInput { down(Offset(width * .25f, center.y)) }
        compose.mainClock.advanceTimeBy(120)
        val start = compose.onNodeWithTag("player.seek.glassThumb").fetchSemanticsNode().boundsInRoot.center.x
        compose.onNodeWithTag("native").performTouchInput {
            advanceEventTime(24)
            moveTo(Offset(width * .45f, center.y))
            advanceEventTime(24)
            moveTo(Offset(width * .7f, center.y))
        }
        repeat(8) {
            compose.mainClock.advanceTimeBy(16)
            val ball = compose.onNodeWithTag("player.seek.glassThumb").fetchSemanticsNode().boundsInRoot
            val track = compose.onNodeWithTag("player.seek.visualTrack").fetchSemanticsNode().boundsInRoot
            assertEquals(track.right, ball.center.x, 1f)
        }
        val lens = compose.onNodeWithTag("player.seek.glassThumb").fetchSemanticsNode().boundsInRoot
        val native = compose.onNodeWithTag("native").fetchSemanticsNode().boundsInRoot
        val inset = with(compose.density) { 6.dp.toPx() }
        assertTrue(lens.center.x > start)
        val target = native.left + playerSeekLensX(native.width, inset, value / 100f)
        assertTrue(lens.center.x < target)
        compose.mainClock.advanceTimeBy(600)
        assertEquals(target, compose.onNodeWithTag("player.seek.glassThumb").fetchSemanticsNode().boundsInRoot.center.x, 1f)
        assertEquals(1, starts)
        assertEquals(2, moves)
        compose.onNodeWithTag("native").performTouchInput { up() }
        compose.mainClock.advanceTimeBy(600)
        assertBall(14f)
        assertEquals(1, finishes)
    }

    @Test fun `default drag keeps the bubble centered on the native track and follows the selected position`() = verifyNativeDrag(PlayerTimelineType.Default)
    @Test fun `wavy drag keeps the bubble centered on the native track and follows the selected position`() = verifyNativeDrag(PlayerTimelineType.Wavy)
    @Test fun `thin drag keeps the bubble centered on the native track and follows the selected position`() = verifyNativeDrag(PlayerTimelineType.ThinBar)
    @Test fun `colored drag keeps the bubble centered on the native track and follows the selected position`() = verifyNativeDrag(PlayerTimelineType.ColoredBar)
    @Test fun `pin drag keeps the bubble centered on the native track and follows the selected position`() = verifyNativeDrag(PlayerTimelineType.PinBar)
    @Test fun `bodied drag keeps the bubble centered on the native track and follows the selected position`() = verifyNativeDrag(PlayerTimelineType.BodiedBar)
    @Test fun `waveform drag keeps the bubble centered on the native track and follows the selected position`() = verifyNativeDrag(PlayerTimelineType.AudioWaves)
    @Test fun `visualizer drag keeps the bubble centered on the native track and follows the selected position`() = verifyNativeDrag(PlayerTimelineType.VisualizerBar)

    private fun verifyNativeDrag(type: PlayerTimelineType) {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        compose.mainClock.autoAdvance = false
        var value by mutableStateOf(25L)
        var glass by mutableStateOf(true)
        var updates = 0
        var observed: PlayerSeekGlassThumb? = null
        compose.setContent {
            AppearanceProvider {
                key(type) {
                    Box(Modifier.requiredWidth(300.dp).padding(vertical = 60.dp).background(Color.Black)) {
                        PlayerSeekGlass(type, true, GlassSettings(enabled = glass), fraction = { value / 100f },
                            timeMillis = { compose.mainClock.currentTime }) { thumb ->
                            observed = thumb
                            DraggableNativeBar(type, { value }, { value = it; updates++ }, thumb)
                        }
                    }
                }
            }
        }
        val variant = type
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(32)
        compose.waitForIdle()
        compose.onNodeWithTag("native").performTouchInput { down(Offset(width * .25f, center.y)) }
        compose.mainClock.advanceTimeBy(200)
        val start = compose.onNodeWithTag("player.seek.glassThumb").fetchSemanticsNode().boundsInRoot.center.x
        compose.onNodeWithTag("native").performTouchInput {
            advanceEventTime(24)
            moveTo(Offset(width * .45f, center.y))
            advanceEventTime(24)
            moveTo(Offset(width * .7f, center.y))
        }
        repeat(8) {
            compose.mainClock.advanceTimeBy(16)
            val ball = compose.onNodeWithTag("player.seek.glassThumb").fetchSemanticsNode().boundsInRoot
            val native = compose.onNodeWithTag("native").fetchSemanticsNode().boundsInRoot
            val inset = with(compose.density) {
                when (variant) {
                    PlayerTimelineType.Default, PlayerTimelineType.ThinBar,
                    PlayerTimelineType.ColoredBar, PlayerTimelineType.Wavy -> 6.dp.toPx()
                    PlayerTimelineType.PinBar, PlayerTimelineType.BodiedBar -> 2.dp.toPx()
                    else -> 0f
                }
            }
            assertEquals("$variant follows the displayed native candidate", native.left +
                playerSeekLensX(native.width, inset, requireNotNull(observed).motion.value), ball.center.x, 1f)
            assertEquals("$variant bubble must stay centered on the native cursor", native.center.y, ball.center.y, 1f)
        }
        compose.mainClock.advanceTimeBy(700)
        assertTrue("$variant native gesture must update the candidate: updates=$updates value=$value", updates > 0 && value > 25L)
        assertTrue("$variant bubble must move with the native gesture",
            compose.onNodeWithTag("player.seek.glassThumb").fetchSemanticsNode().boundsInRoot.center.x > start)
        val withGlass = compose.onNodeWithTag("native").captureToImage().toPixelMap()
        compose.runOnIdle { glass = false }
        compose.mainClock.advanceTimeBy(32)
        val withoutGlass = compose.onNodeWithTag("native").captureToImage().toPixelMap()
        assertEquals(withoutGlass.width, withGlass.width)
        assertEquals(withoutGlass.height, withGlass.height)
        for (y in 0 until withGlass.height) for (x in 0 until withGlass.width) {
            val expected = withoutGlass[x, y]
            // Translucent waveform edges blend with the centered lens behind them.
            // Opaque native cursor/track pixels must stay intact; captured waveform
            // cursor geometry is also checked by PlayerSeekWaveMarkerTest.
            if (expected.red < .95f && expected.green < .95f && expected.blue < .95f) continue
            val actual = withGlass[x, y]
            assertEquals("$variant native red at $x,$y", expected.red, actual.red, .03f)
            assertEquals("$variant native green at $x,$y", expected.green, actual.green, .03f)
            assertEquals("$variant native blue at $x,$y", expected.blue, actual.blue, .03f)
        }
        compose.onNodeWithTag("native").performTouchInput { up() }
        compose.mainClock.advanceTimeBy(32)
    }

    @Test fun `changing the timeline style preserves the next native drag and Glass follow`() {
        compose.mainClock.autoAdvance = false
        var type by mutableStateOf(PlayerTimelineType.Default)
        var value by mutableStateOf(25L)
        var appliedType: PlayerTimelineType? = null
        var updates = 0
        compose.setContent {
            AppearanceProvider {
                run {
                    SideEffect { appliedType = type }
                    Box(Modifier.requiredWidth(300.dp).padding(vertical = 60.dp)) {
                        PlayerSeekGlass(type, true, GlassSettings(), fraction = { value / 100f },
                            timeMillis = { compose.mainClock.currentTime }) { thumb ->
                            DraggableNativeBar(type, { value }, { value = it; updates++ }, thumb)
                        }
                    }
                }
            }
        }
        for (variant in listOf(PlayerTimelineType.Default, PlayerTimelineType.ThinBar,
            PlayerTimelineType.ColoredBar, PlayerTimelineType.PinBar, PlayerTimelineType.Default)) {
            compose.runOnIdle { type = variant; value = 25L; updates = 0 }
            // Manual animation time is independent from snapshot delivery and Android layout.
            compose.waitForIdle()
            compose.mainClock.advanceTimeUntil(500) { appliedType == variant }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.onNodeWithTag("native").performTouchInput {
                down(Offset(width * .25f, center.y))
                advanceEventTime(24)
                moveTo(Offset(width * .45f, center.y))
                advanceEventTime(24)
                moveTo(Offset(width * .7f, center.y))
            }
            compose.mainClock.advanceTimeBy(800)
            compose.waitForIdle()
            assertTrue("$variant must retain real drag callbacks after a style change: updates=$updates value=$value",
                updates > 0 && value > 25L)
            val native = compose.onNodeWithTag("native").fetchSemanticsNode().boundsInRoot
            val bubble = compose.onNodeWithTag("player.seek.glassThumb").fetchSemanticsNode().boundsInRoot
            assertTrue("$variant bubble follows the native candidate after switching", bubble.center.x > native.center.x)
            assertEquals("$variant bubble stays centered on the rail after switching", native.center.y, bubble.center.y, 1f)
            compose.onNodeWithTag("native").performTouchInput { up() }
            compose.mainClock.advanceTimeBy(32)
        }
    }

    @Composable private fun DraggableNativeBar(type: PlayerTimelineType, value: () -> Long,
        update: (Long) -> Unit, thumb: PlayerSeekGlassThumb?) {
        val modifier = Modifier.testTag("native")
        val delta: (Long) -> Unit = { update((value() + it).coerceIn(0, 100)) }
        when (type) {
            PlayerTimelineType.Default -> SeekBar(value(), 0, 100, update, delta, {},
                Color.White, Color.Gray, modifier, glassThumb = thumb)
            PlayerTimelineType.ThinBar -> SeekBarThin(value(), 0, 100, update, delta, {},
                Color.White, Color.Gray, modifier, glassThumb = thumb)
            PlayerTimelineType.ColoredBar -> SeekBarColored(value(), 0, 100, update, delta, {},
                Color.White, Color.Gray, modifier, glassThumb = thumb)
            PlayerTimelineType.PinBar, PlayerTimelineType.BodiedBar -> SeekBarCustom(type, value(), 0, 100,
                update, delta, {}, Color.White, Color.Gray, modifier, glassThumb = thumb)
            PlayerTimelineType.Wavy -> SeekBarWaved({ value().toFloat() }, { delta(it.toLong()) }, modifier,
                onSeekStarted = { update(it.toLong()) }, onSeekFinished = {}, color = Color.White,
                backgroundColor = Color.Gray, isActive = false, range = 0f..100f, glassThumb = thumb)
            PlayerTimelineType.AudioWaves -> SeekBarStaticAudioWaves(uiMedia = null, position = value(),
                duration = 100, isPlaying = false, onPositionChange = update,
                modifier = modifier.height(40.dp), glassThumb = thumb)
            PlayerTimelineType.VisualizerBar -> SeekBarVisualizer(isPlaying = false,
                progressPercentage = { ProgressPercentage.safeValue(value() / 100f) }, playedColor = Color.White,
                notPlayedColor = Color.Gray, waveInteraction = { update((it.value * 100).toLong()) },
                modifier = modifier.height(40.dp), glassThumb = thumb)
        }
    }
}

@Composable internal fun AppearanceProvider(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    CompositionLocalProvider(LocalAppearance provides Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
    )) {
        Box(Modifier.padding(top = 60.dp)) { content() }
    }
}
