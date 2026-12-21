package app.n_zik.android.feature.player.components.artwork

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.PlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.playerTransportGeometryHost
import app.n_zik.android.feature.player.components.layout.PlayerLowerContentViewport
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography

internal class PlayerArtworkHostedOverlayScenarios(
    private val compose: ComposeContentTestRule,
    private val spacedCarouselColors: List<Color>,
) {

    fun exerciseHostedOverlay(
        initialVisibility: PlayerCoverOverlayVisibility,
        overlapping: Boolean = false,
    ) {
        lateinit var pager: PagerState
        lateinit var scope: CoroutineScope
        var visibility by mutableStateOf(initialVisibility)
        var overlayAttached = false
        val geometry = PlayerCarouselGeometry(240.dp, 0.dp, if (overlapping) (-50).dp else 30.dp)
        assertEquals(overlapping, geometry.hasArtworkStackOverlap(ThumbnailType.Modern))
        compose.setContent {
            pager = rememberPagerState(initialPage = 2) { spacedCarouselColors.size }
            scope = rememberCoroutineScope()
            ArtworkCarouselFixture(spacedCarouselColors, pager, visibility, geometry) { overlayAttached = it }
        }
        compose.waitForIdle()
        val motion = compose.runOnIdle {
            scope.launch {
                pager.scroll {
                    scrollBy(.4f * (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing))
                    awaitCancellation()
                }
            }
        }
        try {
            compose.runOnIdle {
                assertTrue(pager.isScrollInProgress)
                assertEquals(.4f, pager.currentPageOffsetFraction, .01f)
            }
            fun screenshot() = compose.onNodeWithTag("moving.carousel").captureToImage().toPixelMap()
            fun assertOverlayClipped(pixels: PixelMap) {
                val above = pixels[160, 129]
                val below = pixels[160, 390]
                assertEquals("The hosted page leaves only a neutral shadow above the pager", above.red, above.green, .01f)
                assertEquals("The hosted page leaves only a neutral shadow above the pager", above.red, above.blue, .01f)
                assertTrue("The neighboring artwork still crosses the lower edge", below.green - below.red > .18f)
            }
            val visible = screenshot()
            assertTrue("The hosted overlay paints inside the viewport", visible[160, 180].red > .85f)
            assertOverlayClipped(visible)

            compose.mainClock.autoAdvance = false
            compose.runOnIdle { visibility = PlayerCoverOverlayVisibility(lyrics = false, visualizer = false) }
            compose.mainClock.advanceTimeBy(96L)
            assertOverlayClipped(screenshot())
            compose.runOnIdle { assertTrue("The overlay is still in its exit transition", overlayAttached) }
            if (initialVisibility.visualizer) {
                compose.mainClock.advanceTimeBy(256L)
                assertOverlayClipped(screenshot())
                compose.runOnIdle { assertTrue("The visualizer retains its longer exit", overlayAttached) }
            }

            compose.mainClock.advanceTimeBy(1_000L)
            val finished = screenshot()
            val inside = finished[160, 180]
            val above = finished[160, 129]
            assertTrue("The overlay has left the selected blue artwork", inside.blue - inside.red > .5f)
            assertTrue("The artwork overflows again while the same drag is in progress", above.blue - above.red > .18f)
            compose.runOnIdle {
                assertFalse("The hosted overlay was disposed after its exit", overlayAttached)
                assertTrue(pager.isScrollInProgress)
            }
        } finally {
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { motion.cancel() }
        }
    }
}

@Composable
internal fun ArtworkCarouselFixture(
    spacedCarouselColors: List<Color>,
    pager: PagerState,
    visibility: PlayerCoverOverlayVisibility = PlayerCoverOverlayVisibility(lyrics = false, visualizer = false),
    geometry: PlayerCarouselGeometry = PlayerCarouselGeometry(240.dp, 0.dp, 30.dp),
    viewportHeight: Dp = geometry.pageSize,
    informationTop: Dp? = null,
    fadeEnabled: Boolean = true,
    onOverlayAttached: (Boolean) -> Unit = {},
) {
    val shape = RoundedCornerShape(16.dp)
    val overflow = rememberPlayerArtworkShadowOverflow()
    CompositionLocalProvider(
        LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape),
        LocalGlassPreviewSettings provides GlassSettings(enabled = false),
        LocalPlayerTransportGeometry provides remember { PlayerTransportGeometry() },
    ) {
        val protected = informationTop != null
        Box(Modifier.size(320.dp, if (protected) 640.dp else 520.dp)
            .background(Color.White).testTag("moving.carousel")
            .playerTransportGeometryHost()
            .playerArtworkShadowOverflow(overflow, protectCarouselEdges = protected, portrait = protected)) {
            Box(Modifier.align(Alignment.TopCenter).offset(y = 140.dp).size(240.dp, viewportHeight)
                .playerArtworkOverflowViewport(overflow)) {
                val centering = (viewportHeight - geometry.pageSize) / 2
                VerticalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize().playerArtworkOverflowFade(overflow, fadeEnabled, .25f),
                    pageSize = PageSize.Fixed(geometry.pageSize),
                    pageSpacing = geometry.pageSpacing,
                    contentPadding = PaddingValues(vertical = centering),
                    beyondViewportPageCount = 2,
                ) { page ->
                    PlayerCoverOverlayHost(
                        visibility = if (page == 2) visibility
                        else PlayerCoverOverlayVisibility(lyrics = false, visualizer = false),
                        coverModifier = playerCarouselCoverModifier(
                            pagerState = pager,
                            page = page,
                            geometry = geometry,
                            carousel = true,
                            thumbnailType = ThumbnailType.Modern,
                            showCoverThumbnailAnimation = false,
                            shadowOverflow = overflow,
                            onTap = {},
                            onLongClick = {},
                        ),
                        artwork = { Box(Modifier.fillMaxSize().background(spacedCarouselColors[page])) },
                        lyrics = { OverlayPaint(Color.Magenta, onOverlayAttached) },
                        visualizer = { OverlayPaint(Color.Yellow, onOverlayAttached) },
                    )
                }
            }
            if (informationTop != null) {
                Column(Modifier.align(Alignment.TopCenter).offset(y = informationTop)) {
                    PlayerLowerContentViewport {
                        Box(Modifier.size(120.dp, 12.dp))
                        Box(Modifier.size(120.dp, 6.dp).background(Color.Magenta))
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayPaint(color: Color, onAttached: (Boolean) -> Unit) {
    DisposableEffect(Unit) {
        onAttached(true)
        onDispose { onAttached(false) }
    }
    Box(Modifier.fillMaxSize().background(color))
}
