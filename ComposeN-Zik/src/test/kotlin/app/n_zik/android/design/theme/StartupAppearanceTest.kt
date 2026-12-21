package app.n_zik.android.design.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.dynamicColorPaletteOf
import app.n_zik.android.feature.player.components.artwork.m3eRecapRestoredDynamicPalette
import app.n_zik.android.design.state.saveable.TolerantAppearanceStateSaver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StartupAppearanceTest {
    private val original = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = Typography.fallback,
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )
    private val configured = original.copy(
        colorPalette = DefaultDarkColorPalette.copy(background0 = Color.Red, accent = Color.Green),
        thumbnailShape = RoundedCornerShape(9.dp),
        uiRoundnessShape = RoundedCornerShape(21.dp),
    )
    private val scope = object : SaverScope {
        override fun canBeSaved(value: Any): Boolean = true
    }

    private fun roundTrip(
        saved: Appearance,
        name: ColorPaletteName,
        mode: ColorPaletteMode = ColorPaletteMode.Dark,
        systemIsDark: Boolean = true,
        respectThemeBrightness: Boolean = false,
    ): Appearance {
        val saver = TolerantAppearanceStateSaver(
            fallback = { configured },
            normalizeRestored = { startupAppearance(it, configured, name, mode, systemIsDark, respectThemeBrightness) },
        )
        val payload = with(saver) { scope.save(mutableStateOf(saved)) }
        return saver.restore(payload).value
    }

    private fun restoredPalette(saved: Appearance): ColorPalette {
        val payload = with(ColorPalette.Companion) { scope.save(saved.colorPalette) }
        return ColorPalette.restore(payload)
    }

    @Test
    fun `recreation restores each non playback theme from current preferences immediately`() {
        for (name in ColorPaletteName.entries.filter { it != ColorPaletteName.Dynamic }) {
            assertEquals("Selected theme $name", configured, roundTrip(original, name))
        }
    }

    @Test
    fun `customized colors survive the lossy palette saver on every recreation`() {
        val first = roundTrip(configured, ColorPaletteName.Customized)
        assertEquals(configured, first)
        assertEquals(configured, roundTrip(first, ColorPaletteName.Customized))
    }

    @Test
    fun `dynamic startup keeps restored playback accent with current font and shape preferences`() {
        val saved = original.copy(colorPalette = dynamicColorPaletteOf(Color.Blue, true))
        val restored = roundTrip(saved, ColorPaletteName.Dynamic)
        assertEquals(restoredPalette(saved).accent, restored.colorPalette.accent)
        assertNotEquals(configured.colorPalette.accent, restored.colorPalette.accent)
        assertEquals(configured.thumbnailShape, restored.thumbnailShape)
        assertEquals(configured.uiRoundnessShape, restored.uiRoundnessShape)
        assertEquals(configured.typography.withColor(restored.colorPalette.text), restored.typography)
    }

    @Test
    fun `dynamic restoration applies pitch black before any playback callback`() {
        val saved = original.copy(colorPalette = dynamicColorPaletteOf(Color.Blue, true))
        for (mode in listOf(ColorPaletteMode.PitchBlack, ColorPaletteMode.PureBlack)) {
            val restored = roundTrip(saved, ColorPaletteName.Dynamic, mode, systemIsDark = false)
            assertEquals(Color.Black, restored.colorPalette.background0)
            assertEquals(Color.Black, restored.colorPalette.background4)
            assertEquals(restoredPalette(saved).accent, restored.colorPalette.accent)
            assertEquals(Color.White, restored.typography.s.color)
        }
    }

    @Test
    fun `restored achromatic ramp is capped synchronously for current system theme`() {
        val saved = original.copy(colorPalette = dynamicColorPaletteOf(Color.White, true))
        for (systemIsDark in listOf(true, false)) {
            val restored = roundTrip(saved, ColorPaletteName.Dynamic, ColorPaletteMode.System, systemIsDark)
            val expected = restoredPalette(saved).m3eRecapRestoredDynamicPalette(ColorPaletteName.Dynamic, systemIsDark)
            assertEquals(expected, restored.colorPalette)
            assertEquals(expected.text, restored.typography.s.color)
        }
    }

    @Test
    fun `restored monochrome colors are dark in every selected mode and system tone`() {
        for (mode in ColorPaletteMode.entries) {
            for (systemIsDark in listOf(true, false)) {
                for (coverIsDark in listOf(true, false)) {
                    val saved = original.copy(colorPalette = dynamicColorPaletteOf(Color.Gray, coverIsDark))
                    val restored = roundTrip(saved, ColorPaletteName.Dynamic, mode, systemIsDark, true)
                    val expected = original.copy(colorPalette = dynamicColorPaletteOf(Color.Gray, true))
                        .forPaletteMode(mode).colorPalette
                    assertEquals("$mode with system dark=$systemIsDark, cover dark=$coverIsDark", expected, restored.colorPalette)
                    assertEquals(expected.text, restored.typography.s.color)
                    assertEquals(configured.thumbnailShape, restored.thumbnailShape)
                }
            }
        }
    }

    @Test
    fun `enabled preference preserves colored dynamic and non dynamic restoration`() {
        val saved = original.copy(colorPalette = dynamicColorPaletteOf(Color.Blue, false))
        assertEquals(
            roundTrip(saved, ColorPaletteName.Dynamic),
            roundTrip(saved, ColorPaletteName.Dynamic, respectThemeBrightness = true),
        )
        for (name in ColorPaletteName.entries.filter { it != ColorPaletteName.Dynamic }) {
            assertEquals(configured, roundTrip(saved, name, respectThemeBrightness = true))
        }
    }
}
