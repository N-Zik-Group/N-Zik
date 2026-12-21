package app.n_zik.android.design.glass.material.systembars

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.mode
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.policy.topBarOwnsStatus
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.glass.material.indicators.GlassScreenEdge

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassSystemBarsTest {
    @get:Rule val compose = createComposeRule()

    private fun settings(
        top: GlassAreaMode = GlassAreaMode.GlassAndContour,
        nav: GlassAreaMode = GlassAreaMode.GlassAndContour,
    ) = GlassSettings(
        enabled = true,
        areaModes = mapOf(GlassArea.TopBar to GlassAreaMode.Disabled, GlassArea.SystemStatusBar to top, GlassArea.SystemNavigationBar to nav),
    )

    private val both = settings()
    private val window = IntSize(160, 90)

    @Test
    fun `master and independent modes gate the visible insets`() {
        fun panes(settings: GlassSettings, fullscreen: Boolean = false) =
            glassSystemBarInsets(settings, fullscreen, 12, 8, 0, 0, 0).boundsIn(window)

        assertTrue(panes(GlassSettings()).isEmpty())
        assertTrue(panes(both.copy(enabled = false)).isEmpty())
        assertTrue(panes(both, fullscreen = true).isEmpty())
        assertEquals(listOf(IntRect(0, 0, 160, 12)), panes(settings(nav = GlassAreaMode.Disabled)))
        assertEquals(listOf(IntRect(0, 82, 160, 90)), panes(settings(top = GlassAreaMode.Disabled)))
        assertTrue(glassSystemBarInsets(both, false, 0, 0, 0, 0, 0).isEmpty())
    }

    @Test
    fun `a styled top bar suppresses the saved status style even after collapse or in player`() {
        val saved = settings(top = GlassAreaMode.ContourOnly, nav = GlassAreaMode.GlassOnly)
        for (banner in GlassAreaMode.entries) {
            val config = saved.copy(areaModes = saved.areaModes + (GlassArea.TopBar to banner))
            val standalone = banner == GlassAreaMode.Disabled
            assertEquals(!standalone, config.topBarOwnsStatus())
            for (player in listOf(false, true)) {
                val bars = glassSystemBarInsets(config, false, 12, 8, 0, 0, 0, playerOrQueueVisible = player)
                assertEquals(standalone && !player, bars.any { it.edge == GlassScreenEdge.Top })
                assertEquals(!player, bars.any { it.edge == GlassScreenEdge.Bottom })
            }
            assertEquals(GlassAreaMode.ContourOnly, config.mode(GlassArea.SystemStatusBar))
        }
    }

    @Test
    fun `player and queue hide both system surfaces until dismissal for every mode`() {
        for (mode in GlassAreaMode.entries) {
            val config = settings(nav = mode)
            fun edges(visible: Boolean) = glassSystemBarInsets(
                config, false, 12, 8, 0, 9, 0, playerOrQueueVisible = visible,
            ).map { it.edge }
            val normal = edges(false)
            assertTrue(edges(true).isEmpty())
            assertEquals(normal, edges(false))
            assertEquals(if (mode == GlassAreaMode.Disabled) 1 else 3, normal.size)
        }
    }

    @Test
    fun `side bars keep their physical edge without drawing over shared corners`() {
        assertEquals(
            listOf(IntRect(0, 0, 160, 12), IntRect(0, 82, 160, 90), IntRect(0, 12, 7, 82)),
            glassSystemBarInsets(both, false, 12, 8, 7, 0, 0).boundsIn(window),
        )
        assertEquals(
            listOf(IntRect(151, 0, 160, 90)),
            glassSystemBarInsets(both, false, 0, 0, 0, 9, 0).boundsIn(window),
        )
    }

    @Test
    fun `keyboard takes the bottom inset without lifting the glass above it`() {
        assertEquals(
            listOf(IntRect(0, 0, 160, 12), IntRect(151, 12, 160, 90)),
            glassSystemBarInsets(both, false, 12, 8, 0, 9, 42).boundsIn(window),
        )
    }

    @Test
    fun `top and bottom share one film and mirrored corners without intercepting input`() {
        var taps = 0
        val mode = mutableStateOf(GlassAreaMode.GlassAndContour)
        val dim = mutableStateOf(false)
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape),
            ) {
                Box(Modifier.size(100.dp).background(Color.White).testTag("scene")) {
                    Box(Modifier.matchParentSize().clickable { taps++ })
                    val config = settings(mode.value, mode.value).copy(quality = GlassQuality.Performance, film = 1f, tintStrength = 0f)
                    GlassSystemBars(
                        bars = glassSystemBarInsets(config, false, 24, 24, 0, 0, 0),
                        settings = config,
                        host = remember { GlassMenuHostState() },
                    )
                    if (dim.value) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .5f)))
                }
            }
        }
        val scene = compose.onNodeWithTag("scene")
        fun pixels() = scene.captureToImage().toPixelMap()
        val image = pixels()
        val x = image.width / 2
        val last = image.height - 1
        val film = image[x, 10]
        assertEquals(DefaultDarkColorPalette.background0, film)
        assertEquals(film, image[x, last - 10])
        assertEquals(Color.White, image[0, 23])
        assertEquals(Color.White, image[0, last - 23])
        assertTrue(image[x, 23] != film)
        assertTrue(image[x, last - 23] != film)
        compose.runOnIdle { mode.value = GlassAreaMode.ContourOnly }
        val contour = pixels()
        assertEquals(Color.White, contour[x, 10])
        assertEquals(Color.White, contour[x, last - 10])
        compose.runOnIdle { mode.value = GlassAreaMode.GlassOnly }
        val glass = pixels()
        assertEquals(film, glass[x, 23])
        assertEquals(film, glass[x, last - 23])
        compose.runOnIdle { dim.value = true }
        val shaded = pixels()
        assertEquals(shaded[x, 10], shaded[x, last - 10])
        assertEquals(film.red * .5f, shaded[x, 10].red, .01f)
        scene.performTouchInput {
            click(Offset(x.toFloat(), 6f))
            click(Offset(x.toFloat(), last - 6f))
        }
        compose.runOnIdle { assertEquals(2, taps) }
    }
}
