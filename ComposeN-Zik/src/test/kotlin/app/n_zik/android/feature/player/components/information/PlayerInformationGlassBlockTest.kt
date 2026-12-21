package app.n_zik.android.feature.player.components.information

import android.app.Application
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.feature.player.components.timeline.PlayerQueueDurationGlass
import app.n_zik.android.feature.player.components.timeline.PlayerSkipTimeGlass
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.glassEnabledKey
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultLightColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.policy.LocalGlassOpticsEnabled
import app.n_zik.android.design.glass.policy.LocalGlassUnderlayCovered
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowView

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerInformationGlassBlockTest {
    private val playerInformationGlassGeometryScenarios by lazy {
        PlayerInformationGlassGeometryScenarios(
            compose,
        )
    }

    @get:Rule(order = 0) val nativeTraversals = object : ExternalResource() {
        override fun before() {
            if (Build.VERSION.SDK_INT >= 33) ShadowView.setUseRealDrawTraversals(true)
        }

        override fun after() {
            if (Build.VERSION.SDK_INT >= 33) ShadowView.setUseRealDrawTraversals(false)
        }
    }
    @get:Rule(order = 1) val compose = createComposeRule()

    @org.junit.Before fun enableGlassFixture() {
        ApplicationProvider.getApplicationContext<Application>().preferences.edit()
            .clear().putBoolean(glassEnabledKey, true).commit()
    }

    @org.junit.After fun resetPreferences() {
        ApplicationProvider.getApplicationContext<Application>().preferences.edit().clear().commit()
    }

    @Test fun `information scrim renders below the fallback film and behind plain text`() {
        val enabled = mutableStateOf(false)
        val scrim = Color.White.copy(alpha = .45f)
        var film = Color.Transparent
        compose.setContent {
            val settings = GlassSettings(enabled = enabled.value, film = .55f, rim = 0f)
            val shape = RoundedCornerShape(16.dp)
            val palette = DefaultLightColorPalette
            CompositionLocalProvider(
                LocalAppearance provides Appearance(palette,
                    typographyOf(palette.text, true, false, FontType.Rubik), shape, shape, shape),
                LocalGlassContainerBackdrop provides null,
            ) {
                film = glassFilmColor(settings.forArea(GlassArea.ActionButtons), null, menu = false)
                Box(Modifier.background(Color.Black).testTag("contrast-artwork")) {
                    SurfaceForegroundContent(scrim.compositeOver(Color.Black), scrim) {
                        PlayerInformationGlassBlock(settings = settings, landscape = false) {
                            PlayerInformationGlassRegion("info") { Box(Modifier.size(120.dp, 70.dp)) }
                        }
                    }
                }
            }
        }
        fun checkCenterColor(expected: Color) {
            val pixels = compose.onNodeWithTag("contrast-artwork").captureToImage().toPixelMap()
            val actual = pixels[pixels.width / 2, pixels.height / 2]
            assertEquals(expected.red, actual.red, .02f)
            assertEquals(expected.green, actual.green, .02f)
            assertEquals(expected.blue, actual.blue, .02f)
        }
        val scrimmed = scrim.compositeOver(Color.Black)
        checkCenterColor(scrimmed)
        compose.runOnIdle { enabled.value = true }
        compose.waitForIdle()
        checkCenterColor(film.compositeOver(scrimmed))
    }

    @Test @Config(qualifiers = "w800dp-h1200dp")
    fun `one material preserves native bounds and actions at both widths and swapped placements`() =
        playerInformationGlassGeometryScenarios.`one material preserves native bounds and actions at both widths and swapped placements`()

    @Test fun `outer material has equal ten dp outsets without moving content`() =
        playerInformationGlassGeometryScenarios.`outer material has equal ten dp outsets without moving content`()

    @Test @Config(qualifiers = "w800dp-h1200dp")
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun `real native timeline and timestamps retain full rectangles through block and glass toggles`() =
        playerInformationGlassGeometryScenarios.`real native timeline and timestamps retain full rectangles through block and glass toggles`()

    @Test @Config(qualifiers = "w800dp-h1200dp")
    fun `outer padding follows visible inner capsules rather than their smaller layout slots`() =
        playerInformationGlassGeometryScenarios.`outer padding follows visible inner capsules rather than their smaller layout slots`()

    @Test fun `hidden regions clear stale bounds and all area policies retain native footprint`() {
        val info = mutableStateOf(true)
        val seek = mutableStateOf(true)
        val mode = mutableStateOf(GlassAreaMode.GlassAndContour)
        compose.setContent { playerInformationGlassGeometryScenarios.AppearanceProvider {
            PlayerInformationGlassBlock(settings = GlassSettings(enabled = true,
                areaModes = mapOf(GlassArea.ActionButtons to mode.value))) {
                Column {
                    if (info.value) PlayerInformationGlassRegion("info") { Box(Modifier.size(200.dp, 40.dp)) }
                    Spacer(Modifier.height(40.dp))
                    if (seek.value) PlayerInformationGlassRegion("seek") { Box(Modifier.size(200.dp, 35.dp).testTag("seek")) }
                }
            }
        } }
        val full = compose.onNodeWithTag("player.informationBlock.surface").fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { info.value = false }
        val short = compose.onNodeWithTag("player.informationBlock.surface").fetchSemanticsNode().boundsInRoot
        assertTrue(short.height < full.height)
        val seekBounds = compose.onNodeWithTag("seek").fetchSemanticsNode().boundsInRoot
        for (policy in GlassAreaMode.entries) {
            compose.runOnIdle { mode.value = policy }
            assertEquals(seekBounds, compose.onNodeWithTag("seek").fetchSemanticsNode().boundsInRoot)
        }
        compose.runOnIdle { mode.value = GlassAreaMode.GlassAndContour; seek.value = false }
        val emptySurface = compose.onNodeWithTag("player.informationBlock.surface")
        emptySurface.assertIsNotDisplayed()
        assertEquals(0f, emptySurface.fetchSemanticsNode().boundsInRoot.width, 0f)
        assertEquals(0f, emptySurface.fetchSemanticsNode().boundsInRoot.height, 0f)
    }

    @Test fun `plate samples child free player source with global optics and modal gates`() {
        val scene = mutableStateOf(Color.Red)
        val optical = mutableStateOf(true)
        val covered = mutableStateOf(false)
        compose.setContent { playerInformationGlassGeometryScenarios.AppearanceProvider {
            val backdrop = rememberCanvasBackdrop { drawRect(scene.value) }
            val unrelated = rememberCanvasBackdrop { drawRect(Color.Green) }
            CompositionLocalProvider(LocalGlassContainerBackdrop provides backdrop,
                LocalGlassBackdrop provides unrelated, LocalGlassOpticsEnabled provides optical.value,
                LocalGlassUnderlayCovered provides covered.value) {
                Box(Modifier.size(300.dp).background(Color.Black).testTag("scene")) {
                    PlayerInformationGlassBlock(settings = GlassSettings(enabled = true, film = 0f)) {
                        PlayerInformationGlassRegion("info") { Box(Modifier.size(240.dp, 120.dp)) }
                    }
                }
            }
        } }
        fun pixel() = compose.onNodeWithTag("scene").captureToImage().toPixelMap().let { it[80, 60] }
        val red = pixel()
        assertTrue(red.red > red.blue && red.red > red.green)
        compose.runOnIdle { scene.value = Color.Blue }
        val blue = pixel()
        assertTrue(blue.blue > blue.red && blue.blue > blue.green)
        compose.runOnIdle { optical.value = false }
        val gated = pixel()
        assertTrue(gated.blue < blue.blue)
        compose.runOnIdle { optical.value = true; covered.value = true }
        assertEquals(gated, pixel())
    }

    // Nested material pixels require Robolectric's real drawing traversal, available from API 33.
    @Test @Config(sdk = [35])
    fun `information children reflect the rendered surrounding plate and its live film updates`() {
        val headerEnabled = mutableStateOf(false)
        val headerFilm = mutableStateOf(.5f)
        compose.setContent { playerInformationGlassGeometryScenarios.AppearanceProvider {
            val source = rememberCanvasBackdrop { drawRect(Color.Blue) }
            val child = GlassSettings(enabled = true, blur = 0f, film = .5f, rim = 0f,
                amount = 0f, depth = 0f, vibrancy = 1f)
            CompositionLocalProvider(LocalGlassContainerBackdrop provides source, LocalGlassBackdrop provides source) {
                Box(Modifier.size(300.dp).background(Color.Blue).testTag("information.scene")) {
                    PlayerInformationGlassBlock(
                        Modifier.padding(30.dp),
                        settings = child.copy(enabled = headerEnabled.value, film = headerFilm.value),
                    ) {
                        PlayerInformationGlassRegion("material.regression") {
                            Column(Modifier.size(220.dp, 240.dp)) {
                                PlayerQueueDurationGlass(child) { Box(Modifier.size(60.dp, 20.dp)) }
                                Spacer(Modifier.height(16.dp))
                                PlayerSkipTimeGlass(child) { Box(Modifier.size(20.dp)) }
                                Spacer(Modifier.height(16.dp))
                                PlayerInfoGlassRail(true, child) {
                                    Box(Modifier.size(60.dp, 40.dp)) {
                                        Box(Modifier.size(8.dp).albumIconBounds())
                                        Box(Modifier.offset(y = 32.dp).size(8.dp).artistIconBounds())
                                    }
                                }
                                Spacer(Modifier.height(24.dp))
                                PlayerInformationFavoriteBackdrop(true, child) { title, favoriteSource ->
                                    Box(Modifier.size(100.dp, 60.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                                        Box(Modifier.size(100.dp, 20.dp).then(title).background(Color.Red.copy(alpha = .5f)))
                                        PlayerInformationFavoriteAction(R.drawable.heart, Color.Transparent, {}, child,
                                            ownBackdrop = favoriteSource)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } }
        val tags = listOf("player.queueDuration.material", "player.skipTime.material",
            "player.infoRail.surface", "player.informationFavorite.surface")
        fun centers(): List<Color> {
            // Draw the exporting plate and its consumers together, in their actual paint order.
            val scene = compose.onNodeWithTag("information.scene")
            val bounds = scene.fetchSemanticsNode().boundsInRoot
            val pixels = scene.captureToImage().toPixelMap()
            return tags.map { tag ->
                val center = compose.onNodeWithTag(tag, useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInRoot.center - bounds.topLeft
                pixels[center.x.toInt(), center.y.toInt()]
            }
        }
        val withoutPlate = centers()
        var previous = withoutPlate
        for (film in listOf(.5f, .9f)) {
            compose.runOnIdle { headerEnabled.value = true; headerFilm.value = film }
            compose.onNodeWithTag("player.informationBlock.surface").assertIsDisplayed()
            val current = centers()
            for (index in 1..2) {
                val other = current[index]
                val time = current[0]
                val difference = kotlin.math.abs(time.red - other.red) +
                    kotlin.math.abs(time.green - other.green) + kotlin.math.abs(time.blue - other.blue)
                assertTrue("${tags[index]} must use the same glass film as the queue duration: time=$time other=$other", difference < .04f)
            }
            current.zip(previous).forEachIndexed { index, (actual, expected) ->
                val difference = kotlin.math.abs(expected.red - actual.red) +
                    kotlin.math.abs(expected.green - actual.green) + kotlin.math.abs(expected.blue - actual.blue)
                assertTrue("${tags[index]} must reflect the changed parent plate film=$film: before=$expected after=$actual", difference > .025f)
            }
            previous = current
        }
    }

    @Test @Config(qualifiers = "w800dp-h1200dp")
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    fun `actual metadata preserves native sibling flow for all sizes and both orientation widths`() =
        playerInformationGlassGeometryScenarios.`actual metadata preserves native sibling flow for all sizes and both orientation widths`()

    @Test @Config(qualifiers = "w1000dp-h500dp-land")
    fun `landscape information fits the original rail across timeline sizes and appearances`() =
        playerInformationGlassGeometryScenarios.`landscape information fits the original rail across timeline sizes and appearances`()

}
