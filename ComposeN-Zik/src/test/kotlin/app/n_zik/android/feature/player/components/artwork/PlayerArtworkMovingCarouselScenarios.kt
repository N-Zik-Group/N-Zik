package app.n_zik.android.feature.player.components.artwork

import kotlin.math.abs

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

internal class PlayerArtworkMovingCarouselScenarios(
    private val spacedCarouselColors: List<Color>,
    private val compose: ComposeContentTestRule,
) {

    fun `spaced carousel extends crossing covers only inside the shadow band during scroll`() {
        lateinit var pager: PagerState
        lateinit var scope: CoroutineScope
        compose.setContent {
            pager = rememberPagerState(initialPage = 2) { spacedCarouselColors.size }
            scope = rememberCoroutineScope()
            ArtworkCarouselFixture(spacedCarouselColors, pager)
        }
        fun screenshot() = compose.onNodeWithTag("moving.carousel").captureToImage().toPixelMap()
        fun assertOutsideBand(pixels: PixelMap) {
            for (y in listOf(90, 107, 412, 430)) {
                assertEquals("No artwork can paint beyond the 32 dp shadow band", Color.White, pixels[160, y])
            }
        }
        fun assertNeutral(pixel: Color) {
            assertEquals("Overflow has no colored artwork here", pixel.red, pixel.green, .01f)
            assertEquals("Overflow has no colored artwork here", pixel.red, pixel.blue, .01f)
        }
        fun assertIdle(pixels: PixelMap) {
            for (y in listOf(129, 390)) assertNeutral(pixels[160, y])
            assertOutsideBand(pixels)
        }
        fun assertCrossingCovers(pixels: PixelMap, movingForward: Boolean) {
            val upper = pixels[160, 129]
            val lower = pixels[160, 390]
            if (movingForward) {
                assertTrue("Blue artwork continues above the pager", upper.blue - upper.red > .18f)
                assertTrue("Green artwork continues below the pager", lower.green - lower.red > .18f)
                assertTrue("The next cover still enters the pager",
                    pixels[160, 345].green - pixels[160, 345].red > .5f)
            } else {
                assertTrue("Red artwork continues above the pager", upper.red - upper.green > .18f)
                assertTrue("Blue artwork continues below the pager", lower.blue - lower.red > .18f)
                assertTrue("The previous cover still enters the pager",
                    pixels[160, 165].red - pixels[160, 165].green > .5f)
            }
            for ((edgeY, outerY) in listOf(139 to 129, 380 to 390)) {
                val edge = pixels[160, edgeY]
                val outer = pixels[160, outerY]
                val edgeLightness = minOf(edge.red, edge.green, edge.blue)
                val outerLightness = minOf(outer.red, outer.green, outer.blue)
                assertEquals("The shadow band uses the configured fade at y=$edgeY", .60f, edgeLightness, .05f)
                assertTrue("The cover fades toward the outside of the band", outerLightness > edgeLightness + .06f)
            }
        }
        assertIdle(screenshot())
        for (offset in listOf(.4f, -.4f, .15f)) {
            val motion = compose.runOnIdle {
                scope.launch {
                    pager.scroll {
                        scrollBy(offset * (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing))
                        awaitCancellation()
                    }
                }
            }
            try {
                compose.waitForIdle()
                compose.runOnIdle {
                    assertTrue(pager.isScrollInProgress)
                    assertEquals(offset, pager.currentPageOffsetFraction, .01f)
                }
                val pixels = screenshot()
                if (offset == .15f) {
                    compose.runOnIdle {
                        val layout = pager.layoutInfo
                        val incomingPage = layout.visiblePagesInfo.single { it.index == 3 }
                        assertEquals("The raw incoming page has about 11 px inside the pager",
                            (layout.pageSize - 11).toFloat(), incomingPage.offset.toFloat(), 1f)
                    }
                    assertNeutral(pixels[160, 400])
                } else {
                    assertCrossingCovers(pixels, movingForward = offset > 0f)
                }
                assertOutsideBand(pixels)
            } finally {
                compose.runOnIdle { motion.cancel() }
            }
            compose.waitForIdle()
            compose.runOnIdle {
                assertFalse(pager.isScrollInProgress)
                assertEquals(offset, pager.currentPageOffsetFraction, .01f)
            }
            assertIdle(screenshot())
            compose.runOnIdle { scope.launch { pager.scrollToPage(2) } }
            compose.waitForIdle()
            assertIdle(screenshot())
        }
    }

    fun `centered spaced neighbors taper artwork and shadow together at both protected edges`() {
        lateinit var pager: PagerState
        lateinit var scope: CoroutineScope
        var informationTop by mutableStateOf(540.dp)
        var fadeEnabled by mutableStateOf(false)
        compose.setContent {
            pager = rememberPagerState(initialPage = 2) { spacedCarouselColors.size }
            scope = rememberCoroutineScope()
            ArtworkCarouselFixture(
                spacedCarouselColors,
                pager = pager,
                viewportHeight = 400.dp,
                informationTop = informationTop,
                fadeEnabled = fadeEnabled,
            )
        }

        assertSettledNeighbors(pager)

        compose.runOnIdle { informationTop = 580.dp }
        assertFreeEdge()

        compose.runOnIdle { informationTop = 540.dp }
        for (offset in listOf(.25f, -.25f)) {
            val motion = compose.runOnIdle {
                scope.launch {
                    pager.scroll {
                        scrollBy(offset * (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing))
                        awaitCancellation()
                    }
                }
            }
            try {
                assertMovingTaper(offset) { fadeEnabled = it }
            } finally {
                compose.runOnIdle { motion.cancel() }
            }
            compose.runOnIdle { scope.launch { pager.scrollToPage(2) } }
            compose.waitForIdle()
        }
    }

    private fun assertSettledNeighbors(
        pager: PagerState,
    ) {
        val settled = screenshot()
        compose.runOnIdle {
            assertFalse(pager.isScrollInProgress)
            assertEquals(2, pager.currentPage)
            assertEquals(0f, pager.currentPageOffsetFraction, .01f)
            assertEquals(80, pager.layoutInfo.beforeContentPadding)
            assertEquals(80, pager.layoutInfo.afterContentPadding)
        }
        assertTrue("The lower neighbor is visible at rest", green(settled[160, 531]) > .45f)
        assertTrue("The lower neighbor fades within its protected edge", green(settled[160, 539]) in .01f..0.15f)
        val shadow = settled[262, 531]
        assertNeutral(shadow)
        assertTrue("The neighboring cover still casts a side shadow", shadow.red < .98f)
        assertTrue("The same edge tapers the side shadow", settled[262, 539].red > shadow.red)
        assertEquals(Color.White, settled[160, 540])
        assertEquals(Color.White, settled[262, 541])
        assertEquals(Color.Magenta, settled[160, 554])
        assertEquals(Color.Blue, settled[160, 340])
    }

    private fun assertFreeEdge(

    ) {
        val withSpace = screenshot()
        val insideGreen = green(withSpace[160, 539])
        val outsideGreen = green(withSpace[160, 540])
        assertTrue("Artwork joins across the pager edge with room (inside=$insideGreen, outside=$outsideGreen)",
            abs(insideGreen - outsideGreen) < .08f && outsideGreen > .5f)
        assertTrue("Artwork tapers before the old shadow allowance ends", green(withSpace[160, 570]) < .2f)
        for (x in listOf(58, 160, 262)) {
            assertEquals("No artwork or shadow remains outside the allowance", Color.White, withSpace[x, 572])
        }
        for (y in 140 until 572) {
            val pixel = withSpace[160, y]
            assertFalse("A detached prefetched page cannot replay yellow or cyan artwork",
                pixel.green > .75f && ((pixel.red > .75f && pixel.blue < .65f) ||
                    (pixel.blue > .75f && pixel.red < .65f)))
        }
    }

    private fun assertMovingTaper(
        offset: Float,
        setFade: (Boolean) -> Unit,
    ) {
        val inside = if (offset > 0) 527 else 152
        val edge = if (offset > 0) 539 else 140
        val outside = if (offset > 0) 540 else 139
        val saturation = if (offset > 0) ::green else ::red
        for (enabled in listOf(false, true)) {
            compose.runOnIdle { setFade(enabled) }
            val pixels = screenshot()
            assertTrue("The neighbor continues to the taper during a page transition",
                saturation(pixels[160, inside]) > .1f)
            assertTrue("The protected-edge taper stays smooth with fade enabled or disabled",
                saturation(pixels[160, edge]) < saturation(pixels[160, inside]) * .3f)
            assertEquals(Color.White, pixels[160, outside])
        }
    }

    private fun screenshot() = compose.onNodeWithTag("moving.carousel").captureToImage().toPixelMap()
    private fun green(pixel: Color) = pixel.green - pixel.red
    private fun red(pixel: Color) = pixel.red - pixel.green
    private fun assertNeutral(pixel: Color) {
        assertEquals(pixel.red, pixel.green, .01f)
        assertEquals(pixel.red, pixel.blue, .01f)
    }

}
