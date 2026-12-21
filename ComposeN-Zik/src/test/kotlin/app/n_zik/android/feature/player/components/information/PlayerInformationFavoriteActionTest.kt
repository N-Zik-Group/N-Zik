package app.n_zik.android.feature.player.components.information

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.ripple
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.layout
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.media3.common.Player
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.data.settings.playerControlsTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.glass.policy.GlassContextArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.playback.services.PlayerServiceModern
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertTrue
import org.robolectric.annotation.GraphicsMode
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.lerpTo
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.feedback.glassButtonFeedback
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.actions.GlassStandaloneActionSize
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.material.glassSurfaceTint
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.backdrop.drawing.drawPlainBackdrop
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
class PlayerInformationFavoriteActionTest {
    private val playerFavoritePresentationScenarios by lazy {
        PlayerFavoritePresentationScenarios(
            compose,
            preferences,
            binder,
            nav,
        )
    }

    @get:Rule val compose = createComposeRule()

    @Test fun `favorite samples changing title pixels over its parent but excludes its own foreground`() {
        val titleColor = mutableStateOf(Color.Cyan)
        val showProbe = mutableStateOf(false)
        val mode = mutableStateOf(GlassAreaMode.GlassOnly)
        var renderedParent = Color.Transparent
        compose.setContent { playerFavoritePresentationScenarios.AppearanceProvider {
            val parent = rememberCanvasBackdrop { drawRect(Color.Blue) }
            val settings = GlassSettings(enabled = true, blur = 0f, film = 0f, rim = 0f,
                depth = 0f, amount = 0f, vibrancy = 1f, contextModes = mapOf(
                    GlassContextArea(GlassScope.PlayerFavorite, GlassArea.ActionButtons) to mode.value))
            val parentFilm = glassSurfaceTint(settings).copy(alpha = .7f)
            SideEffect { renderedParent = parentFilm.compositeOver(Color.Blue) }
            CompositionLocalProvider(LocalGlassContainerBackdrop provides parent) {
                PlayerInformationGlassBlock(settings = settings.copy(film = .7f)) {
                    PlayerInformationGlassRegion("title.capture") {
                        PlayerInformationFavoriteBackdrop(active = true, settings = settings) { title, source ->
                            Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) {
                                Box(Modifier.size(100.dp).then(title).drawBehind {
                                    drawRect(titleColor.value, Offset(0f, 40.dp.toPx()), Size(size.width, 20.dp.toPx()))
                                })
                                // This foreground and the heart are siblings of the captured title.
                                Box(Modifier.size(100.dp).background(Color.Green))
                                PlayerInformationFavoriteAction(R.drawable.heart, Color.Red, {}, settings,
                                    ownBackdrop = source)
                                if (showProbe.value) Box(Modifier.size(100.dp).testTag("favorite.source")
                                    .drawPlainBackdrop(requireNotNull(source), { RectangleShape }, effects = {}))
                            }
                        }
                    }
                }
            }
        } }
        fun assertColor(expected: Color, actual: Color) {
            assertEquals(expected.red, actual.red, .03f)
            assertEquals(expected.green, actual.green, .03f)
            assertEquals(expected.blue, actual.blue, .03f)
        }
        for (color in listOf(Color.Cyan, Color.Yellow)) {
            compose.runOnIdle { titleColor.value = color; showProbe.value = false }
            val surface = compose.onNodeWithTag("player.informationFavorite.surface", useUnmergedTree = true)
                .captureToImage().toPixelMap()
            assertColor(color, surface[(surface.width * .15f).toInt(), surface.height / 2])
            compose.runOnIdle { showProbe.value = true }
            val source = compose.onNodeWithTag("favorite.source").captureToImage().toPixelMap()
            assertColor(color, source[source.width / 2, source.height / 2])
            assertColor(renderedParent, source[source.width / 2, source.height / 4])
        }
        for (nativeMode in listOf(GlassAreaMode.ContourOnly, GlassAreaMode.Disabled)) {
            compose.runOnIdle { mode.value = nativeMode }
            val source = compose.onNodeWithTag("favorite.source").captureToImage().toPixelMap()
            assertColor(renderedParent, source[source.width / 2, source.height / 2])
        }
    }

    @Test fun `passive surface overflow survives the favorite feedback canvas`() {
        compose.setContent { playerFavoritePresentationScenarios.AppearanceProvider {
            Box(Modifier.size(80.dp).background(Color.White).testTag("overflow.scene"),
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(48.dp).glassButtonFeedback(MutableInteractionSource(), RoundedCornerShape(16.dp),
                    animateMotion = false, drawHighlight = false, settings = GlassSettings(enabled = true),
                    clipContent = false).drawBehind {
                    drawRect(Color.Red, Offset(-6.dp.toPx(), 0f), Size(size.width + 12.dp.toPx(), size.height))
                })
            }
        } }
        val pixels = compose.onNodeWithTag("overflow.scene").captureToImage().toPixelMap()
        val targetLeft = pixels.width * .2f
        val pixel = pixels[(targetLeft - pixels.width * .04f).toInt(), pixels.height / 2]
        assertTrue("The passive material can paint outside the 48dp feedback shape",
            pixel.red > .9f && pixel.green < .2f && pixel.blue < .2f)
    }
    private val preferences get() = ApplicationProvider.getApplicationContext<Application>().preferences
    private val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
    private val nav = mockk<NavController>(relaxed = true)

    @Before fun setup() {
        preferences.edit().clear().putString(playerControlsTypeKey, PlayerControlsType.Modern.name).commit()
        val player = mockk<Player>(relaxed = true)
        every { binder.player } returns player
        every { player.currentMediaItem } returns null
    }

    @After fun cleanup() {
        preferences.edit().clear().commit()
        unmockkAll()
    }

    @Test fun `favorite keeps shared compact feedback and a real 48dp touch target with material and contour`() {
        val enabled = mutableStateOf(false)
        val mode = mutableStateOf(GlassAreaMode.ContourOnly)
        var clicks = 0
        compose.setContent {
            val shape = RoundedCornerShape(16.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                colorPalette = DefaultDarkColorPalette,
                typography = typographyOf(Color.White, true, false, FontType.Rubik),
                thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
            )) {
                Box(Modifier.size(100.dp).testTag("favorite.scene"), contentAlignment = Alignment.Center) {
                    PlayerInformationFavoriteAction(R.drawable.heart, Color.White, { clicks++ },
                        GlassSettings(enabled = enabled.value, jellyEnabled = false,
                            areaModes = mapOf(GlassArea.ActionButtons to mode.value)))
                }
            }
        }
        for ((glass, treatment) in listOf(false to GlassAreaMode.Disabled,
            true to GlassAreaMode.ContourOnly, true to GlassAreaMode.GlassAndContour)) {
            compose.runOnIdle { enabled.value = glass; mode.value = treatment }
            val action = compose.onNodeWithTag("player.informationFavorite")
                .assertWidthIsEqualTo(GlassStandaloneActionSize).assertHeightIsEqualTo(GlassStandaloneActionSize)
            val scene = compose.onNodeWithTag("favorite.scene")
            val sceneBounds = scene.fetchSemanticsNode().boundsInRoot
            val actionBounds = action.fetchSemanticsNode().boundsInRoot
            val centerInScene = actionBounds.center - sceneBounds.topLeft
            val touchHalfSize = actionBounds.width * (48.dp / GlassStandaloneActionSize) / 2f - 1f
            for (edge in 0..3) {
                val expectedClicks = clicks + 1
                // Inject through the parent, outside the40dp visual canvas, to verify Compose's
                // actual48dp minimum touch expansion rather than a semantic click shortcut.
                scene.performTouchInput {
                    click(centerInScene + when (edge) {
                        0 -> Offset(-touchHalfSize, 0f)
                        1 -> Offset(touchHalfSize, 0f)
                        2 -> Offset(0f, -touchHalfSize)
                        else -> Offset(0f, touchHalfSize)
                    })
                }
                compose.runOnIdle {
                    assertEquals("Each physical48dp edge reaches onClick despite the24dp layout seat: $glass $treatment edge=$edge",
                        expectedClicks, clicks)
                }
            }
            compose.onNodeWithTag("player.informationFavorite.glyph", useUnmergedTree = true)
                .assertWidthIsEqualTo(24.dp).assertHeightIsEqualTo(24.dp)
            val target = compose.onNodeWithTag("player.informationFavorite").fetchSemanticsNode().boundsInRoot
            val glyph = compose.onNodeWithTag("player.informationFavorite.glyph", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            assertEquals(target.center, glyph.center)
            compose.onAllNodes(hasClickAction()).assertCountEquals(1)
            if (glass) compose.onNodeWithTag("player.informationFavorite.surface", useUnmergedTree = true)
                .assertWidthIsEqualTo(GlassStandaloneActionSize).assertHeightIsEqualTo(GlassStandaloneActionSize)
            else compose.onNodeWithTag("player.informationFavorite.surface", useUnmergedTree = true).assertDoesNotExist()
            if (glass) {
                compose.mainClock.autoAdvance = false
                val before = scene.captureToImage().toPixelMap()
                action.performTouchInput { down(center) }
                compose.mainClock.advanceTimeBy(400)
                val held = scene.captureToImage().toPixelMap()
                var inside = 0
                var outside = 0
                for (y in 0 until held.height) for (x in 0 until held.width) {
                    val a = before[x, y]
                    val b = held[x, y]
                    val rgbChange = maxOf(kotlin.math.abs(a.red - b.red), kotlin.math.abs(a.green - b.green),
                        kotlin.math.abs(a.blue - b.blue))
                    if (maxOf(rgbChange, kotlin.math.abs(a.alpha - b.alpha)) <= .025f) continue
                    val point = Offset(x + .5f, y + .5f) + sceneBounds.topLeft
                    if (point.x < actionBounds.left - 1f || point.x > actionBounds.right + 1f ||
                        point.y < actionBounds.top - 1f || point.y > actionBounds.bottom + 1f) outside++
                    else inside++
                }
                assertTrue("A held Glass press really paints inside the shared compact canvas: $treatment", inside > 10)
                assertEquals("The invisible48dp touch extension cannot become a larger Glass bubble: $treatment", 0, outside)
                action.performTouchInput { cancel() }
                compose.mainClock.advanceTimeBy(1600)
                compose.mainClock.autoAdvance = true
            }
        }
        assertEquals(12, clicks)
    }

    @Test fun `actual favorite keeps palette tint at endpoints and only crossfades changed drawables`() {
        val likedAt = mutableStateOf<Long?>(null)
        val fraction = mutableStateOf(0f)
        val default = DefaultDarkColorPalette
        val dynamic = default.copy(accent = Color.Cyan)
        compose.setContent { playerFavoritePresentationScenarios.AppearanceProvider {
            val appearance = LocalAppearance.current
            CompositionLocalProvider(
                LocalAppearance provides appearance.copy(colorPalette = dynamic.lerpTo(default, fraction.value)),
                LocalGlassPreviewSettings provides GlassSettings(enabled = false),
            ) {
                Column(Modifier.requiredWidth(300.dp).background(Color.Black)) {
                    SurfaceForegroundContent(Color.Black) {
                        playerFavoritePresentationScenarios.ActualInformation(essential = false, likedAt = likedAt.value) { }
                    }
                }
            }
        } }
        val glyph = compose.onNodeWithTag("player.informationFavorite.glyph", useUnmergedTree = true)
        val outline = compose.onNodeWithTag("player.favoriteGlyph.${R.drawable.heart_outline}", useUnmergedTree = true)
        val dislike = compose.onNodeWithTag("player.favoriteGlyph.${R.drawable.heart_dislike}", useUnmergedTree = true)
        fun assertTint(expected: Color) {
            val pixels = glyph.captureToImage().toPixelMap()
            assertTrue((0 until pixels.width).any { x -> (0 until pixels.height).any { y ->
                val actual = pixels[x, y]
                abs(actual.red - expected.red) < .03f && abs(actual.green - expected.green) < .03f &&
                    abs(actual.blue - expected.blue) < .03f
            } })
        }
        for (progress in listOf(0f, .95f, 1f, .95f, 0f)) {
            compose.runOnIdle { fraction.value = progress }
            outline.assertExists()
            dislike.assertDoesNotExist()
            assertTint(dynamic.lerpTo(default, progress).favoritesIcon)
        }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle {
            likedAt.value = -1L
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeBy(160)
        outline.assertExists()
        dislike.assertExists()
        compose.mainClock.advanceTimeBy(400)
        outline.assertDoesNotExist()
        dislike.assertExists()
        assertTint(dynamic.red)
        compose.mainClock.autoAdvance = true
    }

    @Test @Config(qualifiers = "w800dp-h1200dp")
    fun `actual explicit badge remains painted outside title clip with marquee enabled and disabled`() {
        val essential = mutableStateOf(true)
        val scrolling = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { playerFavoritePresentationScenarios.AppearanceProvider {
            CompositionLocalProvider(LocalGlassPreviewSettings provides GlassSettings(enabled = true,
                blur = 0f, film = 0f, rim = 0f, depth = 0f, amount = 0f)) {
                // Leave the complete physical drag inside the Android root, otherwise the
                // window cancels the pointer and the spring has already returned at capture.
                Column(Modifier.requiredWidth(400.dp).height(800.dp).background(Color.Black)
                    .testTag("badge.viewport").padding(start = 40.dp, top = 500.dp, end = 40.dp)) {
                    playerFavoritePresentationScenarios.ActualInformation(essential.value, explicit = true, scrolling = scrolling.value) { }
                }
            }
        } }
        for (centered in listOf(true, false)) for (marquee in listOf(false, true)) {
            compose.runOnIdle { essential.value = centered; scrolling.value = marquee }
            compose.mainClock.advanceTimeBy(100)
            // Switching layouts posts a native placement pass; establish the new seat before touch.
            repeat(2) {
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
                compose.onNodeWithTag("badge.viewport").captureToImage()
            }
            val glyph = compose.onNodeWithTag("glass.explicit.glyph", useUnmergedTree = true)
            val coordinates = glyph.fetchSemanticsNode().layoutInfo.coordinates
            val idle = coordinates.localToRoot(Offset.Zero)
            val titleTop = compose.onAllNodesWithText("Title", useUnmergedTree = true)
                .fetchSemanticsNodes().first().boundsInRoot.top
            glyph.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(300)
            // Shared jelly physics damp pointer travel by 0.05; a short drag moves only the
            // transparent drawable padding past the title. Cross the canvas with actual E ink.
            glyph.performTouchInput { moveTo(center + Offset(-45f, -480f), 100) }
            compose.mainClock.advanceTimeBy(600)
            val moved = glyph.fetchSemanticsNode().layoutInfo.coordinates
            val center = moved.localToRoot(Offset(moved.size.width / 2f, moved.size.height / 2f))
            assertTrue("The passive E moves above its native seat: essential=$centered marquee=$marquee idle=$idle held=${moved.localToRoot(Offset.Zero)}",
                moved.localToRoot(Offset.Zero).y < idle.y)
            val viewport = compose.onNodeWithTag("badge.viewport")
            val bounds = viewport.fetchSemanticsNode().boundsInRoot
            val pixels = viewport.captureToImage().toPixelMap()
            val ink = DefaultDarkColorPalette.accent
            var painted = 0
            val half = moved.size.width / 2f
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                val point = Offset(x + .5f, y + .5f) + bounds.topLeft
                if (point.y >= titleTop || kotlin.math.abs(point.x - center.x) > half ||
                    kotlin.math.abs(point.y - center.y) > half) continue
                val pixel = pixels[x, y]
                if (abs(pixel.red - ink.red) < .1f && abs(pixel.green - ink.green) < .1f &&
                    abs(pixel.blue - ink.blue) < .1f) painted++
            }
            assertTrue("The real E glyph paints beyond the title canvas: essential=$centered marquee=$marquee pixels=$painted",
                painted > 2)
            glyph.performTouchInput { cancel() }
            compose.mainClock.advanceTimeBy(1800)
        }
    }

    @Test @Config(qualifiers = "w800dp-h1200dp")
    fun `Essential short title stays centered beside the compact favorite`() {
        compose.setContent { playerFavoritePresentationScenarios.AppearanceProvider {
            CompositionLocalProvider(LocalGlassPreviewSettings provides GlassSettings(enabled = false)) {
                Column(Modifier.requiredWidth(400.dp).testTag("title.viewport")) {
                    playerFavoritePresentationScenarios.ActualInformation(essential = true) { }
                }
            }
        } }
        val viewport = compose.onNodeWithTag("title.viewport").fetchSemanticsNode().boundsInRoot
        val title = compose.onAllNodesWithText("Title", useUnmergedTree = true)
            .fetchSemanticsNodes().first().boundsInRoot
        assertEquals(viewport.center.x, title.center.x, 1f)
    }

    @Test @Config(qualifiers = "w800dp-h1200dp")
    fun `actual information layouts retain full centered favorite through portrait policies`() {
        playerFavoritePresentationScenarios.verifyInformationLayouts()
    }

    @Test @Config(qualifiers = "w800dp-h600dp-land")
    fun `actual information layouts retain full centered favorite through landscape policies`() {
        playerFavoritePresentationScenarios.verifyInformationLayouts()
    }

    @Test fun `material ripple stays centered on the rendered heart in actual Modern information`() {
        playerFavoritePresentationScenarios.verifyNativeRipple(essential = false)
    }

    @Test fun `material ripple stays centered on the rendered heart in actual Essential information`() {
        playerFavoritePresentationScenarios.verifyNativeRipple(essential = true)
    }

}
