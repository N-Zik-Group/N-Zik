package app.n_zik.android.feature.settings.components.data.space

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.design.glass.material.backgrounds.glassSettingsCardRim
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.design.theme.options.FontType

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StorageChartContourTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `storage rows can inspect and clear their category through semantics`() {
        val snapshot = requireNotNull(partitionStorage(100L, 0L, mapOf(StorageCategory.IMAGES to 100L)))
        compose.setContent {
            val appearance = Appearance(
                DefaultDarkColorPalette, typographyOf(Color.White, true, false, FontType.Rubik),
                CircleShape, CircleShape, CircleShape,
            )
            CompositionLocalProvider(LocalAppearance provides appearance) { StorageChart(snapshot) }
        }
        val row = compose.onNodeWithTag("data.storage.category.images")
        row.performSemanticsAction(SemanticsActions.OnClick).assertIsSelected()
        row.performSemanticsAction(SemanticsActions.OnClick).assertIsNotSelected()
    }

    @Test fun `storage chart draws exactly one rim when contour is enabled`() {
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        val chartColor = StorageCategory.IMAGES.color
        val snapshot = requireNotNull(partitionStorage(100L, 0L, mapOf(StorageCategory.IMAGES to 100L)))
        compose.setContent {
            val settings = GlassSettings(
                quality = GlassQuality.Performance,
                film = 0f,
                areaModes = mapOf(GlassArea.SettingsCards to mode.value),
            )
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette,
                    typographyOf(Color.White, true, false, FontType.Rubik), CircleShape, CircleShape, CircleShape),
                LocalGlassPreviewSettings provides settings,
            ) {
                Column(Modifier.width(180.dp).background(Color.Black)) {
                    val fill = if (settings.usesGlassMaterial(GlassArea.SettingsCards)) {
                        chartColor.copy(alpha = chartColor.alpha * .68f)
                    } else chartColor
                    Box(Modifier.fillMaxWidth().height(20.dp).testTag("singleRimReference")
                        .glassSettingsCardRim(CircleShape).clip(CircleShape).background(fill))
                    StorageChart(snapshot)
                }
            }
        }

        for (selected in GlassAreaMode.entries) {
            compose.runOnIdle { mode.value = selected }
            val actual = compose.onNodeWithTag("data.storage.chart.bar").captureToImage().toPixelMap()
            val reference = compose.onNodeWithTag("singleRimReference").captureToImage().toPixelMap()
            assertEquals(selected.name, reference.height, actual.height)
            val x = actual.width / 2
            assertPixelColor(selected.name, reference[x, 0], actual[x, 0])
            assertPixelColor(selected.name, reference[x, actual.height - 1], actual[x, actual.height - 1])
        }
    }

    private fun assertPixelColor(mode: String, expected: Color, actual: Color) {
        // Canvas and a composited background can round an 8-bit color channel differently.
        val tolerance = 1f / 255f + 0.00001f
        assertEquals(mode, expected.red, actual.red, tolerance)
        assertEquals(mode, expected.green, actual.green, tolerance)
        assertEquals(mode, expected.blue, actual.blue, tolerance)
        assertEquals(mode, expected.alpha, actual.alpha, tolerance)
    }
}
