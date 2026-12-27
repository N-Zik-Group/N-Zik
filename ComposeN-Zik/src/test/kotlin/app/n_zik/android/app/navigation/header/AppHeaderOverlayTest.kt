package app.n_zik.android.app.navigation.header

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.feature.home.screen.header.SharedHomeHeaderToolbar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppHeaderOverlayTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `the animated header clamps to the status bar while content keeps its original inset`() {
        for ((offset, top) in listOf(0f to 88f, -32f to 56f, -64f to 24f, -160f to 24f)) {
            assertEquals(top, appHeaderOverlayTopPx(64f, 24f, offset), 0f)
            assertEquals(88f, appHeaderContentInsetPx(64f, 24f, false, 1f + offset / 64f), 0f)
            assertEquals(top, appHeaderContentInsetPx(64f, 24f, true, 1f + offset / 64f), 0f)
        }
    }

    @Test fun `header follows consumed travel and only reveals on unconsumed downward drag`() {
        val travel = HeaderScrollTravel()
        assertEquals(0f, travel.delta(-160f, -60f, 0f, 160f, true), 0f)
        assertEquals(-32f, travel.delta(-32f, -60f, 0f, 160f, true), 0f)
        assertEquals(0f, travel.delta(0f, -60f, -32f, 160f, true), 0f)
        assertEquals(40f, travel.delta(0f, 40f, -32f, 160f, true), 0f)
        assertEquals(0f, travel.delta(0f, 40f, 0f, 160f, true), 0f)
        assertEquals(0f, travel.delta(-32f, 0f, 0f, 160f, false), 0f)
    }

    @Test fun `overlay header owns only its visible bounds and the page remains interactive`() {
        val hidden = mutableStateOf(false)
        var headerClicks = 0
        var pageClicks = 0
        compose.setContent {
            AppHeaderOverlay(
                modifier = Modifier.size(300.dp, 400.dp).testTag("scene"),
                header = {
                    Box(Modifier.offset { IntOffset(0, if (hidden.value) -64.dp.roundToPx() else 0) }
                        .fillMaxWidth().height(64.dp).testTag("header")
                        .clickable { headerClicks++ })
                },
            ) {
                Box(Modifier.fillMaxSize().testTag("page").clickable { pageClicks++ })
            }
        }
        compose.onNodeWithTag("header").assertHeightIsEqualTo(64.dp)
        // The overlay owns no Scaffold slot: the page always measures to the entire scene.
        compose.onNodeWithTag("page").assertHeightIsEqualTo(400.dp)
        compose.onNodeWithTag("scene").performTouchInput { click(Offset(center.x, height * .08f)) }
        compose.onNodeWithTag("scene").performTouchInput { click(center) }
        compose.runOnIdle {
            assertEquals(1, headerClicks)
            assertEquals(1, pageClicks)
            hidden.value = true
        }
        compose.onNodeWithTag("page").assertHeightIsEqualTo(400.dp)
        compose.onNodeWithTag("scene").performTouchInput { click(Offset(center.x, height * .08f)) }
        compose.runOnIdle {
            assertEquals(1, headerClicks)
            assertEquals(2, pageClicks)
        }
    }

    @Test fun `captured toolbar draws above the glass and receives taps in its original position`() {
        var taps = 0
        compose.setContent {
            val toolbar = rememberLayerBackdrop()
            AppHeaderOverlay(
                modifier = Modifier.size(200.dp, 160.dp).testTag("scene"),
                header = {},
                topContentCover = {
                    Box(Modifier.fillMaxWidth().height(100.dp).background(Color.Red))
                    SharedHomeHeaderToolbar({ toolbar })
                },
            ) {
                Box(Modifier.fillMaxSize().background(Color.Yellow)) {
                    Box(Modifier.offset(y = 40.dp).fillMaxWidth().height(32.dp)
                        .layerBackdrop(toolbar, drawOnScreen = false)
                        .background(Color.Green)
                        .clickable { taps++ })
                }
            }
        }
        val scene = compose.onNodeWithTag("scene")
        val pixels = scene.captureToImage().toPixelMap()
        assertEquals(Color.Red, pixels[100, 20])
        assertEquals(Color.Green, pixels[100, 55])
        assertEquals(Color.Yellow, pixels[100, 130])
        scene.performTouchInput { click(Offset(center.x, height * .34f)) }
        compose.runOnIdle { assertEquals(1, taps) }
    }

    @Test fun `top chrome covers scrolling rows and clips the departing header`() {
        val navTop = mutableStateOf(60)
        compose.setContent {
            AppHeaderOverlay(
                modifier = Modifier.size(200.dp, 160.dp).testTag("topScene"),
                headerClipBottomPx = { navTop.value },
                header = { Box(Modifier.fillMaxWidth().height(80.dp).background(Color.Green)) },
                navigation = {
                    Box(Modifier.offset { IntOffset(0, navTop.value) }
                        .fillMaxWidth().height(40.dp).background(Color.Blue))
                },
                topContentCover = {
                    Box(Modifier.fillMaxWidth().height(110.dp).background(Color.Red))
                },
            ) {
                Box(Modifier.fillMaxSize().background(Color.Yellow))
            }
        }
        fun pixel(y: Int) = compose.onNodeWithTag("topScene").captureToImage().toPixelMap()[100, y]
        assertEquals(Color.Green, pixel(20))
        assertEquals(Color.Blue, pixel(70))
        assertEquals(Color.Red, pixel(105))
        assertEquals(Color.Yellow, pixel(130))
        compose.runOnIdle { navTop.value = 30 }
        assertEquals(Color.Green, pixel(20))
        assertEquals(Color.Blue, pixel(40))
        assertEquals(Color.Red, pixel(105))
    }
}
