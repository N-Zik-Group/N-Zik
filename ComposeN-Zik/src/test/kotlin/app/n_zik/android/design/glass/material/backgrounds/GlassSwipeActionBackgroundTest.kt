package app.n_zik.android.design.glass.material.backgrounds

import android.app.Application
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.R
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.GlassTintSource
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.glass.policy.glassFilmKey
import app.n_zik.android.design.glass.queue.GlassSongRowSurface
import app.n_zik.android.design.swipe.SwipeableContent
import app.n_zik.android.design.swipe.exposedSwipeWidth
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.glass.material.LocalGlassBackdrop

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassSwipeActionBackgroundTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var previousMaster: Boolean? = null

    @Test fun swipeMaskExcludesInsetInEitherDirection() {
        for (sign in listOf(-1f, 1f)) {
            assertEquals(0f, exposedSwipeWidth(sign * 4f, 6, 100f))
            assertEquals(19f, exposedSwipeWidth(sign * 25f, 6, 100f))
            assertEquals(100f, exposedSwipeWidth(sign * 120f, 6, 100f))
        }
    }

    @Before fun saveMasterPreference() {
        previousMaster = if (context.preferences.contains(glassEnabledKey))
            context.preferences.getBoolean(glassEnabledKey, false) else null
    }

    @After fun restoreMasterPreference() {
        context.preferences.edit().apply {
            previousMaster?.let { putBoolean(glassEnabledKey, it) } ?: remove(glassEnabledKey)
        }.commit()
    }

    @Test fun `embedded rows expose their card at rest and retain the swipe action film`() {
        val revealed = mutableStateOf(false)
        val enabled = mutableStateOf(false)
        compose.setContent {
            Appearance {
                CompositionLocalProvider(LocalSwipeRestingBackground provides Color.Transparent) {
                    Box(Modifier.size(160.dp, 64.dp).background(Color.Blue).testTag("card-row")) {
                        Box(Modifier.size(160.dp, 64.dp).glassSwipeActionBackground(
                            originalColor = Color.Green, shape = RoundedCornerShape(12.dp),
                            isRevealed = revealed.value,
                            settings = GlassSettings(enabled = enabled.value, quality = GlassQuality.Performance,
                                film = .5f, rim = 0f, source = GlassTintSource.None),
                            backdropColor = Color.Black,
                        ))
                    }
                }
            }
        }
        fun pixel(): Color {
            val pixels = compose.onNodeWithTag("card-row").captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 2]
        }
        listOf(false, true).forEach { glass ->
            compose.runOnIdle { enabled.value = glass; revealed.value = false }
            assertEquals(Color.Blue, pixel())
            compose.runOnIdle { revealed.value = true }
            assertNotEquals(Color.Blue, pixel())
            if (!glass) assertEquals(Color.Green, pixel())
            compose.runOnIdle { revealed.value = false }
            assertEquals(Color.Blue, pixel())
        }
    }

    @Test fun `native reveal is pixel identical and Glass uses translucent action film with safe backdrop`() {
        val wrapped = mutableStateOf(false)
        val settings = mutableStateOf(GlassSettings(enabled = false, film = .5f,
            tintStrength = 0f, blur = 0f, vibrancy = 0f, rim = 0f))
        val fill = mutableStateOf(Color.Green)
        val area = mutableStateOf(GlassArea.ActionButtons)
        val hosted = mutableStateOf(false)
        val inCard = mutableStateOf(false)
        val opacity = mutableStateOf(1f)
        val base = mutableStateOf(Color.Transparent)
        val revealed = mutableStateOf(true)
        compose.setContent {
            Appearance {
                val shape = RoundedCornerShape(12.dp)
                val forbidden = rememberCanvasBackdrop { error("Swipe reveal sampled its containing page") }
                val safePage = rememberCanvasBackdrop { drawRect(Color.Blue) }
                CompositionLocalProvider(
                    LocalGlassBackdrop provides forbidden,
                    LocalGlassContainerBackdrop provides if (inCard.value) safePage else null,
                ) {
                    Box(Modifier.size(160.dp, 56.dp).testTag("reveal").background(Color.Black).clip(shape)
                        .then(if (wrapped.value) Modifier.glassSwipeActionBackground(
                            fill.value, shape, revealed.value, settings.value, area.value,
                            baseColor = if (revealed.value) base.value else fill.value, revealOpacity = opacity.value,
                            backdrop = if (hosted.value) safePage else null, backdropColor = Color.Black,
                        ) else Modifier.background(fill.value)))
                }
            }
        }
        val native = compose.onNodeWithTag("reveal").captureToImage().toPixelMap()
        compose.runOnIdle { wrapped.value = true }
        val off = compose.onNodeWithTag("reveal").captureToImage().toPixelMap()
        for (y in 0 until off.height) for (x in 0 until off.width) assertEquals(native[x, y], off[x, y])
        compose.runOnIdle { settings.value = settings.value.copy(enabled = true, rim = 1f); revealed.value = false }
        val resting = compose.onNodeWithTag("reveal").captureToImage().toPixelMap()
        for (y in 0 until resting.height) for (x in 0 until resting.width) assertEquals(native[x, y], resting[x, y])
        compose.runOnIdle { revealed.value = true; settings.value = settings.value.copy(rim = 0f) }
        fun check(expected: Color) {
            val pixels = compose.onNodeWithTag("reveal").captureToImage().toPixelMap()
            val actual = pixels[pixels.width / 2, pixels.height / 2]
            assertEquals(expected.red, actual.red, .02f)
            assertEquals(expected.green, actual.green, .02f)
            assertEquals(expected.blue, actual.blue, .02f)
            assertEquals(Color.Black, pixels[0, 0])
        }
        for (surface in listOf(GlassArea.ActionButtons, GlassArea.MiniPlayer)) {
            for (color in listOf(Color.Green, Color.Red)) {
                compose.runOnIdle { area.value = surface; fill.value = color; settings.value = settings.value.copy(enabled = true) }
                check(color.copy(alpha = .5f).compositeOver(Color.Black))
                compose.runOnIdle { inCard.value = true }
                check(color.copy(alpha = .5f).compositeOver(Color.Blue))
                compose.runOnIdle { opacity.value = .5f }
                check(color.copy(alpha = .5f).compositeOver(Color.Blue).copy(alpha = .5f).compositeOver(Color.Black))
                compose.runOnIdle { base.value = Color.White }
                check(color.copy(alpha = .5f).compositeOver(Color.Blue).copy(alpha = .5f).compositeOver(Color.White))
                compose.runOnIdle {
                    base.value = Color.Transparent
                    opacity.value = 1f
                    inCard.value = false
                    hosted.value = true
                }
                check(color.copy(alpha = .5f).compositeOver(Color.Blue))
                compose.runOnIdle { hosted.value = false; settings.value = settings.value.copy(areaModes = mapOf(surface to GlassAreaMode.Disabled)) }
                check(color)
                compose.runOnIdle { settings.value = settings.value.copy(areaModes = emptyMap()) }
            }
        }
    }

    @Test fun `moving Glass song leaves the action visible outside its rounded corners`() {
        compose.setContent {
            Appearance {
                CompositionLocalProvider(LocalSwipeMovingContent provides true) {
                    Box(Modifier.background(Color.Blue).testTag("moving")) {
                        GlassSongRowSurface(
                            Color.Red, Color.Green, RoundedCornerShape(20.dp),
                            GlassSettings(enabled = true, quality = GlassQuality.Performance),
                        ) { surface -> Box(Modifier.size(160.dp, 64.dp).then(surface)) }
                    }
                }
            }
        }
        val pixels = compose.onNodeWithTag("moving").captureToImage().toPixelMap()
        assertEquals(Color.Blue, pixels[pixels.width / 16, 0])
        assertNotEquals(Color.Blue, pixels[pixels.width / 2, pixels.height / 2])
    }

    @Test fun `swipe icon stays on its side until the fade finishes`() {
        val offset = mutableStateOf(32f)
        val opacity = mutableStateOf(1f)
        var side = 0
        compose.setContent { side = rememberSwipeDirection(offset.value, opacity.value) }
        compose.runOnIdle {
            assertEquals(1, side)
            offset.value = 0f
            opacity.value = .5f
        }
        compose.runOnIdle {
            assertEquals(1, side)
            opacity.value = 0f
        }
        compose.runOnIdle {
            assertEquals(0, side)
            offset.value = -32f
            opacity.value = .5f
        }
        compose.runOnIdle { assertEquals(-1, side) }
    }

    @Test fun `shared swipe renderer keeps both callbacks and returns to rest`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("nzik_square_glass_v2", Context.MODE_PRIVATE)
            .edit().clear().putFloat(glassFilmKey, .5f).commit()
        context.preferences.edit().putBoolean(glassEnabledKey, false).commit()
        var left = 0
        var right = 0
        compose.setContent {
            Appearance {
                SwipeableContent(swipeToLeftIcon = R.drawable.close, swipeToRightIcon = R.drawable.close,
                    onSwipeToLeft = { left++ }, onSwipeToRight = { right++ },
                    backgroundColor = Color.Green, modifier = Modifier.testTag("swipe")) {
                    Box(Modifier.size(280.dp, 64.dp))
                }
            }
        }
        val row = compose.onNodeWithTag("swipe")
        val resting = row.captureToImage().toPixelMap()
        fun assertRestored() {
            val actual = row.captureToImage().toPixelMap()
            for (y in 0 until actual.height) for (x in 0 until actual.width) assertEquals(resting[x, y], actual[x, y])
        }
        assertEquals(Color.Green, resting[resting.width / 2, resting.height / 2])
        fun exercise(glass: Boolean): Pair<Int, Int> {
            for (direction in listOf(1f, -1f)) {
                row.performTouchInput {
                    down(Offset(if (direction > 0f) width * .1f else width * .9f, center.y))
                    moveBy(Offset(width * .2f * direction, 0f), 300)
                }
                compose.mainClock.advanceTimeBy(180)
                val revealed = row.captureToImage().toPixelMap()
                if (glass) assertNotEquals(Color.Green, revealed[revealed.width / 2, revealed.height / 2])
                else assertEquals(Color.Green, revealed[revealed.width / 2, revealed.height / 2])
                row.performTouchInput { cancel() }
                compose.waitForIdle()
                assertRestored()
            }
            row.performTouchInput { swipe(Offset(width * .1f, center.y), Offset(width * .9f, center.y), 600) }
            compose.waitForIdle()
            compose.runOnIdle { org.junit.Assert.assertTrue(right > 0); assertEquals(0, left) }
            assertRestored()
            row.performTouchInput { swipe(Offset(width * .9f, center.y), Offset(width * .1f, center.y), 600) }
            compose.waitForIdle()
            compose.runOnIdle { org.junit.Assert.assertTrue(right > 0); org.junit.Assert.assertTrue(left > 0) }
            assertRestored()
            return left to right
        }
        val nativeCallbacks = exercise(glass = false)
        compose.runOnIdle {
            left = 0
            right = 0
            context.preferences.edit().putBoolean(glassEnabledKey, true).commit()
        }
        compose.waitForIdle()
        assertEquals("Glass must preserve the native swipe callback sequence", nativeCallbacks, exercise(glass = true))
    }

    @Test fun `a changing swipe surface preserves an active row press`() {
        val background = mutableStateOf(Color.Green)
        var configuration: ViewConfiguration? = null
        var taps = 0
        compose.setContent {
            Appearance {
                SwipeableContent(
                    swipeToRightIcon = R.drawable.close,
                    onSwipeToLeft = {},
                    onSwipeToRight = {},
                    backgroundColor = background.value,
                ) {
                    val current = LocalViewConfiguration.current
                    SideEffect { configuration = current }
                    Box(
                        Modifier.size(280.dp, 64.dp).testTag("interactive-track")
                            .combinedClickable(onClick = { taps++ }, onLongClick = {}),
                    )
                }
            }
        }
        val before = compose.runOnIdle { checkNotNull(configuration) }
        val track = compose.onNodeWithTag("interactive-track")
        track.performTouchInput { down(center) }
        compose.runOnIdle { background.value = Color.Blue }
        compose.runOnIdle { assertSame(before, configuration) }
        track.performTouchInput { up() }
        compose.runOnIdle { assertEquals(1, taps) }
    }

    @Composable private fun Appearance(content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(12.dp)
        CompositionLocalProvider(LocalAppearance provides Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        ), content = content)
    }
}
