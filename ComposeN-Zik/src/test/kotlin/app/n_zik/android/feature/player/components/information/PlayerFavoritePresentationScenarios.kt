package app.n_zik.android.feature.player.components.information

import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavController
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.data.models.ui.UiMedia
import app.n_zik.android.feature.player.screen.components.controls.InfoAlbumAndArtistEssential
import app.n_zik.android.feature.player.screen.components.controls.InfoAlbumAndArtistModern
import app.n_zik.android.data.settings.playerControlsTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.glass.policy.GlassContextArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.playback.services.PlayerServiceModern
import org.junit.Assert.assertTrue
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.TimeUnit
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.actions.GlassStandaloneActionSize
import org.junit.Assert.assertEquals
import kotlin.math.abs
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import android.content.SharedPreferences

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
internal class PlayerFavoritePresentationScenarios(
    private val compose: ComposeContentTestRule,
    private val preferences: SharedPreferences,
    private val binder: PlayerServiceModern.Binder,
    private val nav: NavController,
) {

    fun verifyInformationLayouts() {
        val viewportWidth = mutableStateOf(300.dp)
        val essential = mutableStateOf(false)
        val glass = mutableStateOf(false)
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        var collapses = 0
        compose.setContent { AppearanceProvider {
            val settings = GlassSettings(enabled = glass.value, contextModes = mapOf(
                GlassContextArea(GlassScope.PlayerFavorite, GlassArea.ActionButtons) to mode.value,
                GlassContextArea(GlassScope.PlayerInformation, GlassArea.ActionButtons) to GlassAreaMode.Disabled,
                GlassContextArea(GlassScope.PlayerTransport, GlassArea.ActionButtons) to GlassAreaMode.Disabled,
            ))
            CompositionLocalProvider(LocalGlassPreviewSettings provides settings, LocalContentColor provides Color.White) {
                Column(Modifier.requiredWidth(viewportWidth.value).background(Color.Black)
                    .testTag("information.viewport").padding(20.dp)) {
                    PlayerInformationGlassBlock {
                        PlayerInformationGlassRegion("info", vertical = essential.value, horizontalContentInset = 10.dp) {
                            ActualInformation(essential.value) { collapses++ }
                        }
                    }
                }
            }
        } }
        for (w in listOf(300.dp, 560.dp)) for (centered in listOf(false, true)) {
            compose.runOnIdle {
                viewportWidth.value = w; essential.value = centered; glass.value = false
                preferences.edit().putString(playerControlsTypeKey, PlayerControlsType.Essential.name).commit()
            }
            // The original24dp heart never exceeded the natural title row. The real layout with
            // that action absent is an independent baseline for the original metadata spacing.
            fun metadataCenter(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true)
                .fetchSemanticsNodes().first().boundsInRoot.center.y
            val originalTitleCenter = metadataCenter("Title")
            val originalArtistCenter = metadataCenter("Artist")
            compose.runOnIdle {
                preferences.edit().putString(playerControlsTypeKey, PlayerControlsType.Modern.name).commit()
            }
            val native = compose.onNodeWithTag("player.informationFavorite").fetchSemanticsNode().boundsInRoot
            for ((enabled, treatment) in listOf(false to GlassAreaMode.Disabled,
                true to GlassAreaMode.Disabled, true to GlassAreaMode.ContourOnly,
                true to GlassAreaMode.GlassOnly, true to GlassAreaMode.GlassAndContour)) {
                compose.runOnIdle { glass.value = enabled; mode.value = treatment }
                assertEquals("Full favorite feedback preserves the original title row: $w essential=$centered $treatment",
                    originalTitleCenter, metadataCenter("Title"), .5f)
                assertEquals("Full favorite feedback preserves the original title/artist gap: $w essential=$centered $treatment",
                    originalArtistCenter, metadataCenter("Artist"), .5f)
                val target = compose.onNodeWithTag("player.informationFavorite")
                    .assertWidthIsEqualTo(GlassStandaloneActionSize).assertHeightIsEqualTo(GlassStandaloneActionSize)
                val bounds = target.fetchSemanticsNode().boundsInRoot
                val glyph = compose.onNodeWithTag("player.informationFavorite.glyph", useUnmergedTree = true)
                    .assertWidthIsEqualTo(24.dp).assertHeightIsEqualTo(24.dp)
                assertEquals("Native action stays fixed: $w essential=$centered $treatment", native, bounds)
                assertEquals(bounds.center, glyph.fetchSemanticsNode().boundsInRoot.center)
                val viewport = compose.onNodeWithTag("information.viewport").fetchSemanticsNode().boundsInRoot
                assertTrue("Entire target remains in the padded information viewport: $w essential=$centered $treatment target=$bounds viewport=$viewport", bounds.left >= viewport.left &&
                    bounds.right <= viewport.right && bounds.top >= viewport.top && bounds.bottom <= viewport.bottom)
                val surface = compose.onNodeWithTag("player.informationFavorite.surface", useUnmergedTree = true)
                if (enabled && treatment != GlassAreaMode.Disabled) {
                    assertEquals("Surface, ripple and glyph share a center", bounds, surface.fetchSemanticsNode().boundsInRoot)
                    val plate = compose.onNodeWithTag("player.informationBlock.surface", useUnmergedTree = true)
                        .fetchSemanticsNode().boundsInRoot
                    val glyphBounds = glyph.fetchSemanticsNode().boundsInRoot
                    // The independently scoped favorite decoration can overdraw the information
                    // plate. Its glyph still belongs to that plate; its full canvas belongs to
                    // the padded viewport checked above, without shifting the native title row.
                    assertTrue("The information plate contains the complete favorite glyph: plate=$plate glyph=$glyphBounds",
                        plate.left <= glyphBounds.left && plate.top <= glyphBounds.top &&
                            plate.right >= glyphBounds.right && plate.bottom >= glyphBounds.bottom)
                } else surface.assertDoesNotExist()
                val pixels = glyph.captureToImage().toPixelMap()
                assertTrue("The actual favorite glyph is painted, not merely measured: $treatment",
                    (0 until pixels.width).any { x -> (0 until pixels.height).any { y ->
                        val pixel = pixels[x, y]
                        pixel.red > .6f && pixel.red > pixel.green + .15f && pixel.red > pixel.blue + .15f
                    } })
                for (edge in 0..3) target.performTouchInput { click(when (edge) {
                    0 -> Offset(1f, center.y)
                    1 -> Offset(width - 1f, center.y)
                    2 -> Offset(center.x, 1f)
                    else -> Offset(center.x, height - 1f)
                }) }
                compose.runOnIdle { assertEquals("Favorite edges do not trigger adjacent metadata actions", 0, collapses) }
            }
        }
        compose.runOnIdle { preferences.edit().putString(playerControlsTypeKey, PlayerControlsType.Essential.name).commit() }
        compose.onNodeWithTag("player.informationFavorite").assertDoesNotExist()
    }

    fun verifyNativeRipple(essential: Boolean) {
        val masterEnabled = mutableStateOf(false)
        var rootView: View? = null
        compose.mainClock.autoAdvance = false
        compose.setContent { AppearanceProvider {
            val view = LocalView.current
            SideEffect { rootView = view.rootView }
            CompositionLocalProvider(LocalGlassPreviewSettings provides GlassSettings(enabled = masterEnabled.value,
                contextModes = mapOf(GlassContextArea(GlassScope.PlayerFavorite, GlassArea.ActionButtons) to GlassAreaMode.Disabled)),
                LocalContentColor provides Color.White) {
                Column(Modifier.requiredWidth(300.dp).background(Color.Black).padding(20.dp)) {
                    ActualInformation(essential) {}
                    // Independent bare native ripple, including the real row's right-hand
                    // translation and compact seat. No project helper or animated icon button.
                    Row(Modifier.padding(horizontal = 10.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(if (essential) 24.dp else 26.dp))
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.layout { measurable, constraints ->
                            val canvas = measurable.measure(constraints)
                            val seat = 24.dp.roundToPx()
                            layout(canvas.width, seat) { canvas.placeRelative(0, (seat - canvas.height) / 2) }
                        }.size(GlassStandaloneActionSize)) {
                            Box(Modifier.matchParentSize().testTag("material.baseline")
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(), onClick = {}), contentAlignment = Alignment.Center) {
                                Image(painterResource(R.drawable.heart), null,
                                    colorFilter = ColorFilter.tint(Color.Red), modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                }
            }
        } }
        fun advanceNativeRipple() {
            // RippleDrawable uses Android's animation clock, independently of Compose's clock.
            repeat(60) {
                ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
                compose.mainClock.advanceTimeByFrame()
            }
            compose.waitForIdle()
        }
        fun ripples(view: View): List<RippleDrawable> =
            listOfNotNull(view.background as? RippleDrawable) +
                (if (view is ViewGroup) (0 until view.childCount).flatMap { ripples(view.getChildAt(it)) } else emptyList())
        fun assertNativePress(expectedWidth: Float, expectedHeight: Float) {
            val pressed = ripples(requireNotNull(rootView)).filter { android.R.attr.state_pressed in it.state }
            assertEquals("Exactly the real pointer-driven control must own a pressed platform ripple", 1, pressed.size)
            val ripple = pressed.single()
            assertTrue("The actual pressed platform drawable remains visible", ripple.isVisible)
            val state = ReflectionHelpers.getField<Any>(ripple, "mState")
            val colors = ReflectionHelpers.getField<ColorStateList>(state, "mColor")
            val nativeColor = colors.getColorForState(ripple.state, colors.defaultColor)
            assertTrue("The native ripple has a visible alpha", android.graphics.Color.alpha(nativeColor) > 0)
            assertEquals("The native ripple resolves the supplied white content color", 0xFFFFFF,
                nativeColor and 0xFFFFFF)
            assertEquals("Native feedback covers the shared compact canvas", expectedWidth.toInt(), ripple.bounds.width())
            assertEquals("Native feedback covers the shared compact canvas", expectedHeight.toInt(), ripple.bounds.height())
            val hotspot = Rect().also(ripple::getHotspotBounds)
            assertEquals(ripple.bounds, hotspot)
            // SDK32 is pinned above: inspect the actual setHotspot coordinates, not just layout.
            assertEquals("Native hotspot starts at the glyph center", expectedWidth / 2f,
                ReflectionHelpers.getField<Float>(ripple, "mPendingX"), .5f)
            assertEquals("Native hotspot starts at the glyph center", expectedHeight / 2f,
                ReflectionHelpers.getField<Float>(ripple, "mPendingY"), .5f)
        }
        for (master in listOf(false, true)) {
            compose.runOnIdle { masterEnabled.value = master }
            advanceNativeRipple()
            val baseline = compose.onNodeWithTag("material.baseline")
            val baselineBefore = baseline.captureToImage().toPixelMap()
            baseline.performTouchInput { down(center) }
            advanceNativeRipple()
            val baselineBounds = baseline.fetchSemanticsNode().boundsInRoot
            assertNativePress(baselineBounds.width, baselineBounds.height)
            val baselineHeld = baseline.captureToImage().toPixelMap()
            fun ripplePoints(before: PixelMap, held: PixelMap): List<Offset> = buildList {
                val glyphHalf = held.width * (24.dp / GlassStandaloneActionSize) / 2f
                for (y in 0 until held.height) for (x in 0 until held.width) {
                    // The glyph cannot supply raster evidence: compare its surrounding canvas.
                    if (kotlin.math.abs(x + .5f - held.width / 2f) <= glyphHalf &&
                        kotlin.math.abs(y + .5f - held.height / 2f) <= glyphHalf) continue
                    val a = before[x, y]
                    val b = held[x, y]
                    if (maxOf(kotlin.math.abs(a.red - b.red), kotlin.math.abs(a.green - b.green),
                            kotlin.math.abs(a.blue - b.blue), kotlin.math.abs(a.alpha - b.alpha)) > .02f) {
                        add(Offset(x + .5f, y + .5f))
                    }
                }
            }
            val baselinePoints = ripplePoints(baselineBefore, baselineHeld)
            baseline.performTouchInput { up() }
            advanceNativeRipple()
            val target = compose.onNodeWithTag("player.informationFavorite")
                .assertWidthIsEqualTo(GlassStandaloneActionSize).assertHeightIsEqualTo(GlassStandaloneActionSize)
            val bounds = target.fetchSemanticsNode().boundsInRoot
            assertEquals("The independent baseline reproduces the actual row's right-hand translation",
                bounds.left, baselineBounds.left, .5f)
            assertEquals(bounds.width, baselineBounds.width, .5f)
            assertEquals(bounds.height, baselineBounds.height, .5f)
            val glyph = compose.onNodeWithTag("player.informationFavorite.glyph", useUnmergedTree = true)
                .assertWidthIsEqualTo(24.dp).assertHeightIsEqualTo(24.dp).fetchSemanticsNode().boundsInRoot
            assertEquals("The real painted heart and native feedback share their center", bounds.center, glyph.center)
            val resting = target.captureToImage().toPixelMap()
            target.performTouchInput { down(center) }
            advanceNativeRipple()
            assertNativePress(bounds.width, bounds.height)
            val pressed = target.captureToImage().toPixelMap()
            val points = ripplePoints(resting, pressed)
            if (baselinePoints.isEmpty()) {
                // Native graphics can omit Android ripple rasterization. The independent control
                // must reproduce that limitation; native pressed state, bounds and origin above
                // remain mandatory in every layout, so this branch neither skips nor passes on layout alone.
                assertEquals("Absent platform ripple raster affects both surrounding canvases: master=$master essential=$essential",
                    0, points.size)
            } else {
                assertTrue("Material ripple actually paints outside the glyph: master=$master essential=$essential baselinePoints=${baselinePoints.size} favoritePoints=${points.size}", points.isNotEmpty())
                assertEquals(pressed.width / 2f, points.map { it.x }.average().toFloat(), 2f)
                assertEquals(pressed.height / 2f, points.map { it.y }.average().toFloat(), 2f)
                assertTrue("Feedback reaches beyond the 24dp glyph", points.any {
                    it.x < pressed.width / 4f || it.x > pressed.width * .75f ||
                        it.y < pressed.height / 4f || it.y > pressed.height * .75f
                })
            }
            target.performTouchInput { up() }
            advanceNativeRipple()
            assertTrue("Releasing the pointer clears the native pressed state",
                ripples(requireNotNull(rootView)).none { android.R.attr.state_pressed in it.state })
        }
    }

    @Composable fun ActualInformation(essential: Boolean, explicit: Boolean = false, scrolling: Boolean = false,
        likedAt: Long? = null, onCollapse: () -> Unit) {
        val media = UiMedia("information-favorite", "Title", "Artist", 120_000L, true)
        if (essential) InfoAlbumAndArtistEssential(binder.player, nav, "album", media, media.id, media.title,
            likedAt, null, "Artist", explicit, onCollapse, disableScrollingText = !scrolling)
        else InfoAlbumAndArtistModern(binder.player, nav, "album", media, media.id, media.title,
            likedAt, null, explicit, "Artist", onCollapse, disableScrollingText = !scrolling)
    }

    @Composable fun AppearanceProvider(content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        CompositionLocalProvider(LocalAppearance provides Appearance(DefaultDarkColorPalette,
            typographyOf(Color.White, true, false, FontType.Rubik), shape, shape, shape), content = content)
    }
}
