package app.n_zik.android.components.glass.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.backdrop.Backdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.material.LocalGlassBackdrop
import app.n_zik.android.components.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.material.glassMaterial
import app.n_zik.android.enums.appearance.FontType
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf

internal class GlassNowPlayingSourceScenarios(
    private val compose: ComposeContentTestRule,
) {

    fun assertTranslucentRowSource(fill: Color, glassRow: Boolean) {
        val parentColor = mutableStateOf(Color.Red)
        val highlight = mutableStateOf<Color?>(if (glassRow) Color.Cyan.copy(alpha = .25f) else null)
        val containingPage = object : Backdrop {
            override val isCoordinatesDependent = false
            override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?,
                layerBlock: (GraphicsLayerScope.() -> Unit)?) {
                error("A translucent row must not sample its containing page")
            }
        }
        compose.setContent {
            val shape = RoundedCornerShape(12.dp)
            val safeParent = rememberCanvasBackdrop { drawRect(parentColor.value) }
            val settings = GlassSettings(quality = GlassQuality.Balanced, film = 0f, rim = 0f,
                blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f,
                areaModes = mapOf(GlassArea.NowPlaying to
                    if (glassRow) GlassAreaMode.GlassOnly else GlassAreaMode.Disabled))
            CompositionLocalProvider(LocalAppearance provides Appearance(
                colorPalette = DefaultDarkColorPalette,
                typography = typographyOf(Color.White, true, false, FontType.Rubik),
                thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape),
                LocalGlassBackdrop provides containingPage,
                LocalGlassContainerBackdrop provides safeParent) {
                Box(Modifier.size(180.dp, 72.dp).background(parentColor.value)) {
                    GlassSongRowSurface(fill, highlight.value, shape, settings) { surface ->
                        Box(Modifier.size(160.dp, 56.dp).testTag("translucent.row").then(surface)) {
                            // Black makes an empty/semitransparent export observable: the visible
                            // row behind this consumer must not hide a missing parent in its source.
                            val rowSource = LocalGlassContainerBackdrop.current
                            Box(Modifier.align(Alignment.CenterEnd).size(20.dp)
                                .testTag("translucent.sample").background(Color.Black)
                                .glassMaterial(settings, shape, ownBackdrop = rowSource))
                        }
                    }
                }
            }
        }
        fun assertSurfaceAndExport() {
            val base = fill.compositeOver(parentColor.value)
            val expected = highlight.value?.compositeOver(base) ?: base
            val row = compose.onNodeWithTag("translucent.row").captureToImage().toPixelMap()
            val sample = compose.onNodeWithTag("translucent.sample").captureToImage().toPixelMap()
            assertColor(expected, row[row.width / 4, row.height / 2])
            assertColor(expected, sample[sample.width / 2, sample.height / 2])
        }
        assertSurfaceAndExport()
        compose.runOnIdle { parentColor.value = Color.Green }
        assertSurfaceAndExport()
        compose.runOnIdle { highlight.value = Color.Magenta.copy(alpha = .4f) }
        assertSurfaceAndExport()
        compose.runOnIdle { parentColor.value = Color.Yellow }
        assertSurfaceAndExport()
    }

    fun assertColor(expected: Color, actual: Color) {
        val colors = "expected #${expected.toArgb().toUInt().toString(16)}, actual #${actual.toArgb().toUInt().toString(16)}"
        assertEquals("$colors (red)", expected.red, actual.red, .01f)
        assertEquals("$colors (green)", expected.green, actual.green, .01f)
        assertEquals("$colors (blue)", expected.blue, actual.blue, .01f)
        assertEquals("$colors (alpha)", expected.alpha, actual.alpha, .01f)
    }
}
