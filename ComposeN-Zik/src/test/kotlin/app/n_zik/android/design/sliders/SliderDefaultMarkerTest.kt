package app.n_zik.android.design.sliders

import android.app.Application
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SliderDefaultMarkerTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun onlyTheDefaultChangesPixelsAndEndMarkersMirrorWithDirection() {
        val default = mutableStateOf<Float?>(null)
        val stepSize = mutableFloatStateOf(0f)
        val direction = mutableStateOf(LayoutDirection.Ltr)
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides Appearance(
                    colorPalette = DefaultDarkColorPalette,
                    typography = Typography.fallback,
                    thumbnailShape = CircleShape,
                    uiRoundnessShape = CircleShape,
                    artistThumbnailShape = CircleShape,
                ),
                LocalLayoutDirection provides direction.value,
            ) {
                Slider(
                    state = 25f,
                    setState = {},
                    stepSize = stepSize.floatValue,
                    defaultValue = default.value,
                    modifier = Modifier.width(220.dp).testTag("slider"),
                )
            }
        }

        fun screenshot() = compose.onNodeWithTag("slider").captureToImage()
        val continuous = screenshot()
        compose.runOnIdle { stepSize.floatValue = 10f }
        val stepped = screenshot()
        assertTrue("step size alone should not draw ticks", changedColumns(continuous, stepped).isEmpty())

        compose.runOnIdle { default.value = 50f }
        val middle = changedColumns(stepped, screenshot())
        assertTrue("exactly one continuous mark", middle.isNotEmpty() && middle.size == middle.last() - middle.first() + 1)
        assertEquals(stepped.width / 2f, (middle.first() + middle.last() + 1) / 2f, 1f)

        compose.runOnIdle { default.value = 100f }
        val right = changedColumns(stepped, screenshot())
        assertTrue("end marker is visible inside the track", right.isNotEmpty() && right.first() > stepped.width * .9f)
        assertTrue(right.last() < stepped.width - 1)

        compose.runOnIdle {
            direction.value = LayoutDirection.Rtl
            default.value = null
        }
        val rtl = screenshot()
        compose.runOnIdle { default.value = 100f }
        val left = changedColumns(rtl, screenshot())
        assertTrue("the RTL end marker remains within the opposite edge", left.isNotEmpty() && left.first() > 0)
        assertEquals(right.size, left.size)
        assertEquals((rtl.width - 1 - right.last()).toFloat(), left.first().toFloat(), 1f)
    }

    private fun changedColumns(before: ImageBitmap, after: ImageBitmap): List<Int> {
        val original = before.toPixelMap()
        val changed = after.toPixelMap()
        return (0 until before.width).filter { x -> (0 until before.height).any { y -> original[x, y] != changed[x, y] } }
    }
}
